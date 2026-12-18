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
    """Fake Gemini: records prompts and (step, tier) of each call, counts calls, answers each step like Gemini would.

    ``journal`` overrides texts of the journal answer (``None`` as a value removes the key);
    ``flash_cap`` mimics the Flash budget of the real client.
    """

    def __init__(self, fail: bool = False, cap: int = 10, flash_cap: int = 6, journal: dict | None = None):
        self.calls, self.flash_calls, self.prompts, self.steps = 0, 0, [], []
        self.fail, self.cap, self.flash_cap, self.journal = fail, cap, flash_cap, journal or {}

    usage: list = []  # overridden by tests that exercise the report

    @property
    def available(self):
        return self.calls < self.cap

    def ask_json(self, prompt, step="", thinking=None, tier="flash"):
        self.calls += 1
        self.flash_calls += 1 if tier == "flash" else 0
        self.prompts.append(prompt)
        self.steps.append((step, tier))
        if self.fail:
            raise LLMError("quota atteint (faux)")
        return self.answer(prompt, step)

    def horoscope_answer(self, prompt):
        """Valid weekly horoscope answer (F47) for the seven dates found in the prompt facts."""
        from datetime import date, timedelta
        start = date.fromisoformat(re.search(r'"semaine_du": "([\d-]+)"', prompt).group(1))
        days = [{"date": (start + timedelta(days=i)).isoformat(), "mood": ("favorable", "neutre", "delicat")[i % 3],
                 "summary": f"Résumé du jour {i}.",
                 "watch": [{"domain": "travail", "level": 2, "text": "Prudence dans les échanges."}] if i % 3 == 2 else []}
                for i in range(7)]
        return {"title": "Une semaine nuancée", "western": "Chronique occidentale.\n\nSecond paragraphe.",
                "chinese": "Chronique chinoise.", "days": days}

    def answer(self, prompt, step):
        if step == "tri":
            return {"notes": {i: 0.6 for i in re.findall(r'"id": "([0-9a-f]+)"', prompt)}}
        if step == "horoscope":
            return self.horoscope_answer(prompt)
        if step.startswith("dossier_"):
            return {"analyse": {"qui": "Des gens", "quoi": "Un fait", "ou": "Ici", "quand": "Hier",
                                "pourquoi": "Parce que", "consequences": "Des suites", "auteur": "non précisé"},
                    "long_summary": {"paragraphs": [f"Premier paragraphe du {step}.", f"Second paragraphe du {step}."],
                                     "author": ""},
                    "notes_radio": f"Notes radio du {step}."}
        if step == "resumes":
            data = prompt.split("DONNÉES DU JOUR (JSON) :\n", 1)[1]
            return {"resumes": {i: {"paragraphs": [f"Version longue {i}.", "Suite de la version longue."]}
                                for i in re.findall(r'"id": "([0-9a-f]+)"', data)}}
        if step == "journal":
            out = {"intro": "Bonjour à toutes et à tous.", "dossier_1": "Premier dossier lu. Ainsi s'achève ce dossier.",
                   "dossier_2": "Deuxième dossier lu. Ainsi s'achève ce dossier.",
                   "dossier_3": "Troisième dossier lu. Ainsi s'achève ce dossier.",
                   "en_bref": "Voici les autres nouvelles en bref.", "cloture": "Au revoir."}
            out.update(self.journal)
            return {k: v for k, v in out.items() if v is not None}
        raise AssertionError(f"étape inconnue : {step}")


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


@pytest.fixture(autouse=True)
def _no_real_birth_file(monkeypatch, tmp_path_factory):
    """Tests never read the real config/naissance.yaml (private, git-ignored): results must not depend on the
    machine. A test that wants a horoscope passes its own fictitious birth file."""
    import suzette.horoscope as horoscope
    monkeypatch.setattr(horoscope, "CONFIG_DIR", tmp_path_factory.mktemp("config-sans-naissance"))
