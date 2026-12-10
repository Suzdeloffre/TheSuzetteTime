"""F36, F37: wake-up texts (weather with advice, horoscope), one Gemini call, template fallback.

The agenda and the tasks never appear here: they stay on the phone. Birth data never appear either,
only the derived facts computed by ``horoscope.py``.
"""
from __future__ import annotations

import json
import re
from datetime import date, timedelta
from pathlib import Path

from . import horoscope
from .config import CONFIG_DIR

CONSIGNES_PATH = CONFIG_DIR / "consignes-reveil.md"
# Used only when config/consignes-reveil.md cannot be read: the wake-up must never fail for that.
FALLBACK_CONSIGNES = (
    "Tu es la speakerine d'une radio française des années 1930. Écris pour la voix, phrases courtes, vouvoiement. "
    "Réponds uniquement par un JSON avec les clés reveil_meteo (50 à 90 mots, conseil concret), "
    "reveil_horoscope (100 à 150 mots, ne répète pas les horoscopes de recent), western et chinese "
    "(2 à 3 phrases, sans balise)."
)
KEYS = ("reveil_meteo", "reveil_horoscope", "western", "chinese")
PLAIN_KEYS = ("western", "chinese")
KEEP_DAYS = 30
_TAG = re.compile(r"</?\s*en\s*>", re.IGNORECASE)


def load_consignes(path: Path | None = None) -> str:
    try:
        return (path or CONSIGNES_PATH).read_text(encoding="utf-8").strip()
    except OSError:
        return FALLBACK_CONSIGNES


def wake_prompt(day: date, weather: dict | None, facts: dict | None, recent: list[dict],
                consignes: str | None = None) -> str:
    """Instructions followed by the day's data as JSON (weather, derived horoscope facts, recent texts)."""
    data = {"date": day.isoformat(), "meteo": weather, "horoscope_calcule": facts, "recent": recent}
    head = consignes if consignes is not None else load_consignes()
    return head + "\n\n## Données du jour\n\n```json\n" + json.dumps(data, ensure_ascii=False, indent=1) + "\n```\n"


def parse_wake_answer(answer: dict) -> dict[str, str] | None:
    """Validated and cleaned texts, or None when the answer cannot be used."""
    if not isinstance(answer, dict):
        return None
    out: dict[str, str] = {}
    for key in KEYS:
        value = answer.get(key)
        if not isinstance(value, str):
            return None
        value = " ".join(value.split())
        if key in PLAIN_KEYS:
            value = " ".join(_TAG.sub("", value).split())
        if not value:
            return None
        out[key] = value
    return out


def _temperature(value: float) -> str:
    n = round(value)
    return f"moins {abs(n)}" if n < 0 else str(n)


def _weather_advice(weather: dict) -> str:
    t_min, t_max = weather.get("t_min"), weather.get("t_max")
    code = int(weather.get("weather_code", 0) or 0)
    precip = float(weather.get("precip_mm", 0) or 0)
    advice = []
    if 71 <= code <= 77 or code in (85, 86):
        advice.append("Prenez des chaussures qui tiennent sur la neige.")
    elif code >= 51 and code not in (71, 73, 75, 77) or precip >= 0.5:
        advice.append("N'oubliez pas votre parapluie.")
    if t_min is not None and t_min <= 1:
        advice.append("Prenez garde au givre sur les trottoirs.")
    if t_max is not None and t_max <= 8:
        advice.append("Couvrez-vous chaudement, avec un manteau, une écharpe et des gants.")
    elif t_max is not None and t_max >= 27:
        advice.append("Vêtez-vous légèrement et pensez à boire.")
    return " ".join(advice) or "Une tenue ordinaire suffira."


def template_wake(day: date, weather: dict | None, facts: dict | None) -> dict[str, str]:
    """Texts computed without AI, same keys as the AI answer."""
    if weather:
        place = weather.get("place") or "chez vous"
        meteo = (f"Voici le temps prévu à {place} : {str(weather.get('summary_fr', 'temps variable')).lower()}, "
                 f"avec des températures de {_temperature(weather['t_min'])} à {_temperature(weather['t_max'])} degrés. "
                 f"{_weather_advice(weather)}")
    else:
        meteo = "La météo n'est pas disponible ce matin. Jetez un coup d'œil par la fenêtre avant de sortir."
    if facts:
        texts = horoscope.template_texts(facts)
        w, c = facts["western"], facts["chinese"]
        parts = []
        if w.get("moon_aspects"):
            a = w["moon_aspects"][0]
            parts.append(f"Aujourd'hui, la Lune est en {a['aspect']} avec votre {a['natal']}.")
        elif w.get("transits"):
            a = w["transits"][0]
            parts.append(f"Aujourd'hui, {a['transit']} est en {a['aspect']} avec votre {a['natal']}.")
        if w.get("life_domain"):
            parts.append(f"Soyez attentive à votre vie en matière de {w['life_domain']}.")
        parts.append(f"La journée est placée sous le {c['day_animal']} de {c['day_element']}.")
        horo = " ".join(parts)
        western, chinese = texts["western"], texts["chinese"]
    else:
        horo = "Les astres restent muets ce matin."
        western = chinese = horo
    return {"reveil_meteo": meteo, "reveil_horoscope": horo, "western": western, "chinese": chinese}


def load_recent(path: Path, day: date, days: int = 7) -> list[dict]:
    """Horoscope texts of the ``days`` days before ``day``, most recent first."""
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(data, dict):
            return []
    except (OSError, ValueError):
        return []
    first = day - timedelta(days=days)
    out = []
    for key, texts in data.items():
        try:
            d = date.fromisoformat(key)
        except ValueError:
            continue
        if first <= d < day and isinstance(texts, dict):
            out.append({"date": key, **texts})
    return sorted(out, key=lambda x: x["date"], reverse=True)


def save_recent(path: Path, day: date, texts: dict) -> None:
    """Store the day's texts in horoscopes.json (ISO dates), keeping 30 days at most."""
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(data, dict):
            data = {}
    except (OSError, ValueError):
        data = {}
    data[day.isoformat()] = {k: texts[k] for k in ("reveil_horoscope", "western", "chinese") if k in texts}
    limit = (day - timedelta(days=KEEP_DAYS)).isoformat()
    data = {k: v for k, v in data.items() if k > limit}
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(dict(sorted(data.items())), ensure_ascii=False, indent=1), encoding="utf-8")
