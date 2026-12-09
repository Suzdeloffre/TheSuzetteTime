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


def test_gemini_calls_within_daily_budget(feeds_and_fetch, tmp_path):
    """V2: at most 10 calls a day, 6 of them on Flash (was 3 calls in V1); the edition is in version 2."""
    from datetime import date
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM()
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, llm), feeds, tw, tmp_path, _birth(tmp_path))
    assert 1 <= llm.calls <= 10 and llm.flash_calls <= 6
    assert edition["fallback"] is False and len(edition["articles"]) == 6 and edition["schema_version"] == 2
    assert edition["horoscope"]["western"] == "Texte occidental."
    assert [s["id"] for s in edition["radio"]["segments"]] == [
        "intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "cloture"]
    assert [s["id"] for s in edition["wake"]["segments"]] == ["reveil_meteo", "reveil_horoscope"]
    segments = edition["radio"]["segments"] + edition["wake"]["segments"]
    assert all((tmp_path / "2026-12-03" / s["audio"]).stat().st_size > 0 for s in segments)
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["llm_calls"] == llm.calls and (tmp_path / "historique.json").exists()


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
    """Regression (real run 2026-12-02): the radio must read the AI horoscope, labelled as written by the AI.
    V2: it is read in the wake-up (``reveil_horoscope``), and the edition's ``horoscope`` carries the same texts."""
    from datetime import date

    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, FakeLLM()), feeds, tw, tmp_path, _birth(tmp_path))
    seg = next(s for s in edition["wake"]["segments"] if s["id"] == "reveil_horoscope")
    spoken = " ".join(t["text"] for t in seg["subtitles"])
    assert "Les astres vous sourient." in spoken
    assert "rédigé par l'IA" in spoken and "calculé d'après les astres" not in spoken
    assert edition["horoscope"]["disclaimer"] == "Divertissement, rédigé par l'IA"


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
    assert any("quais du Doubs" in p for p in llm.prompts)  # sent to Gemini for the dossiers
    folder = tmp_path / "2026-12-03"
    for name in ("edition.json", "rapport.json", "rapport.md", "dossiers.json"):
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
    dossier_prompts = [p for p, (step, _) in zip(llm.prompts, llm.steps) if step.startswith("dossier_")]
    assert dossier_prompts and all('"texte"' not in p and "Extrait " in p for p in dossier_prompts)


