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
        return _normalise(np.array(list(self._model.embed(texts)), dtype=np.float32))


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
