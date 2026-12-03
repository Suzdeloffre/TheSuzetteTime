"""A-77 to A-83: windows, gradual freshness, importance from similar titles, no repeats, fast grouping."""
from datetime import date, datetime, timedelta, timezone

import numpy as np

from conftest import NOW, LexiconEmbedder, make_article, make_rss
from suzette.collect import parse_feed
from suzette.config import Feed, Settings
from suzette.embed import CachedEmbedder
from suzette.filter import drop_already_broadcast, merge_duplicates, title_key
from suzette.history import HistoryEntry
from suzette.scoring import coverage, freshness, freshness_value, score_articles

DAY = date(2026, 12, 3)


def _age(theme, hours):
    return make_article("x", theme=theme, hours_old=hours)


# ---- A-78: windows -------------------------------------------------------------------------------------------

def test_A78_collection_windows_are_5_days_for_news_and_15_for_deep_themes():
    s = Settings()
    assert (s.news_window_days, s.deep_window_days) == (5, 15)

    def kept(theme, hours):
        feed = Feed("S", "https://f.test", "fr", theme)
        rss = make_rss([("Titre", "https://x.test/a", "Texte", NOW - timedelta(hours=hours))])
        return len(parse_feed(rss, feed, s, NOW)[0])

    assert kept("france", 4 * 24) == 1 and kept("france", 5 * 24 + 1) == 0
    assert kept("sciences_nature", 14 * 24) == 1 and kept("sciences_nature", 15 * 24 + 1) == 0


# ---- A-79: gradual freshness ---------------------------------------------------------------------------------

def test_A79_freshness_is_1_then_falls_gradually_to_0_at_the_end_of_the_window():
    s = Settings()
    news = [freshness(_age("france", h), s, NOW) for h in (1, 24, 48, 72, 96, 120, 130)]
    assert news[0] == news[1] == 1.0 and news[-1] == news[-2] == 0.0
    assert all(a > b for a, b in zip(news[1:-1], news[2:-1]))  # strictly decreasing, no step
    assert all(0.0 < v < 1.0 for v in news[2:5])
    deep = [freshness(_age("art", h), s, NOW) for h in (24, 48, 120, 200, 300, 360, 400)]
    assert deep[0] == deep[1] == 1.0 and deep[-1] == deep[-2] == 0.0
    assert all(a > b for a, b in zip(deep[1:-2], deep[2:-1]))
    assert 0.99 < freshness_value(25, 24, 120) and freshness_value(25, 24, 120, "linear") == 1 - 1 / 96


# ---- A-80: importance from the number of similar titles ----------------------------------------------------------

def test_A80_importance_grows_with_similar_titles_for_news_and_deep_themes():
    s = Settings()
    for theme in ("france", "art"):
        values = []
        for n in (1, 2, 3, 4, 5, 9):
            a = make_article("x", theme=theme)
            a.similar_titles = n
            values.append(coverage(a, s))
        assert [round(v, 6) for v in values] == [0.2, 0.4, 0.6, 0.8, 1.0, 1.0]


def test_A80_similar_titles_are_counted_over_all_sources_in_the_merge(embedder):
    arts = [make_article("Un train de nuit relie Paris à Berlin", source=f"S{i}") for i in range(3)]
    arts.append(make_article("Night train now links Paris and Berlin", source="Guardian", lang="en"))
    arts.append(make_article("Les récifs coralliens se rétablissent", source="Nature", theme="sciences_nature"))
    kept, _ = merge_duplicates(arts, Settings(), embedder)
    train = next(a for a in kept if a.theme == "voyage")
    reef = next(a for a in kept if a.theme == "sciences_nature")
    assert train.similar_titles == 4 and reef.similar_titles == 1
    assert coverage(train, Settings()) > coverage(reef, Settings())


def test_A80_an_old_much_covered_subject_can_beat_a_fresh_isolated_one(embedder):
    old, fresh = make_article("alpha", hours_old=96), make_article("beta", hours_old=1)
    old.similar_titles = 5
    score_articles([old, fresh], {}, [], Settings(), embedder, NOW, DAY)
    assert old.components["freshness"] < 0.2 and fresh.components["freshness"] == 1.0
    assert old.components["importance"] == 1.0 and fresh.components["importance"] == 0.2
    assert old.score_raw > fresh.score_raw


