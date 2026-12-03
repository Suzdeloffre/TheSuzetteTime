import json

import pytest

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder
from suzette.config import Settings
from suzette.generate import Deps, run


def _weather(url, params, timeout):
    return {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                      "precipitation_sum": [0.0]}}


def _page(url, timeout):
    return (FIXTURES / "article-gratuit.html").read_bytes()


def _deps(fetch, llm, **kw):
    kw.setdefault("page_fetch", _page)
    kw.setdefault("page_delay_s", 0)
    return Deps(fetch=fetch, weather_fetch=_weather, embedder=LexiconEmbedder(), llm=llm,
                synthesizer=FakeSynth(), now=lambda: NOW, **kw)


def _birth(tmp_path):
    p = tmp_path / "naissance.yaml"
    p.write_text("date: 1990-01-15\ntime: '10:30'\nplace: Lieu fictif\nlatitude: 48.0\nlongitude: 2.0\n"
                 "timezone: Europe/Paris\n", encoding="utf-8")
    return p


def test_gemini_calls_at_most_three(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM()
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, llm), feeds, tw, tmp_path, _birth(tmp_path))
    assert 1 <= llm.calls <= 3
    assert edition["fallback"] is False and len(edition["articles"]) == 6
    assert edition["horoscope"]["western"] == "Texte occidental."
    assert [s["id"] for s in edition["radio"]["segments"]] == ["intro", "meteo", "actualites", "horoscope", "cloture"]
    assert all((tmp_path / "2026-12-03" / s["audio"]).stat().st_size > 0 for s in edition["radio"]["segments"])
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["llm_calls"] == llm.calls
    assert (tmp_path / "historique.json").exists()


def test_generation_failure_still_writes_fallback_edition(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    # 1. AI and weather fail: the edition keeps its articles, with the template script and alerts
    def broken_weather(*a):
        raise ConnectionError("hors ligne")

    deps = _deps(fetch, FakeLLM(fail=True))
    deps.weather_fetch = broken_weather
    edition = run(date(2026, 12, 3), Settings(), deps, feeds, tw, tmp_path)
    assert edition["fallback"] is False and len(edition["articles"]) == 6
    assert any("IA" in a for a in edition["alerts"]) and any("Météo" in a for a in edition["alerts"])
    assert edition["radio"]["segments"]  # template script still produces the broadcast
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["alerts"] == edition["alerts"]
    # 2. Unexpected failure: fallback edition (F5) written anyway, with the error in the alerts
    class Boom(LexiconEmbedder):
        def embed(self, texts):
            raise RuntimeError("panne")

    deps = _deps(fetch, FakeLLM())
    deps.embedder = Boom()
    edition = run(date(2026, 12, 4), Settings(), deps, feeds, tw, tmp_path)
    assert edition["fallback"] is True and any("secours" in a for a in edition["alerts"])
    assert (tmp_path / "2026-12-04" / "edition.json").exists()
    assert (tmp_path / "2026-12-04" / "rapport.md").exists()


def test_no_horoscope_without_birth_file(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, FakeLLM()), feeds, tw, tmp_path,
                  tmp_path / "absent.yaml")
    assert edition["horoscope"] is None
    assert "horoscope" not in [s["id"] for s in edition["radio"]["segments"]]


def test_voice_failure_degrades_to_text_only(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    deps = _deps(fetch, FakeLLM())
    deps.synthesizer = None

    def no_voice():
        raise FileNotFoundError("voix absente")

    deps.synth_factory = no_voice
    edition = run(date(2026, 12, 3), Settings(), deps, feeds, tw, tmp_path)
    assert all(s["audio"] == "" and s["subtitles"] for s in edition["radio"]["segments"])
    assert any("Voix" in a for a in edition["alerts"])


def test_radio_reads_ai_horoscope_not_template(feeds_and_fetch, tmp_path):
    """Regression (real run 2026-12-02): Gemini returns the horoscope outside the script;
    the radio segment must read that AI text, labelled as written by the AI."""
    from datetime import date

    class HoroscopeOutsideScript(FakeLLM):
        def ask_json(self, prompt, step="", thinking=None):
            answer = super().ask_json(prompt, step, thinking)
            if "script" in answer:
                answer["script"].pop("horoscope", None)
            return answer

    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, HoroscopeOutsideScript()), feeds, tw, tmp_path,
                  _birth(tmp_path))
    seg = next(s for s in edition["radio"]["segments"] if s["id"] == "horoscope")
    spoken = " ".join(t["text"] for t in seg["subtitles"])
    assert "Texte occidental." in spoken and "Texte chinois." in spoken
    assert "rédigé par l'IA" in spoken and "calculé d'après les astres" not in spoken


def test_short_script_is_not_an_alert_and_report_has_word_count(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, FakeLLM()), feeds, tw, tmp_path)
    assert not any("trop court" in a for a in edition["alerts"])
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["script_words"] > 0 and report["script_minutes"] >= 0
    assert not any("trop court" in a for a in report["alerts"])
    assert "Mots :" in (tmp_path / "2026-12-03" / "rapport.md").read_text(encoding="utf-8")


def test_full_text_reaches_the_prompt_but_never_edition_or_reports(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM()
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, llm), feeds, tw, tmp_path)
    script_prompt = llm.prompts[-1]
    assert "quais du Doubs" in script_prompt  # sent to Gemini for the radio
    folder = tmp_path / "2026-12-03"
    for name in ("edition.json", "rapport.json", "rapport.md"):
        assert "quais du Doubs" not in (folder / name).read_text(encoding="utf-8"), name
    assert all("quais" not in a["excerpt"] for a in edition["articles"])
    report = json.loads((folder / "rapport.json").read_text(encoding="utf-8"))
    assert report["fulltext_articles"] == 6 and report["fulltext_chars"] > 6 * 200


def test_page_fetch_failure_keeps_excerpt_with_non_blocking_alert(feeds_and_fetch, tmp_path):
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch

    def broken(url, timeout):
        raise ConnectionError("page inaccessible")

    llm = FakeLLM()
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, llm, page_fetch=broken), feeds, tw, tmp_path)
    assert edition["fallback"] is False and edition["radio"]["segments"]
    assert any("Texte complet indisponible" in a for a in edition["alerts"])
    assert '"texte"' not in llm.prompts[-1] and "Extrait " in llm.prompts[-1]


def test_english_tags_never_reach_the_edition(feeds_and_fetch, tmp_path):
    """<en> tags are for the voice only: neither subtitles nor the horoscope text may show them."""
    from datetime import date

    class TaggedAnswer(FakeLLM):
        def ask_json(self, prompt, step="", thinking=None):
            answer = super().ask_json(prompt, step, thinking)
            for k, v in list(answer.get("script", {}).items()):
                if isinstance(v, str):
                    answer["script"][k] = v + " Selon la revue <en>Nature</en>."
            if isinstance(answer.get("horoscope"), dict):
                answer["horoscope"]["western"] = "Une journée <en>lucky</en> pour vous."
            return answer

    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, TaggedAnswer()), feeds, tw, tmp_path,
                  _birth(tmp_path))
    written = (tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8")
    assert "<en>" not in written and "</en>" not in written
    assert "Nature" in written
