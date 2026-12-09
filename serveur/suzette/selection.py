"""Stage 4: greedy composition with a redundancy penalty (MMR-like)."""
from __future__ import annotations

from datetime import date

import numpy as np

from .balance import BalanceState
from .config import Settings
from .embed import Embedder
from .models import Article
from .scoring import clip01, total


def redundancy_from_similarity(sim: float, settings: Settings) -> float:
    lo, hi = settings.redundancy_sim_low, settings.redundancy_sim_high
    return clip01((sim - lo) / (hi - lo))


def select(candidates: list[Article], settings: Settings, embedder: Embedder, history: list | None = None,
           day: date | None = None, feedback: list[dict] | None = None) -> tuple[list[Article], list[tuple[Article, str]]]:
    """Pick up to ``max_articles``: at most ``max_per_theme`` per theme, at least ``min_themes`` themes when possible.

    Returns (selected, ranked rejects with their reason). ``components['redundancy']`` is the value that
    applied when the article was chosen, likewise ``components['balance']`` (recomputed after every retained
    article from the last days of ``history``, the articles already chosen today and the ``feedback`` votes).
    """
    if not candidates:
        return [], []
    vectors = dict(zip((id(a) for a in candidates), embedder.embed([a.text for a in candidates])))
    selected: list[Article] = []
    theme_count: dict[str, int] = {}
    pool = list(candidates)
    balance = BalanceState(settings, history, day, feedback)

    def redundancy(a: Article) -> tuple[float, Article | None]:
        if not selected:
            return 0.0, None
        sims = [float(vectors[id(a)] @ vectors[id(s)]) for s in selected]
        k = int(np.argmax(sims))
        return redundancy_from_similarity(sims[k], settings), selected[k]

    while len(selected) < settings.max_articles and pool:
        allowed = [a for a in pool if theme_count.get(a.theme, 0) < settings.max_per_theme]
        slots_left = settings.max_articles - len(selected)
        missing = settings.min_themes - len(theme_count)
        if missing >= slots_left > 0:  # remaining slots are all needed to reach the minimum of themes
            fresh = [a for a in allowed if a.theme not in theme_count]
            allowed = fresh or allowed
        if not allowed:
            break
        best, best_val, best_red, best_bal = None, -1e9, 0.0, 0.0
        for a in sorted(allowed, key=lambda x: (-x.score_raw, x.id)):
            red, _ = redundancy(a)
            bal = balance.value(a.theme, a.source)
            val = total({**a.components, "redundancy": red, "balance": bal}, settings)
            if val > best_val + 1e-12:
                best, best_val, best_red, best_bal = a, val, red, bal
        best.components["redundancy"] = best_red
        best.components["balance"] = best_bal
        balance.add(best.theme)
        best.score_raw = best_val
        max_score = sum(settings.weights[k] for k in settings.weights if k != "redundancy")
        best.score = clip01(best_val / max_score)
        selected.append(best)
        theme_count[best.theme] = theme_count.get(best.theme, 0) + 1
        pool.remove(best)

    rejected: list[tuple[Article, str]] = []
    for a in sorted(pool, key=lambda x: (-x.score_raw, x.id)):
        if theme_count.get(a.theme, 0) >= settings.max_per_theme:
            reason = f"déjà {settings.max_per_theme} articles du thème « {a.theme} »"
        else:
            red, close = redundancy(a)
            if red >= 0.5 and close is not None:
                reason = f"trop proche de « {close.title[:60]} » (redondance {red:.2f})"
            else:
                last = min(s.score_raw for s in selected) if selected else 0.0
                reason = f"score inférieur au dernier retenu ({a.score_raw:.2f} contre {last:.2f})"
        rejected.append((a, reason))
    return selected, rejected
