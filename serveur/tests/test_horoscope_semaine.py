"""A-176 to A-185: edition V3 (no wake-up) and weekly horoscope on Sundays (F46, F47). Fake AI, fake voice, no network."""
import json
from datetime import date, timedelta
from pathlib import Path

import jsonschema
import pytest
from fastapi.testclient import TestClient

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder
from suzette import weekly
from suzette.api import create_app
from suzette.config import Settings
from suzette.generate import Deps, run, run_stored
from suzette.storage import LocalStorage

ROOT = Path(__file__).resolve().parents[1]
EDITION_SCHEMA = json.loads((ROOT / "schema" / "edition.schema.json").read_text(encoding="utf-8"))
WEEK_SCHEMA = json.loads((ROOT / "schema" / "horoscope-semaine.schema.json").read_text(encoding="utf-8"))
SUNDAY = date(2026, 12, 6)
THURSDAY = date(2026, 12, 3)
WEEKDAYS = ["dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi"]
DOMAINS = {"travail", "argent", "amour", "relations", "sante", "energie", "creativite", "voyage"}
TOKEN = "jeton-de-test"
AUTH = {"Authorization": f"Bearer {TOKEN}"}
PROFILE_BIRTH = {"date": "1990-01-15", "heure": "10:30", "lieu": "Lieu fictif", "latitude": 48.0, "longitude": 2.0,
                 "fuseau": "Europe/Paris"}


def _deps(fetch, llm):
    weather = lambda *a: {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                                    "precipitation_sum": [0.0]}}
    return Deps(fetch=fetch, weather_fetch=weather, page_fetch=lambda u, t: (FIXTURES / "article-gratuit.html").read_bytes(),
                page_delay_s=0, embedder=LexiconEmbedder(), llm=llm, synthesizer=FakeSynth(), now=lambda: NOW,
                context_fetch=lambda u, t: (_ for _ in ()).throw(RuntimeError("404")), context_delay_s=0)


def _birth(tmp_path):
    tmp_path.mkdir(parents=True, exist_ok=True)
    p = tmp_path / "naissance.yaml"
    p.write_text("date: 1990-01-15\ntime: '10:30'\nplace: Lieu fictif\nlatitude: 48.0\nlongitude: 2.0\n"
                 "timezone: Europe/Paris\n", encoding="utf-8")
    return p


def _night(feeds_and_fetch, tmp_path, day, llm=None, birth=True):
    feeds, tw, fetch = feeds_and_fetch
    llm = llm or FakeLLM()
    edition = run(day, Settings(), _deps(fetch, llm), feeds, tw, tmp_path, _birth(tmp_path) if birth else None)
    return edition, llm


def _week(tmp_path, day=SUNDAY):
    return json.loads((tmp_path / "horoscope-semaine" / f"{day.isoformat()}.json").read_text(encoding="utf-8"))


def test_A176_edition_v3_has_no_wake_and_a_null_horoscope(feeds_and_fetch, tmp_path):
    for day in (THURSDAY, SUNDAY):
        edition, llm = _night(feeds_and_fetch, tmp_path, day)
        jsonschema.validate(edition, EDITION_SCHEMA)
        assert edition["schema_version"] == 3 and edition["horoscope"] is None and "wake" not in edition
        assert "reveil" not in [s for s, _ in llm.steps]
        assert not any(s["id"].startswith("reveil_") for s in edition["radio"]["segments"])
        assert not (tmp_path / day.isoformat() / "audio" / "reveil_meteo.ogg").exists()
    assert not (ROOT / "suzette" / "wake.py").exists()


def test_A177_weekly_horoscope_is_generated_on_sundays_only(feeds_and_fetch, tmp_path):
    assert weekly.is_sunday(SUNDAY) and not weekly.is_sunday(THURSDAY) and not weekly.is_sunday(date(2026, 12, 5))
    _, llm = _night(feeds_and_fetch, tmp_path, THURSDAY)
    assert not (tmp_path / "horoscope-semaine").exists() and "horoscope" not in [s for s, _ in llm.steps]
    _night(feeds_and_fetch, tmp_path, SUNDAY)
    doc = _week(tmp_path)
    jsonschema.validate(doc, WEEK_SCHEMA)
    assert doc["week_start"] == "2026-12-06" and doc["ai"] is True and doc["title"] == "Une semaine nuancée"
    assert doc["disclaimer"] == "Divertissement, rédigé par l'IA"


