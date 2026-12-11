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


class RecSynth:
    """Fake voice: records the text of each call, 2205 samples of constant level at 22050 Hz."""

    def __init__(self, english=None):
        self.calls = []
        if english is not None:
            self.english = english

    def synthesize(self, text):
        self.calls.append(text)
        return np.full(2205, 0.1, dtype=np.float32), 22050


def _en(lexicon=None, espeak=None):
    from suzette.voice import EnglishPhonemes
    return EnglishPhonemes(lexicon if lexicon is not None else {}, espeak)


def test_english_passage_stays_in_the_french_sentence_as_raw_phonemes():
    from suzette.voice import synthesize_text
    synth = RecSynth(_en({"nature": "nˈɛjtʃœ"}))
    synthesize_text("Selon <en>Nature</en> aujourd'hui.", synth)
    assert synth.calls == ["Selon [[ nˈɛjtʃœ ]] aujourd'hui."]


def test_punctuation_after_english_block_is_kept_inside_it_and_a_space_follows():
    """Regression: the punctuation after </en> and the space vanished (words glued, wrong pauses)."""
    from suzette.voice import piper_text
    en = _en({"nature": "nˈɛjtʃœ"})
    assert piper_text("Selon <en>Nature</en>, une étude.", en) == "Selon [[ nˈɛjtʃœ, ]] une étude."
    assert piper_text("Voir <en>Nature</en>. Fin", en) == "Voir [[ nˈɛjtʃœ. ]] Fin"
    assert piper_text("La <en>Nature</en>mot", en) == "[[ la nˈɛjtʃœ ]] mot"  # article joined (11 Dec)


def test_pause_after_comma_even_after_an_english_block():
    from suzette.voice import synthesize_text, COMMA_PAUSE_S, SENTENCE_PAUSE_S
    synth = RecSynth(_en({"nature": "nˈɛjtʃœ"}))
    audio, rate = synthesize_text("Selon <en>Nature</en>, une étude. Fin.", synth)
    assert synth.calls == ["Selon [[ nˈɛjtʃœ, ]]", "une étude.", "Fin."]
    assert len(audio) == 3 * 2205 + int(COMMA_PAUSE_S * rate) + int(SENTENCE_PAUSE_S * rate)


def test_lexicon_has_priority_and_ignores_case_and_punctuation():
    e = _en({"guardian": "ɡˈaʁdjan"}, espeak=lambda w: "ɡˈɑːdiən")
    assert e.word("Guardian,") == "ɡˈaʁdjan"
    assert e.word("(GUARDIAN)") == "ɡˈaʁdjan"
    assert e.word("other") != "ɡˈaʁdjan"


def test_default_lexicon_file_content():
    from suzette.voice import load_lexicon, PRONUNCIATION_PATH
    lex = load_lexicon()
    assert PRONUNCIATION_PATH.name == "prononciation.yaml"
    assert lex["time"] == "tˈajm" and lex["the"] == "zə" and lex["guardian"] == "ɡˈaʁdjan" and lex["silverstone"] == "sˈilvœʁstˌɔn"
    assert load_lexicon(PRONUNCIATION_PATH.with_name("absent.yaml")) == {}


def test_french_replacements_stress_and_final_schwa():
    from suzette.voice import french_approximation as fa
    assert fa("nˈeɪtʃə") == "nˈɛjtʃœ"          # eɪ -> ɛj, final schwa of a long word -> œ
    assert fa("ɹˈiːd") == "ʁˈid"                # ɹ -> ʁ, iː -> i
    assert fa("bə") == "ˈbə"                     # short word keeps its schwa; no accent -> ˈ added
    assert fa("ðɪs") == "ˈzis" and fa("θɪn") == "ˈsin"
    assert fa("hˈeə") == "hˈɛʁ" and fa("ɡˈɜːl") == "ɡˈœʁl" and fa("ɡˈəʊ") == "ɡˈo"
    assert fa("tˈaʊn") == "tˈawn" and fa("bˈɔɪ") == "bˈɔj" and fa("kˈæt") == "kˈat"


