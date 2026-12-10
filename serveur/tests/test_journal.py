"""A-115, A-117 to A-119: the 10 o'clock journal (F32 to F35): Gemini plan, dossiers, duration, contract V2."""
import json
from datetime import date
from pathlib import Path

import jsonschema

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder, make_article
from suzette import script as scr
from suzette.config import Settings
from suzette.generate import Deps, run

ROOT = Path(__file__).resolve().parents[1]
SCHEMA = json.loads((ROOT / "schema" / "edition.schema.json").read_text(encoding="utf-8"))
DAY = date(2026, 12, 3)


def _deps(fetch, llm):
    weather = lambda *a: {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                                    "precipitation_sum": [0.0]}}
    return Deps(fetch=fetch, weather_fetch=weather, page_fetch=lambda u, t: (FIXTURES / "article-gratuit.html").read_bytes(),
                page_delay_s=0, embedder=LexiconEmbedder(), llm=llm, synthesizer=FakeSynth(), now=lambda: NOW,
                context_fetch=lambda u, t: (_ for _ in ()).throw(RuntimeError("404")), context_delay_s=0)


def _birth(tmp_path):
    p = tmp_path / "naissance.yaml"
    p.write_text("date: 1990-01-15\ntime: '10:30'\nplace: Lieu fictif\nlatitude: 48.0\nlongitude: 2.0\n"
                 "timezone: Europe/Paris\n", encoding="utf-8")
    return p


def test_A115_night_plan_is_ten_calls_at_most_and_six_on_flash(feeds_and_fetch, tmp_path):
    """F32 budget: tri and wake-up on Flash-Lite, one Flash call per dossier, long versions on Flash-Lite, journal on Flash."""
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM()
    run(DAY, Settings(), _deps(fetch, llm), feeds, tw, tmp_path, _birth(tmp_path))
    assert llm.steps == [("tri", "lite"), ("reveil", "lite"), ("dossier_1", "flash"), ("dossier_2", "flash"),
                         ("dossier_3", "flash"), ("resumes", "lite"), ("journal", "flash")]
    assert llm.calls == 7 <= 10 and llm.flash_calls == 4 <= 6
    s = Settings()
    assert (s.max_llm_calls, s.max_flash_calls) == (10, 6) and s.update_max_flash_calls == 2
    assert s.update_max_llm_calls + 7 <= s.max_llm_calls  # night and update fit in the same day
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["ai_calls"] == {"total": 7, "flash": 4, "par_modele": {}, "par_etape": {}}  # fake: no usage recorded
    assert "## Appels Gemini" in (tmp_path / "2026-12-03" / "rapport.md").read_text(encoding="utf-8")


