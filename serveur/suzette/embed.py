"""Text similarity: Embedder interface, fastembed implementation, offline fallback."""
from __future__ import annotations

import hashlib
import re
from pathlib import Path
from typing import Protocol

import numpy as np

from .config import MODELS_DIR


class Embedder(Protocol):
    def embed(self, texts: list[str]) -> np.ndarray:
        """Return one L2-normalised row per text."""
        ...


def _normalise(m: np.ndarray) -> np.ndarray:
    norms = np.linalg.norm(m, axis=1, keepdims=True)
    return m / np.where(norms == 0, 1, norms)


class FastEmbedder:
    """Multilingual MiniLM through ONNX (fastembed, no torch). The model lives in serveur/modeles/."""

    def __init__(self, model: str = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2",
                 cache_dir: Path | None = None):
        from fastembed import TextEmbedding
        self._model = TextEmbedding(model_name=model, cache_dir=str(cache_dir or MODELS_DIR / "fastembed"))

    def embed(self, texts: list[str]) -> np.ndarray:
        if not texts:
            return np.zeros((0, 1), dtype=np.float32)
        # Small batches of texts sorted by length: less padding, ~10 % faster, same vectors.
        order = sorted(range(len(texts)), key=lambda i: len(texts[i]))
        done = np.array(list(self._model.embed([texts[i] for i in order], batch_size=16)), dtype=np.float32)
        out = np.zeros_like(done)
        out[order] = done
        return _normalise(out)


class CachedEmbedder:
    """Remembers the vectors of the texts already seen (file ``embeddings.npz``, kept in the storage), so that a
    5-day window is not embedded again every night. ``save`` keeps only the texts used by this run."""

    def __init__(self, inner: Embedder, path: Path, model: str = ""):
        self.inner, self.path, self.model = inner, path, model
        self.cache: dict[str, np.ndarray] = {}
        self.used: set[str] = set()
        self.hits = self.misses = 0
        try:
            data = np.load(path, allow_pickle=False)
            if str(data["model"]) == model:
                self.cache = dict(zip(data["keys"].tolist(), data["vectors"].astype(np.float32)))
        except Exception:  # noqa: BLE001  no cache, or unreadable: start again
            self.cache = {}

    @staticmethod
    def _key(text: str) -> str:
        return hashlib.sha1(text.encode("utf-8")).hexdigest()[:20]

    def embed(self, texts: list[str]) -> np.ndarray:
        keys = [self._key(t) for t in texts]
        missing = {k: t for k, t in zip(keys, texts) if k not in self.cache}
        if missing:
            for k, v in zip(missing, self.inner.embed(list(missing.values()))):
                self.cache[k] = v
        self.hits += len(texts) - len(missing)
        self.misses += len(missing)
        self.used.update(keys)
        return np.stack([self.cache[k] for k in keys]) if keys else np.zeros((0, 1), dtype=np.float32)

    def save(self) -> None:
        keep = [k for k in self.cache if k in self.used]
        if not keep:
            return
        self.path.parent.mkdir(parents=True, exist_ok=True)
        np.savez_compressed(self.path, model=np.array(self.model), keys=np.array(keep),
                            vectors=np.stack([self.cache[k] for k in keep]).astype(np.float16))


class HashingEmbedder:
    """Degraded fallback (same language only): hashed word and character trigrams."""

    def __init__(self, dim: int = 512):
        self.dim = dim

    def embed(self, texts: list[str]) -> np.ndarray:
        m = np.zeros((len(texts), self.dim), dtype=np.float32)
        for i, text in enumerate(texts):
            words = re.findall(r"\w+", text.lower())
            feats = [w for w in words if len(w) > 3]
            feats += [w[j:j + 3] for w in words if len(w) > 3 for j in range(len(w) - 2)]
            for f in feats:
                h = int(hashlib.md5(f.encode()).hexdigest()[:8], 16)
                m[i, h % self.dim] += 1.0
        return _normalise(m)


def default_embedder(model: str) -> tuple[Embedder, str | None]:
    """Return the production embedder and an alert if the fallback had to be used."""
    try:
        return FastEmbedder(model), None
    except Exception as exc:  # noqa: BLE001
        return HashingEmbedder(), f"Modèle de similarité indisponible ({type(exc).__name__}) : repli sans traduction"
