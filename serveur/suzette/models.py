"""Data shared by the pipeline stages."""
from __future__ import annotations

import hashlib
from dataclasses import dataclass, field
from datetime import datetime

import numpy as np

# Text given to the similarity model: the title and the start of the summary only (speed)
EMBED_EXCERPT_CHARS = 80


@dataclass
class Duplicate:
    """Another source's article about the same subject, kept on the representative (not in the edition)."""
    title: str
    url: str
    source: str
    paywall: bool
    reliability: float


@dataclass
class Article:
    title: str
    excerpt: str
    source: str
    theme: str
    url: str
    lang: str
    published_at: datetime
    paywall: bool = False
    also_covered_by: list[str] = field(default_factory=list)
    duplicates: list[Duplicate] = field(default_factory=list, repr=False, compare=False)
    # Free articles of a looser, same-subject match (paywalled representative without free duplicate)
    related: list[Duplicate] = field(default_factory=list, repr=False, compare=False)
    # Number of articles (all sources, all days of the window) on the same subject, itself included
    similar_titles: int = 1
    vector: np.ndarray | None = field(default=None, repr=False, compare=False)  # similarity vector, when known
    # Written summary for the front page (paywalled articles): {"text": ..., "sources": [...]}
    summary: dict | None = field(default=None, compare=False)
    # Filled by scoring
    components: dict[str, float] = field(default_factory=dict)
    score_raw: float = 0.0
    score: float = 0.0
    llm_importance: float | None = None
    # V2 contracts (F25-F30), filled by the classification, balance and memory stages
    feed_theme: str = ""  # theme of the feed the article came from (``theme`` may be reclassified by content)
    themes: list[str] = field(default_factory=list)  # every theme label, main ``theme`` first (F26)
    tags: list[str] = field(default_factory=list)  # places, people, organisations, followed subjects (F26)
    follow_up: dict | None = field(default=None, compare=False)  # past article on the same subject (F29)
    from_reserve: bool = False  # kept from a previous day (F30)
    # V2 journal (F32, F33): rank of the audio dossier (1-3, 0 = none) and the written long version of the article
    dossier: int = 0
    long_summary: dict | None = field(default=None, compare=False)  # {"paragraphs": [...], "sources": [...], "author"?}

    def __post_init__(self) -> None:
        if not self.feed_theme:
            self.feed_theme = self.theme

    @property
    def id(self) -> str:
        return hashlib.sha1(self.url.encode("utf-8")).hexdigest()[:12]

    @property
    def text(self) -> str:
        return f"{self.title}. {self.excerpt[:EMBED_EXCERPT_CHARS]}".strip()

    def to_contract(self) -> dict:
        out = {
            "id": self.id, "title": self.title, "excerpt": self.excerpt, "source": self.source,
            "theme": self.theme, "url": self.url, "lang": self.lang,
            "published_at": self.published_at.isoformat(), "paywall": self.paywall,
            "score": round(self.score, 3), "also_covered_by": list(self.also_covered_by),
        }
        if self.summary:
            out["summary"] = {"text": self.summary["text"], "sources": list(self.summary["sources"])}
        out["dossier"] = int(self.dossier)
        if self.long_summary and self.long_summary.get("paragraphs"):
            ls = {"paragraphs": list(self.long_summary["paragraphs"]), "sources": list(self.long_summary.get("sources", []))}
            if self.long_summary.get("author"):
                ls["author"] = self.long_summary["author"]
            out["long_summary"] = ls
        if self.follow_up:
            out["follow_up"] = {k: self.follow_up.get(k, "") for k in ("date", "title", "url")}
        return out
