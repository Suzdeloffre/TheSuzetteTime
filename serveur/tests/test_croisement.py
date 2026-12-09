"""A-61 to A-70: cross-checking sources, summaries, instructions file, durations, tokens, reasoning, shortlist.

Fake LLM, fake pages and fake Gemini client: no network call.
"""
import json
import re
import sys
import types as pytypes
from datetime import date, timedelta
from pathlib import Path

import jsonschema
import pytest

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder, make_article, make_rss
from suzette import fulltext
from suzette import script as scr
from suzette.config import Feed, Settings
from suzette.filter import merge_duplicates
from suzette.generate import Deps, run, shortlist
from suzette.llm import GeminiLLM, LLMError
from suzette.models import Duplicate

ROOT = Path(__file__).resolve().parents[1]
SCHEMA = json.loads((ROOT / "schema" / "edition.schema.json").read_text(encoding="utf-8"))
GOOD = (FIXTURES / "article-gratuit.html").read_bytes()
DAY = date(2026, 12, 3)


def _story(source, paywall=False, title="Un train de nuit relie Paris à Berlin", **kw):
    return make_article(title, source=source, paywall=paywall, theme="voyage", **kw)


# ---- A-61: representative = most reliable free article ------------------------------------------------------

def test_A61_representative_is_the_most_reliable_free_article_and_keeps_the_others(embedder):
    settings = Settings(source_reliability={"Le Monde": 0.95, "franceinfo": 0.9, "20 Minutes": 0.6})
    arts = [_story("Le Monde", True), _story("20 Minutes"), _story("franceinfo"),
            make_article("Les récifs coralliens se rétablissent", source="Nature", theme="sciences_nature")]
    kept, removed = merge_duplicates(arts, settings, embedder)
    rep = next(a for a in kept if a.theme == "voyage")
    assert rep.source == "franceinfo" and rep.paywall is False
    assert rep.also_covered_by == ["20 Minutes", "Le Monde"]
    paid = next(d for d in rep.duplicates if d.source == "Le Monde")
    assert (paid.paywall, paid.reliability, paid.url, paid.title) == (True, 0.95, arts[0].url, arts[0].title)
    assert len(removed) == 2 and {d.source for d in rep.duplicates} == {"Le Monde", "20 Minutes"}


def test_A61_without_free_article_the_most_reliable_paid_one_represents(embedder):
    settings = Settings(source_reliability={"Le Monde": 0.95, "Le Figaro": 0.8})
    kept, _ = merge_duplicates([_story("Le Figaro", True), _story("Le Monde", True)], settings, embedder)
    assert [a.source for a in kept] == ["Le Monde"] and kept[0].paywall


def test_A61_free_preference_can_be_turned_off(embedder):
    settings = Settings(source_reliability={"Le Monde": 0.95, "franceinfo": 0.9}, prefer_free_representative=False)
    kept, _ = merge_duplicates([_story("franceinfo"), _story("Le Monde", True)], settings, embedder)
    assert kept[0].source == "Le Monde"


# ---- A-62: free texts of the same subject for a paywalled article --------------------------------------------

def _paid_with_duplicates(n_free=3, n_paid=1):
    paid = _story("Le Monde", True)
    paid.duplicates = [Duplicate(f"t{i}", f"https://x.test/free{i}", f"Libre {i}", False, 0.9 - i / 10)
                       for i in range(n_free)]
    paid.duplicates += [Duplicate("p", f"https://x.test/paid{i}", f"Payant {i}", True, 0.99) for i in range(n_paid)]
    return paid


def test_A62_cross_texts_two_free_sources_at_most_and_never_a_paid_page():
    asked, pauses = [], []

    def fetch(url, timeout):
        asked.append(url)
        return GOOD

    paid = _paid_with_duplicates()
    texts, alerts = fulltext.fetch_cross_texts([paid, _story("Libre")], Settings(), fetch, sleep=pauses.append,
                                               delay_s=1.5)
    assert [t["source"] for t in texts[paid.id]] == ["Libre 0", "Libre 1"]
    assert all("quais du Doubs" in t["texte"] for t in texts[paid.id]) and alerts == []
    assert asked == ["https://x.test/free0", "https://x.test/free1"] and pauses == [1.5, 1.5]


