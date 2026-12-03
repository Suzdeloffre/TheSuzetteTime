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


def fetch_full_texts(articles: list[Article], settings: Settings, fetch: Fetcher = http_fetch,
                     sleep: Callable[[float], None] = clock.sleep,
                     delay_s: float = PAGE_DELAY_S) -> tuple[dict[str, str], list[str]]:
    """Return ({article id: text}, alerts). Paywalled articles are never requested.

    Any failure keeps the article on its excerpt and adds a non-blocking alert.
    """
    texts: dict[str, str] = {}
    alerts: list[str] = []
    free = [a for a in articles if not a.paywall][:MAX_PAGES]
    for n, a in enumerate(free):
        if n:
            sleep(delay_s)
        try:
            text = extract_text(fetch(a.url, settings.fetch_timeout_s))
            if len(text) < MIN_CHARS:
                raise ValueError("texte trop court ou introuvable")
            texts[a.id] = text
        except Exception as exc:  # noqa: BLE001 - never blocking
            alerts.append(f"Texte complet indisponible, extrait utilisé : {a.source} "
                          f"({type(exc).__name__}: {str(exc)[:60]})")
    return texts, alerts
