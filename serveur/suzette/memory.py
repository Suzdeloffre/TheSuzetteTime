"""Memory of past editions: links with earlier subjects (F29) and the reserve of good rejected articles (F30).

Settings live in ``settings.memory`` (a dict, see reglages.yaml); missing keys take ``DEFAULTS``.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from pathlib import Path

from .config import Settings
from .embed import Embedder
from .entities import shared_names
from .history import HistoryEntry
from .models import Article, Duplicate
from .scoring import article_vectors

DEFAULTS = {
    "keep_days": 30,            # days kept in historique.json (older entries go to archives/)
    "follow_up_sim_low": 0.45,  # floor when two proper names are shared (up to novelty_sim_high)
    "follow_up_sim_single": 0.60,  # floor when only one proper name is shared
    "follow_up_days": 30,       # how far back a link can go
    "reserve_min_score": 0.60,  # minimum score of a rejected article to enter the reserve
    "reserve_max": 10,          # at most this many articles in the reserve
    "reserve_days": 3,          # days an article stays in the reserve
}


def memory_settings(settings: Settings) -> dict:
    return {**DEFAULTS, **(getattr(settings, "memory", None) or {})}


def keep_days(settings: Settings) -> int:
    return int(memory_settings(settings)["keep_days"])


# --- F29: links with the past -------------------------------------------------------------------------------

def link_follow_ups(articles: list[Article], history: list[HistoryEntry], day: date, settings: Settings,
                    embedder: Embedder) -> int:
    """Set ``follow_up`` on articles continuing a subject already treated in the last ``follow_up_days`` days.

    Same theme is not enough (22 December 2026): the two articles must share proper names (see entities.py) AND be
    similar: from follow_up_sim_low with two names, from follow_up_sim_single with one; above novelty_sim_high the
    article is dropped as a rerun. No name in common, no link: rather none than a wrong one. Labels given by the AI
    (« intelligence artificielle », « art ») no longer link anything. The most recent, then the closest entry wins.
    Returns the number of links."""
    cfg = memory_settings(settings)
    past = [e for e in history if day - timedelta(days=int(cfg["follow_up_days"])) <= e.date < day]
    if not articles or not past:
        return 0
    sims = article_vectors(articles, embedder) @ embedder.embed([e.text for e in past]).T
    low, high = float(cfg["follow_up_sim_low"]), settings.novelty_sim_high
    single = max(low, float(cfg["follow_up_sim_single"]))
    count = 0
    for a, row in zip(articles, sims):
        best = None  # (date, similarity, entry)
        for e, sim in zip(past, row):
            sim = float(sim)
            if sim >= high or (e.url and e.url == a.url):
                continue
            if sim < low:
                continue
            names = shared_names([a.title, a.excerpt], [e.title, e.summary, e.excerpt])
            if names < 1 or (names == 1 and sim < single):
                continue
            if best is None or (e.date, sim) > (best[0], best[1]):
                best = (e.date, sim, e)
        a.follow_up = None
        if best:
            e = best[2]
            a.follow_up = {"date": e.date.isoformat(), "title": e.title, "url": e.url, "theme": e.theme}
            count += 1
    return count


# --- F30: reserve -------------------------------------------------------------------------------------------

def _dup_to_json(d: Duplicate) -> dict:
    return {"title": d.title, "url": d.url, "source": d.source, "paywall": d.paywall, "reliability": d.reliability}


def article_to_json(a: Article) -> dict:
    return {
        "title": a.title, "excerpt": a.excerpt, "source": a.source, "theme": a.theme, "url": a.url,
        "lang": a.lang, "published_at": a.published_at.isoformat(), "paywall": a.paywall,
        "also_covered_by": list(a.also_covered_by), "similar_titles": a.similar_titles,
        "duplicates": [_dup_to_json(d) for d in a.duplicates], "related": [_dup_to_json(d) for d in a.related],
        "summary": a.summary, "components": dict(a.components), "score_raw": a.score_raw, "score": a.score,
        "llm_importance": a.llm_importance, "themes": list(getattr(a, "themes", None) or []),
        "tags": list(getattr(a, "tags", None) or []),
    }


def article_from_json(d: dict) -> Article:
    a = Article(title=d["title"], excerpt=d.get("excerpt", ""), source=d["source"], theme=d["theme"],
                url=d["url"], lang=d.get("lang", "fr"), published_at=datetime.fromisoformat(d["published_at"]),
                paywall=bool(d.get("paywall", False)), also_covered_by=list(d.get("also_covered_by", [])),
                similar_titles=int(d.get("similar_titles", 1)), summary=d.get("summary"),
                components=dict(d.get("components", {})), score_raw=float(d.get("score_raw", 0.0)),
                score=float(d.get("score", 0.0)), llm_importance=d.get("llm_importance"))
    a.duplicates = [Duplicate(**x) for x in d.get("duplicates", [])]
    a.related = [Duplicate(**x) for x in d.get("related", [])]
    a.themes = list(d.get("themes", []))
    a.tags = list(d.get("tags", []))
    return a


@dataclass
class _Stored:
    saved: date
    article: Article


def _read_reserve(path: Path) -> list[_Stored]:
    if not path.exists():
        return []
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return [_Stored(date.fromisoformat(e["saved"]), article_from_json(e["article"]))
                for e in data.get("articles", [])]
    except (ValueError, KeyError, TypeError, OSError):
        return []


def _write_reserve(path: Path, items: list[_Stored]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {"articles": [{"saved": s.saved.isoformat(), "article": article_to_json(s.article)} for s in items]}
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=1), encoding="utf-8")


def _window_days(a: Article, settings: Settings) -> int:
    return settings.deep_window_days if a.theme in settings.deep_themes else settings.news_window_days


def _valid(s: _Stored, day: date, settings: Settings) -> bool:
    cfg = memory_settings(settings)
    return ((day - s.saved).days <= int(cfg["reserve_days"])
            and (day - s.article.published_at.date()).days <= _window_days(s.article, settings))


def _merge(path: Path, new: list[Article], day: date, settings: Settings) -> None:
    cfg = memory_settings(settings)
    merged: dict[str, _Stored] = {s.article.url: s for s in _read_reserve(path) if _valid(s, day, settings)}
    for a in new:
        first = merged.get(a.url)
        merged[a.url] = _Stored(first.saved if first else day, a)  # keeps the first day: no endless stay
    kept = sorted(merged.values(), key=lambda s: -s.article.score)[: int(cfg["reserve_max"])]
    _write_reserve(path, kept)


def save_reserve(path: Path, rejected: list[Article], day: date, settings: Settings) -> None:
    """Keep the well-scored rejected articles (score >= reserve_min_score, at most reserve_max in all)."""
    floor = float(memory_settings(settings)["reserve_min_score"])
    _merge(path, [a for a in rejected if a.score >= floor], day, settings)


def add_to_reserve(path: Path, articles: list[Article], day: date, settings: Settings) -> None:
    """Add articles whatever their score (e.g. the article replaced at 9:30, F31)."""
    _merge(path, articles, day, settings)


def load_reserve(path: Path, day: date, settings: Settings, already: list[Article],
                 history: list[HistoryEntry] | None = None) -> list[Article]:
    """Reserve articles still valid today, marked ``from_reserve``; none already in ``already`` (by URL) or
    already broadcast (URL in ``history``, before ``day``)."""
    seen = {a.url for a in already} | {e.url for e in (history or []) if e.url and e.date < day}
    out = []
    for s in _read_reserve(path):
        if _valid(s, day, settings) and s.article.url not in seen:
            s.article.from_reserve = True
            out.append(s.article)
    return out
