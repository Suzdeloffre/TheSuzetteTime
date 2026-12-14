"""A-163 to A-167: feedback of 12-14 December 2026 on the choice of articles (roundups, fiction, same sources
every day, wrong themes, portrait reaching the triage)."""
from __future__ import annotations

from collections import Counter
from datetime import date, timedelta

import numpy as np
import yaml
from conftest import NOW, FakeLLM, FakeSynth, LexiconEmbedder, make_article

from suzette.classify import classify_articles
from suzette.collect import parse_feed
from suzette.config import CONFIG_DIR, Feed, Settings, load_settings, load_sources
from suzette.filter import content_exclusion, filter_content
from suzette.generate import Deps, run
from suzette.history import HistoryEntry
from suzette.selection import select

DAY = date(2026, 12, 14)
NATURE_DOI = "Nature, Published online: 11 December 2026; doi:10.1038/d41586-026-03530-0 "


def _settings() -> Settings:
    return load_settings()  # the real reglages.yaml: the rules live there


def _drop_reason(title, url="https://example.org/x", excerpt="", source="Autre", categories=()):
    return content_exclusion(title, url, excerpt, source, categories, _settings())


# --- A-163: roundups of several subjects and fiction ------------------------------------------------------------

def test_A163_roundups_are_dropped_by_title_url_excerpt_and_category():
    for title in ["Daily briefing: How much water does AI really consume?",
                  "The Download: AI’s IVF gamble and Nvidia’s anti-smuggling plan",
                  "Ce qu’il faut retenir de l’actualité du week-end des 12 et 13 décembre",
                  "En bref : la météo, le sport et l'économie", "Revue de presse du lundi",
                  "Weekly digest: five stories", "Briefing Chat: Live from the world’s biggest AI conference"]:
        assert _drop_reason(title) == "résumé de plusieurs sujets", title
    assert _drop_reason("Titre neutre", url="https://www.example.org/newsletter/2026-12-14")
    assert _drop_reason("Titre neutre", excerpt="This is today’s edition of The Download, our weekday newsletter")
    assert _drop_reason("Titre neutre", categories=["Artificial intelligence", "The Download"])


def test_A163_real_articles_are_kept():
    for title in ["Ancient DNA traces the origins of European dog breeds",
                  "Le ministère de l'Economie de nouveau victime d'une cyberattaque",
                  "White House press briefing: the budget", "Les Nuits de France Musique : Webradios du lundi",
                  "Author Correction: Mitochondrial origins of the pressure to sleep"]:
        assert _drop_reason(title, source="Nature",
                            excerpt=NATURE_DOI + "A long enough standfirst explains what this article is about.") == "", title


def test_A163_fiction_is_dropped_nature_futures_by_its_short_tagline_or_by_category():
    # "The last famous astronaut" (13 December): a Futures short story, whose excerpt is "Reality check."
    assert _drop_reason("The last famous astronaut", source="Nature", excerpt=NATURE_DOI + "Reality check.") == "fiction"
    assert _drop_reason("The Patch Man", source="Nature", excerpt="Nature, Published online: 10 December 2026; "
                        "doi:10.1038/d41586-026-03531-0 No escape?") == "fiction"
    assert _drop_reason("Une nouvelle", categories=["Short story"]) == "fiction"
    # the same short tagline from another source, or without DOI, is not fiction
    assert _drop_reason("Court", source="BBC News", excerpt="Reality check.") == ""
    assert _drop_reason("Court", source="Nature", excerpt="Reality check.") == ""


def test_A163_filter_content_counts_and_collect_uses_feed_categories():
    settings = _settings()
    arts = [make_article("Daily briefing: eau et IA", source="Nature"), make_article("Chien ancien ADN", source="Nature"),
            make_article("The last famous astronaut", source="Nature", excerpt=NATURE_DOI + "Reality check.")]
    kept, counts = filter_content(arts, settings)
    assert [a.title for a in kept] == ["Chien ancien ADN"] and counts == {"summary_dropped": 1, "fiction_dropped": 1}
    # A category only exists in the feed entry: collect drops it there
    xml = (b'<?xml version="1.0"?><rss version="2.0"><channel><title>x</title>'
           b'<item><title>Une lettre ordinaire du jour</title><link>https://example.org/a</link><description>d</description>'
           b'<category>The Download</category><pubDate>Thu, 03 Dec 2026 03:00:00 +0000</pubDate></item>'
           b'<item><title>Un vrai sujet</title><link>https://example.org/b</link><description>d</description>'
           b'<category>Biotech</category><pubDate>Thu, 03 Dec 2026 03:00:00 +0000</pubDate></item></channel></rss>')
    items, seen, _ = parse_feed(xml, Feed("MIT Technology Review", "u", "en", "innovation"), settings, NOW)
    assert seen == 2 and [a.title for a in items] == ["Un vrai sujet"]


