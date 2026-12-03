"""Data shared by the pipeline stages."""
from __future__ import annotations

import hashlib
from dataclasses import dataclass, field
from datetime import datetime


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
    # Filled by scoring
    components: dict[str, float] = field(default_factory=dict)
    score_raw: float = 0.0
    score: float = 0.0
    llm_importance: float | None = None

    @property
    def id(self) -> str:
        return hashlib.sha1(self.url.encode("utf-8")).hexdigest()[:12]

    @property
    def text(self) -> str:
        return f"{self.title}. {self.excerpt[:200]}".strip()

    def to_contract(self) -> dict:
        return {
            "id": self.id, "title": self.title, "excerpt": self.excerpt, "source": self.source,
            "theme": self.theme, "url": self.url, "lang": self.lang,
            "published_at": self.published_at.isoformat(), "paywall": self.paywall,
            "score": round(self.score, 3), "also_covered_by": list(self.also_covered_by),
        }
