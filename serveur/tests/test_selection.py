import random

from conftest import make_article
from suzette.selection import select

THEMES = ["voyage", "france", "informatique", "f1", "art", "mode", "luxe", "innovation", "moto", "psychologie"]


def _scored(a, score, **comps):
    a.components = {"interest": 0.5, "novelty": 1.0, "importance": 0.5, "freshness": 0.5, "source": 0.7,
                    "rotation": 0.5, "redundancy": 0.0, **comps}
    a.score_raw = a.score = score
    return a


def test_edition_respects_limits(settings, embedder):
    rng = random.Random(7)
    cands = []
    for i in range(200):
        theme = THEMES[0] if i < 60 else rng.choice(THEMES)  # travel dominates the ranking
        s = 0.9 - 0.001 * i if theme == "voyage" else rng.uniform(0.2, 0.7)
        cands.append(_scored(make_article(f"sujet{i} mot{i}x{i}", theme=theme, source=f"S{i % 9}"), s))
    chosen, rejected = select(cands, settings, embedder)
    assert len(chosen) <= 6
    assert max(sum(a.theme == t for a in chosen) for t in THEMES) <= 2
    assert len({a.theme for a in chosen}) >= 3
    assert all(a.url and a.source for a in chosen)
    assert len(rejected) == 200 - len(chosen)


def test_redundancy_penalty(settings, embedder):
    a = _scored(make_article("Un train de nuit relie Paris à Berlin", theme="voyage"), 0.80)
    b = _scored(make_article("Night train links Paris Berlin", theme="france", lang="en"), 0.79)
    c = _scored(make_article("Les récifs coralliens se rétablissent", theme="art"), 0.60)
    settings.max_articles, settings.min_themes = 2, 2
    chosen, rejected = select([a, b, c], settings, embedder)
    assert chosen == [a, c]
    assert "trop proche" in rejected[0][1]
