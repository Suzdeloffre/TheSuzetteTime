"""Stage 2: filtering (disabled / blacklisted sources) and merging of duplicates."""
from __future__ import annotations

from urllib.parse import urlparse

import numpy as np

from .config import Settings
from .embed import Embedder
from .models import Article


def _domain(url: str) -> str:
    host = urlparse(url).netloc.lower()
    return host[4:] if host.startswith("www.") else host


def filter_sources(articles: list[Article], settings: Settings) -> tuple[list[Article], dict[str, int]]:
    """Drop disabled and blacklisted sources; return counts per reason."""
    kept: list[Article] = []
    counts = {"disabled": 0, "blacklisted": 0}
    disabled = set(settings.disabled_sources)
    black_src = set(settings.blacklist_sources)
    black_dom = {d.lower() for d in settings.blacklist_domains}
    for a in articles:
        if a.source in disabled:
            counts["disabled"] += 1
        elif a.source in black_src or _domain(a.url) in black_dom:
            counts["blacklisted"] += 1
        else:
            kept.append(a)
    return kept, counts


def merge_duplicates(articles: list[Article], settings: Settings,
                     embedder: Embedder) -> tuple[list[Article], list[tuple[Article, Article]]]:
    """Merge articles about the same event (also across languages).

    Returns (representatives, [(removed, representative)]). A representative keeps the names of the other
    sources in ``also_covered_by``.
    """
    if not articles:
        return [], []
    vectors = embedder.embed([a.text for a in articles])
    reliability = settings.source_reliability
    order = sorted(range(len(articles)), key=lambda i: (
        -reliability.get(articles[i].source, settings.default_reliability), articles[i].paywall,
        -articles[i].published_at.timestamp(), articles[i].url))
    reps: list[int] = []
    removed: list[tuple[Article, Article]] = []
    for i in order:
        target = None
        for r in reps:
            if float(vectors[i] @ vectors[r]) >= settings.duplicate_threshold:
                target = r
                break
        if target is None:
            reps.append(i)
            continue
        rep, dup = articles[target], articles[i]
        if dup.source != rep.source and dup.source not in rep.also_covered_by:
            rep.also_covered_by.append(dup.source)
        removed.append((dup, rep))
    result = [articles[i] for i in sorted(reps)]
    for a in result:
        a.also_covered_by.sort()
    return result, removed
