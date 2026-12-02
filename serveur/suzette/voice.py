"""Free French speech synthesis (Piper) followed by a "1950s radio" filter (numpy/scipy). Output: OGG Vorbis."""
from __future__ import annotations

import re
from pathlib import Path
from typing import Protocol

import numpy as np
import soundfile as sf
from scipy import signal

from .config import MODELS_DIR


class Synthesizer(Protocol):
    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        """Return mono float samples in [-1, 1] and the sample rate."""
        ...


class PiperSynthesizer:
    """Piper (ONNX). The voice files live in serveur/modeles/piper/ (see scripts/fetch_models.py)."""

    def __init__(self, voice: str = "fr_FR-siwis-medium", directory: Path | None = None):
        from piper import PiperVoice
        model = (directory or MODELS_DIR / "piper") / f"{voice}.onnx"
        if not model.exists():
            raise FileNotFoundError(f"Voix absente : {model}")
        self._voice = PiperVoice.load(model)

    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        parts, rate = [], 22050
        for chunk in self._voice.synthesize(text):
            parts.append(np.asarray(chunk.audio_float_array, dtype=np.float32))
            rate = chunk.sample_rate
        return (np.concatenate(parts) if parts else np.zeros(0, dtype=np.float32)), rate


def vintage_filter(audio: np.ndarray, rate: int, noise_db: float = -42.0, seed: int = 1950) -> np.ndarray:
    """Band-pass 300-3400 Hz, soft compression, light hiss."""
    x = np.asarray(audio, dtype=np.float64)
    sos = signal.butter(6, [300, min(3400, rate / 2 * 0.95)], btype="bandpass", fs=rate, output="sos")
    x = signal.sosfiltfilt(sos, x)
    peak = np.max(np.abs(x)) or 1.0
    x = x / peak
    x = np.tanh(2.2 * x) / np.tanh(2.2)  # soft compression
    rng = np.random.default_rng(seed)
    hiss = signal.sosfiltfilt(sos, rng.standard_normal(len(x)))
    hiss *= 10 ** (noise_db / 20) / (np.std(hiss) or 1.0) * 0.5
    x = x + hiss
    return (0.9 * x / (np.max(np.abs(x)) or 1.0)).astype(np.float32)


def write_audio(path: Path, audio: np.ndarray, rate: int) -> float:
    """Write OGG Vorbis (WAV if the path ends with .wav); return the duration in seconds."""
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.suffix == ".wav":
        sf.write(path, audio, rate, subtype="PCM_16")
    else:
        # Writing a long buffer in one call crashes libsndfile 1.2.2 (Vorbis encoder): write 1 s blocks.
        with sf.SoundFile(path, "w", samplerate=rate, channels=1, format="OGG", subtype="VORBIS") as f:
            for i in range(0, len(audio), rate):
                f.write(audio[i:i + rate])
    return len(audio) / rate


def split_sentences(text: str) -> list[str]:
    parts = re.split(r"(?<=[.!?…])\s+", text.strip())
    return [p for p in parts if p]


def subtitles(text: str, duration_s: float) -> list[dict]:
    """Sentence-level subtitles, timed in proportion to their length."""
    sentences = split_sentences(text)
    total = sum(len(s) for s in sentences) or 1
    out, t = [], 0.0
    for s in sentences:
        end = t + duration_s * len(s) / total
        out.append({"start_s": round(t, 2), "end_s": round(end, 2), "text": s})
        t = end
    return out


def estimate_duration(text: str) -> float:
    return round(len(text.split()) / 2.5, 1)  # about 150 words per minute


def render_segment(text: str, path: Path, synth: Synthesizer, vintage: bool = True) -> float:
    audio, rate = synth.synthesize(text)
    if len(audio) == 0:
        raise RuntimeError("Synthèse vocale vide")
    if vintage:
        audio = vintage_filter(audio, rate)
    return write_audio(path, audio, rate)
