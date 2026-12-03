import numpy as np
import soundfile as sf

from conftest import FakeSynth
from suzette.voice import render_segment, subtitles, vintage_filter


def _fractions(x, rate):
    """Energy below 200 Hz and above 4500 Hz, relative to the 500-3000 Hz band."""
    spec = np.abs(np.fft.rfft(x)) ** 2
    f = np.fft.rfftfreq(len(x), 1 / rate)
    mid = spec[(f > 500) & (f < 3000)].sum()
    return spec[f < 200].sum() / mid, spec[f > 4500].sum() / mid


def test_vintage_filter_band_limits(tmp_path):
    audio, rate = FakeSynth().synthesize("Bonjour, ceci est un essai de la radio du matin. " * 6)
    low_in, high_in = _fractions(audio, rate)
    out = vintage_filter(audio, rate)
    low_out, high_out = _fractions(out, rate)
    assert low_out < low_in * 0.03 and high_out < high_in * 0.03  # at least 15 dB outside the band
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
