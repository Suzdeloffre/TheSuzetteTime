"""A-90 to A-93: balance over 7 days (F27), relative importance, thumbs feedback (F28)."""
import json
import random
import re
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

from conftest import make_article
from suzette.balance import (BOTH, NO_EFFECT, REASONS, SOURCE_ONLY, BalanceState, adjusted_shares, balance_config,
                             balance_stats, family_of, load_feedback, source_bias)
from suzette.config import Settings, load_settings, load_sources
from suzette.generate import shortlist
from suzette.history import HistoryEntry
from suzette.report import build_report, render_markdown
from suzette.scoring import coverage, coverage_references, score_articles
from suzette.selection import select

DAY = date(2026, 12, 9)

# (theme, articles per day, range of similar titles): news themes are widely covered, deep themes are not
POOL = [("france", 40, (4, 10)), ("international_geo", 20, (3, 8)), ("voyage", 15, (1, 4)),
        ("economie_finance", 8, (2, 6)), ("informatique", 10, (2, 6)), ("environnement", 6, (1, 4)),
        ("sciences_nature", 6, (1, 2)), ("art", 4, (1, 2)), ("musique", 3, (1, 2)), ("danse", 2, (1, 2)),
        ("couture_crochet_broderie", 3, (1, 2)), ("architecture_design", 3, (1, 2)), ("mode", 3, (1, 3)),
        ("f1", 6, (2, 5)), ("moto", 3, (1, 3)), ("mecanique", 3, (1, 2)), ("region_bfc", 6, (1, 4)),
        ("innovation", 4, (1, 3)), ("psychologie", 2, (1, 2)), ("hotellerie_luxe", 4, (1, 3)),
        ("economie_alternative", 3, (1, 2)), ("luxe", 2, (1, 2)), ("verification_faits", 2, (1, 2))]
TARGETS = {"art_culture": 20, "science_innovation_ecology": 25, "economy": 15, "international": 10,
           "travel_lifestyle": 10, "motorsport_mechanics": 10, "french_politics": 5, "region_bfc": 5}


def simulate(settings, embedder, days=7, seed=3):
    """Weekly counts per family for ``days`` editions of 6 articles from an abundant, news-heavy pool."""
    rng = random.Random(seed)
    _, tw = load_sources()
    cfg = balance_config(settings)
    history, counts = [], {f: 0 for f in TARGETS}
    for d in range(days):
        day = DAY - timedelta(days=days - 1 - d)
        now = datetime(day.year, day.month, day.day, 5, tzinfo=timezone.utc)
        arts = []
        for theme, n, (lo, hi) in POOL:
            for i in range(n):
                a = make_article(f"{theme} d{d}n{i} mot{rng.randrange(10**6)} x{rng.randrange(10**6)}", theme=theme,
                                 source=f"S{theme}{i % 3}", hours_old=rng.uniform(1, 40))
                a.similar_titles = rng.randint(lo, hi)
                arts.append(a)
        score_articles(arts, tw, history, settings, embedder, now, day)
        chosen, _ = select(shortlist(arts, settings), settings, embedder, history, day)
        assert len(chosen) == 6
        for a in chosen:
            counts[family_of(a.theme, cfg)] += 1
            history.append(HistoryEntry(day, a.title, a.theme, a.url))
    return counts


def _gaps(counts):
    return {f: counts[f] - TARGETS[f] * 42 / 100 for f in TARGETS}


def test_A90_week_follows_target_shares(embedder):
    counts = simulate(load_settings(), embedder)
    assert sum(counts.values()) == 42
    gaps = _gaps(counts)
    print("avec équilibre", counts, {f: round(g, 1) for f, g in gaps.items()})
    assert all(abs(g) <= 2 for g in gaps.values()), (counts, gaps)


def test_A90_without_balance_news_families_dominate(embedder):
    counts = simulate(Settings(), embedder)  # old weights, balance weight 0
    gaps = _gaps(counts)
    print("sans équilibre", counts, {f: round(g, 1) for f, g in gaps.items()})
    assert max(abs(g) for g in gaps.values()) > 2


def test_A90_balance_component_is_dynamic(settings):
    state = BalanceState(settings, [], DAY)
    before = state.value("france")
    state.add("france")
    state.add("france")
    assert state.value("france") < before
    assert state.value("art") > state.value("france")
    assert state.value("theme_inconnu") < state.value("art")


