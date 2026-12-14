"""Encyclopedic context of the audio dossiers (F32, source (c)): French Wikipedia summaries, fetched by the server.

Free REST API (``/api/rest_v1/page/summary/<title>``), no key. Only article tags and the author's name are sent:
never any personal information. A failure is a non-blocking alert; a page that does not exist is simply skipped.
"""
from __future__ import annotations

import json
import time as clock
import unicodedata
from typing import Callable
from urllib.parse import quote

import requests

from .collect import Fetcher
from .models import Article

WIKI_SUMMARY_URL = "https://fr.wikipedia.org/api/rest_v1/page/summary/{title}"
USER_AGENT = "TheSuzetteTime/0.2 (lecteur personnel)"  # generic, as the Wikimedia policy asks for a client name
MAX_REQUESTS = 6  # per dossier
MAX_TAGS = 5
DELAY_S = 1.0  # politeness delay between two requests
MAX_EXTRACT_CHARS = 700
TIMEOUT_S = 10.0


# Subjects every reader knows: never fetched, so the model is never tempted to define them (14 December 2026:
# "selon l'encyclopédie, un astronaute est…", the water, "intelligence artificielle"). Compared without case or accents.
COMMON_SUBJECTS = {
    "ia", "ai", "intelligence artificielle", "artificial intelligence", "eau", "astronaute", "astronautes", "mosquee",
    "eglise", "ecole", "ville", "pays", "gouvernement", "president", "police", "justice", "guerre", "economie",
    "sante", "sciences", "science", "politique", "climat", "energie", "internet", "ordinateur", "telephone",
    "voiture", "football", "musique", "cinema", "livre", "enfant", "enfants", "femme", "femmes", "homme", "hommes",
    "emploi", "entreprise", "entreprises", "banque", "election", "elections", "religion", "pollution", "meteo",
}
# What the model receives with every encyclopedic summary: background to understand, never a definition to recite.
USAGE_NOTE = "contexte pour comprendre le sujet ; ne jamais le réciter comme une définition (sauf terme technique inconnu)"


def _plain(label: str) -> str:
    folded = unicodedata.normalize("NFD", " ".join(label.split()).casefold())
    return "".join(c for c in folded if unicodedata.category(c) != "Mn")


def is_common_subject(label: str) -> bool:
    """True for everyday words and topics that must never be looked up or defined (water, astronaut, AI...)."""
    return _plain(label) in COMMON_SUBJECTS


def http_get(url: str, timeout: float) -> bytes:
    resp = requests.get(url, timeout=timeout, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    resp.raise_for_status()
    return resp.content


def page_title(label: str) -> str:
    """Wikipedia title of a label: first letter in capitals, spaces as underscores, URL-quoted."""
    label = " ".join(label.split())
    return quote((label[:1].upper() + label[1:]).replace(" ", "_"), safe="_")


def _not_found(exc: Exception) -> bool:
    status = getattr(getattr(exc, "response", None), "status_code", None)
    return status == 404 or "404" in str(exc)


def _cut(text: str, limit: int = MAX_EXTRACT_CHARS) -> str:
    text = " ".join(text.split())
    if len(text) <= limit:
        return text
    cut = text[:limit]
    end = cut.rfind(". ")
    return cut[: end + 1] if end >= limit * 0.5 else cut.rsplit(" ", 1)[0] + "…"


def fetch_context(article: Article, author: str = "", fetch: Fetcher = http_get,
                  sleep: Callable[[float], None] = clock.sleep, delay_s: float = DELAY_S,
                  max_requests: int = MAX_REQUESTS, timeout: float = TIMEOUT_S) -> tuple[list[dict], list[str]]:
    """Wikipedia summaries about the main tags of ``article`` and about its author.

    Returns ([{"sujet", "genre": "etiquette"|"auteur", "titre", "resume", "url"}], alerts): at most
    ``max_requests`` requests. Two failures in a row stop the search (the network is down).
    """
    subjects: list[tuple[str, str]] = []
    seen: set[str] = set()
    for tag in article.tags:
        key = tag.casefold().strip()
        if len(key) >= 3 and key not in seen and len(subjects) < MAX_TAGS and not is_common_subject(tag):
            seen.add(key)
            subjects.append((tag, "etiquette"))
    if author.strip() and author.casefold().strip() not in seen:
        subjects.append((author.strip(), "auteur"))
    out: list[dict] = []
    failures: list[str] = []
    streak = 0
    titles: set[str] = set()
    for n, (label, kind) in enumerate(subjects[:max_requests]):
        if n:
            sleep(delay_s)
        try:
            data = json.loads(fetch(WIKI_SUMMARY_URL.format(title=page_title(label)), timeout))
            streak = 0
        except Exception as exc:  # noqa: BLE001 - never blocking
            if _not_found(exc):
                streak = 0
                continue
            failures.append(f"{label} ({type(exc).__name__}: {str(exc)[:60]})")
            streak += 1
            if streak >= 2:
                break
            continue
        extract = data.get("extract") if isinstance(data, dict) else None
        title = str(data.get("title", label)) if isinstance(data, dict) else label
        if not isinstance(extract, str) or not extract.strip() or data.get("type") == "disambiguation" \
                or title in titles:
            continue
        titles.add(title)
        url = ((data.get("content_urls") or {}).get("desktop") or {}).get("page", "")
        out.append({"sujet": label, "genre": kind, "titre": title, "resume": _cut(extract), "url": url,
                    "usage": USAGE_NOTE})
    alerts = [f"Contexte Wikipédia indisponible pour « {article.title[:40]} » : {'; '.join(failures)}"] if failures else []
    return out, alerts
