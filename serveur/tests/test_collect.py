from datetime import timedelta

from conftest import FIXTURES, NOW
from suzette.collect import collect, parse_feed
from suzette.config import Feed


def test_failing_feed_is_reported_not_fatal(settings):
    feeds = [Feed("Voyages", "u://ok", "fr", "voyage"), Feed("Cassé", "u://down", "fr", "voyage"),
             Feed("Vide", "u://empty", "fr", "voyage")]
    pages = {"u://ok": (FIXTURES / "rss-voyage.xml").read_bytes(), "u://empty": (FIXTURES / "rss-empty.xml").read_bytes()}

    def fetch(url, timeout):
        if url not in pages:
            raise TimeoutError("délai dépassé")
        return pages[url]

    articles, alerts, stats = collect(feeds, settings, NOW, fetch)
    assert len(articles) == 2
    assert any("Cassé" in a and "erreur" in a for a in alerts)
    assert any("Vide" in a and "vide" in a for a in alerts)
    assert stats["feeds_ok"] == 1


def test_time_windows_per_theme_kind(settings):
    news, _, _ = parse_feed((FIXTURES / "rss-voyage.xml").read_bytes(), Feed("V", "u", "fr", "voyage"), settings, NOW)
    assert {a.url for a in news} == {"https://example.org/v1", "https://example.org/v2"}  # 24 h only
    deep, _, _ = parse_feed((FIXTURES / "rss-science.xml").read_bytes(), Feed("N", "u", "en", "sciences_nature"),
                            settings, NOW)
    assert [a.url for a in deep] == ["https://example.org/s1"]  # 13 days old, inside 30 days
    same_as_news, _, _ = parse_feed((FIXTURES / "rss-science.xml").read_bytes(), Feed("N", "u", "en", "voyage"),
                                    settings, NOW)
    assert same_as_news == []
    assert settings.deep_themes == ["sciences_nature", "couture_crochet_broderie", "art", "psychologie"]


def test_html_is_stripped_from_excerpt(settings):
    items, _, _ = parse_feed((FIXTURES / "rss-voyage.xml").read_bytes(), Feed("V", "u", "fr", "voyage"), settings, NOW)
    assert items[0].excerpt == "La ligne rouvre trois fois par semaine."