def test_A90_history_window_is_six_days_before(settings):
    hist = [HistoryEntry(DAY - timedelta(days=6), "a", "france"), HistoryEntry(DAY - timedelta(days=7), "b", "france"),
            HistoryEntry(DAY, "c", "france")]
    assert BalanceState(settings, hist, DAY).counts["french_politics"] == 1


def test_A90_select_sets_balance_component(settings, embedder):
    arts = [make_article(f"alpha{i} beta{i}x", theme=t) for i, t in enumerate(["france", "art", "f1", "voyage"])]
    for a in arts:
        a.components = {"interest": .5, "novelty": 1, "importance": .5, "freshness": .5, "source": .7, "rotation": .5,
                        "redundancy": 0.0}
        a.score_raw = a.score = 0.5
    chosen, _ = select(arts, settings, embedder, [], DAY)
    assert all("balance" in a.components for a in chosen)


def test_A91_relative_importance_couture_twice_equals_politics_ten_times(settings):
    arts = []
    for i in range(10):
        a = make_article(f"p{i}", theme="france")
        a.similar_titles = 10 if i == 0 else 3
        arts.append(a)
        c = make_article(f"c{i}", theme="couture_crochet_broderie")
        c.similar_titles = 2 if i == 0 else 1
        arts.append(c)
    refs = coverage_references(arts, settings)
    top_politics, top_sewing = arts[0], arts[1]
    g_sewing = coverage(top_sewing, settings, refs[id(top_sewing)])
    g_politics = coverage(top_politics, settings, refs[id(top_politics)])
    assert g_sewing >= 0.9 and abs(g_politics - g_sewing) < 0.15
    # the absolute curve would give only 0.4 to the sewing article
    assert coverage(top_sewing, settings) < 0.5


def _votes(day, theme, vote, n, source="S"):
    return [{"article_id": f"{i}", "vote": vote, "date": day.isoformat(), "theme": theme, "source": source}
            for i in range(n)]


def test_A92_votes_move_shares_within_bounds(settings):
    base = adjusted_shares(settings, [], DAY)
    assert abs(sum(base.values()) - 100) < 1e-6 and base["art_culture"] == 20
    up = adjusted_shares(settings, _votes(DAY, "musique", 1, 2), DAY)
    assert up["art_culture"] > 20 and abs(sum(up.values()) - 100) < 1e-6
    # a flood of thumbs down never removes a family: at least half of the base share
    down = adjusted_shares(settings, _votes(DAY, "france", -1, 50), DAY)
    assert down["french_politics"] >= 2.5 - 1e-6 and abs(sum(down.values()) - 100) < 1e-6
    # a flood of thumbs up never exceeds twice the base share
    top = adjusted_shares(settings, _votes(DAY, "art", 1, 50), DAY)
    assert top["art_culture"] <= 40 + 1e-6 and abs(sum(top.values()) - 100) < 1e-6


def test_A92_old_votes_weigh_less(settings):
    recent = adjusted_shares(settings, _votes(DAY, "art", 1, 1), DAY)["art_culture"]
    old = adjusted_shares(settings, _votes(DAY - timedelta(days=60), "art", 1, 1), DAY)["art_culture"]
    assert 20 < old < recent


def test_A92_source_bias_is_small_and_capped(settings):
    votes = _votes(DAY, "art", 1, 20, source="Bonne source")
    good = BalanceState(settings, [], DAY, votes).value("art", "Bonne source")
    other = BalanceState(settings, [], DAY, votes).value("art", "Autre")
    assert 0 < good - other <= 0.10 + 1e-9 or good == 1.0


def test_A92_load_feedback_ignores_cancelled_and_broken(tmp_path):
    assert load_feedback(tmp_path / "absent.json") == []
    p = tmp_path / "retours.json"
    p.write_text(json.dumps({"votes": {"a": {"vote": 1, "theme": "art"}, "b": {"vote": 0}}}), encoding="utf-8")
    assert [v["vote"] for v in load_feedback(p)] == [1]
    p.write_text("pas du json", encoding="utf-8")
    assert load_feedback(p) == []