def test_A62_cross_pages_have_a_global_limit_and_failures_only_alert():
    arts = []
    for i in range(5):
        a = _story(f"Payant {i}", True, title=f"Sujet {i}")
        a.duplicates = [Duplicate("t", f"https://x.test/{i}/{k}", f"Libre {i}{k}", False, 0.8) for k in range(2)]
        arts.append(a)
    asked = []

    def fetch(url, timeout):
        asked.append(url)
        if url.endswith("/0/0"):
            raise TimeoutError("lent")
        return GOOD

    texts, alerts = fulltext.fetch_cross_texts(arts, Settings(), fetch, sleep=lambda s: None)
    assert len(asked) == fulltext.MAX_CROSS_PAGES == 4
    assert len(alerts) == 1 and "Texte croisé indisponible" in alerts[0]
    assert len(texts[arts[0].id]) == 1  # the failed page was replaced by the next free article


def test_A62_free_article_gets_no_cross_text():
    free = _story("franceinfo")
    free.duplicates = [Duplicate("t", "https://x.test/a", "Libre", False, 0.9)]
    assert fulltext.fetch_cross_texts([free], Settings(), lambda u, t: GOOD, sleep=lambda s: None) == ({}, [])


# ---- A-63: summary for the front page ------------------------------------------------------------------------

def test_A63_prompt_carries_cross_texts_of_paid_articles_only():
    paid, free = _paid_with_duplicates(), _story("franceinfo", title="Autre sujet libre")
    cross = {paid.id: [{"source": "Libre 0", "texte": "MARQUEUR_CROISE texte gratuit."}]}
    prompt = scr.summaries_prompt(DAY, [paid, free], {free.id: "Texte libre."}, cross)
    data = json.loads(prompt.split("DONNÉES DU JOUR (JSON) :\n", 1)[1])
    by_id = {a["id"]: a for a in data["articles"]}
    assert by_id[paid.id]["payant"] is True and by_id[paid.id]["textes_croises"] == cross[paid.id]
    assert "texte" not in by_id[paid.id] and "textes_croises" not in by_id[free.id]
    assert by_id[free.id]["texte"] == "Texte libre."


def _setup_paid_story(prefer_free=False):
    """A paid, more reliable article and a free one about the same subject (+ another theme)."""
    story = "Un train de nuit relie Paris à Berlin"
    feeds = [Feed("Le Monde", "https://feeds.test/monde", "fr", "voyage", True),
             Feed("franceinfo", "https://feeds.test/fi", "fr", "voyage", False),
             Feed("Nature", "https://feeds.test/nature", "fr", "sciences_nature", False)]
    pages = {
        "https://feeds.test/monde": make_rss([(story, "https://monde.test/a", "Extrait payant", NOW - timedelta(hours=2))]),
        "https://feeds.test/fi": make_rss([(story, "https://fi.test/a", "Extrait libre", NOW - timedelta(hours=3))]),
        "https://feeds.test/nature": make_rss([("Les récifs coralliens se rétablissent", "https://nature.test/a",
                                                "Extrait nature", NOW - timedelta(hours=4))])}
    settings = Settings(source_reliability={"Le Monde": 0.95, "franceinfo": 0.8, "Nature": 0.9},
                        prefer_free_representative=prefer_free)
    return feeds, {"voyage": 0.5, "sciences_nature": 0.5}, lambda url, timeout: pages[url], settings


class SummaryLLM(FakeLLM):
    """Gemini whose written versions carry an <en> tag (it must never reach the edition)."""

    def answer(self, prompt, step):
        out = super().answer(prompt, step)
        if step.startswith("dossier_"):
            out["long_summary"]["paragraphs"][0] = "Un <en>night train</en> relie Paris à Berlin."
        if step == "resumes":
            for v in out["resumes"].values():
                v["paragraphs"][0] = "Un <en>night train</en> relie Paris à Berlin."
        return out


def _deps(fetch, llm, **kw):
    return Deps(fetch=fetch, weather_fetch=lambda *a: (_ for _ in ()).throw(ConnectionError("x")),
                page_fetch=lambda u, t: GOOD, page_delay_s=0, embedder=LexiconEmbedder(), llm=llm,
                synthesizer=FakeSynth(), now=lambda: NOW, **kw)


