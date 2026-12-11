"""Free French speech synthesis (Piper) followed by a "1950s radio" filter (numpy/scipy). Output: OGG Vorbis."""
from __future__ import annotations

import re
from pathlib import Path
from typing import Callable, Protocol

import numpy as np
import soundfile as sf
import yaml
from scipy import signal

from .config import CONFIG_DIR, MODELS_DIR


# Articulation settings (Piper): slower and steadier than the voice defaults (length 1.0, noise 0.5, noise_w 0.333).
LENGTH_SCALE = 1.3
NOISE_SCALE = 0.33
NOISE_W_SCALE = 0.2
# 11 December 2026 (listening): "a real pause at each full stop or comma"; one brief = one paragraph.
COMMA_PAUSE_S = 0.2  # chosen by ear on 11 December (variant B): about 0.65 s of silence with the voice's own margins
SENTENCE_PAUSE_S = 0.7
PARAGRAPH_PAUSE_S = 1.1
PRONUNCIATION_PATH = CONFIG_DIR / "prononciation.yaml"
FRENCH_PRONUNCIATION_PATH = CONFIG_DIR / "prononciation-fr.yaml"
# Elided article or pronoun before a word of the French lexicon: its sound goes into the same phoneme block.
ELISIONS = {"l": "l", "d": "d", "qu": "k", "n": "n", "s": "s", "c": "s", "j": "ʒ", "m": "m", "t": "t",
            "jusqu": "ʒysk", "lorsqu": "lɔʁsk", "puisqu": "pɥisk", "presqu": "pʁɛsk"}

# <en>...</en> passages stay inside the French sentence and are read by the same voice from raw Piper phonemes.
# The punctuation right after the tag goes inside the block (and a space follows it): otherwise it was lost.
_TAG_RE = re.compile(r"</?\s*en\s*>", re.IGNORECASE)
_EN_RE = re.compile(r"<\s*en\s*>(.*?)<\s*/\s*en\s*>([,;:.!?]?)\s*", re.IGNORECASE | re.DOTALL)
_TERMINAL_RE = re.compile(r"[.!?…][\"'»”)\]\s]*$")
_COMMA_RE = re.compile(r"[,;:]\s*(?:\]\]\s*)?$")
_PIECE_SPLIT_RE = re.compile(r"(?<=[.!?…,])\s+(?!\]\])|(?<=[.!?…,] \]\])\s+")

# English phonemes (espeak) -> nearby French sounds, applied in this order
FRENCH_REPLACEMENTS = [("eə", "ɛʁ"), ("ɪə", "iʁ"), ("ʊə", "uʁ"), ("ɑː", "a"), ("ɔː", "o"), ("iː", "i"), ("uː", "u"),
                       ("ɜː", "œʁ"), ("əʊ", "o"), ("eɪ", "ɛj"), ("aɪ", "aj"), ("ɔɪ", "ɔj"), ("aʊ", "aw"),
                       ("ɹ", "ʁ"), ("ð", "z"), ("θ", "s"), ("ɪ", "i"), ("ʊ", "u"), ("ɒ", "ɔ"), ("æ", "a"),
                       ("ɐ", "a"), ("ʌ", "œ"), ("ː", "")]


# English-only sounds that espeak "fr" emits when it guesses a word is English (Shoah -> "ʃəʊ", Insee -> "ɪnsiː",
# OpenAI -> "əʊpən", Times -> "taɪmz"). The French voice never heard them in training and mumbles them: they are
# moved to the nearest French sounds before synthesis. French phonemes are left untouched.
_ENGLISH_ONLY = [(src, dst) for src, dst in FRENCH_REPLACEMENTS if src != "ː"]


def frenchify_phonemes(phonemes: str) -> str:
    for src, dst in _ENGLISH_ONLY:
        phonemes = phonemes.replace(src, dst)
    return phonemes


# Short words right before a phoneme block: espeak reads "le" alone as a stressed pronoun ("lˈə-", 11 December).
# They join the block, with the liaison before a vowel.
ARTICLES = {"le": "lə", "la": "la", "les": "le", "du": "dy", "de": "də", "des": "de", "un": "œ̃", "une": "yn",
            "au": "o", "aux": "o", "en": "ɑ̃"}
LIAISONS = {"les": "z", "des": "z", "aux": "z", "un": "n", "en": "n"}
_ARTICLE_BLOCK_RE = re.compile(r"(?<![\w'’-])(" + "|".join(ARTICLES) + r")\s+\[\[ ", re.IGNORECASE)
_VOWELS = set("aeiouyɛɔœøəɑɪʊæɒʌɐ")


