"""Shared test helpers. Tests never use the network and never download a model."""
from __future__ import annotations

import hashlib
import re
from datetime import datetime, timedelta, timezone
from email.utils import format_datetime
from pathlib import Path

import numpy as np
import pytest

from suzette.config import Feed, Settings
from suzette.llm import LLMError
from suzette.models import Article

FIXTURES = Path(__file__).parent / "fixtures"
NOW = datetime(2026, 12, 3, 5, 0, tzinfo=timezone.utc)

# Tiny "translation" lexicon so that the fake embedder treats French and English words alike.
LEXICON = {"night": "nuit", "links": "relie", "link": "relie", "reconnecte": "relie", "reconnects": "relie",
           "connects": "relie", "berlin": "berlin", "paris": "paris", "trains": "train", "reefs": "recifs",
           "coral": "corail"}
STOP = {"un", "une", "le", "la", "les", "de", "des", "du", "et", "and", "the", "a", "to", "now", "à", "en"}


class LexiconEmbedder:
    """Deterministic fake: bag of concepts hashed to 512 dimensions."""

    def embed(self, texts):
        m = np.zeros((len(texts), 512), dtype=np.float32)
        for i, text in enumerate(texts):
            for w in re.findall(r"\w+", text.lower()):
                if w in STOP:
                    continue
                w = LEXICON.get(w, w)
                m[i, int(hashlib.md5(w.encode()).hexdigest()[:8], 16) % 512] += 1
        norms = np.linalg.norm(m, axis=1, keepdims=True)
        return m / np.where(norms == 0, 1, norms)


class FakeSynth:
    """Fake voice: broadband noise whose length follows the text."""

    def synthesize(self, text):
        rate = 22050
        n = max(rate // 4, len(text) * 80)
        return (np.random.default_rng(1).standard_normal(n) * 0.2).astype(np.float32), rate


class FakeLLM:
    """Fake Gemini: records prompts, counts calls."""

    def __init__(self, fail: bool = False, cap: int = 3):
        self.calls, self.prompts, self.fail, self.cap = 0, [], fail, cap

    @property
    def available(self):
        return self.calls < self.cap

    def ask_json(self, prompt, step="", thinking=None):
        self.calls += 1
        self.prompts.append(prompt)
        if self.fail:
            raise LLMError("quota atteint (faux)")
        if '"notes"' in prompt.split("\n")[0] or "classer des articles" in prompt:
            ids = re.findall(r'"id": "([0-9a-f]+)"', prompt)
            return {"notes": {i: 0.6 for i in ids}}
        return {"script": {"intro": "Bonjour à toutes et à tous.", "actualites": "Voici les nouvelles du jour.",
                           "horoscope": "Les astres vous sourient.", "meteo": "Un temps variable.",
                           "cloture": "Au revoir."},
                "horoscope": {"western": "Texte occidental.", "chinese": "Texte chinois."}}


def make_article(title="Titre", theme="voyage", source="Source A", hours_old=2.0, **kw) -> Article:
    return Article(title=title, excerpt=kw.pop("excerpt", ""), source=source, theme=theme,
                   url=kw.pop("url", f"https://example.org/{hashlib.md5((title + source).encode()).hexdigest()[:8]}"),
                   lang=kw.pop("lang", "fr"), published_at=NOW - timedelta(hours=hours_old), **kw)


def make_rss(items: list[tuple[str, str, str, datetime]]) -> bytes:
    """items: (title, url, description, date)."""
    body = "".join(f"<item><title>{t}</title><link>{u}</link><description>{d}</description>"
                   f"<pubDate>{format_datetime(dt)}</pubDate></item>" for t, u, d, dt in items)
    return f'<?xml version="1.0"?><rss version="2.0"><channel><title>x</title>{body}</channel></rss>'.encode()


@pytest.fixture
def settings() -> Settings:
    return Settings()


@pytest.fixture
def embedder() -> LexiconEmbedder:
    return LexiconEmbedder()


@pytest.fixture
def feeds_and_fetch():
    """Eight themes, three articles each (all distinct), served from memory."""
    themes = ["voyage", "france", "informatique", "f1", "art", "mode", "luxe", "innovation"]
    feeds, pages = [], {}
    for t in themes:
        url = f"https://feeds.test/{t}"
        feeds.append(Feed(f"Source {t}", url, "fr", t))
        pages[url] = make_rss([(f"{t} sujet{n} alpha{n}{t} beta{t}{n}", f"https://example.org/{t}/{n}",
                                f"Extrait {t} {n}", NOW - timedelta(hours=2 + n)) for n in range(3)])

    def fetch(url, timeout):
        return pages[url]

    return feeds, {t: 0.5 for t in themes}, fetch


@pytest.fixture(autouse=True)
def no_network(monkeypatch):
    """Any attempt to open a network connection fails the test."""
    import socket

    def refuse(*a, **k):
        raise RuntimeError("Réseau interdit dans les tests")

    monkeypatch.setattr(socket.socket, "connect", refuse)