def test_english_tags_never_reach_the_edition(feeds_and_fetch, tmp_path):
    """<en> tags are for the voice only: neither subtitles, long versions nor the horoscope text may show them."""
    from datetime import date

    class TaggedAnswer(FakeLLM):
        def answer(self, prompt, step):
            out = super().answer(prompt, step)
            if step == "journal":
                out = {k: v + " Selon la revue <en>Nature</en>." for k, v in out.items()}
            if step.startswith("dossier_"):
                out["long_summary"]["paragraphs"][0] += " Revue <en>Nature</en>."
            if step == "resumes":
                for v in out["resumes"].values():
                    v["paragraphs"][0] += " Revue <en>Nature</en>."
            if step == "reveil":
                out["western"] = "Une journée <en>lucky</en> pour vous."
            return out

    feeds, tw, fetch = feeds_and_fetch
    edition = run(date(2026, 12, 3), Settings(), _deps(fetch, TaggedAnswer()), feeds, tw, tmp_path,
                  _birth(tmp_path))
    written = (tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8")
    assert "<en>" not in written and "</en>" not in written
    assert "Nature" in written and "lucky" in written


def test_A101_v2_stages_are_wired_into_the_generation(feeds_and_fetch, tmp_path):
    """F25-F30, F39: classification, weekly balance, votes, follow-ups and reserve run in the real pipeline."""
    from datetime import date
    from suzette.config import load_settings
    feeds, tw, fetch = feeds_and_fetch
    settings = load_settings()  # the real reglages.yaml: balance weight, families, memory thresholds
    (tmp_path / "retours.json").write_text(json.dumps(
        {"votes": {"x": {"vote": 1, "date": "2026-12-02", "theme": "voyage", "source": "S"}}}), encoding="utf-8")
    run(date(2026, 12, 3), settings, _deps(fetch, FakeLLM()), feeds, tw, tmp_path)
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    funnel = report["funnel"]
    assert set(funnel["classification"]) >= {"reclassified_to_bfc", "reclassified_out_of_bfc", "kept"}
    assert funnel["feedback_votes"] == 1 and "follow_ups" in funnel and "from_reserve" in funnel
    assert report["candidates"] and report["balance"]
    assert all("balance" in c["components"] for c in report["candidates"])
    assert (tmp_path / "reserve.json").exists()
    history = json.loads((tmp_path / "historique.json").read_text(encoding="utf-8"))["entries"]
    assert history and all("tags" in e and "themes" in e for e in history)
    # The next day, the reserve is offered again (articles still within their window, not yet broadcast)
    run(date(2026, 12, 4), settings, _deps(fetch, FakeLLM()), feeds, tw, tmp_path)
    report2 = json.loads((tmp_path / "2026-12-04" / "rapport.json").read_text(encoding="utf-8"))
    assert "from_reserve" in report2["funnel"]


def test_A101_run_stored_never_writes_back_the_votes(feeds_and_fetch, tmp_path):
    """The API may record a vote during the generation: retours.json is read, never overwritten."""
    from datetime import date
    from suzette.generate import run_stored
    from suzette.storage import LocalStorage
    feeds, tw, fetch = feeds_and_fetch
    store = LocalStorage(tmp_path / "stock")
    store.write("retours.json", b'{"votes": {}}')
    written = []
    original = store.write
    store.write = lambda path, data: (written.append(path), original(path, data))[1]
    run_stored(date(2026, 12, 3), store, Settings(), _deps(fetch, FakeLLM()), feeds, tw)
    assert "retours.json" not in written and "reserve.json" in written and "historique.json" in written


def test_A105_old_archive_is_extended_never_replaced_after_a_long_pause(feeds_and_fetch, tmp_path):
    """After more than a month without generation, entries of an old month go to its stored archive, kept whole."""
    from datetime import date
    from suzette.generate import archive_names, run_stored
    from suzette.storage import LocalStorage
    feeds, tw, fetch = feeds_and_fetch
    store = LocalStorage(tmp_path / "stock")
    old = {"date": "2026-09-10", "title": "Ancien", "theme": "voyage", "url": "https://ex/ancien"}
    store.write("historique.json", json.dumps({"entries": [
        {"date": "2026-09-20", "title": "Septembre", "theme": "art", "url": "https://ex/sept"}]}).encode())
    store.write("archives/historique-2026-09.json", json.dumps({"entries": [old]}).encode())
    assert "archives/historique-2026-09.json" in archive_names(date(2026, 12, 3), store.read("historique.json"))
    run_stored(date(2026, 12, 3), store, Settings(), _deps(fetch, FakeLLM()), feeds, tw)
    titles = {e["title"] for e in json.loads(store.read("archives/historique-2026-09.json"))["entries"]}
    assert titles == {"Ancien", "Septembre"}


def test_A146_article_the_ai_judged_worthless_is_never_selected():
    """Non-regression, 9 December 2026: « Bonjour chez vous ! — BONJOUR CHEZ VOUS 26/12/17 » (a TV programme in
    the Public Sénat feed) was kept with an AI note of 0.1, pushed by the weekly balance."""
    from datetime import datetime, timezone
    from suzette.generate import split_worthless
    from suzette.models import Article
    now = datetime(2026, 12, 9, tzinfo=timezone.utc)
    junk = Article("Bonjour chez vous ! — BONJOUR CHEZ VOUS 26/12/17 Je P1", "", "Public Sénat", "luxe",
                   "https://ex/junk", "fr", now)
    junk.llm_importance = 0.1
    news = Article("Budget de l'État : le Sénat vote sa copie", "", "Public Sénat", "france", "https://ex/n", "fr", now)
    news.llm_importance = 0.7
    unknown = Article("Sans note", "", "S", "art", "https://ex/u", "fr", now)  # no AI: kept
    keep, out = split_worthless([junk, news, unknown])
    assert keep == [news, unknown] and [a for a, _ in out] == [junk] and "sans intérêt" in out[0][1]
