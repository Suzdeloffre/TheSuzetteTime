from datetime import date

from conftest import NOW, make_article
from suzette.history import HistoryEntry
from suzette.scoring import apply_llm_importance, rotation_bonus, score_articles

DAY = date(2026, 12, 3)


def test_theme_weight_raises_interest(settings, embedder):
    def scores(w):
        a, b = make_article("alpha", theme="voyage"), make_article("beta", theme="france")
        score_articles([a, b], {"voyage": w, "france": 0.5}, [], settings, embedder, NOW, DAY)
        return a, b
    a0, b0 = scores(0.4)
    a1, b1 = scores(0.9)
    assert a1.score_raw > a0.score_raw
    assert a1.components["interest"] > a0.components["interest"]
    assert b1.score_raw == b0.score_raw


def test_novelty_penalizes_already_covered(settings, embedder):
    hist = [HistoryEntry(date(2026, 12, 1), "Un train de nuit relie Paris à Berlin", "voyage")]
    old = make_article("Night train links Paris Berlin", lang="en")
    new = make_article("Les récifs coralliens se rétablissent", theme="sciences_nature")
    score_articles([old, new], {}, hist, settings, embedder, NOW, DAY)
    assert old.components["novelty"] < 0.2
    assert new.components["novelty"] == 1.0
    # an edition older than 7 days no longer counts
    far = [HistoryEntry(date(2026, 11, 20), "Un train de nuit relie Paris à Berlin", "voyage")]
    again = make_article("Night train links Paris Berlin", lang="en")
    score_articles([again], {}, far, settings, embedder, NOW, DAY)
    assert again.components["novelty"] == 1.0


def test_rotation_bonus_grows_then_caps(settings):
    def bonus(days):
        last = date.fromordinal(DAY.toordinal() - days)
        return rotation_bonus("voyage", [HistoryEntry(last, "x", "voyage")], DAY, settings)
    b1, b5, b30 = bonus(1), bonus(5), bonus(30)
    assert 0 < b1 < b5 < b30 == 1.0
    assert bonus(settings.rotation_cap_days) == bonus(60)
    assert rotation_bonus("jamais", [], DAY, settings) == 1.0


def test_llm_importance_refines_g(settings, embedder):
    a = make_article("alpha")
    score_articles([a], {}, [], settings, embedder, NOW, DAY)
    before = a.score_raw
    apply_llm_importance([a], {a.id: 1.0}, settings)
    assert a.llm_importance == 1.0 and a.score_raw > before
