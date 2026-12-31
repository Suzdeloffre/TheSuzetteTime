"""A-50 to A-53: HTTP API (FastAPI test client, local storage, no network)."""
import json
from datetime import date

import pytest
from fastapi.testclient import TestClient

from conftest import NOW, FakeLLM, FakeSynth, LexiconEmbedder
from suzette.api import create_app
from suzette.config import Settings
from suzette.generate import Deps, run_stored
from suzette.storage import LocalStorage

TOKEN = "jeton-de-test"
AUTH = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture
def storage(tmp_path):
    s = LocalStorage(tmp_path)
    s.write("2026-12-02/edition.json", json.dumps({"date": "2026-12-02"}).encode())
    s.write("2026-12-03/edition.json", json.dumps({"date": "2026-12-03"}).encode())
    s.write("2026-12-03/audio/intro.ogg", b"OggS-fake")
    s.write("2026-12-03/rapport.md", "# Rapport".encode())
    s.write("2026-12-03/rapport.json", json.dumps({"funnel": {"kept": 6}}).encode())
    (tmp_path.parent / "secret.txt").write_text("secret")
    return s


@pytest.fixture
def client(storage, monkeypatch):
    monkeypatch.setenv("SUZETTE_API_TOKEN", TOKEN)
    return TestClient(create_app(storage))


PROTECTED = ["/v1/editions/latest", "/v1/editions/2026-12-03", "/v1/editions/2026-12-03/fichiers/rapport.md",
             "/v1/rapports", "/v1/profil"]


def test_health_needs_no_token(client):
    assert client.get("/v1/sante").json() == {"ok": True}


@pytest.mark.parametrize("path", PROTECTED)
def test_missing_or_wrong_token_is_401(client, path):
    assert client.get(path).status_code == 401
    assert client.get(path, headers={"Authorization": "Bearer faux"}).status_code == 401
    assert client.get(path, headers={"Authorization": f"Basic {TOKEN}"}).status_code == 401
    assert client.get(path, headers=AUTH).status_code == 200
    assert client.put("/v1/profil", json={}).status_code == 401


def test_unconfigured_server_refuses_everything(storage, monkeypatch):
    monkeypatch.delenv("SUZETTE_API_TOKEN", raising=False)
    c = TestClient(create_app(storage))
    assert c.get("/v1/editions/latest", headers={"Authorization": "Bearer "}).status_code == 401
    assert c.get("/v1/editions/latest", headers=AUTH).status_code == 401


def test_latest_edition_and_files(client):
    assert client.get("/v1/editions/latest", headers=AUTH).json()["date"] == "2026-12-03"
    assert client.get("/v1/editions/2026-12-02", headers=AUTH).json()["date"] == "2026-12-02"
    assert client.get("/v1/editions/2026-11-01", headers=AUTH).status_code == 404
    assert client.get("/v1/editions/hier", headers=AUTH).status_code == 404
    audio = client.get("/v1/editions/2026-12-03/fichiers/audio/intro.ogg", headers=AUTH)
    assert audio.content == b"OggS-fake" and audio.headers["content-type"].startswith("audio/")
    assert client.get("/v1/editions/2026-12-03/fichiers/rapport.md", headers=AUTH).text == "# Rapport"
    assert client.get("/v1/editions/2026-12-03/fichiers/absent.ogg", headers=AUTH).status_code == 404


def test_latest_is_404_without_edition(tmp_path, monkeypatch):
    monkeypatch.setenv("SUZETTE_API_TOKEN", TOKEN)
    c = TestClient(create_app(LocalStorage(tmp_path)))
    assert c.get("/v1/editions/latest", headers=AUTH).status_code == 404


def test_reports_list(client):
    r = client.get("/v1/rapports?jours=100000", headers=AUTH).json()
    assert [x["date"] for x in r] == ["2026-12-03", "2026-12-02"]
    assert r[0]["entonnoir"] == {"kept": 6} and r[1]["entonnoir"] == {}


@pytest.mark.parametrize("path", ["..%2fsecret.txt", "%2e%2e/secret.txt", "audio/..%2f..%2f..%2fsecret.txt",
                                  "..%5csecret.txt", "%2fetc%2fpasswd"])
def test_dotdot_paths_are_refused(client, path):
    r = client.get(f"/v1/editions/2026-12-03/fichiers/{path}", headers=AUTH)
    assert r.status_code in (400, 404) and "secret" not in r.text
    assert client.get("/v1/editions/2026-12-03/fichiers/../../secret.txt", headers=AUTH).status_code in (400, 404)


PROFILE = {"naissance": {"date": "1985-06-21", "heure": "08:15", "lieu": "Lieu fictif", "latitude": 45.0,
                         "longitude": 5.0, "fuseau": "Europe/Paris"},
           "meteo": {"lieu": "Ville fictive", "latitude": 44.0, "longitude": 4.0}, "nombre_articles": 4}


def test_put_profile_validates_and_stores(client, storage):
    assert client.put("/v1/profil", json={"nombre_articles": 0}, headers=AUTH).status_code == 422
    assert client.put("/v1/profil", json={"meteo": {"lieu": "x", "latitude": 99, "longitude": 0}},
                      headers=AUTH).status_code == 422
    assert client.put("/v1/profil", json=PROFILE, headers=AUTH).json() == {"ok": True}
    assert json.loads(storage.read("profil.json"))["nombre_articles"] == 4
    assert client.get("/v1/profil", headers=AUTH).json()["naissance"]["lieu"] == "Lieu fictif"


