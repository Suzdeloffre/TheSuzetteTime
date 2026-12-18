"""F47: weekly horoscope (Sunday to Saturday), written once a week by one AI call, model text as fallback.

Only derived facts (computed by ``horoscope.py``) go to the AI, never the raw birth data.
"""
from __future__ import annotations

import json
import re
from datetime import date, timedelta
from pathlib import Path

from . import horoscope
from .config import CONFIG_DIR
from .script import WEEKDAYS

CONSIGNES_PATH = CONFIG_DIR / "consignes-horoscope-semaine.md"
FALLBACK_CONSIGNES = (
    "Tu es la speakerine d'une radio française des années 1930. Rédige la chronique astrologique de la semaine, "
    "nuancée, sans prédiction catégorique, d'après les seuls faits fournis. Réponds uniquement par un JSON : "
    "title, western, chinese, days (7 objets : date, mood, summary, watch)."
)
FOLDER = "horoscope-semaine"
MOODS = ("favorable", "neutre", "delicat")
DOMAINS = ("travail", "argent", "amour", "relations", "sante", "energie", "creativite", "voyage")
SEGMENT_ID = "horoscope_semaine"
SEGMENT_TITLE = "L'horoscope de la semaine"
TRANSITION = "Avant de nous quitter, un regard vers les astres pour la semaine qui s'ouvre."
_TAG = re.compile(r"</?\s*en\s*>", re.IGNORECASE)
# Life domains of ``horoscope.py`` -> domains of the contract.
DOMAIN_MAP = {"argent": "argent", "travail": "travail", "relations": "relations", "santé": "sante",
              "créativité": "creativite", "foyer": "relations"}
HARD = ("carré", "opposition")
SOFT = ("trigone", "sextile")


def is_sunday(day: date) -> bool:
    return day.weekday() == 6


def week_dates(week_start: date) -> list[date]:
    return [week_start + timedelta(days=i) for i in range(7)]


def load_consignes(path: Path | None = None) -> str:
    try:
        return (path or CONSIGNES_PATH).read_text(encoding="utf-8").strip()
    except OSError:
        return FALLBACK_CONSIGNES


def week_facts(week_start: date, birth: horoscope.Birth) -> list[dict]:
    """Computed facts of the seven days (transits against the natal chart, Chinese day, moon phase)."""
    return [horoscope.compute_facts(d, birth) for d in week_dates(week_start)]


def prompt(week_start: date, facts: list[dict], consignes: str | None = None) -> str:
    data = {"semaine_du": week_start.isoformat(), "jours": facts}
    head = consignes if consignes is not None else load_consignes()
    return head + "\n\n## Faits calculés de la semaine\n\n```json\n" + json.dumps(data, ensure_ascii=False, indent=1) + "\n```\n"


def _clean(value, paragraphs: bool = False) -> str:
    if not isinstance(value, str):
        return ""
    value = _TAG.sub("", value)
    if paragraphs:
        parts = [" ".join(p.split()) for p in re.split(r"\n\s*\n", value)]
        return "\n\n".join(p for p in parts if p)
    return " ".join(value.split())


def _watch(items) -> list[dict]:
    out = []
    for w in items if isinstance(items, list) else []:
        if not isinstance(w, dict) or w.get("domain") not in DOMAINS:
            continue
        text = _clean(w.get("text"))
        try:
            level = min(3, max(1, int(w.get("level", 1))))
        except (TypeError, ValueError):
            level = 1
        if text:
            out.append({"domain": w["domain"], "level": level, "text": text})
    return out[:3]


def parse_answer(answer, week_start: date) -> dict | None:
    """Validated content (title, chronicle, 7 days) or None when the answer cannot be used.

    Dates and weekdays come from the calendar, not from the AI; an unknown mood becomes ``neutre``."""
    if not isinstance(answer, dict):
        return None
    title, western = _clean(answer.get("title")), _clean(answer.get("western"), True)
    chinese = _clean(answer.get("chinese"), True)
    days = answer.get("days")
    if not (title and western and chinese) or not isinstance(days, list) or len(days) != 7:
        return None
    out_days = []
    for d, item in zip(week_dates(week_start), days):
        if not isinstance(item, dict):
            return None
        summary = _clean(item.get("summary"))
        if not summary:
            return None
        mood = item.get("mood") if item.get("mood") in MOODS else "neutre"
        out_days.append({"date": d.isoformat(), "weekday": WEEKDAYS[d.weekday()], "mood": mood,
                         "summary": summary, "watch": _watch(item.get("watch"))})
    return {"title": title, "chronicle": {"western": western, "chinese": chinese}, "days": out_days}


def _day_mood(facts: dict) -> str:
    aspects = (facts["western"].get("moon_aspects") or []) + (facts["western"].get("transits") or [])
    hard = sum(1 for a in aspects if a["aspect"] in HARD)
    soft = sum(1 for a in aspects if a["aspect"] in SOFT)
    if hard > soft:
        return "delicat"
    return "favorable" if soft > hard else "neutre"


def template_content(week_start: date, facts: list[dict]) -> dict:
    """Same content as the AI answer, computed from the facts alone."""
    days = []
    for d, f in zip(week_dates(week_start), facts):
        w, c = f["western"], f["chinese"]
        mood = _day_mood(f)
        domain = DOMAIN_MAP.get(w.get("life_domain", ""), "relations")
        summary = (f"Lune en {w['today_moon_sign']}, {w['moon_phase']['name']} ; "
                   f"jour du {c['day_animal']} de {c['day_element']}.")
        watch = [{"domain": domain, "level": 2 if mood == "delicat" else 1,
                  "text": f"Le domaine du jour est « {w.get('life_domain', 'relations')} » : avancez avec mesure."}]
        days.append({"date": d.isoformat(), "weekday": WEEKDAYS[d.weekday()], "mood": mood, "summary": summary,
                     "watch": watch})
    first = horoscope.template_texts(facts[0])
    notable = [f"{WEEKDAYS[d.weekday()].capitalize()}, {f['western']['today_moon_sign']} pour la Lune, "
               f"{f['western']['moon_phase']['name']}." for d, f in zip(week_dates(week_start), facts)]
    western = first["western"] + "\n\n" + " ".join(notable)
    chinese = " ".join(f"{WEEKDAYS[d.weekday()].capitalize()}, jour {f['chinese']['day_animal']} de "
                       f"{f['chinese']['day_element']} ({f['chinese']['animal_relation']})."
                       for d, f in zip(week_dates(week_start), facts))
    return {"title": "Les astres de la semaine", "chronicle": {"western": western, "chinese": chinese}, "days": days}


def spoken_text(content: dict, disclaimer: str) -> str:
    """Text read on the radio: transition, title, both chronicles, disclaimer."""
    c = content["chronicle"]
    return " ".join(f"{TRANSITION} {content['title']}. {c['western']} {c['chinese']} {disclaimer}.".split())


def build_document(week_start: date, content: dict, ai: bool, generated_at: str) -> dict:
    return {"week_start": week_start.isoformat(), "generated_at": generated_at, "title": content["title"],
            "chronicle": content["chronicle"], "days": content["days"], "audio": None,
            "disclaimer": horoscope.DISCLAIMER if ai else horoscope.DISCLAIMER_TEMPLATE, "ai": ai}


def path_of(week_start: date) -> str:
    return f"{FOLDER}/{week_start.isoformat()}.json"
