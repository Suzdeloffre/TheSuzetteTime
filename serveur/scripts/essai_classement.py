"""Replay the classification (lot A) with the REAL similarity model on existing edition.json files.

Usage (from serveur/):
  .venv/bin/python scripts/essai_classement.py sortie/2026-12-03/edition.json [AUTRE.json ...]
        [--modeles DOSSIER_FASTEMBED] [--reglage cle=valeur ...] [--seulement-changes]
Prints:  feed_theme -> themes | titre | tags
--reglage overrides a key of the ``classification`` block for this run only (e.g. --reglage switch_margin=0.1).
Nothing is written: editions and settings are only read.
"""
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from suzette.classify import classify_articles  # noqa: E402
from suzette.config import CONFIG_DIR, load_settings  # noqa: E402
from suzette.embed import FastEmbedder  # noqa: E402
from suzette.models import Article  # noqa: E402


def feed_themes() -> dict[str, str]:
    """Source name -> theme of its feed (sources.yaml): editions only keep the final theme."""
    data = yaml.safe_load((CONFIG_DIR / "sources.yaml").read_text(encoding="utf-8")) or {}
    return {f["name"]: t for t, block in (data.get("themes") or {}).items() for f in block.get("feeds") or []}


def load_articles(path: Path) -> list[Article]:
    data = json.loads(path.read_text(encoding="utf-8"))
    feeds = feed_themes()
    out = []
    for r in data.get("articles", []):
        try:
            when = datetime.fromisoformat(r["published_at"])
        except (KeyError, ValueError):
            when = datetime.now(timezone.utc)
        theme = r.get("feed_theme") or feeds.get(r.get("source", "")) or r.get("theme", "")
        out.append(Article(title=r.get("title", ""), excerpt=r.get("excerpt", ""), source=r.get("source", ""),
                           theme=theme, url=r.get("url", ""), lang=r.get("lang", "fr"), published_at=when,
                           feed_theme=theme))
    return out


def parse_value(text: str):
    try:
        return json.loads(text)
    except ValueError:
        return text


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("editions", nargs="+", type=Path)
    ap.add_argument("--modeles", type=Path, default=None, help="dossier du cache fastembed (défaut : serveur/modeles/fastembed)")
    ap.add_argument("--reglage", action="append", default=[], metavar="cle=valeur")
    ap.add_argument("--seulement-changes", action="store_true", help="n'afficher que les articles dont le thème change")
    args = ap.parse_args()

    settings = load_settings()
    for item in args.reglage:
        key, _, value = item.partition("=")
        settings.classification = {**settings.classification, key: parse_value(value)}

    articles = [a for p in args.editions for a in load_articles(p)]
    embedder = FastEmbedder(settings.embedding_model, cache_dir=args.modeles)
    stats = classify_articles(articles, settings, embedder, {})
    for a in articles:
        if args.seulement_changes and a.theme == a.feed_theme:
            continue
        print(f"{a.feed_theme} -> {', '.join(a.themes)} | {a.title[:90]} | {', '.join(a.tags)}")
    print(f"\n{len(articles)} articles ; {stats}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
