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
                                                "rotation", "balance", "redundancy"}
    assert 1 <= len(r["rejected_top"]) <= 10 and all(x["reason"] for x in r["rejected_top"])
    assert r["alerts"] and r["settings_snapshot"]["max_articles"] == 6 and r["llm_calls"] >= 1
    md = (folder / "rapport.md").read_text(encoding="utf-8")
    for title in ("## Entonnoir", "## Articles retenus", "## Meilleurs refusés", "## Alertes"):
        assert title in md


def test_A93_report_keeps_every_candidate_and_balance_stats(settings):
    from conftest import make_article
    from suzette.balance import balance_stats
    from suzette.report import build_report, render_markdown
    arts = [make_article(f"titre {i}", theme="art" if i % 2 else "france") for i in range(25)]
    for i, a in enumerate(arts):
        a.components = {"interest": .5, "novelty": 1.0, "importance": .5, "freshness": .5, "source": .7,
                        "rotation": .5, "balance": .6, "redundancy": 0.0}
        a.score_raw = a.score = 0.5 - i / 100
    kept, rejected = arts[:6], [(a, "score inférieur") for a in arts[6:]]
    stats = balance_stats(settings, [], kept, date(2026, 12, 3))
    r = build_report(date(2026, 12, 3), settings, {"kept": 6}, kept, rejected, [], 1, 1.0, candidates=arts,
                     balance_stats=stats)
    assert len(r["candidates"]) == 25 and len(r["rejected_top"]) == 10
    assert sum(c["kept"] for c in r["candidates"]) == 6
    assert all("balance" in c["components"] and c["reason"] for c in r["candidates"])
    assert r["balance"]["total"] == 6
    md = render_markdown(r)
    assert "## Équilibre sur 7 jours" in md and "## Candidats de la liste restreinte" in md
    assert "Art et culture" in md
    # the arguments stay optional
    assert "candidates" not in build_report(date(2026, 12, 3), settings, {}, kept, rejected, [], 1, 1.0)