def test_generation_uses_the_stored_profile(client, storage, feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    places = []

    def weather(url, params, timeout):
        places.append((params["latitude"], params["longitude"]))
        return {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                          "precipitation_sum": [0.0]}}

    def generate():
        deps = Deps(fetch=fetch, weather_fetch=weather, embedder=LexiconEmbedder(), llm=FakeLLM(),
                    synthesizer=FakeSynth(), now=lambda: NOW)
        return run_stored(date(2026, 12, 3), storage, Settings(), deps, feeds, tw)

    # Without profile: default weather place, default birth file (absent in tests => may be None)
    generate()
    assert places[-1] == (Settings().weather["latitude"], Settings().weather["longitude"])
    # With profile: its weather place, 4 articles, horoscope from its birth data
    assert client.put("/v1/profil", json=PROFILE, headers=AUTH).status_code == 200
    edition = generate()
    assert places[-1] == (44.0, 4.0)
    assert len(edition["articles"]) == 4
    assert edition["weather"]["place"] == "Ville fictive"
    assert edition["horoscope"] is None  # V3: the daily horoscope is gone (weekly one on Sundays only)
    # The edition is now in the storage and served by the API, history included
    assert client.get("/v1/editions/latest", headers=AUTH).json()["date"] == "2026-12-03"
    assert storage.read("historique.json") is not None
    assert client.get("/v1/editions/2026-12-03/fichiers/audio/intro.ogg", headers=AUTH).status_code == 200
    # "naissance": null removes the horoscope
    assert client.put("/v1/profil", json={"naissance": None}, headers=AUTH).status_code == 200
    assert generate()["horoscope"] is None


def test_A92_feedback_put_get_cancel_and_token(client, storage):
    body = {"vote": 1, "date": "2026-12-03", "theme": "art", "source": "Beaux-Arts"}
    assert client.put("/v1/retours/abc123", json=body).status_code == 401
    assert client.get("/v1/retours").status_code == 401
    assert client.put("/v1/retours/abc123", json=body, headers=AUTH).json() == {"ok": True}
    assert client.put("/v1/retours/def456", json={**body, "vote": -1, "theme": "france"}, headers=AUTH).status_code == 200
    votes = client.get("/v1/retours", headers=AUTH).json()["votes"]
    assert votes["abc123"]["vote"] == 1 and votes["def456"]["vote"] == -1 and votes["abc123"]["theme"] == "art"
    assert json.loads(storage.read("retours.json"))["votes"].keys() == {"abc123", "def456"}
    # a new vote on the same article replaces the first; 0 cancels
    client.put("/v1/retours/abc123", json={**body, "vote": -1}, headers=AUTH)
    assert client.get("/v1/retours", headers=AUTH).json()["votes"]["abc123"]["vote"] == -1
    client.put("/v1/retours/abc123", json={**body, "vote": 0}, headers=AUTH)
    assert set(client.get("/v1/retours", headers=AUTH).json()["votes"]) == {"def456"}


def test_A92_feedback_rejects_bad_input(client):
    ok = {"vote": 1, "date": "2026-12-03"}
    assert client.put("/v1/retours/abc", json={**ok, "vote": 2}, headers=AUTH).status_code == 422
    assert client.put("/v1/retours/abc", json={**ok, "date": "hier"}, headers=AUTH).status_code == 422
    assert client.put("/v1/retours/a.b", json=ok, headers=AUTH).status_code == 404
    assert client.get("/v1/retours", headers=AUTH).json() == {"votes": {}}


def test_A320_feedback_stores_reason_and_title(client, storage):
    body = {"vote": -1, "date": "2026-12-31", "theme": "voyage", "source": "The Guardian Travel"}
    old = {"article_id": "ancien", **body}
    storage.write("retours.json", json.dumps({"votes": {"ancien": old}}).encode("utf-8"))  # vote of before the reasons
    full = {**body, "raison": "liste", "titre": "t" * 200}
    assert client.put("/v1/retours/abc", json=full, headers=AUTH).status_code == 200
    assert client.put("/v1/retours/def", json=body, headers=AUTH).status_code == 200
    votes = client.get("/v1/retours", headers=AUTH).json()["votes"]
    assert votes["abc"] == {"article_id": "abc", **full}
    assert votes["def"] == {"article_id": "def", **body} and votes["ancien"] == old
    # a new vote replaces the reason too; 0 cancels
    client.put("/v1/retours/abc", json={**body, "vote": 1, "raison": "leger"}, headers=AUTH)
    assert client.get("/v1/retours", headers=AUTH).json()["votes"]["abc"]["raison"] == "leger"
    assert client.put("/v1/retours/abc", json={**body, "vote": 0}, headers=AUTH).status_code == 200
    assert "abc" not in client.get("/v1/retours", headers=AUTH).json()["votes"]


def test_A321_feedback_rejects_bad_reason_or_title(client):
    ok = {"vote": 1, "date": "2026-12-31"}
    for bad in ({"raison": "trop_long"}, {"raison": ""}, {"raison": "liste"}, {"vote": -1, "raison": "complet"},
                {"titre": "t" * 201}):
        assert client.put("/v1/retours/abc", json={**ok, **bad}, headers=AUTH).status_code == 422, bad
    assert client.get("/v1/retours", headers=AUTH).json() == {"votes": {}}