# --- A-164: one article per source --------------------------------------------------------------------------------

THEMES = ["voyage", "france", "informatique", "f1", "art", "mode", "luxe", "innovation", "moto", "psychologie"]


def _scored(a, score):
    a.components = {"interest": 0.5, "novelty": 1.0, "importance": 0.5, "freshness": 0.5, "source": 0.7,
                    "rotation": 0.5, "redundancy": 0.0}
    a.score_raw = a.score = score
    return a


def _pool(sources_of):
    """One article per theme; ``sources_of(theme, index)`` gives the source of each."""
    return [_scored(make_article(f"sujet{i} mot{i}x{i} terme{i}", theme=t, source=sources_of(t, i)), 0.9 - 0.01 * i)
            for i, t in enumerate(THEMES)]


def test_A164_an_edition_has_at_most_one_article_per_source(embedder):
    settings = Settings(max_articles=6)
    # the five best are all from the same source; the sixth to tenth come from five other ones
    pool = _pool(lambda t, i: "France 3 BFC" if i < 5 else f"Source {i}")
    chosen, rejected = select(pool, settings, embedder)
    assert max(Counter(a.source for a in chosen).values()) == 1
    assert len(chosen) == 6 and sum(a.source == "France 3 BFC" for a in chosen) == 1
    assert any("source" in reason and "France 3 BFC" in reason for a, reason in rejected if a.source == "France 3 BFC")


def test_A164_the_limit_is_configurable_per_theme_and_gives_way_when_sources_run_out(embedder):
    settings = Settings(max_articles=6, max_per_theme=2, max_per_source=1, max_per_source_by_theme={"voyage": 2})
    a = _scored(make_article("Premier sujet régional alpha", theme="voyage", source="S"), 0.9)
    b = _scored(make_article("Deuxième histoire régionale beta", theme="voyage", source="S"), 0.8)
    c = _scored(make_article("Troisième dossier tout autre gamma", theme="art", source="S"), 0.7)
    chosen, _ = select([a, b, c], settings, embedder)
    assert chosen[:2] == [a, b]  # two allowed for this theme
    # Only one source in the whole pool: the limit never leaves the edition empty
    solo = [_scored(make_article(f"sujet{i} mot{i}x{i}", theme=t, source="Seule"), 0.9 - 0.01 * i)
            for i, t in enumerate(THEMES[:4])]
    chosen, _ = select(solo, Settings(max_articles=4, max_per_source=1), embedder)
    assert len(chosen) == 4
    chosen, _ = select(_pool(lambda t, i: "Seule"), Settings(max_articles=5, max_per_source=0), embedder)
    assert len(chosen) == 5  # 0 = no limit


def test_A164_reglages_yaml_sets_one_per_source_and_two_for_the_region():
    s = _settings()
    assert s.max_per_source == 1 and s.max_per_source_by_theme.get("region_bfc") == 2


# --- A-165: rotation of sources between days ----------------------------------------------------------------------

def _entry(days_ago, source):
    return HistoryEntry(DAY - timedelta(days=days_ago), f"passé {days_ago} {source}", "france",
                        f"https://e.org/{days_ago}{source}", source=source)


def _two_equal(embedder, history, **kw):
    settings = Settings(max_articles=1, min_themes=1, **kw)
    a = _scored(make_article("Sujet alpha des habitués", theme="voyage", source="Habituelle"), 0.80)
    b = _scored(make_article("Sujet beta venu d'ailleurs", theme="art", source="Nouvelle"), 0.78)
    chosen, _ = select([a, b], settings, embedder, history, DAY)
    return chosen[0].source


def test_A165_a_source_kept_in_the_last_days_loses_to_a_close_rival(embedder):
    assert _two_equal(embedder, []) == "Habituelle"
    assert _two_equal(embedder, [_entry(1, "Habituelle")]) == "Nouvelle"
    assert _two_equal(embedder, [_entry(3, "Habituelle")]) == "Nouvelle"  # 3 days ago is still in the window
    assert _two_equal(embedder, [_entry(4, "Habituelle")]) == "Habituelle"  # older: forgotten
    assert _two_equal(embedder, [_entry(0, "Habituelle")]) == "Habituelle"  # today's own entries are not "the past"
    assert _two_equal(embedder, [_entry(1, "Habituelle")], source_rotation_days=0) == "Habituelle"  # off


