import json
from datetime import date

from conftest import NOW, FakeLLM, FakeSynth, LexiconEmbedder
from suzette.config import Settings
from suzette.generate import Deps, run


def test_report_contains_funnel_components_and_rejected(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    deps = Deps(fetch=fetch, weather_fetch=lambda *a: (_ for _ in ()).throw(ConnectionError("x")),
                embedder=LexiconEmbedder(), llm=FakeLLM(), synthesizer=FakeSynth(), now=lambda: NOW)
    run(date(2026, 12, 3), Settings(), deps, feeds, tw, tmp_path)
    folder = tmp_path / "2026-12-03"
    r = json.loads((folder / "rapport.json").read_text(encoding="utf-8"))
    assert {"collected", "disabled", "blacklisted", "duplicates", "scored", "kept"} <= set(r["funnel"])
    assert r["funnel"]["kept"] == len(r["kept"]) == 6
    assert set(r["kept"][0]["components"]) == {"interest", "novelty", "importance", "freshness", "source",
                                                "rotation", "redundancy"}
    assert 1 <= len(r["rejected_top"]) <= 10 and all(x["reason"] for x in r["rejected_top"])
    assert r["alerts"] and r["settings_snapshot"]["max_articles"] == 6 and r["llm_calls"] >= 1
    md = (folder / "rapport.md").read_text(encoding="utf-8")
    for title in ("## Entonnoir", "## Articles retenus", "## Meilleurs refusés", "## Alertes"):
        assert title in md
