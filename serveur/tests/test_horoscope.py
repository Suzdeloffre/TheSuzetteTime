from datetime import date, datetime, time, timezone

import ephem
import yaml

from suzette import horoscope as h
from suzette.config import CONFIG_DIR

FICTIONAL = h.Birth(date(1990, 1, 15), time(10, 30), "Lieu fictif", 48.0, 2.0, "Europe/Paris")


def _reference_day_pillar(day: date) -> tuple[str, str]:
    """Independent computation: sexagenary day index from the Julian day number (0 = Jia-Zi)."""
    jdn = day.toordinal() + 1721425  # Julian day number at noon of the Gregorian date
    idx = (jdn + 49) % 60
    return h.GAN[idx % 10][1], h.ZHI[idx % 12][1]


def test_chinese_day_for_known_date():
    day = h.chinese_day(date(2000, 1, 1))  # Wu-Wu day (Horse, earth) in published calendars
    assert (day["stem"], day["branch"], day["animal"], day["element"]) == ("Wu", "Wu", "Cheval", "terre")
    for d in (date(2026, 12, 3), date(1990, 1, 15), date(2024, 2, 10)):
        assert (h.chinese_day(d)["stem"], h.chinese_day(d)["branch"]) == _reference_day_pillar(d)
    # Chinese year of birth: 15 January 1990 is still in the Snake year (new year on 27 January)
    assert h.chinese_birth(date(1990, 1, 15))["animal"] == "Serpent"
    assert h.chinese_birth(date(1990, 2, 15))["animal"] == "Cheval"


def test_animal_relations():
    assert h.animal_relation(0, 0) == "même animal"
    assert h.animal_relation(0, 1).startswith("harmonie")      # Rat-Buffle
    assert h.animal_relation(0, 4).startswith("harmonie")      # Rat-Dragon
    assert h.animal_relation(0, 6).startswith("opposition")    # Rat-Cheval


def test_transits_against_natal_chart():
    # Reference positions from Meeus, Astronomical Algorithms (examples 25.a and 47.a), tolerance 1 degree
    sun = h.planet_longitudes(datetime(1992, 10, 13, tzinfo=timezone.utc))["Soleil"]
    moon = h.planet_longitudes(datetime(1992, 4, 12, tzinfo=timezone.utc))["Lune"]
    assert abs(sun - 199.906) < 1 and abs(moon - 133.163) < 1
    # At sunrise the Sun sits on the ascendant
    obs = ephem.Observer()
    obs.lat, obs.lon, obs.pressure = "47.2378", "6.0241", 0
    obs.date = "2026/6/21 00:00"
    rise = obs.next_rising(ephem.Sun()).datetime().replace(tzinfo=timezone.utc)
    asc = h.ascendant(rise, 47.2378, 6.0241)
    assert abs(((asc - h.planet_longitudes(rise)["Soleil"] + 180) % 360) - 180) < 2
    # Transits for the fictional natal chart: on its birthday the Sun conjoins the natal Sun
    natal = h.natal_chart(FICTIONAL)
    assert h.sign_of(natal["Soleil"]) == "Capricorne"
    today = h.planet_longitudes(datetime(2026, 1, 15, 6, tzinfo=timezone.utc))
    found = h.find_transits(today, natal)
    assert any(t["transit"] == "Soleil" and t["natal"] == "Soleil" and t["aspect"] == "conjonction" and t["orb"] < 1
               for t in found)
    assert h.find_transits({"Mars": 10.0}, {"Soleil": 130.0}) == [
        {"transit": "Mars", "natal": "Soleil", "aspect": "trigone", "orb": 0.0}]


def test_disclaimer_and_omitted_without_birth_data(tmp_path):
    assert h.load_birth(tmp_path / "absent.yaml") is None
    assert h.build_section(None) is None
    facts = h.compute_facts(date(2026, 12, 3), FICTIONAL)
    section = h.build_section(facts, {"western": "w", "chinese": "c"})  # texts written by Gemini
    assert section["disclaimer"] == "Divertissement, rédigé par l'IA"
    assert h.build_section(facts)["disclaimer"] == "Divertissement, calculé d'après les astres"
    assert h.build_section(facts)["western"] and h.build_section(facts)["chinese"]
    assert "1990" not in str(facts) and "Lieu fictif" not in str(facts)  # no raw birth data in the facts


def test_example_birth_file_is_loadable_and_fictional():
    text = (CONFIG_DIR / "naissance.exemple.yaml").read_text(encoding="utf-8")
    assert "FICTIVE" in text
    path = CONFIG_DIR / "naissance.exemple.yaml"
    assert h.load_birth(path).place == yaml.safe_load(text)["place"]


def test_template_disclaimer_does_not_claim_ai():
    """Regression: without Gemini, the horoscope must not say it was written by the AI."""
    from suzette.horoscope import build_section, DISCLAIMER, DISCLAIMER_TEMPLATE
    facts = {"western": {"today_sun_sign": "Sagittaire", "today_moon_sign": "Taureau", "natal_sun_sign": "Lion",
                         "natal_moon_sign": "Bélier", "natal_ascendant_sign": "Vierge", "transits": []},
             "chinese": {"day": "Jia-Zi", "birth_animal": "Rat", "birth_element": "bois",
                         "animal_relation": "neutre", "element_relation": "neutre"}}
    assert build_section(facts)["disclaimer"] == DISCLAIMER_TEMPLATE
    assert build_section(facts, {"western": "w", "chinese": "c"})["disclaimer"] == DISCLAIMER


def test_birth_file_accepts_decimal_comma(tmp_path):
    """Regression: a latitude typed as 47,24 (French style) must load."""
    f = tmp_path / "naissance.yaml"
    f.write_text("date: 1990-01-15\ntime: \"10:30\"\nplace: Fictif\nlatitude: 47,24\nlongitude: 6.02\n", encoding="utf-8")
    b = h.load_birth(f)
    assert abs(b.latitude - 47.24) < 1e-9 and abs(b.longitude - 6.02) < 1e-9


def _week(start=date(2026, 12, 9)):
    from datetime import timedelta
    return [h.compute_facts(start + timedelta(days=i), FICTIONAL) for i in range(7)]


def test_A110_facts_differ_every_day_over_a_week():
    keys = []
    for f in _week():
        w = f["western"]
        keys.append((str(w["moon_aspects"]), w["moon_phase"]["name"], w["moon_natal_house"], w["life_domain"]))
    assert len(set(keys)) == 7
    assert len({f["western"]["today_moon_degree"] for f in _week()}) >= 6


def test_A111_moon_is_always_in_the_facts_and_domain_is_valid():
    for f in _week():
        w = f["western"]
        assert w["today_moon_sign"] and w["moon_phase"]["name"] in h.MOON_PHASES
        assert 1 <= w["moon_natal_house"] <= 12 and w["life_domain"] in h.DOMAINS
        assert all(a["transit"] == "Lune" and a["orb"] <= h.MOON_ORB_DEG for a in w["moon_aspects"])
        assert all(t["transit"] != "Lune" for t in w["transits"])
    assert any(f["western"]["moon_aspects"] for f in _week())
    assert "1990" not in str(_week()) and "Lieu fictif" not in str(_week())


def test_moon_phase_and_houses():
    assert h.moon_phase(10, 10)["name"] == "nouvelle lune"
    assert h.moon_phase(190, 10)["name"] == "pleine lune"
    assert h.moon_phase(100, 10)["name"] == "premier quartier"
    assert h.house_of(100.0, 90.0) == 1 and h.house_of(85.0, 90.0) == 12 and h.house_of(125.0, 90.0) == 2
