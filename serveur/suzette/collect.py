"""Stage 1: collect articles from the RSS/Atom feeds, in parallel."""
from __future__ import annotations

import calendar
import html
import re
from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime, timedelta, timezone
from typing import Callable

import feedparser
import requests

from .config import Feed, Settings
from .filter import content_exclusion
from .models import Article

Fetcher = Callable[[str, float], bytes]
USER_AGENT = "TheSuzetteTime/0.1 (lecteur RSS personnel)"
_TAG = re.compile(r"<[^>]+>")


def http_fetch(url: str, timeout: float) -> bytes:
    resp = requests.get(url, timeout=timeout, headers={"User-Agent": USER_AGENT})
    resp.raise_for_status()
    return resp.content


def clean_text(raw: str, limit: int = 300) -> str:
    text = html.unescape(_TAG.sub(" ", raw or ""))
    text = re.sub(r"\s+", " ", text).strip()
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def _entry_date(entry) -> datetime | None:
    for key in ("published_parsed", "updated_parsed"):
        parsed = entry.get(key)
        if parsed:
            return datetime.fromtimestamp(calendar.timegm(parsed), tz=timezone.utc)
    return None


def window_for(theme: str, settings: Settings) -> timedelta:
    if theme in settings.deep_themes:
        return timedelta(days=settings.deep_window_days)
    return timedelta(days=settings.news_window_days)


def parse_feed(content: bytes, feed: Feed, settings: Settings, now: datetime) -> tuple[list[Article], int, int]:
    """Return (articles in window, entries seen, undated entries)."""
    parsed = feedparser.parse(content)
    entries = parsed.entries[: settings.max_entries_per_feed]
    window = window_for(feed.theme, settings)
    out: list[Article] = []
    undated = 0
    for entry in entries:
        date = _entry_date(entry)
        title = clean_text(entry.get("title", ""), 200)
        url = entry.get("link", "")
        if not title or not url:
            continue
        if date is None:
            undated += 1
            continue
        if date > now + timedelta(hours=1) or now - date > window:
            continue
        summary = entry.get("summary") or entry.get("description") or ""
        excerpt = clean_text(summary)
        categories = [t.get("term", "") for t in entry.get("tags") or []]
        if content_exclusion(title, url, excerpt, feed.name, categories, settings):
            continue  # roundup of several subjects or fiction (A-163); the categories only exist here
        out.append(Article(title=title, excerpt=excerpt, source=feed.name, theme=feed.theme,
                           url=url, lang=feed.lang, published_at=date, paywall=feed.paywall))
    return out, len(entries), undated


def collect(feeds: list[Feed], settings: Settings, now: datetime,
            fetch: Fetcher = http_fetch) -> tuple[list[Article], list[str], dict]:
    """Fetch every feed. A failing, empty or slow feed becomes an alert, never a fatal error."""
    articles: list[Article] = []
    alerts: list[str] = []
    stats = {"feeds": len(feeds), "feeds_ok": 0, "entries_seen": 0, "undated": 0}

    def work(feed: Feed):
        return parse_feed(fetch(feed.url, settings.fetch_timeout_s), feed, settings, now)

    pool = ThreadPoolExecutor(max_workers=settings.collect_workers)
    futures = {pool.submit(work, f): f for f in feeds}
    done, pending = wait(futures, timeout=settings.collect_deadline_s)
    for fut in done:
        feed = futures[fut]
        try:
            items, seen, undated = fut.result()
        except Exception as exc:  # noqa: BLE001 - any feed problem is only an alert
            alerts.append(f"Flux en erreur : {feed.name} ({type(exc).__name__}: {str(exc)[:80]})")
            continue
        if seen == 0:
            alerts.append(f"Flux vide : {feed.name}")
            continue
        stats["feeds_ok"] += 1
        stats["entries_seen"] += seen
        stats["undated"] += undated
        articles.extend(items)
    for fut in pending:
        alerts.append(f"Flux trop lent (délai dépassé) : {futures[fut].name}")
        fut.cancel()
    pool.shutdown(wait=False, cancel_futures=True)
    articles.sort(key=lambda a: (a.theme, a.source, a.url))
    return articles, sorted(alerts), stats