def join_articles(text: str) -> str:
    def merge(m: re.Match) -> str:
        word = m.group(1).lower()
        rest = text[m.end():].lstrip("ˈˌ")
        liaison = LIAISONS.get(word, "") if rest[:1] in _VOWELS else ""
        return f"[[ {ARTICLES[word]}{liaison} "
    return _ARTICLE_BLOCK_RE.sub(merge, text)


def load_lexicon(path: Path | None = None) -> dict[str, str]:
    """Pronunciation lexicon (config/prononciation.yaml): lowercase English word -> Piper phonemes."""
    path = path or PRONUNCIATION_PATH
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return {}
    return {str(k).lower().strip(): str(v).strip() for k, v in data.items() if v} if isinstance(data, dict) else {}


def load_french_lexicon(path: Path | None = None) -> dict[str, str]:
    """French words or names the voice reads wrongly (config/prononciation-fr.yaml): lowercase -> Piper phonemes."""
    return load_lexicon(path or FRENCH_PRONUNCIATION_PATH)


def _french_word_re(lexicon: dict[str, str]) -> re.Pattern | None:
    words = sorted((k for k in lexicon if k), key=len, reverse=True)
    if not words:
        return None
    elisions = "|".join(sorted(ELISIONS, key=len, reverse=True))
    alternatives = "|".join(r"\s+".join(re.escape(w) for w in k.split()) for k in words)
    return re.compile(rf"(?<![\w'’])(?:({elisions})['’])?({alternatives})(?![\w'’-])([,;:.!?]?)\s*", re.IGNORECASE)


def french_words(text: str, lexicon: dict[str, str] | None = None) -> str:
    """Replace each word of the French lexicon (outside <en> passages) by a raw phoneme block, with its elided
    article and the punctuation that follows, as for English passages. Real case, 10 December 2026: « cosmos » was
    read « cosmo », « Hitler » « hitlé », « qu'Airbus » « kairbu », « gaz » « ga »."""
    lexicon = load_french_lexicon() if lexicon is None else lexicon
    pattern = _french_word_re(lexicon)
    if pattern is None:
        return text

    def block(m: re.Match) -> str:
        prefix = ELISIONS[m.group(1).lower()] if m.group(1) else ""
        key = " ".join(m.group(2).lower().split())
        return f"[[ {prefix}{lexicon[key]}{m.group(3)} ]] "

    parts = _EN_SPLIT_RE.split(text)
    return "".join(p if i % 2 else pattern.sub(block, p) for i, p in enumerate(parts))


def phonemes_fr(text: str) -> str:
    """Phonemes the French voice computes for ``text`` (helper to fill prononciation-fr.yaml)."""
    from piper import PiperVoice
    from piper.phonemize_espeak import EspeakPhonemizer
    voice = PiperVoice.load(MODELS_DIR / "piper" / "fr_FR-siwis-medium.onnx")
    return " ".join("".join(p) for p in EspeakPhonemizer(voice.espeak_data_dir).phonemize("fr", text))


def french_approximation(ipa: str) -> str:
    """Espeak English phonemes of one word, moved towards French sounds."""
    for src, dst in FRENCH_REPLACEMENTS:
        ipa = ipa.replace(src, dst)
    if len(ipa) > 3 and ipa.endswith("ə"):
        ipa = ipa[:-1] + "œ"
    if "ˈ" not in ipa:
        ipa = "ˈ" + ipa
    return ipa


class EnglishPhonemes:
    """Raw Piper phonemes for English words: lexicon first, then espeak "en" brought closer to French."""

    def __init__(self, lexicon: dict[str, str] | None = None, espeak: Callable[[str], str] | None = None):
        self.lexicon = load_lexicon() if lexicon is None else lexicon
        self.espeak = espeak

    def word(self, word: str) -> str | None:
        key = re.sub(r"^\W+|\W+$", "", word).lower()
        if not key:
            return None
        if key in self.lexicon:
            return self.lexicon[key]
        if self.espeak is None:
            return None
        try:
            ipa = self.espeak(key)
        except Exception:  # noqa: BLE001  unknown word: left to the French voice
            return None
        return french_approximation(ipa) if ipa else None

    def phrase(self, text: str) -> str | None:
        """Phonemes of every word, or None when one word cannot be converted (the text is then read as French)."""
        words = [self.word(w) for w in text.split() if re.search(r"\w", w)]
        return " ".join(words) if words and all(words) else None


_TITLE_RE = re.compile(r"\bThe\s+Suzette\s+Time\b", re.IGNORECASE)
_EN_SPLIT_RE = re.compile(r"(<\s*en\s*>.*?<\s*/\s*en\s*>)", re.IGNORECASE | re.DOTALL)


