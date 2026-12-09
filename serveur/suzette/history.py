"""Articles kept in past editions (serveur/sortie/historique.json) and their monthly archives.

Entries older than ``keep_days`` leave ``historique.json`` but are never lost: they are moved to
``archives/historique-AAAA-MM.json`` (same working folder, hence copied to the storage with it).
"""
from __future__ import annotations

import json
from dataclasses import dataclass, field
from datetime import date, timedelta
from pathlib import Path

KEEP_DAYS = 30
ARCHIVE_DIR = "archives"


@dataclass
class HistoryEntry:
    date: date
    title: str
    theme: str
    url: str = ""
    # Added by the V2 format; empty when read from the old format
    source: str = ""
    themes: list[str] = field(default_factory=list)
    tags: list[str] = field(default_factory=list)
    summary: str = ""
    excerpt: str = ""

    @property
    def text(self) -> str:
        """Title and summary (or excerpt), what a new article is compared with."""
        return f"{self.title}. {(self.summary or self.excerpt)[:200]}".strip()

    def to_json(self) -> dict:
        return {"date": self.date.isoformat(), "title": self.title, "theme": self.theme, "url": self.url,
                "source": self.source, "themes": list(self.themes), "tags": list(self.tags),
                "summary": self.summary, "excerpt": self.excerpt}

    @classmethod
    def from_json(cls, e: dict) -> "HistoryEntry":
        """Old entries (date, title, theme, url only) are read with empty new fields."""
        return cls(date.fromisoformat(e["date"]), e["title"], e["theme"], e.get("url", ""),
                   e.get("source") or "", list(e.get("themes") or []), list(e.get("tags") or []),
                   e.get("summary") or "", e.get("excerpt") or "")


def _read(path: Path) -> list[HistoryEntry]:
    if not path.exists():
        return []
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return [HistoryEntry.from_json(e) for e in data.get("entries", [])]
    except (ValueError, KeyError, TypeError, AttributeError, OSError):
        return []


def _write(path: Path, entries: list[HistoryEntry]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"entries": [e.to_json() for e in entries]}, ensure_ascii=False, indent=1),
                    encoding="utf-8")


def load_history(path: Path) -> list[HistoryEntry]:
    return _read(path)


def entry_from_article(day: date, a) -> HistoryEntry:
    """History entry of an article of the edition of ``day`` (V2 fields read defensively)."""
    summary = a.summary["text"] if getattr(a, "summary", None) else ""
    return HistoryEntry(day, a.title, a.theme, a.url, a.source, list(getattr(a, "themes", None) or []),
                        list(getattr(a, "tags", None) or []), summary, a.excerpt)


def archive_path(history_path: Path, month: date) -> Path:
    return history_path.parent / ARCHIVE_DIR / f"historique-{month:%Y-%m}.json"


def _archive(history_path: Path, old: list[HistoryEntry]) -> None:
    by_month: dict[str, list[HistoryEntry]] = {}
    for e in old:
        by_month.setdefault(f"{e.date:%Y-%m}", []).append(e)
    for entries in by_month.values():
        target = archive_path(history_path, entries[0].date)
        merged = {(e.date, e.url or e.title, e.title): e for e in _read(target)}
        for e in entries:
            merged[(e.date, e.url or e.title, e.title)] = e
        _write(target, sorted(merged.values(), key=lambda e: (e.date, e.title)))


def record_edition(path: Path, day: date, articles, keep_days: int = KEEP_DAYS) -> None:
    """Replace the entries of ``day``; entries older than ``keep_days`` move to the monthly archive."""
    limit = day - timedelta(days=keep_days)
    current = [e for e in load_history(path) if e.date != day]
    old = [e for e in current if e.date < limit]
    entries = [e for e in current if e.date >= limit]
    entries += [entry_from_article(day, a) for a in articles]
    entries.sort(key=lambda e: (e.date, e.title))
    if old:
        _archive(path, old)
    _write(path, entries)
