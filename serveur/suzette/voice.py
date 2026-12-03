"""Free French speech synthesis (Piper) followed by a "1950s radio" filter (numpy/scipy). Output: OGG Vorbis."""
from __future__ import annotations

import re
from pathlib import Path
from typing import Protocol

import numpy as np
import soundfile as sf
from scipy import signal

from .config import MODELS_DIR


# Articulation settings (Piper): slower and steadier than the voice defaults (length 1.0, noise 0.5, noise_w 0.333).
LENGTH_SCALE = 1.15
NOISE_SCALE = 0.4
NOISE_W_SCALE = 0.25
SENTENCE_PAUSE_S = 0.35
PARAGRAPH_PAUSE_S = 0.8
# English voice for passages tagged <en>...</en>. Licence: CC BY 4.0 (dataset Alba, University of Edinburgh;
# attribution required, see README/credits). Absent voice: the French voice reads the English passages (fallback).
ENGLISH_VOICE = "en_GB-alba-medium"

_TAG_RE = re.compile(r"</?\s*en\s*>", re.IGNORECASE)
_EN_RE = re.compile(r"<\s*en\s*>(.*?)<\s*/\s*en\s*>", re.IGNORECASE | re.DOTALL)
_TERMINAL_RE = re.compile(r"[.!?…][\"'»”)\]]*\s*$")


class Synthesizer(Protocol):
    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        """Return mono float samples in [-1, 1] and the sample rate."""
        ...

    # Optional: synthesize_en(text) with the same contract, for English passages (see render_segment).


class PiperSynthesizer:
    """Piper (ONNX). The voice files live in serveur/modeles/piper/ (see scripts/fetch_models.py)."""

    def __init__(self, voice: str = "fr_FR-siwis-medium", directory: Path | None = None,
                 english_voice: str | None = ENGLISH_VOICE):
        from piper import PiperVoice, SynthesisConfig
        folder = directory or MODELS_DIR / "piper"
        model = folder / f"{voice}.onnx"
        if not model.exists():
            raise FileNotFoundError(f"Voix absente : {model}")
        self._config = SynthesisConfig(length_scale=LENGTH_SCALE, noise_scale=NOISE_SCALE,
                                       noise_w_scale=NOISE_W_SCALE)
        self._voice = PiperVoice.load(model)
        self._voice_en = None
        en_model = folder / f"{english_voice}.onnx" if english_voice else None
        if en_model is not None and en_model.exists():
            try:
                self._voice_en = PiperVoice.load(en_model)
            except Exception:  # noqa: BLE001  broken English voice: keep the French one
                self._voice_en = None

    @property
    def has_english(self) -> bool:
        return self._voice_en is not None

    def _run(self, voice, text: str) -> tuple[np.ndarray, int]:
        parts, rate = [], 22050
        for chunk in voice.synthesize(text, self._config):
            parts.append(np.asarray(chunk.audio_float_array, dtype=np.float32))
            rate = chunk.sample_rate
        return (np.concatenate(parts) if parts else np.zeros(0, dtype=np.float32)), rate

    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        return self._run(self._voice, text)

    def synthesize_en(self, text: str) -> tuple[np.ndarray, int]:
        """English voice; the French voice if the English one is missing."""
        return self._run(self._voice_en or self._voice, text)


def vintage_filter(audio: np.ndarray, rate: int, noise_db: float = -42.0, seed: int = 1950) -> np.ndarray:
    """Band-pass 300-4500 Hz (wide enough to keep consonants intelligible), soft compression, light hiss."""
    x = np.asarray(audio, dtype=np.float64)
    sos = signal.butter(4, [300, min(4500, rate / 2 * 0.95)], btype="bandpass", fs=rate, output="sos")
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


def strip_tags(text: str) -> str:
    """Remove the <en>...</en> language tags (never shown in subtitles or in the edition)."""
    return re.sub(r"[ \t]{2,}", " ", _TAG_RE.sub("", text))


def split_languages(text: str) -> list[tuple[str, str]]:
    """Split into [("fr"|"en", text)] runs; unbalanced or stray tags are dropped, empty runs removed."""
    out: list[tuple[str, str]] = []
    pos = 0
    for m in _EN_RE.finditer(text):
        out.append(("fr", text[pos:m.start()]))
        out.append(("en", m.group(1)))
        pos = m.end()
    out.append(("fr", text[pos:]))
    clean = [(lang, _TAG_RE.sub("", t).strip()) for lang, t in out]
    return [(lang, t) for lang, t in clean if t]


def split_sentences(text: str) -> list[str]:
    parts = re.split(r"(?<=[.!?…])\s+", strip_tags(text).strip())
    return [p for p in parts if p]


def subtitles(text: str, duration_s: float) -> list[dict]:
    """Sentence-level subtitles, timed in proportion to their length (tags removed)."""
    sentences = [" ".join(s.split()) for s in split_sentences(text)]
    total = sum(len(s) for s in sentences) or 1
    out, t = [], 0.0
    for s in sentences:
        end = t + duration_s * len(s) / total
        out.append({"start_s": round(t, 2), "end_s": round(end, 2), "text": s})
        t = end
    return out


def estimate_duration(text: str) -> float:
    return round(len(strip_tags(text).split()) / 2.5, 1)  # about 150 words per minute


def _units(text: str) -> list[tuple[str, str, float]]:
    """Speech units (lang, text, pause after in seconds): one per sentence, longer pause after a paragraph."""
    units: list[tuple[str, str, float]] = []
    for paragraph in re.split(r"\n\s*\n|\n", text):
        start = len(units)
        for lang, run in split_languages(paragraph):
            for sentence in re.split(r"(?<=[.!?…])\s+", run):
                if sentence.strip():
                    pause = SENTENCE_PAUSE_S if _TERMINAL_RE.search(sentence) else 0.0
                    units.append((lang, sentence.strip(), pause))
        if len(units) > start:
            lang, sentence, _ = units[-1]
            units[-1] = (lang, sentence, PARAGRAPH_PAUSE_S)
    return units


def _resample(audio: np.ndarray, src: int, dst: int) -> np.ndarray:
    if src == dst or len(audio) == 0:
        return audio
    g = np.gcd(src, dst)
    return signal.resample_poly(audio, dst // g, src // g).astype(np.float32)


def synthesize_text(text: str, synth: Synthesizer) -> tuple[np.ndarray, int]:
    """Sentence by sentence with pauses; <en> passages go to synth.synthesize_en when it exists
    (otherwise the French voice reads them, as before)."""
    english = getattr(synth, "synthesize_en", None)
    parts: list[np.ndarray] = []
    rate = 0
    for lang, sentence, pause in _units(text):
        audio, sr = (english if lang == "en" and english else synth.synthesize)(sentence)
        if len(audio) == 0:
            continue
        rate = rate or sr
        parts.append(_resample(np.asarray(audio, dtype=np.float32), sr, rate))
        if pause:
            parts.append(np.zeros(int(pause * rate), dtype=np.float32))
    if not parts:
        return np.zeros(0, dtype=np.float32), rate or 22050
    while len(parts) > 1 and not parts[-1].any():  # no trailing silence
        parts.pop()
    return np.concatenate(parts), rate


def render_segment(text: str, path: Path, synth: Synthesizer, vintage: bool = True) -> float:
    audio, rate = synthesize_text(text, synth)
    if len(audio) == 0:
        raise RuntimeError("Synthèse vocale vide")
    if vintage:
        audio = vintage_filter(audio, rate)
    return write_audio(path, audio, rate)