def test_unknown_word_goes_through_espeak_then_french_sounds():
    e = _en({}, espeak=lambda w: {"night": "nˈaɪt", "train": "tɹˈeɪn"}[w])
    assert e.phrase("Night train") == "nˈajt tʁˈɛjn"


def test_word_that_cannot_be_converted_is_read_as_french_text():
    from suzette.voice import piper_text
    assert piper_text("Voir <en>Zorglub</en>, merci.", _en({})) == "Voir Zorglub, merci."


def test_pauses_between_sentences_commas_and_paragraphs():
    from suzette.voice import synthesize_text, COMMA_PAUSE_S, SENTENCE_PAUSE_S, PARAGRAPH_PAUSE_S
    assert (COMMA_PAUSE_S, SENTENCE_PAUSE_S, PARAGRAPH_PAUSE_S) == (0.2, 0.7, 1.1)  # 11 Dec: comma chosen by ear (variant B)
    audio, rate = synthesize_text("Une phrase. Deux phrases.", RecSynth())
    assert len(audio) == 2 * 2205 + int(SENTENCE_PAUSE_S * rate)
    synth = RecSynth()
    audio, rate = synthesize_text("Alors, voilà, c'est fini.", synth)
    assert synth.calls == ["Alors,", "voilà,", "c'est fini."]
    assert len(audio) == 3 * 2205 + 2 * int(COMMA_PAUSE_S * rate)
    audio, rate = synthesize_text("Un.\nDeux.", RecSynth())
    assert len(audio) == 2 * 2205 + int(PARAGRAPH_PAUSE_S * rate)


def test_no_english_voice_left_in_the_code():
    from pathlib import Path
    import suzette.voice as voice
    assert not hasattr(voice, "ENGLISH_VOICE") and not hasattr(voice, "split_languages")
    root = Path(voice.__file__).parents[1]
    for f in [*(root / "suzette").glob("*.py"), root / "scripts" / "fetch_models.py", root.parent / "README.md",
              root / "Dockerfile"]:
        assert "alba" not in f.read_text(encoding="utf-8").lower(), f


def test_tags_never_in_subtitles_or_duration():
    from suzette.voice import subtitles, estimate_duration
    text = "Selon <en>Nature</en>, c'est clair. La <en>Formula One</en> repart."
    subs = subtitles(text, 6.0)
    assert all("<" not in s["text"] and ">" not in s["text"] for s in subs)
    assert subs[0]["text"] == "Selon Nature, c'est clair." and len(subs) == 2
    assert estimate_duration(text) == estimate_duration("Selon Nature, c'est clair. La Formula One repart.")


def test_piper_settings_of_the_chosen_voice():
    from suzette import voice
    assert (voice.LENGTH_SCALE, voice.NOISE_SCALE, voice.NOISE_W_SCALE) == (1.3, 0.33, 0.2)


def test_phonemes_never_reach_subtitles():
    from suzette.voice import subtitles
    subs = subtitles("Selon <en>Nature</en>, une étude.", 4.0)
    assert [s["text"] for s in subs] == ["Selon Nature, une étude."] and "[[" not in str(subs)


def test_journal_name_is_said_ze_suzette_taime():
    """The and Time in English, Suzette in French; subtitles keep the plain name; existing tags are left alone."""
    from suzette.voice import piper_text, tag_title, subtitles, load_lexicon, EnglishPhonemes
    en = EnglishPhonemes(load_lexicon(), None)
    assert piper_text("Ici the suzette TIME, bonjour.", en) == "Ici [[ zə ]] Suzette [[ tˈajm, ]] bonjour."
    assert tag_title("Ici The Suzette Time.") == "Ici <en>The</en> Suzette <en>Time</en>."
    assert tag_title("Voir <en>The Suzette Time</en>.") == "Voir <en>The Suzette Time</en>."
    assert subtitles("Bonjour, ici The Suzette Time.", 3.0)[0]["text"] == "Bonjour, ici The Suzette Time."


