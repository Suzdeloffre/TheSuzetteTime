import numpy as np
import soundfile as sf

from conftest import FakeSynth
from suzette.voice import render_segment, subtitles, vintage_filter


def _fractions(x, rate):
    """Energy below 200 Hz and above 6000 Hz, relative to the 500-3000 Hz band."""
    spec = np.abs(np.fft.rfft(x)) ** 2
    f = np.fft.rfftfreq(len(x), 1 / rate)
    mid = spec[(f > 500) & (f < 3000)].sum()
    return spec[f < 200].sum() / mid, spec[f > 6000].sum() / mid


def test_vintage_filter_band_limits(tmp_path):
    audio, rate = FakeSynth().synthesize("Bonjour, ceci est un essai de la radio du matin. " * 6)
    low_in, high_in = _fractions(audio, rate)
    out = vintage_filter(audio, rate)
    low_out, high_out = _fractions(out, rate)
    assert low_out < low_in * 0.03 and high_out < high_in * 0.03  # at least 15 dB outside the band
    # diction: consonant energy (3.5-4.2 kHz) is kept, not choked by a narrow telephone band
    f = np.fft.rfftfreq(len(audio), 1 / rate)
    cons = lambda x: (np.abs(np.fft.rfft(x)) ** 2)[(f > 3500) & (f < 4200)].sum() / (np.abs(np.fft.rfft(x)) ** 2)[(f > 500) & (f < 3000)].sum()
    assert cons(out) > cons(audio) * 0.5
    path = tmp_path / "audio" / "intro.ogg"
    duration = render_segment("Bonjour.", path, FakeSynth())
    assert path.stat().st_size > 1000 and duration > 0
    data, sr = sf.read(path)
    assert len(data) > 0 and sr == rate


def test_subtitles_cover_duration():
    subs = subtitles("Première phrase. Deuxième phrase plus longue ! Fin.", 10.0)
    assert len(subs) == 3 and subs[0]["start_s"] == 0 and abs(subs[-1]["end_s"] - 10.0) < 0.05


def test_long_audio_is_written_without_crash(tmp_path):
    """Regression: one big OGG write crashed libsndfile (segmentation fault) on a real-length broadcast."""
    from suzette.voice import write_audio
    rate = 22050
    x = (0.3 * np.sin(np.arange(150 * rate) * 0.1)).astype(np.float32)
    assert abs(write_audio(tmp_path / "long.ogg", x, rate) - 150) < 0.01
    assert abs(sf.info(tmp_path / "long.ogg").duration - 150) < 0.5


class LangSynth:
    """Fake bilingual voice: French = 200 Hz-ish noise at 22050, English = distinct level at 16000 Hz."""

    def __init__(self, with_english=True):
        self.fr, self.en = [], []
        if with_english:
            self.synthesize_en = self._en

    def synthesize(self, text):
        self.fr.append(text)
        return np.full(2205, 0.1, dtype=np.float32), 22050

    def _en(self, text):
        self.en.append(text)
        return np.full(1600, 0.1, dtype=np.float32), 16000


def test_split_languages():
    from suzette.voice import split_languages
    assert split_languages("La revue <en>Nature</en> publie <EN>a study</EN>.") == [
        ("fr", "La revue"), ("en", "Nature"), ("fr", "publie"), ("en", "a study"), ("fr", ".")]
    assert split_languages("Bonjour <en>stray") == [("fr", "Bonjour stray")]
    assert split_languages("Rien d'anglais.") == [("fr", "Rien d'anglais.")]


def test_english_passages_use_english_voice_and_resample():
    from suzette.voice import synthesize_text
    synth = LangSynth()
    audio, rate = synthesize_text("Selon <en>Nature</en>, une étude. Fin.", synth)
    assert synth.en == ["Nature"] and "Nature" not in " ".join(synth.fr)
    assert rate == 22050 and len(audio) > 2205 * 3  # English chunk resampled (1600 @16k -> 2205 @22.05k)


def test_pauses_between_sentences_and_paragraphs():
    from suzette.voice import synthesize_text, SENTENCE_PAUSE_S, PARAGRAPH_PAUSE_S
    audio, rate = synthesize_text("Une phrase. Deux phrases.", LangSynth(False))
    assert len(audio) == 2 * 2205 + int(SENTENCE_PAUSE_S * rate)
    audio, rate = synthesize_text("Un.\nDeux.", LangSynth(False))
    assert len(audio) == 2 * 2205 + int(PARAGRAPH_PAUSE_S * rate)


def test_fallback_without_english_voice_reads_everything_in_french():
    from suzette.voice import synthesize_text
    synth = LangSynth(with_english=False)
    synthesize_text("Selon <en>Nature</en>, une étude.", synth)
    assert all("<" not in t for t in synth.fr)
    assert any("Nature" in t for t in synth.fr)


def test_tags_never_in_subtitles_or_duration():
    from suzette.voice import subtitles, estimate_duration
    text = "Selon <en>Nature</en>, c'est clair. La <en>Formula One</en> repart."
    subs = subtitles(text, 6.0)
    assert all("<" not in s["text"] and ">" not in s["text"] for s in subs)
    assert subs[0]["text"] == "Selon Nature, c'est clair." and len(subs) == 2
    assert estimate_duration(text) == estimate_duration("Selon Nature, c'est clair. La Formula One repart.")


def test_piper_settings_slower_and_steadier():
    from suzette import voice
    assert 1.1 <= voice.LENGTH_SCALE <= 1.2 and voice.NOISE_W_SCALE < 0.333 and voice.NOISE_SCALE < 0.5