def test_A63_summary_filled_with_free_sources_and_valid_schema(tmp_path):
    feeds, tw, fetch, settings = _setup_paid_story()
    llm = SummaryLLM()
    edition = run(DAY, settings, _deps(fetch, llm), feeds, tw, tmp_path)
    paid = next(a for a in edition["articles"] if a["source"] == "Le Monde")
    assert paid["paywall"] and paid["summary"]["sources"] == ["franceinfo"]
    assert paid["summary"]["text"] == "Un night train relie Paris à Berlin."  # tags removed
    other = next(a for a in edition["articles"] if a["source"] == "Nature")
    assert "summary" not in other
    jsonschema.validate(edition, SCHEMA)
    assert "<en>" not in (tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8")
    assert llm.calls <= 10 and llm.flash_calls <= 6
    report = json.loads((tmp_path / "2026-12-03" / "rapport.json").read_text(encoding="utf-8"))
    assert report["cross_texts"] == 1


def test_A63_no_summary_when_only_the_excerpt_exists(tmp_path):
    feeds, tw, fetch, settings = _setup_paid_story()
    feeds = [f for f in feeds if f.name != "franceinfo"]
    edition = run(DAY, settings, _deps(fetch, SummaryLLM()), feeds, tw, tmp_path)
    paid = next(a for a in edition["articles"] if a["source"] == "Le Monde")
    assert "summary" not in paid
    jsonschema.validate(edition, SCHEMA)


def test_A63_free_representative_means_no_summary_needed(tmp_path):
    feeds, tw, fetch, settings = _setup_paid_story(prefer_free=True)
    edition = run(DAY, settings, _deps(fetch, SummaryLLM()), feeds, tw, tmp_path)
    story = next(a for a in edition["articles"] if a["theme"] == "voyage")
    assert story["source"] == "franceinfo" and story["also_covered_by"] == ["Le Monde"] and "summary" not in story


# ---- A-64: instructions read from the file ---------------------------------------------------------------------

def test_A64_instructions_come_from_the_file_at_the_start_of_the_request(tmp_path, monkeypatch):
    f = tmp_path / "consignes.md"
    f.write_text("Note pour les humains\n\n---\n\nCONSIGNE_DE_TEST : parle comme en 1955.\n", encoding="utf-8")
    monkeypatch.setattr(scr, "CONSIGNES_PATH", f)
    prompt = scr.journal_prompt(DAY, [make_article("Titre un")], {})
    assert prompt.startswith("CONSIGNE_DE_TEST") and "Note pour les humains" not in prompt
    assert prompt.index("CONSIGNE_DE_TEST") < prompt.index("DONNÉES DU JOUR") < prompt.index("Titre un")


def test_A64_real_file_has_the_rules_once_and_a_missing_file_does_not_break():
    assert scr.CONSIGNES_PATH == ROOT / "config" / "consignes-radio.md" and scr.CONSIGNES_PATH.exists()
    assert scr.DOSSIER_CONSIGNES_PATH == ROOT / "config" / "consignes-dossier.md" and scr.DOSSIER_CONSIGNES_PATH.exists()
    assert scr.load_dossier_consignes(Path("/nonexistent/x.md")) == scr.FALLBACK_DOSSIER_CONSIGNES
    prompt = scr.journal_prompt(DAY, [make_article("Titre un")], {})
    assert prompt.count("<en>") >= 2 and "agenda" in prompt and prompt.count("Mots étrangers") == 1
    assert scr.load_consignes(Path("/nonexistent/x.md")) == scr.FALLBACK_CONSIGNES
    assert "docs/consignes-radio.md" not in prompt


def test_A64_dockerfile_copies_the_config_folder():
    assert "COPY config ./config" in (ROOT / "Dockerfile").read_text(encoding="utf-8")
    assert "consignes-radio.md" in (ROOT.parent / "docs" / "consignes-radio.md").read_text(encoding="utf-8")


# ---- A-65: durations and tokens in the report -------------------------------------------------------------------

class UsageLLM(FakeLLM):
    usage = [{"step": "tri", "model": "m", "thinking": "off", "thinking_param": "level", "prompt_tokens": 1200,
              "output_tokens": 300, "thoughts_tokens": 0, "total_tokens": 1500, "duration_s": 2.0},
             {"step": "script", "model": "m", "thinking": "low", "thinking_param": "level", "prompt_tokens": 9000,
              "output_tokens": 2500, "thoughts_tokens": 400, "total_tokens": 11900, "duration_s": 9.0}]


def test_A65_report_has_durations_per_step_and_ai_tokens(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    run(DAY, Settings(), _deps(fetch, UsageLLM()), feeds, tw, tmp_path)
    folder = tmp_path / "2026-12-03"
    r = json.loads((folder / "rapport.json").read_text(encoding="utf-8"))
    d = r["durations_s"]
    assert {"collecte", "filtre_doublons", "embeddings_score", "tri_ia", "selection", "meteo", "textes_complets",
            "script_ia", "synthese"} <= set(d)
    assert set(d["synthese_par_rubrique"]) == {"reveil_meteo", "intro", "dossier_1", "dossier_2", "dossier_3",
                                               "en_bref", "cloture"}
    assert r["ai_calls"]["par_modele"] == {"m": 2} and set(r["ai_calls"]["par_etape"]) == {"tri", "script"}
    assert r["ai_usage"][1]["thoughts_tokens"] == 400
    md = (folder / "rapport.md").read_text(encoding="utf-8")
    assert "## Durées" in md and "Collecte des flux" in md and "## IA" in md
    assert "9000 jetons en entrée" in md and "400 de réflexion" in md and "Total : 13400 jetons" in md


class _FakeResp:
    text = '{"ok": 1}'

    class usage_metadata:
        prompt_token_count, candidates_token_count, thoughts_token_count, total_token_count = 10, 20, 5, 35


def _fake_genai(monkeypatch, behaviour):
    """Replace google.genai.Client by a fake whose generate_content calls ``behaviour(config)``."""
    from google import genai
    seen = []

    class Models:
        def generate_content(self, model, contents, config):
            seen.append(config.thinking_config)
            return behaviour(config)

    class Client:
        def __init__(self, **kw):
            self.models = Models()

    monkeypatch.setattr(genai, "Client", Client)
    return seen


def test_A65_gemini_usage_is_recorded_per_call(monkeypatch):
    _fake_genai(monkeypatch, lambda config: _FakeResp())
    llm = GeminiLLM("m", api_key="fake")
    assert llm.ask_json("x", step="tri", thinking="off") == {"ok": 1}
    u = llm.usage[0]
    assert (u["step"], u["prompt_tokens"], u["output_tokens"], u["thoughts_tokens"], u["total_tokens"]) == \
        ("tri", 10, 20, 5, 35)


# ---- A-66: limited reasoning, with fallback without the parameter --------------------------------------------------

def test_A66_reasoning_level_is_sent_then_budget_then_nothing(monkeypatch):
    def refuse_unless_plain(config):
        tc = config.thinking_config
        if tc is not None:
            raise RuntimeError("400 INVALID_ARGUMENT: thinking parameter not supported by this model")
        return _FakeResp()

    seen = _fake_genai(monkeypatch, refuse_unless_plain)
    llm = GeminiLLM("m", api_key="fake")
    assert llm.ask_json("x", step="script", thinking="low") == {"ok": 1}
    assert [None if t is None else (t.thinking_level, t.thinking_budget) for t in seen] == \
        [("LOW", None), (None, 1024), None]
    assert llm.calls == 1 and llm.attempts == 1  # the refused parameter costs no call of the budget
    seen.clear()
    llm.ask_json("y", step="tri", thinking="off")  # the working variant is remembered
    assert seen == [None]


def test_A66_budget_variant_accepted_for_older_models(monkeypatch):
    def only_budget(config):
        if config.thinking_config is not None and config.thinking_config.thinking_level is not None:
            raise RuntimeError("400 INVALID_ARGUMENT: thinking_level is not supported")
        return _FakeResp()

    seen = _fake_genai(monkeypatch, only_budget)
    GeminiLLM("m", api_key="fake").ask_json("x", thinking="off")
    assert seen[-1].thinking_budget == 0


def test_A66_settings_have_reasoning_defaults_and_pipeline_passes_them(feeds_and_fetch, tmp_path):
    s = Settings()
    assert (s.thinking_triage, s.thinking_script, s.thinking_dossier) == ("off", "low", "low")
    calls = []

    class Spy(FakeLLM):
        def ask_json(self, prompt, step="", thinking=None, tier="flash"):
            calls.append((step, thinking))
            return super().ask_json(prompt, step, thinking, tier)

    feeds, tw, fetch = feeds_and_fetch
    run(DAY, s, _deps(fetch, Spy()), feeds, tw, tmp_path)
    assert calls == [("tri", "off"), ("dossier_1", "low"), ("dossier_2", "low"), ("dossier_3", "low"),
                     ("resumes", "off"), ("journal", "low")]  # no weather, no birth data: no wake-up call


# ---- A-67: short list ---------------------------------------------------------------------------------------

def test_A67_shortlist_never_exceeds_its_size_and_keeps_a_theme_each_when_possible():
    arts = []
    for t in range(8):
        for n in range(6):
            a = make_article(f"t{t}n{n}", theme=f"theme{t}")
            a.score_raw = 1 - n * 0.1 - t * 0.01
            arts.append(a)
    chosen = shortlist(arts, Settings())
    assert len(chosen) == 25 and {a.theme for a in chosen} == {f"theme{t}" for t in range(8)}
    small = shortlist(arts, Settings(shortlist_size=5))
    assert len(small) == 5 and len({a.theme for a in small}) == 5  # more themes than places: the best themes


def test_A67_triage_prompt_sends_only_the_shortlist_with_short_excerpts():
    arts = [make_article(f"A{i}", excerpt="x" * 500) for i in range(3)]
    items = json.loads(scr.triage_prompt(arts).split("\n", 1)[1])
    assert len(items) == 3 and all(len(i["extrait"]) == 160 for i in items)


# ---- A-69 / A-70: free articles on the same subject found among ALL collected articles ------------------------------

class VecEmbedder:
    """Fake embedder: the title starts with 'sim=<x>' = cosine with the reference vector (1, 0, 0)."""

    def embed(self, texts):
        import numpy as np
        out = []
        for t in texts:
            x = float(re.match(r"sim=([\d.]+)", t).group(1)) if t.startswith("sim=") else 0.0
            v = [0.0] * 9
            v[0], v[1 + ord(t.rstrip(". ")[-1]) % 8] = x, (1 - x * x) ** 0.5  # the other articles point in different directions
            out.append(v)
        return np.array(out, dtype=np.float32)


def _v(sim, source, paywall=False, **kw):
    return make_article(f"sim={sim} {source}", source=source, paywall=paywall, theme="france", **kw)


def test_A69_related_free_articles_are_searched_among_all_with_a_looser_threshold():
    settings = Settings(source_reliability={"Le Monde": 0.95, "A": 0.9, "B": 0.8, "C": 0.6, "D": 0.99, "E": 0.85},
                        cross_sim_threshold=0.68)
    arts = [_v(1.0, "Le Monde", True),
            _v(0.70, "A"), _v(0.75, "B"), _v(0.72, "C"),  # same subject, below the duplicate threshold (0.8)
            _v(0.60, "D"),                                   # too far
            _v(0.74, "E", True),                             # paywalled: never a source of text
            ]
    kept, _ = merge_duplicates(arts, settings, VecEmbedder())
    paid = next(a for a in kept if a.source == "Le Monde")
    assert [d.source for d in paid.related] == ["A", "B"]  # 2 at most, the most reliable first
    assert all(not d.paywall for d in paid.related) and paid.also_covered_by == [] and paid.duplicates == []
    assert {a.source for a in kept} == {"Le Monde", "A", "B", "C", "D", "E"}  # nothing else is merged


def test_A69_threshold_is_a_setting_and_free_duplicates_make_the_search_useless():
    arts = [_v(1.0, "Le Monde", True), _v(0.70, "A")]
    kept, _ = merge_duplicates(arts, Settings(cross_sim_threshold=0.9), VecEmbedder())
    assert next(a for a in kept if a.source == "Le Monde").related == []
    assert Settings().cross_sim_threshold == 0.68
    arts = [_v(1.0, "Le Monde", True), _v(0.9, "A"), _v(0.7, "B")]  # A is a free duplicate: it represents the subject
    kept, _ = merge_duplicates(arts, Settings(prefer_free_representative=False, source_reliability={"Le Monde": 0.95}),
                               VecEmbedder())
    assert [a.source for a in kept if a.paywall] == ["Le Monde"] and kept[0].related == []


def test_A70_related_free_texts_feed_the_script_and_the_summary(tmp_path):
    story = "Un train de nuit relie Paris à Berlin"
    other = "Train de nuit Paris Berlin : la ligne rouvre en décembre avec un nouvel arrêt à Strasbourg"
    feeds = [Feed("Le Monde", "https://feeds.test/monde", "fr", "voyage", True),
             Feed("franceinfo", "https://feeds.test/fi", "fr", "voyage", False)]
    pages = {"https://feeds.test/monde": make_rss([(story, "https://monde.test/a", "Extrait payant",
                                                    NOW - timedelta(hours=2))]),
             "https://feeds.test/fi": make_rss([(other, "https://fi.test/a", "Extrait libre", NOW - timedelta(hours=3))])}
    settings = Settings(source_reliability={"Le Monde": 0.95, "franceinfo": 0.8},
                        duplicate_threshold=0.99, cross_sim_threshold=0.3)
    llm = SummaryLLM()
    edition = run(DAY, settings, _deps(lambda u, t: pages[u], llm), feeds, {"voyage": 0.5}, tmp_path)
    paid = next(a for a in edition["articles"] if a["source"] == "Le Monde")
    assert paid["summary"]["sources"] == ["franceinfo"]
    dossier_prompt = next(p for p, (step, _) in zip(llm.prompts, llm.steps) if step == "dossier_1")
    assert '"textes_croises"' in dossier_prompt and "quais du Doubs" in dossier_prompt
    jsonschema.validate(edition, SCHEMA)