def tag_title(text: str) -> str:
    """"The Suzette Time" is read "ze Suzette taïme": The and Time in English, Suzette in French.
    Passages already inside <en> tags are left alone; subtitles keep the plain name."""
    parts = _EN_SPLIT_RE.split(text)
    return "".join(p if i % 2 else _TITLE_RE.sub("<en>The</en> Suzette <en>Time</en>", p)
                   for i, p in enumerate(parts))


def piper_text(text: str, english: EnglishPhonemes | None = None, french: dict[str, str] | None = None) -> str:
    """Replace each <en>...</en>, and each word of the French lexicon, by a raw phoneme block; text and
    punctuation around them are kept."""
    english = english or EnglishPhonemes()
    text = french_words(tag_title(text), french)

    def block(m: re.Match) -> str:
        phonemes = english.phrase(m.group(1))
        if phonemes is None:
            return m.group(1).strip() + m.group(2) + " "
        return f"[[ {phonemes}{m.group(2)} ]] "

    return join_articles(_TAG_RE.sub("", _EN_RE.sub(block, text)).strip())


class Synthesizer(Protocol):
    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        """Return mono float samples in [-1, 1] and the sample rate."""
        ...

    # Optional attribute ``english`` (EnglishPhonemes) used to turn <en> passages into phonemes.


class PiperSynthesizer:
    """Piper (ONNX). The voice files live in serveur/modeles/piper/ (see scripts/fetch_models.py)."""

    def __init__(self, voice: str = "fr_FR-siwis-medium", directory: Path | None = None):
        from piper import PiperVoice, SynthesisConfig
        from piper.phonemize_espeak import EspeakPhonemizer
        folder = directory or MODELS_DIR / "piper"
        model = folder / f"{voice}.onnx"
        if not model.exists():
            raise FileNotFoundError(f"Voix absente : {model}")
        self._config = SynthesisConfig(length_scale=LENGTH_SCALE, noise_scale=NOISE_SCALE,
                                       noise_w_scale=NOISE_W_SCALE)
        self._voice = PiperVoice.load(model)
        phonemize = self._voice.phonemize
        # Every sentence goes through frenchify_phonemes (English sounds guessed by espeak -> French sounds).
        self._voice.phonemize = lambda text: [list(frenchify_phonemes("".join(p))) for p in phonemize(text)]
        self._espeak = EspeakPhonemizer(self._voice.espeak_data_dir)
        self.english = EnglishPhonemes(espeak=self._espeak_en)

    def _espeak_en(self, word: str) -> str:
        phrases = self._espeak.phonemize("en", word)
        return "".join("".join(p) for p in phrases).strip()

    def synthesize(self, text: str) -> tuple[np.ndarray, int]:
        parts, rate = [], 22050
        for chunk in self._voice.synthesize(text, self._config):
            parts.append(np.asarray(chunk.audio_float_array, dtype=np.float32))
            rate = chunk.sample_rate
        return (np.concatenate(parts) if parts else np.zeros(0, dtype=np.float32)), rate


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


def _units(text: str, english: EnglishPhonemes | None = None) -> list[tuple[str, float]]:
    """Speech units (text, pause after in seconds): one per sentence or comma-separated piece; a longer pause
    after a paragraph. English passages are already raw phoneme blocks inside the French text."""
    units: list[tuple[str, float]] = []
    for paragraph in re.split(r"\n\s*\n|\n", text):
        start = len(units)
        for piece in _PIECE_SPLIT_RE.split(piper_text(paragraph, english)):
            piece = piece.strip()
            if not piece:
                continue
            pause = SENTENCE_PAUSE_S if _TERMINAL_RE.search(piece) else COMMA_PAUSE_S if _COMMA_RE.search(piece) else 0.0
            units.append((piece, pause))
        if len(units) > start:
            units[-1] = (units[-1][0], PARAGRAPH_PAUSE_S)
    return units


def _resample(audio: np.ndarray, src: int, dst: int) -> np.ndarray:
    if src == dst or len(audio) == 0:
        return audio
    g = np.gcd(src, dst)
    return signal.resample_poly(audio, dst // g, src // g).astype(np.float32)


def synthesize_text(text: str, synth: Synthesizer) -> tuple[np.ndarray, int]:
    """Piece by piece (sentences, then commas) with pauses; one single voice for French and English passages."""
    parts: list[np.ndarray] = []
    rate = 0
    for piece, pause in _units(text, getattr(synth, "english", None)):
        audio, sr = synth.synthesize(piece)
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
