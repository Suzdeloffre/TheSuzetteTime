"""F22: computed horoscope data (Chinese day, planetary transits). Entertainment only.

Only derived facts (animal, element, signs, aspects) leave this module toward the AI, never the raw birth data.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from datetime import date, datetime, time, timezone
from pathlib import Path
from zoneinfo import ZoneInfo

import ephem
import yaml
from lunar_python import Solar

from .config import CONFIG_DIR

DISCLAIMER = "Divertissement, rédigé par l'IA"
# Used when Gemini is unavailable: the text is computed, not written by the AI.
DISCLAIMER_TEMPLATE = "Divertissement, calculé d'après les astres"

GAN = [("甲", "Jia", "bois", "yang"), ("乙", "Yi", "bois", "yin"), ("丙", "Bing", "feu", "yang"),
       ("丁", "Ding", "feu", "yin"), ("戊", "Wu", "terre", "yang"), ("己", "Ji", "terre", "yin"),
       ("庚", "Geng", "métal", "yang"), ("辛", "Xin", "métal", "yin"), ("壬", "Ren", "eau", "yang"),
       ("癸", "Gui", "eau", "yin")]
ZHI = [("子", "Zi", "Rat"), ("丑", "Chou", "Buffle"), ("寅", "Yin", "Tigre"), ("卯", "Mao", "Lapin"),
       ("辰", "Chen", "Dragon"), ("巳", "Si", "Serpent"), ("午", "Wu", "Cheval"), ("未", "Wei", "Chèvre"),
       ("申", "Shen", "Singe"), ("酉", "You", "Coq"), ("戌", "Xu", "Chien"), ("亥", "Hai", "Cochon")]
GENERATES = {"bois": "feu", "feu": "terre", "terre": "métal", "métal": "eau", "eau": "bois"}
CONTROLS = {"bois": "terre", "terre": "eau", "eau": "feu", "feu": "métal", "métal": "bois"}

SIGNS = ["Bélier", "Taureau", "Gémeaux", "Cancer", "Lion", "Vierge", "Balance", "Scorpion",
         "Sagittaire", "Capricorne", "Verseau", "Poissons"]
BODIES = {"Soleil": ephem.Sun, "Lune": ephem.Moon, "Mercure": ephem.Mercury, "Vénus": ephem.Venus,
          "Mars": ephem.Mars, "Jupiter": ephem.Jupiter, "Saturne": ephem.Saturn, "Uranus": ephem.Uranus,
          "Neptune": ephem.Neptune, "Pluton": ephem.Pluto}
NATAL_POINTS = ["Soleil", "Lune", "Mercure", "Vénus", "Mars", "Jupiter", "Saturne", "Ascendant"]
ASPECTS = {"conjonction": 0, "sextile": 60, "carré": 90, "trigone": 120, "opposition": 180}
ORB_DEG = 3.0
MOON_ORB_DEG = 6.0  # the Moon moves 13 degrees a day: a wider orb keeps its aspects in every day's facts
MOON_PHASES = ["nouvelle lune", "premier croissant", "premier quartier", "lune gibbeuse croissante", "pleine lune",
               "lune gibbeuse décroissante", "dernier quartier", "dernier croissant"]
# Life domain suggested by each planet and by each house (equal houses from the ascendant).
DOMAIN_BY_PLANET = {"Soleil": "santé", "Lune": "foyer", "Mercure": "travail", "Vénus": "relations",
                    "Mars": "santé", "Jupiter": "argent", "Saturne": "travail", "Uranus": "créativité",
                    "Neptune": "créativité", "Pluton": "argent", "Ascendant": "santé"}
DOMAIN_BY_HOUSE = {1: "santé", 2: "argent", 3: "relations", 4: "foyer", 5: "créativité", 6: "santé",
                   7: "relations", 8: "argent", 9: "créativité", 10: "travail", 11: "relations", 12: "foyer"}
DOMAINS = ["argent", "travail", "relations", "santé", "créativité", "foyer"]


@dataclass
class Birth:
    day: date
    time: time
    place: str
    latitude: float
    longitude: float
    timezone: str


def _coord(value) -> float:
    """Accept French decimal commas ("47,24") as well as dots."""
    return float(str(value).replace(",", ".").strip())


def load_birth(path: Path | None = None) -> Birth | None:
    """Read naissance.yaml; None when the file is missing (no horoscope section then)."""
    path = path or CONFIG_DIR / "naissance.yaml"
    if not path.exists():
        return None
    d = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    day = d["date"] if isinstance(d["date"], date) else date.fromisoformat(str(d["date"]))
    hh, mm = str(d.get("time", "12:00")).split(":")[:2]
    return Birth(day, time(int(hh), int(mm)), str(d.get("place", "")), _coord(d["latitude"]),
                 _coord(d["longitude"]), str(d.get("timezone", "Europe/Paris")))


# ---------- Chinese calendar ----------

def chinese_day(day: date) -> dict:
    lunar = Solar.fromYmd(day.year, day.month, day.day).getLunar()
    return _describe_pillar(lunar.getDayGan(), lunar.getDayZhi())


def _describe_pillar(gan: str, zhi: str) -> dict:
    g = next(x for x in GAN if x[0] == gan)
    z_index = next(i for i, x in enumerate(ZHI) if x[0] == zhi)
    z = ZHI[z_index]
    return {"stem": g[1], "branch": z[1], "animal": z[2], "element": g[2], "polarity": g[3],
            "branch_index": z_index, "label": f"{g[1]}-{z[1]}, {z[2]} de {g[2]}"}


def chinese_birth(birth_day: date) -> dict:
    """Animal and element of the Chinese year of birth (lunar year, not January 1st)."""
    lunar = Solar.fromYmd(birth_day.year, birth_day.month, birth_day.day).getLunar()
    return _describe_pillar(lunar.getYearGan(), lunar.getYearZhi())


def animal_relation(day_branch: int, birth_branch: int) -> str:
    diff = (day_branch - birth_branch) % 12
    if diff == 0:
        return "même animal"
    if (day_branch + birth_branch) % 12 == 1:
        return "harmonie (six harmonies)"
    if diff in (4, 8):
        return "harmonie (trio d'affinité)"
    if diff == 6:
        return "opposition (choc)"
    return "neutre"


def element_relation(day_el: str, birth_el: str) -> str:
    if day_el == birth_el:
        return "même élément"
    if GENERATES[day_el] == birth_el:
        return "l'élément du jour nourrit le vôtre"
    if GENERATES[birth_el] == day_el:
        return "votre élément nourrit celui du jour"
    if CONTROLS[day_el] == birth_el:
        return "l'élément du jour met le vôtre à l'épreuve"
    return "votre élément domine celui du jour"


# ---------- Western astrology ----------

def _ecliptic_lon(body, when: datetime) -> float:
    """Geocentric apparent tropical longitude (degrees) at the given UTC time."""
    ed = ephem.Date(when.astimezone(timezone.utc).replace(tzinfo=None))
    body.compute(ed, epoch=ed)
    return math.degrees(float(ephem.Ecliptic(body, epoch=ed).lon)) % 360


def planet_longitudes(when: datetime) -> dict[str, float]:
    return {name: _ecliptic_lon(cls(), when) for name, cls in BODIES.items()}


def ascendant(when: datetime, latitude: float, longitude: float) -> float:
    obs = ephem.Observer()
    obs.lat, obs.lon = str(latitude), str(longitude)
    obs.date = ephem.Date(when.astimezone(timezone.utc).replace(tzinfo=None))
    obs.pressure = 0
    ramc = float(obs.sidereal_time())
    t = (float(obs.date) - 36525.0) / 36525.0  # centuries since J2000.0 (ephem day 36525.0)
    eps = math.radians(23.4392911 - 0.0130042 * t)
    lat = math.radians(latitude)
    asc = math.atan2(math.cos(ramc), -(math.sin(ramc) * math.cos(eps) + math.tan(lat) * math.sin(eps)))
    return math.degrees(asc) % 360


def sign_of(longitude: float) -> str:
    return SIGNS[int(longitude // 30) % 12]


def birth_datetime(birth: Birth) -> datetime:
    return datetime.combine(birth.day, birth.time, tzinfo=ZoneInfo(birth.timezone))


def natal_chart(birth: Birth) -> dict[str, float]:
    when = birth_datetime(birth)
    chart = {k: v for k, v in planet_longitudes(when).items() if k in NATAL_POINTS}
    chart["Ascendant"] = ascendant(when, birth.latitude, birth.longitude)
    return chart


def find_transits(transit: dict[str, float], natal: dict[str, float], orb: float = ORB_DEG) -> list[dict]:
    """Aspects between today's planets and the natal points, tightest orb first."""
    found = []
    for t_name, t_lon in transit.items():
        for n_name, n_lon in natal.items():
            sep = abs(t_lon - n_lon) % 360
            sep = min(sep, 360 - sep)
            for asp, angle in ASPECTS.items():
                delta = abs(sep - angle)
                if delta <= orb:
                    found.append({"transit": t_name, "natal": n_name, "aspect": asp, "orb": round(delta, 2)})
    found.sort(key=lambda x: (x["orb"], x["transit"], x["natal"]))
    return found


