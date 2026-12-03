"""Full text of free articles for the radio: no network, recorded HTML pages."""
from conftest import FIXTURES, make_article
from suzette.config import Settings
from suzette import fulltext

GOOD = (FIXTURES / "article-gratuit.html").read_bytes()
EMPTY = (FIXTURES / "article-vide.html").read_bytes()


def test_extract_text_keeps_article_and_drops_menu_and_footer():
    text = fulltext.extract_text(GOOD)
    assert "quais du Doubs" in text and "MENU_PIED_DE_PAGE" not in text and "Accueil" not in text


def test_extract_text_is_cut_near_limit_on_a_sentence():
    text = fulltext.extract_text(GOOD, limit=300)
    assert len(text) <= 301 and text.endswith((".", "…"))


def test_paywalled_articles_are_never_requested():
    free, paid = make_article("Libre", url="https://x.test/libre"), make_article("Payant", paywall=True,
                                                                                    url="https://x.test/payant")
    asked = []

    def fetch(url, timeout):
        asked.append(url)
        return GOOD

    texts, alerts = fulltext.fetch_full_texts([paid, free], Settings(), fetch, sleep=lambda s: None)
    assert asked == ["https://x.test/libre"] and list(texts) == [free.id] and alerts == []


def test_at_most_six_pages_with_delay_between_them():
    arts = [make_article(f"A{i}", url=f"https://x.test/{i}") for i in range(9)]
    pauses = []
    texts, _ = fulltext.fetch_full_texts(arts, Settings(), lambda u, t: GOOD, sleep=pauses.append, delay_s=1.5)
    assert len(texts) == fulltext.MAX_PAGES == 6 and pauses == [1.5] * 5


def test_failure_or_empty_page_falls_back_to_excerpt_with_alert():
    ok, bad, empty = (make_article(n, url=f"https://x.test/{n}", source=f"Src {n}") for n in ("ok", "bad", "empty"))

    def fetch(url, timeout):
        if url.endswith("bad"):
            raise TimeoutError("lent")
        return EMPTY if url.endswith("empty") else GOOD

    texts, alerts = fulltext.fetch_full_texts([ok, bad, empty], Settings(), fetch, sleep=lambda s: None)
    assert list(texts) == [ok.id]
    assert len(alerts) == 2 and all("extrait utilisé" in a for a in alerts)
