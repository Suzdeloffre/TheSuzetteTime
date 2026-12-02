"""Stage 3: S = wi*I + wn*N + wg*G + wf*F + wr*R + wt*T - wd*D (D is applied during selection)."""
from __future__ import annotations

from datetime import date, datetime, timedelta

import numpy as np

from .collect import window_for
from .config import Settings
from .embed import Embedder
from .history import HistoryEntry
from .models import Article

POSITIVE_TERMS = ("interest", "novelty", "importance", "freshness", "source", "rotation")


def clip01(x: float) -> float:
    return max(0.0, min(1.0, float(x)))


def interest(a: Article, theme_weights: dict[str, float], settings: Settings) -> float:
    return clip01(settings.theme_weights.get(a.theme, theme_weights.get(a.theme, 0.5)))


def freshness(a: Article, settings: Settings, now: datetime) -> float:
    window = window_for(a.theme, settings)
    return clip01(1 - (now - a.published_at) / window)


def source_reliability(a: Article, settings: Settings) -> float:
    return clip01(settings.source_reliability.get(a.source, settings.default_reliability))


def rotation_bonus(theme: str, history: list[HistoryEntry], day: date, settings: Settings) -> float:
    """Grows with the days since the theme last appeared, capped at ``rotation_cap_days``."""
    past = [e.date for e in history if e.theme == theme and e.date < day]
    if not past:
        return 1.0
    days = (day - max(past)).days
    return clip01(min(days, settings.rotation_cap_days) / settings.rotation_cap_days)


def novelty_values(articles: list[Article], history: list[HistoryEntry], day: date, settings: Settings,
                   embedder: Embedder) -> list[float]:
    """1 for an unseen story, falling to 0 when it is very close to an article kept in the last 7 days."""
    recent = [e for e in history if day - timedelta(days=settings.novelty_days) <= e.date < day]
    if not articles:
        return []
    if not recent:
        return [1.0] * len(articles)
    va = embedder.embed([a.text for a in articles])
    vh = embedder.embed([e.title for e in recent])
    best = (va @ vh.T).max(axis=1)
    lo, hi = settings.novelty_sim_low, settings.novelty_sim_high
    return [clip01(1 - (float(s) - lo) / (hi - lo)) for s in best]


def coverage(a: Article, settings: Settings) -> float:
    """G from the number of other sources covering the story; neutral for background themes."""
    if a.theme in settings.deep_themes:
        return 0.5
    return clip01(0.2 + 0.8 * len(a.also_covered_by) / 3)


def score_articles(articles: list[Article], theme_weights: dict[str, float], history: list[HistoryEntry],
                   settings: Settings, embedder: Embedder, now: datetime, day: date | None = None) -> None:
    """Fill ``components`` (without redundancy), ``score_raw`` and ``score`` on each article."""
    day = day or now.date()
    novelty = novelty_values(articles, history, day, settings, embedder)
    for a, n in zip(articles, novelty):
        a.components = {
            "interest": interest(a, theme_weights, settings),
            "novelty": n,
            "importance": coverage(a, settings),
            "freshness": freshness(a, settings, now),
            "source": source_reliability(a, settings),
            "rotation": rotation_bonus(a.theme, history, day, settings),
            "redundancy": 0.0,
        }
        rescore(a, settings)


def apply_llm_importance(articles: list[Article], notes: dict[str, float], settings: Settings) -> None:
    """Refine G with the AI judgement (mean with coverage; AI alone for background themes)."""
    for a in articles:
        if a.id not in notes:
            continue
        a.llm_importance = clip01(notes[a.id])
        cov = coverage(a, settings)
        a.components["importance"] = a.llm_importance if a.theme in settings.deep_themes \
            else (cov + a.llm_importance) / 2
        rescore(a, settings)


def total(components: dict[str, float], settings: Settings) -> float:
    w = settings.weights
    return (sum(w[k] * components[k] for k in POSITIVE_TERMS) - w["redundancy"] * components["redundancy"])


def rescore(a: Article, settings: Settings) -> None:
    a.score_raw = total(a.components, settings)
    max_score = sum(settings.weights[k] for k in POSITIVE_TERMS)
    a.score = clip01(a.score_raw / max_score)