def test_A165_the_penalty_is_small_and_capped_so_a_much_better_article_still_wins(embedder):
    history = [_entry(d, "Habituelle") for d in (1, 2, 3)] + [_entry(1, "Habituelle")] * 3
    settings = Settings(max_articles=1, min_themes=1)
    a = _scored(make_article("Sujet alpha capital", theme="voyage", source="Habituelle"), 0.95)
    b = _scored(make_article("Sujet beta moyen", theme="art", source="Nouvelle"), 0.70)
    a.components["interest"], b.components["interest"] = 1.0, 0.0
    settings.weights["interest"] = 1.0  # a gap of 1.0 in interest: far above the capped penalty (0.15)
    chosen, _ = select([a, b], settings, embedder, history, DAY)
    assert chosen[0] is a
    s = _settings()
    assert (s.source_rotation_days, s.source_rotation_penalty, s.source_rotation_cap) == (3, 0.05, 0.15)


def test_A165_replay_over_three_days_spreads_the_sources(embedder):
    """Same candidates three days running (three regional articles and three national ones, close scores): without
    rotation the same source wins every day, with it the sources alternate."""
    def day_pick(history, day, settings):
        pool = [_scored(make_article(f"Regional{n} sujet{n} mot{n}", theme="region_bfc", source="France 3 BFC"),
                        0.82 - 0.001 * n) for n in range(3)]
        pool += [_scored(make_article(f"National{n} thème{n} terme{n}x", theme="france", source=f"Presse {n}"),
                         0.815 - 0.001 * n) for n in range(3)]
        chosen, _ = select(pool, settings, embedder, history, day)
        return [a.source for a in chosen]

    def week(settings):
        history, picks = [], []
        for k in range(3):
            day = DAY - timedelta(days=2 - k)
            sources = day_pick(history, day, settings)
            picks.append(sources)
            history += [HistoryEntry(day, f"t{k}{s}", "france", f"https://e.org/{k}{s}", source=s) for s in sources]
        return Counter(s for p in picks for s in p)

    base = dict(max_articles=2, min_themes=1, max_per_theme=2, max_per_source=2)
    without = week(Settings(**base, source_rotation_days=0))
    with_rotation = week(Settings(**base))
    assert without["France 3 BFC"] == 6 and with_rotation["France 3 BFC"] < 6
    assert len(with_rotation) > len(without)


# --- A-166: wrong themes ------------------------------------------------------------------------------------------

def _classify(title, excerpt, source, feed_theme, embedder=None, settings=None):
    a = make_article(title, theme=feed_theme, source=source, excerpt=excerpt)
    _, weights = load_sources()
    classify_articles([a], settings or _settings(), embedder or LexiconEmbedder(), weights)
    return a


def test_A166_space_goes_to_sciences_never_to_computing():
    # 14 December: La Tribune (feed economie_finance) -> "informatique"
    a = _classify("Vol spatial habité : l’Agence spatiale européenne lance les grandes manœuvres",
                  "L'ESA prépare ses astronautes et sa fusée pour un vol spatial vers la station spatiale", "La Tribune",
                  "economie_finance")
    assert a.theme == "sciences_nature" and "informatique" not in a.themes


def test_A166_foreign_politics_stays_international_and_is_not_art_or_french():
    # 13 December: Puigdemont (France 24, feed international_geo) -> "art"; the Belgian crisis -> "france"
    a = _classify("Carles Puigdemont : « Il incarne, pour une partie de l'indépendantisme, une forme de héros »",
                  "De retour d'un exil de neuf ans, l'indépendantiste catalan a appelé à relancer le mouvement séparatiste "
                  "devant le Parlement régional à Barcelone.", "France 24", "international_geo")
    assert a.theme == "international_geo"
    b = _classify("Belgique : le Premier ministre démissionne, faute d'accord sur le budget",
                  "Le gouvernement belge est tombé après la démission du Premier ministre", "France 24", "international_geo")
    assert b.theme == "international_geo"