def test_A149_french_words_read_wrongly_get_their_phonemes():
    """Non-regression, 10 December 2026 (listening to the edition): « cosmos » read « cosmo », « gaz » « ga »,
    « Hitler » « hitlé », « qu'Airbus » « kairbu », and New York badly."""
    from suzette.voice import load_french_lexicon, piper_text
    fr = load_french_lexicon()
    assert {"cosmos", "gaz", "hitler", "airbus", "new york"} <= set(fr)
    en = _en()
    assert piper_text("Étoiles, gaz et poussières.", en, fr) == f"Étoiles, [[ {fr['gaz']} ]] et poussières."
    assert piper_text("vers le cosmos.", en, fr) == f"vers [[ lə {fr['cosmos']}. ]]"
    assert piper_text("d'Adolf Hitler, tout", en, fr) == f"d'Adolf [[ {fr['hitler']}, ]] tout"
    assert piper_text("tandis qu’Airbus conserve", en, fr) == f"tandis [[ k{fr['airbus']} ]] conserve"
    assert piper_text("À NEW  YORK, la robe", en, fr) == f"À [[ {fr['new york']}, ]] la robe"
    # Whole words only, and English passages keep their own lexicon
    assert piper_text("le gazon des cosmonautes", en, fr) == "le gazon des cosmonautes"
    assert piper_text("Le <en>New York</en> Times", _en({"new": "nju", "york": "jˈɔʁk"}), fr) == "[[ lə nju jˈɔʁk ]] Times"


def test_A149_french_lexicon_never_reaches_subtitles():
    from suzette.voice import subtitles
    assert subtitles("Le gaz de New York.", 3.0)[0]["text"] == "Le gaz de New York."


def test_A154_english_sounds_guessed_by_espeak_become_french():
    # 11 December: espeak "fr" read Shoah "ʃəʊ", Insee "ɪnsiː", OpenAI "əʊpən": sounds the French voice mumbles.
    from suzette.voice import frenchify_phonemes
    assert frenchify_phonemes("la- ʃˈəʊ ɪnsˈiː ˈəʊpən") == "la- ʃˈo insˈi ˈopən"
    assert frenchify_phonemes("lə- kɔsmˈɔs ʒeneʁˈe ɑ̃ fʁɑ̃sˈɛ") == "lə- kɔsmˈɔs ʒeneʁˈe ɑ̃ fʁɑ̃sˈɛ"  # French untouched


def test_A154_article_joins_the_phoneme_block_with_liaison():
    # "le" alone before a block was read as a stressed pronoun ("lˈə-"), a hiatus between two words.
    from suzette.voice import join_articles
    assert join_articles("le [[ ɡˈazə ]] et les [[ ɔpœn ]] et un [[ ɛʁlˈajn ]].") == \
        "[[ lə ɡˈazə ]] et [[ lez ɔpœn ]] et [[ œ̃n ɛʁlˈajn ]]."
    assert join_articles("Il le [[ dit ]]") == "Il [[ lə dit ]]"
    assert join_articles("telle [[ x ]]") == "telle [[ x ]]"  # only whole words


def test_A154_words_reported_on_11_december_are_in_the_lexicon():
    from suzette.voice import load_french_lexicon, piper_text, EnglishPhonemes
    fr = load_french_lexicon()
    for word in ["shoah", "auschwitz", "maryland", "diffuse", "rediffuse", "insee", "chatgpt", "openai", "airline",
                 "airlines", "japan airlines"]:
        assert word in fr, word
    text = piper_text("L'Insee et la Shoah, France 24 rediffuse.", EnglishPhonemes({}), fr)
    assert text == f"[[ l{fr['insee']} ]] et [[ la {fr['shoah']}, ]] France 24 [[ {fr['rediffuse']}. ]]"