def test_A115_failing_ai_never_exceeds_the_budget_and_edition_is_still_complete(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM(fail=True)
    edition = run(DAY, Settings(), _deps(fetch, llm), feeds, tw, tmp_path, _birth(tmp_path))
    assert llm.calls <= 10 and llm.flash_calls <= 6
    assert edition["fallback"] is False and len(edition["articles"]) == 6
    assert [s["id"] for s in edition["radio"]["segments"]] == [
        "intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "cloture"]
    assert edition["horoscope"]["disclaimer"] == "Divertissement, calculé d'après les astres"
    assert any("Journal IA indisponible" in a for a in edition["alerts"])


def test_A117_missing_or_empty_dossier_is_replaced_by_the_template_with_an_alert(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM(journal={"dossier_2": None, "dossier_3": "   "})
    edition = run(DAY, Settings(), _deps(fetch, llm), feeds, tw, tmp_path)
    segs = {s["id"]: " ".join(t["text"] for t in s["subtitles"]) for s in edition["radio"]["segments"]}
    assert "Premier dossier lu." in segs["dossier_1"]
    titles = {a["dossier"]: a["title"] for a in edition["articles"] if a["dossier"]}
    for rank in (2, 3):
        assert titles[rank] in segs[f"dossier_{rank}"] and "Ainsi s'achève ce dossier." in segs[f"dossier_{rank}"]
        assert any(f"dossier_{rank}" in a and "texte modèle" in a for a in edition["alerts"])
    assert not any("dossier_1" in a for a in edition["alerts"])


def test_A117_check_journal_unit():
    arts = [make_article(f"Titre {i}") for i in range(4)]
    template = scr.template_journal(DAY, arts)
    texts, alerts = scr.check_journal({"intro": "Ouverture.", "dossier_1": "Un.", "dossier_3": ""}, arts, template)
    assert texts["intro"] == "Ouverture." and texts["dossier_1"] == "Un."
    assert texts["dossier_2"] == template["dossier_2"] and texts["dossier_3"] == template["dossier_3"]
    assert len(alerts) == 2 and texts["en_bref"] == template["en_bref"]
    assert scr.check_journal("pas un objet", arts, template)[0] == template


def test_A118_journal_lasts_at_most_ten_minutes(feeds_and_fetch, tmp_path):
    long = " ".join(f"Phrase numéro {i} du dossier, ainsi développée avec soin." for i in range(260))  # about 2 300 words
    feeds, tw, fetch = feeds_and_fetch
    llm = FakeLLM(journal={"dossier_1": long, "dossier_2": long, "dossier_3": long})
    edition = run(DAY, Settings(), _deps(fetch, llm), feeds, tw, tmp_path)
    segs = edition["radio"]["segments"]
    words = sum(len(t["text"].split()) for s in segs for t in s["subtitles"])
    assert scr.estimated_minutes(words) <= 10.0 and words > 1000
    assert sum(s["duration_s"] for s in segs) > 0
    assert any("raccourci" in a for a in edition["alerts"])
    # the opening and the conclusion of each section survive the cut
    last = " ".join(t["text"] for t in segs[1]["subtitles"])
    assert last.startswith("Phrase numéro 0 ") and last.rstrip().endswith("Phrase numéro 259 du dossier, ainsi développée avec soin.")
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["script_minutes"] <= 10.0


def test_A118_fit_duration_keeps_openings_and_conclusions():
    texts = {"a": "Debut. Milieu un. Milieu deux. Fin.", "b": "Court. Fin b."}
    out, cut = scr.fit_duration(texts, max_words=5)
    assert cut and scr.word_count(out) <= 5 + 2 and out["a"].startswith("Debut.") and out["a"].endswith("Fin.")
    assert scr.fit_duration(texts, max_words=100) == (texts, False)


def test_A119_edition_is_version_2_valid_and_complete(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    edition = run(DAY, Settings(), _deps(fetch, FakeLLM()), feeds, tw, tmp_path, _birth(tmp_path))
    written = json.loads((tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8"))
    jsonschema.validate(written, SCHEMA)
    assert edition["schema_version"] == 2 and edition["revision"] == 1 and "updated_at" not in edition
    assert [a["dossier"] for a in edition["articles"]] == [1, 2, 3, 0, 0, 0]
    assert all(a["long_summary"]["paragraphs"] and len(a["long_summary"]["paragraphs"]) >= 2 for a in edition["articles"])
    assert [s["id"] for s in edition["wake"]["segments"]] == ["reveil_meteo", "reveil_horoscope"]
    ids = {s["id"] for s in edition["radio"]["segments"]}
    assert ids.isdisjoint({"meteo", "horoscope", "actualites"}) and "en_bref" in ids  # weather and stars left the journal
    notes = json.loads((tmp_path / "2026-12-03" / "dossiers.json").read_text(encoding="utf-8"))
    assert len(notes) == 3 and all(n["notes_radio"] for n in notes.values())
    assert (tmp_path / "horoscopes.json").exists()  # kept so that the next days do not repeat it


def test_A119_follow_up_and_dossier_fields_in_the_contract():
    a = make_article("Titre", excerpt="Extrait.")
    a.dossier = 2
    a.follow_up = {"date": "2026-12-01", "title": "Avant", "url": "https://x/avant", "theme": "voyage"}
    a.long_summary = {"paragraphs": ["Un.", "Deux."], "sources": ["Source A"], "author": "Jeanne, spécialiste"}
    c = a.to_contract()
    assert c["dossier"] == 2 and c["follow_up"] == {"date": "2026-12-01", "title": "Avant", "url": "https://x/avant"}
    assert c["long_summary"] == {"paragraphs": ["Un.", "Deux."], "sources": ["Source A"], "author": "Jeanne, spécialiste"}
    plain = make_article("Autre").to_contract()
    assert plain["dossier"] == 0 and "follow_up" not in plain and "long_summary" not in plain
    prompt = scr.journal_prompt(DAY, [a], {})
    assert "Nous vous en parlions le mardi 1 décembre." in prompt
    assert "Nous vous en parlions le mardi 1 décembre." in scr.template_journal(DAY, [a])["dossier_1"]