def test_A93_balance_stats_lists_every_family(settings):
    arts = [make_article("x", theme="art"), make_article("y", theme="france")]
    stats = balance_stats(settings, [HistoryEntry(DAY - timedelta(days=1), "z", "art")], arts, DAY)
    assert stats["total"] == 3 and set(stats["families"]) == set(TARGETS)
    assert stats["families"]["art_culture"]["count"] == 2 and stats["families"]["art_culture"]["target"] == 20


# --- reasons of the votes (docs/contrat-edition.md, "Raisons du vote") ------------------------------------

def _reasoned(reason, vote=-1, n=3, theme="voyage", source="The Guardian Travel"):
    return [{**v, "raison": reason} for v in _votes(DAY, theme, vote, n, source)]


def test_A322_reason_table_matches_the_contract():
    contract = (Path(__file__).parents[2] / "docs" / "contrat-edition.md").read_text(encoding="utf-8")
    rows = re.findall(r"^\| (👍|👎) \| `(\w+)` \| ([^|]+?) \| ([^|]+?) \|$", contract, re.M)
    table = {}
    for thumb, reason, label, effect in rows:
        kind = NO_EFFECT if effect.startswith("aucun") else SOURCE_ONLY if effect == "source seulement" else BOTH
        table[reason] = (1 if thumb == "👍" else -1, kind, label)
    assert table == REASONS


def test_A323_a_list_does_not_lower_travel_but_wrong_subject_does(settings):
    base = adjusted_shares(settings, [], DAY)["travel_lifestyle"]
    plain = adjusted_shares(settings, _votes(DAY, "voyage", -1, 3), DAY)
    assert adjusted_shares(settings, _reasoned("liste"), DAY)["travel_lifestyle"] == base
    assert adjusted_shares(settings, _reasoned("pas_mon_sujet"), DAY) == plain
    assert plain["travel_lifestyle"] < base
    for reason in ("bon_sujet", "interessant"):
        assert adjusted_shares(settings, _reasoned(reason, 1), DAY)["travel_lifestyle"] > base
    assert adjusted_shares(settings, _reasoned("complet", 1), DAY)["travel_lifestyle"] == base


def test_A324_each_effect_on_the_source(settings):
    cfg = balance_config(settings)
    plain = source_bias(_votes(DAY, "voyage", -1, 2, "G"), "G", DAY, cfg)
    assert plain < 0
    for reason, (vote, effect, _) in REASONS.items():
        votes = _reasoned(reason, vote, 2, source="G")
        bias = source_bias(votes, "G", DAY, cfg)
        assert bias == (0 if effect == NO_EFFECT else -vote * plain), reason
        if effect != BOTH:
            assert adjusted_shares(settings, votes, DAY) == adjusted_shares(settings, [], DAY), reason


def test_A325_votes_without_a_known_reason_act_as_before(settings):
    plain = adjusted_shares(settings, _votes(DAY, "voyage", -1, 3), DAY)
    for reason in (None, "", "inconnue", ["liste"]):
        assert adjusted_shares(settings, _reasoned(reason), DAY) == plain


def test_A326_report_counts_reasons_by_family_and_source(settings):
    votes = (_reasoned("liste", n=2) + _reasoned("deja_vu", n=1, theme="hotellerie_luxe", source="Autre")
             + _reasoned("complet", 1, 1, theme="art", source="Beaux-Arts") + _votes(DAY, "france", -1, 4))
    stats = balance_stats(settings, [], [], DAY, votes)
    assert stats["reasons"] == {
        "families": {"travel_lifestyle": {"liste": 2, "deja_vu": 1}, "art_culture": {"complet": 1}},
        "sources": {"The Guardian Travel": {"liste": 2}, "Autre": {"deja_vu": 1}, "Beaux-Arts": {"complet": 1}}}
    md = render_markdown(build_report(DAY, settings, {}, [], [], [], 0, 1.0, balance_stats=stats))
    assert "## Raisons des votes" in md
    assert "- Voyage et art de vivre : 👎 liste : 2, 👎 déjà vu : 1" in md
    assert "- Beaux-Arts : 👍 complet : 1" in md
    empty = balance_stats(settings, [], [], DAY, _votes(DAY, "art", 1, 1))
    assert "Raisons" not in render_markdown(build_report(DAY, settings, {}, [], [], [], 0, 1.0, balance_stats=empty))
