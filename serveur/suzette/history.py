"""Articles kept in past editions (serveur/sortie/historique.json)."""
from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import date, timedelta
from pathlib import Path

KEEP_DAYS = 30


@dataclass
class HistoryEntry:
    date: date
    title: str
    theme: str
    url: str = ""


def load_history(path: Path) -> list[HistoryEntry]:
    if not path.exists():
        return []
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return [HistoryEntry(date.fromisoformat(e["date"]), e["title"], e["theme"], e.get("url", ""))
                for e in data.get("entries", [])]
    except (ValueError, KeyError, OSError):
        return []


def record_edition(path: Path, day: date, articles) -> None:
    """Replace the entries of ``day`` and drop entries older than KEEP_DAYS."""
    entries = [e for e in load_history(path) if e.date != day and e.date >= day - timedelta(days=KEEP_DAYS)]
    entries += [HistoryEntry(day, a.title, a.theme, a.url) for a in articles]
    entries.sort(key=lambda e: (e.date, e.title))
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {"entries": [{"date": e.date.isoformat(), "title": e.title, "theme": e.theme, "url": e.url}
                           for e in entries]}
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=1), encoding="utf-8")