def moon_phase(moon: float, sun: float) -> dict:
    """Phase name and lit fraction (percent) from the Moon-Sun elongation."""
    elong = (moon - sun) % 360
    return {"name": MOON_PHASES[int(((elong + 22.5) % 360) // 45)],
            "illumination_percent": round((1 - math.cos(math.radians(elong))) / 2 * 100)}


def house_of(longitude: float, ascendant_lon: float) -> int:
    """Equal houses: 30 degrees each, the first one starting on the ascendant."""
    return int(((longitude - ascendant_lon) % 360) // 30) + 1


def life_domain(moon_house: int, aspects: list[dict]) -> str:
    """Life domain of the day: the house crossed by the Moon, weighted with the tightest aspects."""
    score = {d: 0.0 for d in DOMAINS}
    score[DOMAIN_BY_HOUSE[moon_house]] += 1.5
    for a in aspects:
        limit = MOON_ORB_DEG if a["transit"] == "Lune" else ORB_DEG
        weight = 2.0 - a["orb"] / limit
        score[DOMAIN_BY_PLANET[a["transit"]]] += weight
        score[DOMAIN_BY_PLANET[a["natal"]]] += weight / 2
    return max(DOMAINS, key=lambda d: score[d])  # ties: first in DOMAINS order


def compute_facts(day: date, birth: Birth) -> dict:
    """Facts for the day, derived from the birth data (which are not included)."""
    noon = datetime.combine(day, time(6, 0), tzinfo=timezone.utc)
    today = planet_longitudes(noon)
    natal = natal_chart(birth)
    cday, cbirth = chinese_day(day), chinese_birth(birth.day)
    slow = find_transits({k: v for k, v in today.items() if k != "Lune"}, natal)[:6]
    moon_aspects = find_transits({"Lune": today["Lune"]}, natal, MOON_ORB_DEG)[:3]
    moon_house = house_of(today["Lune"], natal["Ascendant"])
    return {
        "date": day.isoformat(),
        "chinese": {
            "day": cday["label"], "day_animal": cday["animal"], "day_element": cday["element"],
            "birth_animal": cbirth["animal"], "birth_element": cbirth["element"],
            "animal_relation": animal_relation(cday["branch_index"], cbirth["branch_index"]),
            "element_relation": element_relation(cday["element"], cbirth["element"]),
        },
        "western": {
            "natal_sun_sign": sign_of(natal["Soleil"]), "natal_moon_sign": sign_of(natal["Lune"]),
            "natal_ascendant_sign": sign_of(natal["Ascendant"]),
            "today_sun_sign": sign_of(today["Soleil"]), "today_moon_sign": sign_of(today["Lune"]),
            "today_moon_degree": int(today["Lune"] % 30),
            "moon_phase": moon_phase(today["Lune"], today["Soleil"]),
            "moon_natal_house": moon_house,
            "moon_aspects": moon_aspects,
            "life_domain": life_domain(moon_house, moon_aspects + slow),
            "transits": slow,
        },
    }


def template_texts(facts: dict) -> dict[str, str]:
    """Plain text built from the facts, used when the AI is unavailable."""
    w, c = facts["western"], facts["chinese"]
    lines = [f"Le Soleil traverse le signe du {w['today_sun_sign']} et la Lune celui du {w['today_moon_sign']}. "
             f"Votre thème place le Soleil en {w['natal_sun_sign']}, la Lune en {w['natal_moon_sign']} "
             f"et l'ascendant en {w['natal_ascendant_sign']}."]
    if w.get("moon_phase"):
        lines.append(f"La Lune est en {w['moon_phase']['name']}.")
    for t in (w.get("moon_aspects") or [])[:1] + w["transits"][:2]:
        lines.append(f"{t['transit']} en {t['aspect']} avec votre {t['natal']} (écart {t['orb']:.1f} degré).")
    if w.get("life_domain"):
        lines.append(f"Domaine du jour : {w['life_domain']}.")
    western = " ".join(lines)
    chinese = (f"Jour {c['day']}. Votre animal de naissance est le {c['birth_animal']} de {c['birth_element']} : "
               f"relation avec l'animal du jour, {c['animal_relation']} ; {c['element_relation']}.")
    return {"western": western, "chinese": chinese}


def build_section(facts: dict | None, texts: dict[str, str] | None = None) -> dict | None:
    """The ``horoscope`` object of the contract; None without birth data."""
    if facts is None:
        return None
    disclaimer = DISCLAIMER if texts else DISCLAIMER_TEMPLATE
    texts = texts or template_texts(facts)
    return {"western": texts["western"], "chinese": texts["chinese"], "disclaimer": disclaimer}
