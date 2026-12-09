import json
from datetime import date, time, timedelta

from suzette import horoscope as h
from suzette import wake

BIRTH = h.Birth(date(1990, 1, 15), time(10, 30), "Lieu fictif", 48.0, 2.0, "Europe/Paris")
DAY = date(2026, 12, 9)
WEATHER = {"place": "Besançon", "summary_fr": "Neige faible", "t_min": -3.0, "t_max": 5.0, "precip_mm": 2.0,
           "weather_code": 71}
GOOD = {"reveil_meteo": "m", "reveil_horoscope": "h", "western": "w", "chinese": "c"}


def test_A112_prompt_has_recent_and_no_birth_data():
    facts = h.compute_facts(DAY, BIRTH)
    recent = [{"date": "2026-12-08", "reveil_horoscope": "Formule déjà employée hier."}]
    p = wake.wake_prompt(DAY, WEATHER, facts, recent)
    assert "Formule déjà employée hier." in p and "reveil_horoscope" in p and "Besançon" in p
    for secret in ("1990", "10:30", "Lieu fictif"):
        assert secret not in p


def test_A113_parse_rejects_incomplete_and_strips_tags():
    assert wake.parse_wake_answer(GOOD) == GOOD
    assert wake.parse_wake_answer({k: v for k, v in GOOD.items() if k != "chinese"}) is None
    assert wake.parse_wake_answer({**GOOD, "western": "  "}) is None
    assert wake.parse_wake_answer({**GOOD, "reveil_meteo": 3}) is None
    assert wake.parse_wake_answer(None) is None
    out = wake.parse_wake_answer({**GOOD, "western": "Le <en>Moon</en> brille.", "reveil_horoscope": "Le <en>x</en>"})
    assert out["western"] == "Le Moon brille." and "<en>" in out["reveil_horoscope"]


def test_A113_template_is_complete_without_ai():
    t = wake.template_wake(DAY, WEATHER, h.compute_facts(DAY, BIRTH))
    assert set(t) == set(wake.KEYS) and all(t.values())
    assert "moins 3" in t["reveil_meteo"] and "givre" in t["reveil_meteo"] and "neige" in t["reveil_meteo"]
    assert "<en>" not in t["western"]
    none = wake.template_wake(DAY, None, None)
    assert set(none) == set(wake.KEYS) and all(none.values())


def test_A114_recent_keeps_30_days(tmp_path):
    f = tmp_path / "horoscopes.json"
    for i in range(40):
        wake.save_recent(f, DAY - timedelta(days=39 - i), {"reveil_horoscope": f"h{i}", "western": "w", "chinese": "c"})
    data = json.loads(f.read_text(encoding="utf-8"))
    assert len(data) <= 30 and DAY.isoformat() in data and (DAY - timedelta(days=39)).isoformat() not in data
    recent = wake.load_recent(f, DAY + timedelta(days=1))
    assert len(recent) == 7 and recent[0]["date"] == DAY.isoformat()
    assert wake.load_recent(tmp_path / "absent.json", DAY) == []
