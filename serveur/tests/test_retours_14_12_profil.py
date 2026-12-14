"""Reader portrait written in the app (feedback of 14 December 2026)."""
from fastapi.testclient import TestClient

from suzette.api import create_app
from suzette.config import Settings
from suzette.generate import apply_profile
from suzette.storage import LocalStorage

TOKEN = "jeton-de-test"
AUTH = {"Authorization": f"Bearer {TOKEN}"}


def test_A162_portrait_is_stored_and_reaches_the_settings(tmp_path, monkeypatch):
    monkeypatch.setenv("SUZETTE_API_TOKEN", TOKEN)
    client = TestClient(create_app(LocalStorage(tmp_path)))
    text = "J'aime la danse et l'architecture ; je ne veux plus de faits divers."
    assert client.put("/v1/profil", json={"portrait": text}, headers=AUTH).status_code == 200
    assert client.get("/v1/profil", headers=AUTH).json()["portrait"] == text
    assert client.put("/v1/profil", json={"portrait": "x" * 4001}, headers=AUTH).status_code == 422

    settings, _ = apply_profile({"portrait": f"  {text}\n"}, Settings(), tmp_path)
    assert settings.reader_portrait == text
    unchanged, _ = apply_profile({"nombre_articles": 8}, Settings(), tmp_path)
    assert unchanged.reader_portrait == ""


def test_A162_generation_passes_the_portrait_to_every_writing_prompt():
    """Static check: each prompt of generate.py receives the reader portrait."""
    from pathlib import Path
    src = Path(__file__).resolve().parents[1].joinpath("suzette", "generate.py").read_text(encoding="utf-8")
    for name in ("triage_prompt", "dossier_prompt", "summaries_prompt", "journal_prompt"):
        call = src[src.index(f"scr.{name}("):][:250]
        assert "portrait=settings.reader_portrait" in call, name
