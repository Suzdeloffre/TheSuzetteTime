"""AI requests (final triage, radio script + horoscope text) and the template script without AI."""
from __future__ import annotations

import json
import re
from datetime import date
from pathlib import Path

from .config import CONFIG_DIR
from .models import Article

SEGMENTS = [("intro", "Générique"), ("meteo", "La météo"), ("actualites", "Les nouvelles"),
            ("horoscope", "Les astres"), ("cloture", "Clôture")]
MONTHS = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre",
          "novembre", "décembre"]
WEEKDAYS = ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"]


def date_fr(day: date) -> str:
    return f"{WEEKDAYS[day.weekday()]} {day.day} {MONTHS[day.month - 1]} {day.year}"


def triage_prompt(candidates: list[Article], allowed_themes: list[str] | None = None) -> str:
    """One call for the shortlist: importance notes (unchanged key ``notes``), plus theme and labels per id (V2, F25/F26)."""
    allowed = list(allowed_themes) if allowed_themes else sorted({t for a in candidates for t in [a.theme, *a.themes]})
    items = [{"id": a.id, "titre": a.title, "extrait": a.excerpt[:160], "theme": a.theme, "source": a.source,
              "autres_sources": len(a.also_covered_by)} for a in candidates]
    return ("Tu aides une rédaction à classer des articles. Pour chaque article, donne une note d'importance "
            "entre 0 et 1 (portée de l'information pour un lecteur francophone curieux ; pour les sujets de fond, "
            "la valeur intrinsèque), le thème et des étiquettes. Le thème se choisit UNIQUEMENT dans cette liste : "
            + ", ".join(allowed) + ". Règle : le contenu d'abord (puis le titre, puis la source) ; "
            "region_bfc si l'article parle de la Bourgogne-Franche-Comté, quelle que soit la source ; un article d'un "
            "journal régional qui parle d'un autre pays relève de international_geo. Les étiquettes sont 2 à 5 mots-clés "
            "en minuscules (lieux, personnes, organisations), la première étant le sujet suivi, court "
            "(ex. « présidentielle 2027 »). Réponds uniquement en JSON : {\"notes\": {\"<id>\": <note>}, "
            "\"themes\": {\"<id>\": \"<theme>\"}, \"etiquettes\": {\"<id>\": [\"<sujet suivi>\", \"<étiquette>\"]}}.\n"
            + json.dumps(items, ensure_ascii=False))


WORDS_PER_MINUTE = 150
TRANSITIONS = ["Passons maintenant à un autre sujet.", "Poursuivons notre tour d'horizon.",
               "Restez à l'écoute, la suite de notre journal.", "Tournons-nous à présent vers un autre domaine.",
               "Et voici maintenant, chers auditeurs, une nouvelle d'un tout autre genre."]


def word_count(script: dict[str, str]) -> int:
    return sum(len(re.sub(r"</?en>", "", str(t), flags=re.IGNORECASE).split()) for t in script.values())


def estimated_minutes(words: int) -> float:
    """Spoken duration estimate at about 150 words per minute."""
    return words / WORDS_PER_MINUTE


CONSIGNES_PATH = CONFIG_DIR / "consignes-radio.md"
# Used only when config/consignes-radio.md cannot be read: the edition must never fail for that.
FALLBACK_CONSIGNES = (
    "Tu es la speakerine de The Suzette Time, journal radiophonique français de 1955. Écris un texte posé, "
    "fait pour être lu à voix haute, uniquement d'après les données fournies (n'ajoute rien qui soit absent du texte). "
    "Entoure de <en>…</en> les passages à prononcer à l'anglaise. Ne parle ni d'agenda ni de tâches. "
    "Réponds uniquement en JSON : {\"script\": {\"<rubrique>\": \"…\"}, \"horoscope\": {\"western\": \"…\", "
    "\"chinese\": \"…\"}, \"resumes\": {\"<id>\": \"…\"}}.")


def load_consignes(path: Path | None = None) -> str:
    """Instructions written in config/consignes-radio.md (editable without touching the code)."""
    try:
        text = (path or CONSIGNES_PATH).read_text(encoding="utf-8").strip()
    except OSError:
        return FALLBACK_CONSIGNES
    if "\n---\n" in text:  # the part above the first rule is a note for the humans who edit the file
        text = text.split("\n---\n", 1)[1].strip()
    return text or FALLBACK_CONSIGNES


def script_prompt(day: date, articles: list[Article], weather: dict | None, horoscope_facts: dict | None,
                  full_texts: dict[str, str] | None = None, cross_texts: dict[str, list[dict]] | None = None,
                  consignes: str | None = None) -> str:
    """The instructions file, then the day's data as JSON. Only selected articles (full text of free ones when
    known, free texts of the same subject for paywalled ones), weather and computed horoscope facts:
    no agenda, no tasks, no raw birth data."""
    full_texts, cross_texts = full_texts or {}, cross_texts or {}
    items = []
    for a in articles:
        item = {"id": a.id, "titre": a.title, "source": a.source, "theme": a.theme, "langue": a.lang,
                "payant": a.paywall, "extrait": a.excerpt[:400]}
        if a.id in full_texts:
            item["texte"] = full_texts[a.id]
        if cross_texts.get(a.id):
            item["textes_croises"] = cross_texts[a.id]
        items.append(item)
    data = {
        "date": date_fr(day),
        "rubriques": ["intro", "meteo", "actualites", "cloture"] + (["horoscope"] if horoscope_facts else []),
        "resumes_a_ecrire": [a.id for a in articles if a.paywall and cross_texts.get(a.id)],
        "articles": items,
        "meteo": weather,
        "horoscope_calcule": horoscope_facts,
    }
    head = consignes if consignes is not None else load_consignes()
    return f"{head.strip()}\n\n---\n\nDONNÉES DU JOUR (JSON) :\n{json.dumps(data, ensure_ascii=False)}"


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
    news = [f"À la une de ce journal, {len(articles)} sujets que nous vous présentons dans l'ordre."]
    for i, a in enumerate(articles, 1):
        if i > 1:
            news.append(TRANSITIONS[(i - 2) % len(TRANSITIONS)])
        news.append(f"Sujet numéro {i}. {a.title}. Selon {a.source}. {a.excerpt} "
                    "Pour le détail complet, nous vous renvoyons à l'article original.")
    out["actualites"] = " ".join(news)
    if has_horoscope and horoscope_text:
        out["horoscope"] = f"{horoscope_text['western']} {horoscope_text['chinese']} Divertissement, calculé d'après les astres."
    out["cloture"] = "Voilà qui termine ce journal. Merci de votre écoute, et excellente journée."
    return out
