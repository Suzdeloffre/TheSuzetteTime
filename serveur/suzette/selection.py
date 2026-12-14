"""Stage 4: greedy composition with a redundancy penalty (MMR-like)."""
from __future__ import annotations

from collections import Counter
from datetime import date, timedelta

import numpy as np

from .balance import BalanceState
from .config import Settings
from .embed import Embedder
from .models import Article
from .scoring import clip01, total


def redundancy_from_similarity(sim: float, settings: Settings) -> float:
    lo, hi = settings.redundancy_sim_low, settings.redundancy_sim_high
    return clip01((sim - lo) / (hi - lo))


def source_cap(theme: str, settings: Settings) -> int:
    """Most articles of one source in an edition (0 = no limit); ``max_per_source_by_theme`` overrides it per theme."""
    return int(settings.max_per_source_by_theme.get(theme, settings.max_per_source))


def recent_source_counts(history: list | None, day: date | None, settings: Settings) -> Counter:
    """Articles each source had kept in the ``source_rotation_days`` days before ``day`` (A-165)."""
    history = history or []
    if not history or settings.source_rotation_days <= 0:
        return Counter()
    if day is None:
        day = max(e.date for e in history) + timedelta(days=1)
    first = day - timedelta(days=settings.source_rotation_days)
    return Counter(e.source for e in history if e.source and first <= e.date < day)


def rotation_penalty(source: str, recent: Counter, settings: Settings) -> float:
    """Score taken off a source already kept in the last days: ``source_rotation_penalty`` per article, capped."""
    return min(settings.source_rotation_cap, settings.source_rotation_penalty * recent.get(source, 0))


def select(candidates: list[Article], settings: Settings, embedder: Embedder, history: list | None = None,
           day: date | None = None, feedback: list[dict] | None = None) -> tuple[list[Article], list[tuple[Article, str]]]:
    """Pick up to ``max_articles``: at most ``max_per_theme`` per theme, at most ``max_per_source`` per source
    (A-164), at least ``min_themes`` themes when possible. A source already kept in the last days loses a little
    score (A-165).

    Returns (selected, ranked rejects with their reason). ``components['redundancy']`` is the value that
    applied when the article was chosen, likewise ``components['balance']`` (recomputed after every retained
    article from the last days of ``history``, the articles already chosen today and the ``feedback`` votes).
    """
    if not candidates:
        return [], []
    vectors = dict(zip((id(a) for a in candidates), embedder.embed([a.text for a in candidates])))
    selected: list[Article] = []
    theme_count: dict[str, int] = {}
    source_count: dict[str, int] = {}
    recent = recent_source_counts(history, day, settings)
    pool = list(candidates)
    balance = BalanceState(settings, history, day, feedback)

    def redundancy(a: Article) -> tuple[float, Article | None]:
        if not selected:
            return 0.0, None
        sims = [float(vectors[id(a)] @ vectors[id(s)]) for s in selected]
        k = int(np.argmax(sims))
        return redundancy_from_similarity(sims[k], settings), selected[k]

    while len(selected) < settings.max_articles and pool:
        allowed = [a for a in pool if theme_count.get(a.theme, 0) < settings.max_per_theme
                   and not _source_full(a, source_count, settings)]
        slots_left = settings.max_articles - len(selected)
        missing = settings.min_themes - len(theme_count)
        if missing >= slots_left > 0:  # remaining slots are all needed to reach the minimum of themes
            fresh = [a for a in allowed if a.theme not in theme_count]
            allowed = fresh or allowed
        if not allowed:  # not enough different sources left: the source limit gives way, never the theme limit
            allowed = [a for a in pool if theme_count.get(a.theme, 0) < settings.max_per_theme]
        if not allowed:
            break
        best, best_val, best_red, best_bal, best_rot = None, -1e9, 0.0, 0.0, 0.0
        for a in sorted(allowed, key=lambda x: (-x.score_raw, x.id)):
            red, _ = redundancy(a)
            bal = balance.value(a.theme, a.source)
            rot = rotation_penalty(a.source, recent, settings)
            val = total({**a.components, "redundancy": red, "balance": bal}, settings) - rot
            if val > best_val + 1e-12:
                best, best_val, best_red, best_bal, best_rot = a, val, red, bal, rot
        best.components["redundancy"] = best_red
        best.components["balance"] = best_bal
        balance.add(best.theme)
        best.score_raw = best_val
        max_score = sum(settings.weights[k] for k in settings.weights if k != "redundancy")
        best.score = clip01(best_val / max_score)
        selected.append(best)
        theme_count[best.theme] = theme_count.get(best.theme, 0) + 1
        source_count[best.source] = source_count.get(best.source, 0) + 1
        pool.remove(best)

    rejected: list[tuple[Article, str]] = []
    for a in sorted(pool, key=lambda x: (-x.score_raw, x.id)):
        if theme_count.get(a.theme, 0) >= settings.max_per_theme:
            reason = f"déjà {settings.max_per_theme} articles du thème « {a.theme} »"
        else:
            red, close = redundancy(a)
            if red >= 0.5 and close is not None:
                reason = f"trop proche de « {close.title[:60]} » (redondance {red:.2f})"
            elif _source_full(a, source_count, settings):
                reason = f"déjà {source_count[a.source]} article(s) de la source « {a.source} » dans l'édition"
            else:
                last = min(s.score_raw for s in selected) if selected else 0.0
                reason = f"score inférieur au dernier retenu ({a.score_raw:.2f} contre {last:.2f})"
        rejected.append((a, reason))
    return selected, rejected


def _source_full(a: Article, source_count: dict[str, int], settings: Settings) -> bool:
    cap = source_cap(a.theme, settings)
    return cap > 0 and source_count.get(a.source, 0) >= cap
