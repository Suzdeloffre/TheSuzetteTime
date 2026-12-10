"""Stage 3: S = wi*I + wn*N + wg*G + wf*F + wr*R + wt*T - wd*D (D is applied during selection)."""
from __future__ import annotations

import math
from datetime import date, datetime, timedelta

import numpy as np

from .balance import balance_config, balance_values, family_of
from .config import Settings
from .embed import Embedder
from .history import HistoryEntry
from .models import Article

POSITIVE_TERMS = ("interest", "novelty", "importance", "freshness", "source", "rotation", "balance")


def clip01(x: float) -> float:
    return max(0.0, min(1.0, float(x)))


def interest(a: Article, theme_weights: dict[str, float], settings: Settings) -> float:
    return clip01(settings.theme_weights.get(a.theme, theme_weights.get(a.theme, 0.5)))


def freshness_value(age_h: float, full_h: float, window_h: float, curve: str = "cosine") -> float:
    """1 up to ``full_h``, then a gradual fall to 0 at ``window_h`` (cosine: soft at both ends; linear)."""
    if age_h <= full_h:
        return 1.0
    if age_h >= window_h:
        return 0.0
    t = (age_h - full_h) / (window_h - full_h)
    return clip01(1 - t if curve == "linear" else 0.5 * (1 + math.cos(math.pi * t)))


def freshness(a: Article, settings: Settings, now: datetime) -> float:
    age_h = (now - a.published_at).total_seconds() / 3600
    if a.theme in settings.deep_themes:
        full, window = settings.deep_full_days * 24, settings.deep_window_days * 24
    else:
        full, window = settings.news_full_hours, settings.news_window_days * 24
    return freshness_value(age_h, full, window, settings.freshness_curve)


def source_reliability(a: Article, settings: Settings) -> float:
    return clip01(settings.source_reliability.get(a.source, settings.default_reliability))


def rotation_bonus(theme: str, history: list[HistoryEntry], day: date, settings: Settings) -> float:
    """Grows with the days since the theme last appeared, capped at ``rotation_cap_days``."""
    past = [e.date for e in history if e.theme == theme and e.date < day]
    if not past:
        return 1.0
    days = (day - max(past)).days
    return clip01(min(days, settings.rotation_cap_days) / settings.rotation_cap_days)


def article_vectors(articles: list[Article], embedder: Embedder) -> np.ndarray:
    """Similarity vectors, reusing those computed when the duplicates were merged."""
    if articles and all(a.vector is not None for a in articles):
        return np.stack([a.vector for a in articles])
    return embedder.embed([a.text for a in articles])


def history_similarity(articles: list[Article], history: list[HistoryEntry], day: date, settings: Settings,
                       embedder: Embedder) -> list[float]:
    """Best similarity of each article with a title kept in the last ``novelty_days`` days (0 when none)."""
    recent = [e for e in history if day - timedelta(days=settings.novelty_days) <= e.date < day]
    if not articles or not recent:
        return [0.0] * len(articles)
    best = (article_vectors(articles, embedder) @ embedder.embed([e.title for e in recent]).T).max(axis=1)
    return [float(x) for x in best]


def novelty_values(articles: list[Article], history: list[HistoryEntry], day: date, settings: Settings,
                   embedder: Embedder) -> list[float]:
    """1 for an unseen story, falling to 0 when it is very close to an article kept in the last 7 days."""
    lo, hi = settings.novelty_sim_low, settings.novelty_sim_high
    return [clip01(1 - (s - lo) / (hi - lo)) if s > 0 else 1.0
            for s in history_similarity(articles, history, day, settings, embedder)]


def coverage(a: Article, settings: Settings, ref: float = 5.0) -> float:
    """G from the number of similar titles (all sources, all days of the window): 1 title 0.2, ``ref`` or more 1.0.
    ``ref`` is 5 by default; ``coverage_references`` gives a reference per theme (relative importance)."""
    ref = max(ref, 2.0)
    return clip01(0.2 + 0.8 * (max(a.similar_titles, 1) - 1) / (ref - 1))


def _percentile(values: list[int], q: float) -> float:
    ordered = sorted(values)
    return float(ordered[min(len(ordered) - 1, max(0, math.ceil(q * len(ordered)) - 1))])


def coverage_references(articles: list[Article], settings: Settings, min_group: int = 5) -> dict[int, float]:
    """Reference number of similar titles for each article (key ``id(article)``): the 90th percentile of its theme
    (of its family when the theme has fewer than ``min_group`` articles, of all articles otherwise), at least 2.
    A sewing article quoted twice then weighs as much as a political article quoted ten times."""
    cfg = balance_config(settings)
    by_theme: dict[str, list[int]] = {}
    by_family: dict[str, list[int]] = {}
    for a in articles:
        by_theme.setdefault(a.theme, []).append(a.similar_titles)
        by_family.setdefault(family_of(a.theme, cfg), []).append(a.similar_titles)
    everyone = [a.similar_titles for a in articles]
    out: dict[int, float] = {}
    for a in articles:
        group = by_theme[a.theme]
        if len(group) < min_group:
            group = by_family[family_of(a.theme, cfg)]
        if len(group) < min_group:
            group = everyone
        out[id(a)] = max(_percentile(group, 0.9), 2.0)
    return out


def score_articles(articles: list[Article], theme_weights: dict[str, float], history: list[HistoryEntry],
                   settings: Settings, embedder: Embedder, now: datetime, day: date | None = None,
                   feedback: list[dict] | None = None) -> None:
    """Fill ``components`` (without redundancy), ``score_raw`` and ``score`` on each article."""
    day = day or now.date()
    novelty = novelty_values(articles, history, day, settings, embedder)
    refs = coverage_references(articles, settings)
    balance = balance_values(articles, settings, history, day, feedback)
    for a, n, bal in zip(articles, novelty, balance):
        cov = coverage(a, settings, refs[id(a)])
        a.coverage_value = cov  # kept for apply_llm_importance
        a.components = {
            "interest": interest(a, theme_weights, settings),
            "novelty": n,
            "importance": cov,
            "freshness": freshness(a, settings, now),
            "source": source_reliability(a, settings),
            "rotation": rotation_bonus(a.theme, history, day, settings),
            "balance": bal,
            "redundancy": 0.0,
        }
        rescore(a, settings)


def apply_llm_importance(articles: list[Article], notes: dict[str, float], settings: Settings) -> None:
    """Refine G with the AI judgement (mean of the AI note and the coverage)."""
    for a in articles:
        if a.id not in notes:
            continue
        a.llm_importance = clip01(notes[a.id])
        cov = getattr(a, "coverage_value", None)
        if cov is None:
            cov = coverage(a, settings)
        a.components["importance"] = (cov + a.llm_importance) / 2
        rescore(a, settings)


def total(components: dict[str, float], settings: Settings) -> float:
    w = settings.weights
    return (sum(w.get(k, 0.0) * components.get(k, 0.0) for k in POSITIVE_TERMS) - w["redundancy"] * components["redundancy"])


def rescore(a: Article, settings: Settings) -> None:
    a.score_raw = total(a.components, settings)
    max_score = sum(settings.weights.get(k, 0.0) for k in POSITIVE_TERMS)
    a.score = clip01(a.score_raw / max_score)
