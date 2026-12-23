"""Links with the past (F29) and reserve (F30)."""
from datetime import date, timedelta

from suzette.config import Settings
from suzette.history import HistoryEntry
from suzette.memory import add_to_reserve, link_follow_ups, load_reserve, save_reserve
from tests.conftest import make_article

DAY = date(2026, 12, 3)


def _s(**memory) -> Settings:
    """Settings with memory overrides (set as an attribute: works with or without the field in Settings)."""
    s = Settings()
    s.memory = memory
    return s


def _entry(days_ago, title, **kw):
    return HistoryEntry(DAY - timedelta(days=days_ago), title, "france", f"https://old.test/{title[:8]}{days_ago}",
                        **kw)


def test_A97_follow_up_links_same_subject_four_days_ago(embedder):
    a = make_article("Présidentielle 2027 candidats déclarent", theme="france")
    hist = [_entry(4, "Présidentielle 2027 sondage candidats"), _entry(2, "Train Paris Berlin")]
    assert link_follow_ups([a], hist, DAY, _s(follow_up_sim_low=0.4), embedder) == 1
    assert a.follow_up["date"] == "2026-11-29" and a.follow_up["title"].startswith("Présidentielle")
    assert set(a.follow_up) == {"date", "title", "url", "theme"}


def test_A97_no_link_beyond_30_days(embedder):
    a = make_article("Présidentielle 2027 candidats déclarent")
    hist = [_entry(31, "Présidentielle 2027 sondage candidats")]
    assert link_follow_ups([a], hist, DAY, _s(follow_up_sim_low=0.4), embedder) == 0
    assert getattr(a, "follow_up", None) is None


def test_A97_rerun_above_novelty_sim_high_is_not_linked(embedder):
    a = make_article("Présidentielle 2027 candidats déclarent")
    hist = [_entry(3, "Présidentielle 2027 candidats déclarent")]
    assert link_follow_ups([a], hist, DAY, _s(), embedder) == 0


def test_A97_a_label_alone_no_longer_links_and_most_recent_wins(embedder):
    # 23 December 2026: a common label (« climat », « intelligence artificielle ») is a theme, not a subject.
    a = make_article("Sujet sans rapport lexical")
    a.tags = ["Climat"]
    old, recent = _entry(10, "Alpha", tags=["climat"]), _entry(2, "Beta", tags=["climat"])
    assert link_follow_ups([a], [old, recent], DAY, _s(), embedder) == 0
    b = make_article("Procès Vincent Bolloré ouvert au Togo")
    old, recent = _entry(10, "Procès Vincent Bolloré prévu au Togo"), _entry(2, "Vincent Bolloré jugé, Togo ouvert")
    assert link_follow_ups([b], [old, recent], DAY, _s(), embedder) == 1
    assert b.follow_up["title"] == recent.title


def _rejected(title, score, hours_old=2.0, theme="voyage"):
    a = make_article(title, theme=theme, hours_old=hours_old)
    a.score = score
    return a


def test_A98_reserve_keeps_best_rejected_and_reloads_next_day(tmp_path):
    p, s = tmp_path / "reserve.json", _s(reserve_max=2)
    a1, a2, a3, low = _rejected("A", 0.9), _rejected("B", 0.8), _rejected("C", 0.7), _rejected("D", 0.1)
    a1.tags, a1.themes = ["x"], ["voyage"]
    a1.summary = {"text": "Résumé", "sources": ["S"]}
    save_reserve(p, [a3, low, a2, a1], DAY, s)
    got = load_reserve(p, DAY + timedelta(days=1), s, [])
    assert [a.title for a in got] == ["A", "B"]
    assert all(a.from_reserve for a in got)
    assert got[0].published_at == a1.published_at and got[0].summary == a1.summary
    assert got[0].tags == ["x"] and got[0].id == a1.id


def test_A98_reserve_expires_after_reserve_days(tmp_path):
    p, s = tmp_path / "reserve.json", _s(reserve_days=2)
    save_reserve(p, [_rejected("A", 0.9)], DAY, s)
    assert len(load_reserve(p, DAY + timedelta(days=2), s, [])) == 1
    assert load_reserve(p, DAY + timedelta(days=3), s, []) == []


def test_A98_reserve_respects_freshness_window(tmp_path):
    p, s = tmp_path / "reserve.json", _s()
    save_reserve(p, [_rejected("A", 0.9, hours_old=24 * 4.5)], DAY, s)  # news window is 5 days
    assert len(load_reserve(p, DAY, s, [])) == 1
    assert load_reserve(p, DAY + timedelta(days=1), s, []) == []


def test_A99_reserve_has_no_url_duplicate_with_collection_or_history(tmp_path):
    p, s = tmp_path / "reserve.json", _s()
    a, b = _rejected("A", 0.9), _rejected("B", 0.8)
    save_reserve(p, [a, b], DAY, s)
    collected = make_article("A bis", url=a.url)
    assert [x.title for x in load_reserve(p, DAY + timedelta(days=1), s, [collected])] == ["B"]
    hist = [HistoryEntry(DAY, "B", "voyage", b.url)]
    assert load_reserve(p, DAY + timedelta(days=1), s, [collected], hist) == []


def test_A99_reserve_merge_keeps_first_day_and_add_ignores_threshold(tmp_path):
    p, s = tmp_path / "reserve.json", _s(reserve_days=2)
    save_reserve(p, [_rejected("A", 0.9)], DAY, s)
    add_to_reserve(p, [_rejected("Remplacé", 0.2)], DAY + timedelta(days=1), s)
    save_reserve(p, [_rejected("A", 0.9)], DAY + timedelta(days=2), s)  # rejected again: stay not extended
    titles = [a.title for a in load_reserve(p, DAY + timedelta(days=3), s, [])]
    assert titles == ["Remplacé"]


def test_A100_missing_or_corrupt_reserve_is_empty(tmp_path):
    p = tmp_path / "reserve.json"
    assert load_reserve(p, DAY, Settings(), []) == []
    p.write_text("{pas du json", encoding="utf-8")
    assert load_reserve(p, DAY, Settings(), []) == []
