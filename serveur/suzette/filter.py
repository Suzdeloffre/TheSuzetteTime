"""Stage 2: filtering (disabled / blacklisted sources) and merging of duplicates."""
from __future__ import annotations

from urllib.parse import urlparse

import numpy as np

from .config import Settings
from .embed import Embedder
from .models import Article, Duplicate


MAX_RELATED = 2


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

    Returns (representatives, [(removed, representative)]). The representative of a subject is the article of
    the most reliable source that is not paywalled when there is one (``prefer_free_representative``), otherwise
    the most reliable one. It keeps the names of the other sources in ``also_covered_by`` and the other articles
    themselves in ``duplicates`` (so that the free ones can feed the radio when the representative is paywalled).
    """
    if not articles:
        return [], []
    vectors = embedder.embed([a.text for a in articles])
    reliability = settings.source_reliability

    def rel(i: int) -> float:
        return reliability.get(articles[i].source, settings.default_reliability)

    order = sorted(range(len(articles)), key=lambda i: (-rel(i), articles[i].paywall,
                                                        -articles[i].published_at.timestamp(), articles[i].url))
    groups: list[list[int]] = []  # the first member is the seed the others were compared with
    for i in order:
        for g in groups:
            if float(vectors[i] @ vectors[g[0]]) >= settings.duplicate_threshold:
                g.append(i)
                break
        else:
            groups.append([i])
    reps: list[int] = []
    removed: list[tuple[Article, Article]] = []
    for g in groups:
        pool = [i for i in g if not articles[i].paywall] if settings.prefer_free_representative else []
        rep_i = (pool or g)[0]  # g is already sorted by decreasing reliability
        rep = articles[rep_i]
        for i in g:
            if i == rep_i:
                continue
            dup = articles[i]
            if dup.source != rep.source and dup.source not in rep.also_covered_by:
                rep.also_covered_by.append(dup.source)
            rep.duplicates.append(Duplicate(dup.title, dup.url, dup.source, dup.paywall, rel(i)))
            removed.append((dup, rep))
        reps.append(rep_i)
    # A paywalled representative without free duplicate: look among ALL articles for free ones on the same
    # subject (looser threshold than duplicates), at most MAX_RELATED, most reliable first.
    for rep_i in reps:
        rep = articles[rep_i]
        if not rep.paywall or any(not d.paywall for d in rep.duplicates):
            continue
        close = [i for i in range(len(articles))
                 if not articles[i].paywall and articles[i].source != rep.source
                 and float(vectors[i] @ vectors[rep_i]) >= settings.cross_sim_threshold]
        close.sort(key=lambda i: (-rel(i), -float(vectors[i] @ vectors[rep_i]), articles[i].url))
        seen: set[str] = set()
        for i in close:
            if articles[i].source in seen or len(rep.related) >= MAX_RELATED:
                continue
            seen.add(articles[i].source)
            a = articles[i]
            rep.related.append(Duplicate(a.title, a.url, a.source, False, rel(i)))
    result = [articles[i] for i in sorted(reps)]
    for a in result:
        a.also_covered_by.sort()
    return result, removed
