"""Stage 2: filtering (disabled / blacklisted sources) and merging of duplicates."""
from __future__ import annotations

import re
import unicodedata
from datetime import date
from urllib.parse import urlparse

import numpy as np

from .config import Settings
from .embed import Embedder
from .history import HistoryEntry
from .models import Article, Duplicate
from .scoring import history_similarity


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


_STOPWORDS = {"le", "la", "les", "l", "un", "une", "des", "du", "de", "d", "et", "en", "au", "aux", "a", "à",
              "the", "an", "of", "and", "to", "in", "on", "for", "is", "are", "s"}


def title_key(title: str) -> str:
    """Normalised title: lowercase, no accents, no punctuation, no stop words. Same key = same title."""
    plain = unicodedata.normalize("NFKD", title.lower())
    words = re.findall(r"[a-z0-9]+", "".join(c for c in plain if not unicodedata.combining(c)))
    return " ".join(w for w in words if w not in _STOPWORDS)


def merge_duplicates(articles: list[Article], settings: Settings,
                     embedder: Embedder) -> tuple[list[Article], list[tuple[Article, Article]]]:
    """Merge articles about the same event (also across languages).

    Returns (representatives, [(removed, representative)]). The representative of a subject is the article of
    the most reliable source that is not paywalled when there is one (``prefer_free_representative``), otherwise
    the most reliable one. It keeps the names of the other sources in ``also_covered_by`` and the other articles
    themselves in ``duplicates`` (so that the free ones can feed the radio when the representative is paywalled).

    Speed: identical normalised titles are grouped before the embeddings (one vector per distinct title), and
    the grouping runs on a similarity matrix (numpy) instead of one Python comparison per pair. The result is the
    same as comparing every article with the first article of each group. ``similar_titles`` of a representative
    counts every article at ``importance_sim_threshold`` or more (all sources, identical titles included).
    """
    if not articles:
        return [], []
    reliability = settings.source_reliability

    def rel(i: int) -> float:
        return reliability.get(articles[i].source, settings.default_reliability)

    order = sorted(range(len(articles)), key=lambda i: (-rel(i), articles[i].paywall,
                                                        -articles[i].published_at.timestamp(), articles[i].url))
    rank = {i: n for n, i in enumerate(order)}
    keys = [title_key(a.title) or a.url for a in articles]
    leader_of: dict[str, int] = {}
    for i in order:  # the leader of a title is its best-ranked article
        leader_of.setdefault(keys[i], i)
    leaders = list(leader_of.values())  # in rank order
    leader_vectors = embedder.embed([articles[i].text for i in leaders])
    pos = {keys[i]: n for n, i in enumerate(leaders)}
    vectors = leader_vectors[[pos[k] for k in keys]]  # one row per article

    groups: list[list[int]] = []  # article indexes; the first one is the seed the others were compared with
    seeds = np.zeros_like(leader_vectors)
    for n, i in enumerate(leaders):
        hit = np.flatnonzero(seeds[:len(groups)] @ leader_vectors[n] >= settings.duplicate_threshold) \
            if groups else []
        if len(hit):
            groups[hit[0]].append(i)
        else:
            seeds[len(groups)] = leader_vectors[n]
            groups.append([i])
    by_key: dict[str, list[int]] = {}
    for i in range(len(articles)):
        by_key.setdefault(keys[i], []).append(i)

    reps: list[int] = []
    removed: list[tuple[Article, Article]] = []
    for g in groups:
        members = sorted((m for i in g for m in by_key[keys[i]]), key=rank.get)
        pool = [i for i in members if not articles[i].paywall] if settings.prefer_free_representative else []
        rep_i = (pool or members)[0]
        rep = articles[rep_i]
        for i in members:
            if i == rep_i:
                continue
            dup = articles[i]
            if dup.source != rep.source and dup.source not in rep.also_covered_by:
                rep.also_covered_by.append(dup.source)
            rep.duplicates.append(Duplicate(dup.title, dup.url, dup.source, dup.paywall, rel(i)))
            removed.append((dup, rep))
        reps.append(rep_i)
    # Similar titles (importance G) and looser same-subject search, on blocks of representatives
    for start in range(0, len(reps), 512):
        block = reps[start:start + 512]
        sims = vectors[block] @ vectors.T
        for row, rep_i in zip(sims, block):
            rep = articles[rep_i]
            rep.vector = vectors[rep_i]
            rep.similar_titles = int((row >= settings.importance_sim_threshold).sum())
            if not rep.paywall or any(not d.paywall for d in rep.duplicates):
                continue
            # A paywalled representative without free duplicate: look among ALL articles for free ones on the
            # same subject (looser threshold than duplicates), at most MAX_RELATED, most reliable first.
            close = [i for i in np.flatnonzero(row >= settings.cross_sim_threshold)
                     if not articles[i].paywall and articles[i].source != rep.source]
            close.sort(key=lambda i: (-rel(i), -float(row[i]), articles[i].url))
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


def drop_already_broadcast(articles: list[Article], history: list[HistoryEntry], day: date, settings: Settings,
                           embedder: Embedder) -> tuple[list[Article], dict[str, int]]:
    """Drop what a previous edition already broadcast: same URL, or a subject very close
    (similarity >= ``novelty_sim_high``) to an article kept in the last ``novelty_days`` days."""
    past = [e for e in history if e.date < day]
    urls = {e.url for e in past if e.url}
    sims = history_similarity(articles, history, day, settings, embedder)
    kept: list[Article] = []
    counts = {"already_broadcast_url": 0, "already_broadcast_subject": 0}
    for a, sim in zip(articles, sims):
        if a.url in urls:
            counts["already_broadcast_url"] += 1
        elif sim >= settings.novelty_sim_high:
            counts["already_broadcast_subject"] += 1
        else:
            kept.append(a)
    return kept, counts