# ---- A-81: no repeats ----------------------------------------------------------------------------------------

def test_A81_same_url_or_very_close_subject_already_broadcast_is_dropped(embedder):
    history = [HistoryEntry(date(2026, 12, 1), "Un train de nuit relie Paris à Berlin", "voyage", "https://x.test/vu"),
               HistoryEntry(date(2026, 12, 3), "Autre sujet du jour", "france", "https://x.test/aujourdhui")]
    arts = [make_article("Titre neuf sur autre chose", url="https://x.test/vu"),            # same URL
            make_article("Night train links Paris Berlin", lang="en", url="https://x.test/n"),   # same subject
            make_article("Les récifs coralliens se rétablissent", theme="sciences_nature", url="https://x.test/r"),
            make_article("Titre neuf", url="https://x.test/aujourdhui")]  # today's own entry (re-run): kept
    kept, counts = drop_already_broadcast(arts, history, DAY, Settings(), embedder)
    assert [a.url for a in kept] == ["https://x.test/r", "https://x.test/aujourdhui"]
    assert counts == {"already_broadcast_url": 1, "already_broadcast_subject": 1}


# ---- A-82: grouping of identical titles before the embeddings --------------------------------------------------------

def test_A82_title_key_ignores_case_accents_punctuation_and_stop_words():
    assert title_key("Les Élections : le résultat !") == title_key("elections résultat") == "elections resultat"


class Spy(LexiconEmbedder):
    def __init__(self):
        self.texts = []

    def embed(self, texts):
        self.texts += list(texts)
        return super().embed(texts)


def test_A82_identical_titles_are_embedded_once_and_still_counted():
    arts = [make_article("Un train de nuit relie Paris à Berlin !", source=f"S{i}", url=f"https://x.test/{i}")
            for i in range(4)]
    arts.append(make_article("UN TRAIN de nuit relie Paris à Berlin", source="Autre", url="https://x.test/z"))
    arts.append(make_article("Les récifs coralliens se rétablissent", theme="sciences_nature", source="Nature"))
    spy = Spy()
    kept, removed = merge_duplicates(arts, Settings(), spy)
    assert len(spy.texts) == 3 or len(spy.texts) == 2  # one vector per distinct (normalised) title, not 6
    assert len(spy.texts) < len(arts)
    train = next(a for a in kept if a.theme == "voyage")
    assert train.similar_titles == 5 and len(train.duplicates) == 4 and len(removed) == 4
    assert len(train.also_covered_by) == 4


def test_A82_vectorised_grouping_matches_the_one_by_one_rule(embedder):
    arts = [make_article(t, source=f"S{i}") for i, t in enumerate(
        ["Un train de nuit relie Paris à Berlin", "Night train now links Paris and Berlin",
         "Le train de nuit relie Paris Berlin", "Les récifs coralliens se rétablissent", "Coral reefs recover",
         "Tout autre sujet sans rapport"])]
    kept, removed = merge_duplicates(arts, Settings(), embedder)
    vectors = embedder.embed([a.text for a in arts])
    expected_groups = len(arts) - len(removed)
    seeds = []
    for v in vectors:  # reference: compare each article with the first one of every group
        if not any(float(v @ s) >= Settings().duplicate_threshold for s in seeds):
            seeds.append(v)
    assert len(kept) == len(seeds) == expected_groups


def test_A82_embedding_cache_reuses_known_texts_and_keeps_only_used_ones(tmp_path):
    inner = Spy()
    path = tmp_path / "embeddings.npz"
    c1 = CachedEmbedder(inner, path, "m")
    v1 = c1.embed(["un", "deux"])
    c1.embed(["un"])
    c1.save()
    inner2 = Spy()
    c2 = CachedEmbedder(inner2, path, "m")
    v2 = c2.embed(["deux", "trois"])
    assert inner2.texts == ["trois"] and (c2.hits, c2.misses) == (1, 1)
    assert np.allclose(v2[0], v1[1], atol=1e-2)
    c2.save()
    c3 = CachedEmbedder(Spy(), path, "m")
    assert set(c3.cache) == {CachedEmbedder._key("deux"), CachedEmbedder._key("trois")}  # "un" was not used: dropped
    assert CachedEmbedder(Spy(), path, "autre-modele").cache == {}