def test_A166_art_and_computing_need_their_own_words_outside_their_own_feeds():
    themes = yaml.safe_load((CONFIG_DIR / "themes.yaml").read_text(encoding="utf-8"))
    for t in ("art", "informatique"):
        assert themes[t]["obligatoire"] is True and themes[t]["mots_cles"]
    assert any("spatial" in k for k in themes["sciences_nature"]["mots_cles"])
    # an art feed keeps its theme without any keyword, a general feed with the keyword may reach it
    own = _classify("Une rétrospective attendue", "Rien de précis ici", "Beaux Arts", "art")
    assert own.theme == "art"
    expo = _classify("Une exposition consacrée au peintre", "Le musée présente ses tableaux", "La Croix", "france")
    assert expo.theme == "art"


class _Controlled:
    """Fake embedder: theme descriptions are axes, an article is a chosen mix of axes."""

    def __init__(self, descriptions, mix):
        self.axis = {text: i for i, texts in enumerate(descriptions.values()) for text in texts}
        self.names = list(descriptions)
        self.mix = mix

    def embed(self, texts):
        out = np.zeros((len(texts), len(self.names)), dtype=np.float32)
        for i, t in enumerate(texts):
            if t in self.axis:
                out[i, self.axis[t]] = 1.0
            else:
                for theme, v in self.mix.items():
                    out[i, self.names.index(theme)] = v
        return out


def test_A166_a_general_feed_only_hints_at_its_theme_but_needs_a_clear_lead_to_leave_it():
    from suzette.classify import _load_descriptions, _path
    settings = _settings()
    descriptions = _load_descriptions(str(_path("themes.yaml")))
    # 14 December: Harry Potter (France Inter, feed france) went to a subject theme on a 0.09 lead
    weak = _Controlled(descriptions, {"sciences_nature": 0.19, "france": 0.07})
    assert _classify("Une saga continue de fasciner", "Les enfants lisent encore", "France Inter", "france",
                     weak, settings).theme == "france"
    clear = _Controlled(descriptions, {"sciences_nature": 0.45, "france": 0.07})
    assert _classify("Une saga continue de fasciner", "Les enfants lisent encore", "France Inter", "france",
                     clear, settings).theme == "sciences_nature"


def test_A166_low_interest_topics_cover_beauty_contests_and_celebrities():
    topics = " ".join(_settings().low_interest_topics).lower()
    for word in ("miss france", "téléréalité", "people", "harry potter", "pannes informatiques"):
        assert word in topics, word


def test_A166_every_theme_has_at_least_three_active_feeds():
    feeds, _ = load_sources()
    per_theme = Counter(f.theme for f in feeds)
    poor = {t: n for t, n in per_theme.items() if n < 3}
    assert not poor, poor
    assert per_theme["moto"] >= 5 and per_theme["f1"] >= 5 and per_theme["economie_finance"] >= 6
    assert next(f.theme for f in feeds if f.name == "Le Monde Économie") == "economie_finance"
    assert len({f.name for f in feeds}) == len(feeds) and len({f.url for f in feeds}) == len(feeds)


# --- A-167: the portrait reaches the triage -----------------------------------------------------------------------

def test_A167_the_reader_portrait_is_given_to_the_triage_call(feeds_and_fetch, tmp_path):
    feeds, tw, fetch = feeds_and_fetch

    def weather(url, params, timeout):
        return {"daily": {"weather_code": [3], "temperature_2m_max": [8.0], "temperature_2m_min": [2.0],
                          "precipitation_sum": [0.0]}}

    portrait = "Je m'intéresse à la danse et à la mécanique ancienne, pas aux concours de beauté."
    llm = FakeLLM()
    deps = Deps(fetch=fetch, weather_fetch=weather, embedder=LexiconEmbedder(), llm=llm, synthesizer=FakeSynth(),
                now=lambda: NOW, page_fetch=lambda url, timeout: b"<html></html>", page_delay_s=0)
    run(date(2026, 12, 3), Settings(reader_portrait=portrait), deps, feeds, tw, tmp_path)
    triage = [p for p, (step, _) in zip(llm.prompts, llm.steps) if step == "tri"]
    assert len(triage) == 1 and "Portrait de la lectrice" in triage[0] and "concours de beauté" in triage[0]
    llm2 = FakeLLM()
    deps.llm = llm2
    run(date(2026, 12, 3), Settings(), deps, feeds, tw, tmp_path / "autre")
    assert all("Portrait de la lectrice" not in p for p in llm2.prompts)
