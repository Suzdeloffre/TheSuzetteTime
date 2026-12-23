"""A-122 to A-124: the 9:30 update (F31): replaces, completes or changes nothing. Fake feeds, fake AI, no network."""
import json
from datetime import date, timedelta
from pathlib import Path

import jsonschema

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder, make_rss
from suzette.config import Feed, Settings
from suzette.generate import Deps, _stored_edition_usable, run, run_stored, update
from suzette.storage import LocalStorage

ROOT = Path(__file__).resolve().parents[1]
SCHEMA = json.loads((ROOT / "schema" / "edition.schema.json").read_text(encoding="utf-8"))
DAY = date(2026, 12, 3)
FOLDER = "2026-12-03"


def _deps(fetch, llm):
    weather = lambda *a: {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                                    "precipitation_sum": [0.0]}}
    return Deps(fetch=fetch, weather_fetch=weather, page_fetch=lambda u, t: (FIXTURES / "article-gratuit.html").read_bytes(),
                page_delay_s=0, embedder=LexiconEmbedder(), llm=llm, synthesizer=FakeSynth(), now=lambda: NOW,
                context_fetch=lambda u, t: (_ for _ in ()).throw(RuntimeError("404")), context_delay_s=0)


def _new_article(title, excerpt="Extrait nouveau", theme="voyage"):
    """One feed holding one new article, published an hour ago: the whole 9:30 collection."""
    feed = Feed("Source nouvelle", "https://feeds.test/nouvelle", "fr", theme)
    page = make_rss([(title, "https://example.org/nouvelle", excerpt, NOW - timedelta(hours=1))])
    return [feed], (lambda url, timeout: page)


def _night(feeds_and_fetch, root):
    feeds, tw, fetch = feeds_and_fetch
    edition = run(DAY, Settings(), _deps(fetch, FakeLLM()), feeds, tw, root)
    return edition, tw


def _update_llm():
    s = Settings()
    return FakeLLM(cap=s.update_max_llm_calls, flash_cap=s.update_max_flash_calls)


def test_A122_a_more_important_article_replaces_the_weakest_which_goes_to_the_reserve(feeds_and_fetch, tmp_path):
    night, tw = _night(feeds_and_fetch, tmp_path)
    before = json.loads((tmp_path / FOLDER / "rapport.json").read_text(encoding="utf-8"))
    tail = night["articles"][3:]
    weakest = min(tail, key=lambda a: a["score"])
    feeds, fetch = _new_article("zzzquux nouveauté absolue wwwkrr")
    llm = _update_llm()
    edition = update(DAY, Settings(update_margin=-1.0), _deps(fetch, llm), feeds, tw, tmp_path)
    assert edition is not None
    assert edition["revision"] == 2 and edition["updated_at"] and edition["generated_at"] == night["generated_at"]
    urls = [a["url"] for a in edition["articles"]]
    assert len(urls) == 6 and "https://example.org/nouvelle" in urls and weakest["url"] not in urls
    assert [a["dossier"] for a in edition["articles"]] == [1, 2, 3, 0, 0, 0]
    # the replaced article leaves for the reserve (F30), the others stay
    reserve = json.loads((tmp_path / "reserve.json").read_text(encoding="utf-8"))["articles"]
    assert weakest["url"] in [r["article"]["url"] for r in reserve]
    history = {e["url"] for e in json.loads((tmp_path / "historique.json").read_text(encoding="utf-8"))["entries"]
               if e["date"] == "2026-12-03"}
    assert "https://example.org/nouvelle" in history and weakest["url"] not in history
    # at most 2 Flash calls, 3 in all; only what is touched is redone, always the journal
    assert llm.flash_calls <= 2 and llm.calls <= 3 and llm.steps[0] == ("tri", "lite") and llm.steps[-1] == ("journal", "flash")
    assert sum(1 for s, t in llm.steps if s.startswith("dossier_")) <= 1
    assert "wake" not in edition and edition["horoscope"] is None and edition["weather"] == night["weather"]
    assert all(a["long_summary"]["paragraphs"] for a in edition["articles"])
    on_disk = json.loads((tmp_path / FOLDER / "edition.json").read_text(encoding="utf-8"))
    assert on_disk == edition
    jsonschema.validate(on_disk, SCHEMA)
    # the night's report is kept, the update's is next to it
    assert json.loads((tmp_path / FOLDER / "rapport.json").read_text(encoding="utf-8")) == before
    assert (tmp_path / FOLDER / "rapport-maj.json").exists() and (tmp_path / FOLDER / "rapport-maj.md").exists()
    assert len(json.loads((tmp_path / FOLDER / "dossiers.json").read_text(encoding="utf-8"))) == 3


# The synthetic articles carry no proper name and the test embedder gives about 0.8 to two versions of one story,
# where the real model gives above 0.9: same_story_sim is lowered to that scale (rule itself: A-252).
TOY_SAME_STORY = 0.75


