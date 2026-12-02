"""AI requests (final triage, radio script + horoscope text) and the template script without AI."""
from __future__ import annotations

import json
from datetime import date

from .models import Article

SEGMENTS = [("intro", "Générique"), ("meteo", "La météo"), ("actualites", "Les nouvelles"),
            ("horoscope", "Les astres"), ("cloture", "Clôture")]
MONTHS = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre",
          "novembre", "décembre"]
WEEKDAYS = ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"]


def date_fr(day: date) -> str:
    return f"{WEEKDAYS[day.weekday()]} {day.day} {MONTHS[day.month - 1]} {day.year}"


def triage_prompt(candidates: list[Article]) -> str:
    items = [{"id": a.id, "titre": a.title, "extrait": a.excerpt[:160], "theme": a.theme, "source": a.source,
              "autres_sources": len(a.also_covered_by)} for a in candidates]
    return ("Tu aides une rédaction à classer des articles. Pour chaque article, donne une note d'importance "
            "entre 0 et 1 (portée de l'information pour un lecteur francophone curieux ; pour les sujets de fond, "
            "la valeur intrinsèque). Réponds uniquement en JSON : {\"notes\": {\"<id>\": <note>}}.\n"
            + json.dumps(items, ensure_ascii=False))


def script_prompt(day: date, articles: list[Article], weather: dict | None, horoscope_facts: dict | None) -> str:
    """Only selected articles, weather and computed horoscope facts: no agenda, no tasks, no raw birth data."""
    data = {
        "date": date_fr(day),
        "articles": [{"titre": a.title, "source": a.source, "theme": a.theme, "langue": a.lang,
                      "extrait": a.excerpt[:250]} for a in articles],
        "meteo": weather,
        "horoscope_calcule": horoscope_facts,
    }
    rubriques = ["intro", "meteo", "actualites", "cloture"] + (["horoscope"] if horoscope_facts else [])
    return (
        "Tu rédiges le script d'une émission de radio matinale française, ton chaleureux d'une radio des années 1950, "
        "The Suzette Time. N'utilise QUE les données ci-dessous, n'invente aucun fait, cite les sources. "
        "Traduis en français les articles anglais. Écris pour être lu à voix haute : phrases courtes, sans listes "
        "ni symboles. Durée visée : 10 à 15 minutes au total, soit 1 500 à 2 000 mots, dont les deux tiers "
        "pour les actualités. N'évoque ni agenda ni tâches (ils sont lus à part).\n"
        f"Rubriques à écrire : {', '.join(rubriques)}.\n"
        + ("Pour l'horoscope, rédige aussi deux textes courts de divertissement (occidental, chinois) à partir "
           "des seules données calculées.\n" if horoscope_facts else "")
        + "Réponds uniquement en JSON : {\"script\": {\"<rubrique>\": \"<texte>\"}, "
          "\"horoscope\": {\"western\": \"...\", \"chinese\": \"...\"} (seulement si demandé)}.\n"
        + json.dumps(data, ensure_ascii=False))


def template_script(day: date, articles: list[Article], weather: dict | None, has_horoscope: bool,
                    horoscope_text: dict | None = None) -> dict[str, str]:
    """Deterministic script without AI, built only from the data."""
    out = {"intro": f"Mesdames et messieurs, bonjour, ici The Suzette Time. Nous sommes le {date_fr(day)}. "
                    "Voici votre journal du matin."}
    if weather:
        out["meteo"] = (f"La météo à {weather['place']} : {weather['summary_fr'].lower()}. "
                        f"Minimum {weather['t_min']:.0f} degrés, maximum {weather['t_max']:.0f} degrés, "
                        f"précipitations {weather['precip_mm']:.1f} millimètre.")
    else:
        out["meteo"] = "La météo n'est pas disponible ce matin."
    news = [f"À la une, {len(articles)} sujets."]
    for i, a in enumerate(articles, 1):
        news.append(f"Numéro {i}. {a.title}. Selon {a.source}. {a.excerpt}")
    out["actualites"] = " ".join(news)
    if has_horoscope and horoscope_text:
        out["horoscope"] = f"{horoscope_text['western']} {horoscope_text['chinese']} Divertissement, calculé d'après les astres."
    out["cloture"] = "Voilà qui termine ce journal. Merci de votre écoute, et excellente journée."
    return out
