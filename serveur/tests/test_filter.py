from conftest import make_article
from suzette.filter import filter_sources, merge_duplicates


def test_disabled_and_blacklisted_sources_excluded(settings):
    settings.disabled_sources = ["Désactivée"]
    settings.blacklist_sources = ["Noire"]
    settings.blacklist_domains = ["spam.example"]
    arts = [make_article("a", source="Désactivée"), make_article("b", source="Noire"),
            make_article("c", source="Bonne", url="https://www.spam.example/x"),
            make_article("d", source="Bonne")]
    kept, counts = filter_sources(arts, settings)
    assert [a.title for a in kept] == ["d"]
    assert counts == {"disabled": 1, "blacklisted": 2}


def test_hidden_source_excluded(settings):
    settings.blacklist_sources = ["Source masquée"]
    kept, counts = filter_sources([make_article("x", source="Source masquée"), make_article("y")], settings)
    assert [a.title for a in kept] == ["y"]


def test_duplicates_merged_across_sources(settings, embedder):
    arts = [make_article("Un train de nuit relie Paris à Berlin", source="Le Figaro Voyages"),
            make_article("Night train now links Paris and Berlin", source="Guardian", lang="en"),
            make_article("Le train de nuit relie Paris Berlin", source="Air Journal"),
            make_article("Les récifs coralliens se rétablissent", source="Nature", theme="sciences_nature")]
    settings.source_reliability = {"Le Figaro Voyages": 0.9}
    kept, removed = merge_duplicates(arts, settings, embedder)
    assert len(kept) == 2 and len(removed) == 2
    main = next(a for a in kept if a.theme == "voyage")
    assert main.source == "Le Figaro Voyages"
    assert main.also_covered_by == ["Air Journal", "Guardian"]


def test_feed_reliability_from_sources_yaml_overridden_by_settings(tmp_path):
    from suzette.config import Settings, load_sources, with_feed_reliability
    y = tmp_path / "sources.yaml"
    y.write_text('themes:\n  t: {weight: 0.5, feeds: [\n'
                 '    {name: A, url: "https://a", reliability: 0.95},\n'
                 '    {name: B, url: "https://b", reliability: 0.6},\n'
                 '    {name: C, url: "https://c"}]}\n', encoding="utf-8")
    feeds, _ = load_sources(y)
    s = with_feed_reliability(Settings(source_reliability={"B": 0.8}), feeds)
    assert s.source_reliability == {"A": 0.95, "B": 0.8}
