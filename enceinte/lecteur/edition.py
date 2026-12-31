"""Today's broadcast: the edition of The Suzette Time server and its audio files, kept in a cache."""
from __future__ import annotations

import json
import re
import shutil
import threading
import urllib.error
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import quote, urlsplit

DAY = re.compile(r"^\d{4}-\d{2}-\d{2}$")
MAX_FILE = 40 * 1024 * 1024
MAX_EDITION = 5 * 1024 * 1024


class EditionError(Exception):
    """No broadcast can be given: server unreachable and nothing in the cache, or nothing to play."""


@dataclass(frozen=True)
class Segment:
    id: str
    title: str
    source: str
    path: Path


class _SameHost(urllib.request.HTTPRedirectHandler):
    """The token must never follow a redirection to another machine."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if urlsplit(newurl).netloc != urlsplit(req.full_url).netloc:
            raise urllib.error.URLError("redirection refusée")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


class Editions:
    def __init__(self, base_url: str, token: str, cache: Path, timeout: float = 15):
        self._base, self._token = base_url.rstrip("/"), token
        self._cache, self._timeout = cache, timeout
        self._opener = urllib.request.build_opener(_SameHost)
        self._locks: dict[Path, threading.Lock] = {}
        self._guard = threading.Lock()

    def _get(self, path: str, limit: int) -> bytes:
        request = urllib.request.Request(self._base + path, headers={"Authorization": f"Bearer {self._token}"})
        with self._opener.open(request, timeout=self._timeout) as answer:
            data = answer.read(limit + 1)
        if len(data) > limit:
            raise EditionError("Fichier trop gros")
        return data

    def latest(self) -> tuple[str, list[Segment]]:
        """The day and the sections of the latest edition; the one in the cache if the server is away."""
        kept = self._cache / "edition.json"
        try:
            raw = self._get("/v1/editions/latest", MAX_EDITION)
            day, segments = self._read(raw)
            self._cache.mkdir(parents=True, exist_ok=True)
            _write(kept, raw)
            self._forget_others(day)
            return day, segments
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            try:
                return self._read(kept.read_bytes())
            except (OSError, ValueError, KeyError, TypeError, AttributeError):
                raise EditionError("La radio du jour est introuvable") from error

    def _read(self, raw: bytes) -> tuple[str, list[Segment]]:
        edition = json.loads(raw)
        day = edition["date"]
        if not DAY.match(day):
            raise ValueError("date")
        segments = []
        for number, item in enumerate(edition["radio"]["segments"]):
            audio = item.get("audio") or ""
            # Only files of the edition itself: an address elsewhere is not followed.
            if not audio or "://" in audio or audio.startswith("/") or ".." in audio.split("/"):
                continue
            suffix = Path(audio).suffix if re.fullmatch(r"\.\w{1,5}", Path(audio).suffix) else ".ogg"
            segments.append(Segment(str(item.get("id", number)), str(item.get("title") or "The Suzette Time"),
                                    f"/v1/editions/{day}/fichiers/{quote(audio)}",
                                    self._cache / day / f"{number:02d}{suffix}"))
        if not segments:
            raise EditionError("L'édition du jour n'a pas de radio")
        return day, segments

    def fetch(self, segment: Segment) -> Path:
        """The audio file of a section, downloaded once."""
        with self._guard:
            lock = self._locks.setdefault(segment.path, threading.Lock())
        with lock:
            if not segment.path.exists():
                try:
                    data = self._get(segment.source, MAX_FILE)
                except OSError as error:
                    raise EditionError("Rubrique impossible à télécharger") from error
                segment.path.parent.mkdir(parents=True, exist_ok=True)
                _write(segment.path, data)
        return segment.path

    def _forget_others(self, day: str) -> None:
        for folder in self._cache.iterdir():
            if folder.is_dir() and DAY.match(folder.name) and folder.name != day:
                shutil.rmtree(folder, ignore_errors=True)


def _write(path: Path, data: bytes) -> None:
    part = path.with_name(path.name + ".part")
    part.write_bytes(data)
    part.replace(path)
