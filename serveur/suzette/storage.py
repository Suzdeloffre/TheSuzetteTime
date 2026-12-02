"""Storage of editions, history and profile: local folder or Cloud Storage bucket."""
from __future__ import annotations

import os
import re
from pathlib import Path
from typing import Protocol

from .config import OUTPUT_DIR

DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
ENV_VAR = "SUZETTE_STOCKAGE"


class UnsafePath(ValueError):
    """Raised for a path that tries to leave the storage (``..``, absolute, backslash...)."""


def safe_relpath(path: str) -> str:
    """Return ``path`` normalised, or raise UnsafePath when it could escape the storage."""
    if not path or "\x00" in path or "\\" in path or path.startswith("/"):
        raise UnsafePath(path)
    parts = path.split("/")
    if any(p in ("", ".", "..") for p in parts):
        raise UnsafePath(path)
    return "/".join(parts)


class Storage(Protocol):
    def read(self, path: str) -> bytes | None:
        """File content, or None when it does not exist."""

    def write(self, path: str, data: bytes) -> None:
        """Create or replace a file."""

    def list_dates(self) -> list[str]:
        """Dates (AAAA-MM-JJ) having an ``edition.json``, oldest first."""


class LocalStorage:
    def __init__(self, root: Path):
        self.root = Path(root)

    def _file(self, path: str) -> Path:
        target = (self.root / safe_relpath(path)).resolve()
        if not target.is_relative_to(self.root.resolve()):
            raise UnsafePath(path)
        return target

    def read(self, path: str) -> bytes | None:
        target = self._file(path)
        return target.read_bytes() if target.is_file() else None

    def write(self, path: str, data: bytes) -> None:
        target = self._file(path)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)

    def list_dates(self) -> list[str]:
        if not self.root.is_dir():
            return []
        return sorted(p.name for p in self.root.iterdir()
                      if DATE_RE.match(p.name) and (p / "edition.json").is_file())


class GcsStorage:
    """Cloud Storage bucket; ``client`` can be replaced in tests."""

    def __init__(self, bucket: str, prefix: str = "", client=None):
        if client is None:
            from google.cloud import storage  # imported here: not needed for local use
            client = storage.Client()
        self.client, self.bucket_name = client, bucket
        self.bucket = client.bucket(bucket)
        self.prefix = prefix.strip("/") + "/" if prefix.strip("/") else ""

    def read(self, path: str) -> bytes | None:
        from google.api_core.exceptions import NotFound
        try:
            return self.bucket.blob(self.prefix + safe_relpath(path)).download_as_bytes()
        except NotFound:
            return None

    def write(self, path: str, data: bytes) -> None:
        self.bucket.blob(self.prefix + safe_relpath(path)).upload_from_string(data)

    def list_dates(self) -> list[str]:
        it = self.client.list_blobs(self.bucket_name, prefix=self.prefix, delimiter="/")
        list(it)  # the prefixes (sub-folders) are filled once the pages are consumed
        found = [p[len(self.prefix):].strip("/") for p in it.prefixes]
        return sorted(d for d in found if DATE_RE.match(d) and self.read(f"{d}/edition.json") is not None)


def open_storage(spec: str | None = None, default: Path = OUTPUT_DIR) -> Storage:
    """``gs://bucket[/prefix]`` -> Cloud Storage; a path -> local folder; nothing -> ``default``."""
    spec = spec if spec is not None else os.environ.get(ENV_VAR, "")
    if spec.startswith("gs://"):
        bucket, _, prefix = spec[5:].partition("/")
        return GcsStorage(bucket, prefix)
    return LocalStorage(Path(spec) if spec else default)


PROFILE_PATH = "profil.json"


def load_profile(storage: Storage) -> dict | None:
    """The profile saved by ``PUT /v1/profil``, or None (missing or unreadable file)."""
    import json
    raw = storage.read(PROFILE_PATH)
    if raw is None:
        return None
    try:
        data = json.loads(raw.decode("utf-8"))
    except ValueError:
        return None
    return data if isinstance(data, dict) else None


def save_profile(storage: Storage, profile: dict) -> None:
    import json
    storage.write(PROFILE_PATH, json.dumps(profile, ensure_ascii=False, indent=1).encode("utf-8"))