def test_A123_a_new_article_on_the_same_subject_completes_a_dossier(feeds_and_fetch, tmp_path):
    night, tw = _night(feeds_and_fetch, tmp_path)
    first = night["articles"][0]
    feeds, fetch = _new_article(first["title"].rsplit(" ", 1)[0] + " gammanew", excerpt=first["excerpt"])
    llm = _update_llm()
    edition = update(DAY, Settings(update_margin=-1.0, same_story_sim=TOY_SAME_STORY), _deps(fetch, llm), feeds, tw, tmp_path)
    assert edition is not None and edition["revision"] == 2
    assert [a["url"] for a in edition["articles"]] == [a["url"] for a in night["articles"]]  # nothing replaced
    assert "Source nouvelle" in edition["articles"][0]["also_covered_by"]
    # only that dossier and the journal are redone: 2 Flash calls, the new text feeds the dossier
    assert llm.steps == [("tri", "lite"), ("dossier_1", "flash"), ("journal", "flash")]
    dossier_prompt = llm.prompts[1]
    assert '"textes_croises"' in dossier_prompt and "Source nouvelle" in dossier_prompt
    assert not (tmp_path / "reserve.json").exists() or first["url"] not in (tmp_path / "reserve.json").read_text(encoding="utf-8")
    jsonschema.validate(edition, SCHEMA)


def test_A123_completing_an_article_outside_the_top_three_only_rewrites_its_long_version(feeds_and_fetch, tmp_path):
    night, tw = _night(feeds_and_fetch, tmp_path)
    fifth = night["articles"][4]
    feeds, fetch = _new_article(fifth["title"].rsplit(" ", 1)[0] + " gammanew", excerpt=fifth["excerpt"])
    llm = _update_llm()
    edition = update(DAY, Settings(update_margin=-1.0, same_story_sim=TOY_SAME_STORY), _deps(fetch, llm), feeds, tw, tmp_path)
    assert edition is not None and llm.steps == [("tri", "lite"), ("resumes", "lite"), ("journal", "flash")]
    assert llm.flash_calls == 1 and [a["dossier"] for a in edition["articles"]] == [1, 2, 3, 0, 0, 0]


def test_A124_nothing_more_important_means_nothing_is_rewritten(feeds_and_fetch, tmp_path):
    feeds_all, tw, fetch_all = feeds_and_fetch
    store = LocalStorage(tmp_path / "stock")
    run_stored(DAY, store, Settings(), _deps(fetch_all, FakeLLM()), feeds_all, tw)
    before = {p.relative_to(store.root).as_posix(): p.read_bytes() for p in (store.root).rglob("*") if p.is_file()} \
        if hasattr(store, "root") else None
    written = []
    original = store.write
    store.write = lambda path, data: (written.append(path), original(path, data))[1]
    feeds, fetch = _new_article("zzzquux nouveauté absolue wwwkrr")
    llm = _update_llm()
    result = run_stored(DAY, store, Settings(update_margin=5.0), _deps(fetch, llm), feeds, tw, update_only=True)
    assert result is None and written == []
    assert llm.flash_calls == 0 and llm.steps == [("tri", "lite")]  # only the Flash-Lite triage of the new articles
    if before is not None:
        after = {p.relative_to(store.root).as_posix(): p.read_bytes() for p in store.root.rglob("*") if p.is_file()}
        assert after == before


def test_A124_run_stored_update_writes_the_new_revision_and_keeps_the_journal_audio(feeds_and_fetch, tmp_path):
    feeds_all, tw, fetch_all = feeds_and_fetch
    store = LocalStorage(tmp_path / "stock")
    night = run_stored(DAY, store, Settings(), _deps(fetch_all, FakeLLM()), feeds_all, tw)
    feeds, fetch = _new_article("zzzquux nouveauté absolue wwwkrr")
    edition = run_stored(DAY, store, Settings(update_margin=-1.0), _deps(fetch, _update_llm()), feeds, tw,
                         update_only=True)
    stored = json.loads(store.read(f"{FOLDER}/edition.json"))
    assert edition["revision"] == 2 and stored["revision"] == 2 and "wake" not in stored
    assert night["schema_version"] == stored["schema_version"] == 3
    assert all(store.read(f"{FOLDER}/{s['audio']}") for s in stored["radio"]["segments"])
    assert store.read(f"{FOLDER}/rapport-maj.json") and store.read(f"{FOLDER}/dossiers.json")


def test_A124_without_a_usable_edition_there_is_nothing_to_update(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    store = LocalStorage(tmp_path / "stock")
    assert not _stored_edition_usable(store, DAY)  # the night failed: main() generates the whole day instead
    assert update(DAY, Settings(), _deps(fetch, _update_llm()), feeds, tw, tmp_path / "vide") is None
    store.write(f"{FOLDER}/edition.json", json.dumps({"fallback": True, "articles": [{"id": "x"}]}).encode())
    assert not _stored_edition_usable(store, DAY)
    store.write(f"{FOLDER}/edition.json", json.dumps({"fallback": False, "articles": [{"id": "x"}]}).encode())
    assert _stored_edition_usable(store, DAY)


def test_A124_deploy_script_schedules_the_update_at_9_30_paris_time():
    deploy = (ROOT / "deploy" / "deploy.sh").read_text(encoding="utf-8")
    assert "suzette-maj" in deploy and '--schedule="30 9 * * *"' in deploy and "--mise-a-jour" in deploy
    assert '"overrides":{"containerOverrides":[{"args":' in deploy and "Europe/Paris" in deploy
