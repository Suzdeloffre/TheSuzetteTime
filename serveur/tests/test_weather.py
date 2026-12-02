import json

from conftest import FIXTURES
from suzette.weather import fetch_weather, parse_open_meteo
from datetime import date


def test_parses_open_meteo_response(settings):
    data = json.loads((FIXTURES / "open-meteo.json").read_text(encoding="utf-8"))
    w = parse_open_meteo(data, "Besançon")
    assert w == {"place": "Besançon", "summary_fr": "Pluie faible", "t_min": 2.0, "t_max": 8.5, "precip_mm": 3.2,
                 "weather_code": 61}
    seen = {}

    def fake(url, params, timeout):
        seen.update(params)
        return data

    assert fetch_weather(date(2026, 12, 3), settings, fake)["weather_code"] == 61
    assert seen["latitude"] == settings.weather["latitude"] and seen["start_date"] == "2026-12-03"
