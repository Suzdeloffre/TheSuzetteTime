"""Stage 3b: full text of the selected free articles, for the radio script only.

The text is never stored in edition.json nor in the reports (only the number of characters used).
"""
from __future__ import annotations

import time as clock
from typing import Callable

import trafilatura  # Apache-2.0

from .collect import Fetcher, http_fetch
from .config import Settings
from .models import Article

MAX_PAGES = 6
MAX_CHARS = 6000
MIN_CHARS = 200  # below this the extraction is considered a failure (menu, cookie banner...)
MAX_CROSS_PER_ARTICLE = 2  # free texts given for one paywalled article
MAX_CROSS_PAGES = 4  # pages requested in total for those texts (on top of MAX_PAGES)
PAGE_DELAY_S = 1.0  # politeness delay between two pages of the same run


def extract_text(page: bytes, limit: int = MAX_CHARS) -> str:
    """Main text of an HTML page, cleaned and cut at a word boundary near ``limit`` characters."""
    html_text = page.decode("utf-8", errors="replace")
    text = trafilatura.extract(html_text, include_comments=False, include_tables=False,
                               include_images=False, include_links=False, favor_precision=True) or ""
    text = " ".join(text.split())
    if len(text) <= limit:
        return text
    cut = text[:limit]
    end = max(cut.rfind(". "), cut.rfind("! "), cut.rfind("? "))
    if end >= limit * 0.6:
        return cut[: end + 1]
    return cut.rsplit(" ", 1)[0] + "…"


def extract_author(page: bytes) -> str:
    """Author named in the page metadata, or an empty string (the expertise is never guessed)."""
    try:
        meta = trafilatura.extract_metadata(page.decode("utf-8", errors="replace"))
    except Exception:  # noqa: BLE001 - metadata is a bonus
        return ""
    author = " ".join(str(getattr(meta, "author", "") or "").split())
    return author[:80]


def fetch_full_texts(articles: list[Article], settings: Settings, fetch: Fetcher = http_fetch,
                     sleep: Callable[[float], None] = clock.sleep,
                     delay_s: float = PAGE_DELAY_S,
                     authors: dict[str, str] | None = None) -> tuple[dict[str, str], list[str]]:
    """Return ({article id: text}, alerts). Paywalled articles are never requested.

    When ``authors`` is given, it is filled with {article id: author} for the pages that name one.

    Any failure keeps the article on its excerpt and adds a non-blocking alert.
    """
    texts: dict[str, str] = {}
    alerts: list[str] = []
    free = [a for a in articles if not a.paywall][:MAX_PAGES]
    for n, a in enumerate(free):
        if n:
            sleep(delay_s)
        try:
            page = fetch(a.url, settings.fetch_timeout_s)
            text = extract_text(page)
            if len(text) < MIN_CHARS:
                raise ValueError("texte trop court ou introuvable")
            texts[a.id] = text
            if authors is not None and (author := extract_author(page)):
                authors[a.id] = author
        except Exception as exc:  # noqa: BLE001 - never blocking
            alerts.append(f"Texte complet indisponible, extrait utilisé : {a.source} "
                          f"({type(exc).__name__}: {str(exc)[:60]})")
    return texts, alerts


def fetch_cross_texts(articles: list[Article], settings: Settings, fetch: Fetcher = http_fetch,
                      sleep: Callable[[float], None] = clock.sleep, delay_s: float = PAGE_DELAY_S,
                      delay_first: bool = True, free_ids: set[str] | frozenset[str] = frozenset(),
                      max_pages: int = MAX_CROSS_PAGES) -> tuple[dict[str, list[dict]], list[str]]:
    """For each paywalled article, the full texts of the free articles about the same subject.

    Free articles whose id is in ``free_ids`` (the audio dossiers, F32) get theirs too; ``max_pages`` bounds the
    pages requested in all.

    Returns ({article id: [{"source": ..., "texte": ...}]}, alerts), at most ``MAX_CROSS_PER_ARTICLE`` texts per
    article (one per source, most reliable first) and ``MAX_CROSS_PAGES`` pages in all. Paywalled duplicates are
    never requested. A failure only adds a non-blocking alert.
    """
    out: dict[str, list[dict]] = {}
    alerts: list[str] = []
    pages = 0
    for a in articles:
        if not a.paywall and a.id not in free_ids:
            continue
        for d in sorted((d for d in [*a.duplicates, *a.related] if not d.paywall), key=lambda d: (-d.reliability, d.url)):
            if len(out.get(a.id, [])) >= MAX_CROSS_PER_ARTICLE or pages >= max_pages:
                break
            if any(t["source"] == d.source for t in out.get(a.id, [])):
                continue
            if pages or delay_first:
                sleep(delay_s)
            pages += 1
            try:
                text = extract_text(fetch(d.url, settings.fetch_timeout_s))
                if len(text) < MIN_CHARS:
                    raise ValueError("texte trop court ou introuvable")
                out.setdefault(a.id, []).append({"source": d.source, "texte": text})
            except Exception as exc:  # noqa: BLE001 - never blocking
                alerts.append(f"Texte croisé indisponible : {d.source} pour « {a.title[:40]} » "
                              f"({type(exc).__name__}: {str(exc)[:60]})")
    return out, alerts