def test_A178_seven_days_follow_the_contract(feeds_and_fetch, tmp_path):
    _night(feeds_and_fetch, tmp_path, SUNDAY)
    doc = _week(tmp_path)
    assert [d["date"] for d in doc["days"]] == [(SUNDAY + timedelta(days=i)).isoformat() for i in range(7)]
    assert [d["weekday"] for d in doc["days"]] == WEEKDAYS
    for d in doc["days"]:
        assert d["mood"] in {"favorable", "neutre", "delicat"} and d["summary"] and len(d["watch"]) <= 3
        assert all(w["domain"] in DOMAINS and w["level"] in (1, 2, 3) and w["text"] for w in d["watch"])
    # an out-of-contract AI answer is corrected (mood, domain, level, date), not trusted
    answer = FakeLLM().horoscope_answer('"semaine_du": "2026-12-06"')
    answer["days"][0].update(date="1999-01-01", mood="joyeux",
                             watch=[{"domain": "foyer", "level": 9, "text": "x"},
                                    {"domain": "argent", "level": 9, "text": "Ok."}])
    parsed = weekly.parse_answer(answer, SUNDAY)
    assert parsed["days"][0]["date"] == "2026-12-06" and parsed["days"][0]["mood"] == "neutre"
    assert parsed["days"][0]["watch"] == [{"domain": "argent", "level": 3, "text": "Ok."}]
    assert weekly.parse_answer({**answer, "days": answer["days"][:6]}, SUNDAY) is None


def test_A179_without_ai_the_week_is_a_computed_text(feeds_and_fetch, tmp_path):
    edition, _ = _night(feeds_and_fetch, tmp_path, SUNDAY, FakeLLM(fail=True))
    doc = _week(tmp_path)
    jsonschema.validate(doc, WEEK_SCHEMA)
    assert doc["ai"] is False and doc["disclaimer"] == "Divertissement, calculé d'après les astres"
    assert len(doc["days"]) == 7 and doc["chronicle"]["western"] and doc["chronicle"]["chinese"]
    assert any("Horoscope de la semaine" in a for a in edition["alerts"])
    assert any(s["id"] == "horoscope_semaine" for s in edition["radio"]["segments"])
    # an unusable answer (not 7 days) also falls back to the model text
    class Bad(FakeLLM):
        def horoscope_answer(self, prompt):
            return {"title": "T", "western": "W", "chinese": "C", "days": []}
    _night(feeds_and_fetch, tmp_path / "bad", SUNDAY, Bad())
    assert _week(tmp_path / "bad")["ai"] is False


def test_A180_one_single_ai_call_within_the_budget(feeds_and_fetch, tmp_path):
    _, llm = _night(feeds_and_fetch, tmp_path, SUNDAY)
    assert [s for s, _ in llm.steps].count("horoscope") == 1 and ("horoscope", "flash") in llm.steps
    assert llm.calls == 7 <= Settings().max_llm_calls and llm.flash_calls == 5 <= Settings().max_flash_calls
    prompt = llm.prompts[llm.steps.index(("horoscope", "flash"))]
    assert prompt.count("2026-12-06") >= 1 and "2026-12-12" in prompt  # the seven days' facts, in one request
    for secret in ("1990", "10:30", "Lieu fictif"):
        assert secret not in prompt
    # the budget is shared: an exhausted AI gives the model text, never a second try
    _, tight = _night(feeds_and_fetch, tmp_path / "tight", SUNDAY, FakeLLM(cap=6))
    assert tight.calls == 6 and _week(tmp_path / "tight")["ai"] is False


