import json
from datetime import date
from pathlib import Path

import jsonschema

from conftest import NOW, FakeLLM, FakeSynth, LexiconEmbedder
from suzette.config import Settings
from suzette.generate import Deps, run

ROOT = Path(__file__).resolve().parents[1]
SCHEMA = json.loads((ROOT / "schema" / "edition.schema.json").read_text(encoding="utf-8"))


def test_example_edition_matches_schema():
    example = json.loads((ROOT / "exemples" / "edition-exemple.json").read_text(encoding="utf-8"))
    jsonschema.validate(example, SCHEMA)


def test_edition_matches_schema(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    birth = tmp_path / "n.yaml"
    birth.write_text("date: 1990-01-15\ntime: '10:30'\nplace: X\nlatitude: 48.0\nlongitude: 2.0\n", encoding="utf-8")
    deps = Deps(fetch=fetch, weather_fetch=lambda *a: {"daily": {"weather_code": [61], "temperature_2m_max": [8.5],
                "temperature_2m_min": [2.0], "precipitation_sum": [3.2]}}, embedder=LexiconEmbedder(),
                llm=FakeLLM(), synthesizer=FakeSynth(), now=lambda: NOW)
    run(date(2026, 12, 3), Settings(), deps, feeds, tw, tmp_path, birth)
    edition = json.loads((tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8"))
    jsonschema.validate(edition, SCHEMA)
    assert edition["schema_version"] == 2 and edition["revision"] == 1 and edition["date"] == "2026-12-03"
    # fallback edition is valid too
    deps.embedder = type("B", (), {"embed": lambda self, t: (_ for _ in ()).throw(RuntimeError("x"))})()
    run(date(2026, 12, 4), Settings(), deps, feeds, tw, tmp_path)
    fb = json.loads((tmp_path / "2026-12-04" / "edition.json").read_text(encoding="utf-8"))
    jsonschema.validate(fb, SCHEMA)
    assert fb["fallback"] is True
