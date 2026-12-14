"""A-120, A-121: encyclopedic context of the dossiers (French Wikipedia), fetched by the server. No network."""
import json
import re
from datetime import date

from conftest import FIXTURES, NOW, FakeLLM, FakeSynth, LexiconEmbedder, make_article
from suzette import context as ctx
from suzette.config import Settings
from suzette.generate import Deps, run

DAY = date(2026, 12, 3)


def _page(title, extract="Résumé encyclopédique.", **kw):
    return json.dumps({"title": title, "extract": extract, "content_urls": {"desktop": {"page": f"https://fr/{title}"}},
                       **kw}).encode()


class Recorder:
    """Fake Wikipedia: records the requested URLs, answers from ``pages`` (title -> bytes or exception)."""

    def __init__(self, pages=None, default=None):
        self.urls, self.pages, self.default = [], pages or {}, default

    def __call__(self, url, timeout):
        self.urls.append(url)
        title = url.rsplit("/", 1)[1]
        answer = self.pages.get(title, self.default)
        if isinstance(answer, Exception):
            raise answer
        if answer is None:
            raise RuntimeError("404 Client Error: Not Found")
        return answer


def test_A120_requests_are_capped_spaced_and_use_the_french_api():
    a = make_article("Titre")
    a.tags = [f"étiquette {i}" for i in range(9)]
    rec, pauses = Recorder(default=_page("Une page")), []
    context, alerts = ctx.fetch_context(a, "Jeanne Auteur", rec, sleep=pauses.append, delay_s=1.5)
    assert len(rec.urls) <= ctx.MAX_REQUESTS == 6 and alerts == []
    assert all(u.startswith("https://fr.wikipedia.org/api/rest_v1/page/summary/") for u in rec.urls)
    assert len(pauses) == len(rec.urls) - 1 and set(pauses) == {1.5}
    assert rec.urls[0].endswith("/%C3%89tiquette_0")  # first letter capitalised, spaces as underscores
    assert "TheSuzetteTime/0.2" in ctx.USER_AGENT and "@" not in ctx.USER_AGENT
    assert context[0]["genre"] == "etiquette" and context[0]["resume"] == "Résumé encyclopédique."


def test_A120_author_is_searched_after_the_tags_and_missing_pages_are_skipped_silently():
    a = make_article("Titre")
    a.tags = ["inconnu", "Doubs"]
    rec = Recorder({"Doubs": _page("Doubs"), "Jeanne_Auteur": _page("Jeanne Auteur", "Journaliste.")})
    context, alerts = ctx.fetch_context(a, "Jeanne Auteur", rec, sleep=lambda s: None)
    assert alerts == [] and [c["titre"] for c in context] == ["Doubs", "Jeanne Auteur"]
    assert context[1]["genre"] == "auteur" and len(rec.urls) == 3


def test_A120_disambiguation_pages_and_duplicates_are_ignored_and_long_extracts_cut():
    a = make_article("Titre")
    a.tags = ["mercure", "planète", "terre"]
    rec = Recorder({"Mercure": _page("Mercure", type="disambiguation"), "Planète": _page("Planète", "Mot. " * 400),
                    "Terre": _page("Planète")})
    context, _ = ctx.fetch_context(a, "", rec, sleep=lambda s: None)
    assert [c["titre"] for c in context] == ["Planète"] and len(context[0]["resume"]) <= ctx.MAX_EXTRACT_CHARS + 1


def test_A121_failure_is_a_single_non_blocking_alert_and_stops_after_two_in_a_row():
    a = make_article("Titre")
    a.tags = ["un", "deux", "trois", "quatre"]
    rec = Recorder(default=ConnectionError("hors ligne"))
    context, alerts = ctx.fetch_context(a, "", rec, sleep=lambda s: None)
    assert context == [] and len(alerts) == 1 and "Contexte Wikipédia indisponible" in alerts[0]
    assert len(rec.urls) == 2


class TaggingLLM(FakeLLM):
    def answer(self, prompt, step):
        out = super().answer(prompt, step)
        if step == "tri":
            out["etiquettes"] = {i: ["sujet suivi", "Besançon"] for i in out["notes"]}
        return out


def _deps(fetch, llm, context_fetch):
    weather = lambda *a: {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                                    "precipitation_sum": [0.0]}}
    return Deps(fetch=fetch, weather_fetch=weather, page_fetch=lambda u, t: (FIXTURES / "article-gratuit.html").read_bytes(),
                page_delay_s=0, embedder=LexiconEmbedder(), llm=llm, synthesizer=FakeSynth(), now=lambda: NOW,
                context_fetch=context_fetch, context_delay_s=0)


def test_A121_wikipedia_failure_does_not_block_the_edition(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    llm = TaggingLLM()
    edition = run(DAY, Settings(), _deps(fetch, llm, Recorder(default=ConnectionError("hors ligne"))), feeds, tw,
                  tmp_path)
    assert edition["fallback"] is False and len(edition["articles"]) == 6
    assert any("Contexte Wikipédia indisponible" in a for a in edition["alerts"])
    assert [s["id"] for s in edition["radio"]["segments"]][:2] == ["intro", "dossier_1"]
    assert llm.calls <= 10 and llm.flash_calls <= 6


def test_A121_context_reaches_the_dossier_prompt_and_is_credited(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch
    llm = TaggingLLM()
    rec = Recorder({"Besan%C3%A7on": _page("Besançon", "MARQUEUR_ENCYCLOPEDIE : ville du Doubs.")})
    edition = run(DAY, Settings(), _deps(fetch, llm, rec), feeds, tw, tmp_path)
    prompts = [p for p, (step, _) in zip(llm.prompts, llm.steps) if step.startswith("dossier_")]
    assert len(prompts) == 3 and all("MARQUEUR_ENCYCLOPEDIE" in p for p in prompts)
    assert all("jamais « selon l'encyclopédie" in p.lower() for p in prompts)  # context only, never a definition to recite (14 Dec)
    assert all(len(re.findall(r"api/rest_v1", u)) for u in rec.urls) and len(rec.urls) <= 6 * 3
    dossier = [a for a in edition["articles"] if a["dossier"] == 1][0]
    assert "Wikipédia" in dossier["long_summary"]["sources"]
    assert "MARQUEUR_ENCYCLOPEDIE" not in (tmp_path / "2026-12-03" / "edition.json").read_text(encoding="utf-8")