def test_A181_journal_has_the_horoscope_section_before_the_closing_on_sundays_only(feeds_and_fetch, tmp_path):
    sunday, _ = _night(feeds_and_fetch, tmp_path, SUNDAY)
    ids = [s["id"] for s in sunday["radio"]["segments"]]
    assert ids == ["intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "horoscope_semaine", "cloture"]
    seg = sunday["radio"]["segments"][5]
    assert (tmp_path / "2026-12-06" / seg["audio"]).stat().st_size > 0
    spoken = " ".join(t["text"] for t in seg["subtitles"])
    assert spoken.startswith("Avant de nous quitter") and "Chronique occidentale." in spoken
    doc = _week(tmp_path)
    assert doc["audio"] == {"audio": seg["audio"], "duration_s": seg["duration_s"], "subtitles": seg["subtitles"]}
    jsonschema.validate(sunday, EDITION_SCHEMA)
    thursday, _ = _night(feeds_and_fetch, tmp_path / "jeudi", THURSDAY)
    assert "horoscope_semaine" not in [s["id"] for s in thursday["radio"]["segments"]]


def test_A182_the_930_update_keeps_the_weekly_horoscope(feeds_and_fetch, tmp_path):
    from test_update import _new_article, _update_llm
    store = LocalStorage(tmp_path / "stock")
    store.write("profil.json", json.dumps({"naissance": PROFILE_BIRTH}).encode())
    feeds, tw, fetch = feeds_and_fetch
    night = run_stored(SUNDAY, store, Settings(), _deps(fetch, FakeLLM()), feeds, tw)
    week_before = store.read("horoscope-semaine/2026-12-06.json")
    assert week_before and "horoscope_semaine" in [s["id"] for s in night["radio"]["segments"]]
    new_feeds, new_fetch = _new_article("zzzquux nouveauté absolue wwwkrr")
    llm = _update_llm()
    edition = run_stored(SUNDAY, store, Settings(update_margin=-1.0), _deps(new_fetch, llm), new_feeds, tw,
                         update_only=True)
    assert edition is not None and edition["revision"] == 2
    assert "horoscope" not in [s for s, _ in llm.steps]
    ids = [s["id"] for s in edition["radio"]["segments"]]
    assert ids[-2:] == ["horoscope_semaine", "cloture"]
    assert [s for s in edition["radio"]["segments"] if s["id"] == "horoscope_semaine"] == \
        [s for s in night["radio"]["segments"] if s["id"] == "horoscope_semaine"]
    assert store.read("horoscope-semaine/2026-12-06.json") == week_before
    assert store.read("2026-12-06/audio/horoscope_semaine.ogg")


@pytest.fixture
def api(tmp_path, monkeypatch):
    monkeypatch.setenv("SUZETTE_API_TOKEN", TOKEN)
    store = LocalStorage(tmp_path / "api")
    return TestClient(create_app(store)), store


def test_A183_latest_horoscope_endpoint_serves_the_last_week(api, feeds_and_fetch, tmp_path):
    client, store = api
    assert client.get("/v1/horoscope/latest").status_code == 401
    assert client.get("/v1/horoscope/latest", headers={"Authorization": "Bearer faux"}).status_code == 401
    feeds, tw, fetch = feeds_and_fetch
    for day in (SUNDAY, SUNDAY + timedelta(days=7)):
        store.write(f"{day.isoformat()}/edition.json", b'{"date": "x"}')
    store.write("horoscope-semaine/2026-12-06.json", b'{"week_start": "2026-12-06"}')
    store.write("horoscope-semaine/2026-12-13.json", b'{"week_start": "2026-12-13"}')
    r = client.get("/v1/horoscope/latest", headers=AUTH)
    assert r.status_code == 200 and r.json() == {"week_start": "2026-12-13"}
    # a real generated file is served as is
    real = LocalStorage(tmp_path / "real")
    run_stored(SUNDAY, real, Settings(), _deps(fetch, FakeLLM()), feeds, tw)  # no birth: nothing to serve
    assert real.read("horoscope-semaine/2026-12-06.json") is None


def test_A184_latest_horoscope_is_404_when_there_is_none(api):
    client, store = api
    assert client.get("/v1/horoscope/latest", headers=AUTH).status_code == 404
    store.write("2026-12-06/edition.json", b'{"date": "2026-12-06"}')  # an edition without a week file
    store.write("2026-12-07/edition.json", b'{"date": "2026-12-07"}')
    assert client.get("/v1/horoscope/latest", headers=AUTH).status_code == 404


def test_A185_without_birth_data_there_is_no_horoscope_and_no_error(feeds_and_fetch, tmp_path):
    edition, llm = _night(feeds_and_fetch, tmp_path, SUNDAY, birth=False)
    assert edition["fallback"] is False and not (tmp_path / "horoscope-semaine").exists()
    assert "horoscope_semaine" not in [s["id"] for s in edition["radio"]["segments"]]
    assert "horoscope" not in [s for s, _ in llm.steps]
    assert not any("oroscope" in a for a in edition["alerts"])
