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


MIN_SCRIPT_WORDS = 1200
WORDS_PER_MINUTE = 150
TRANSITIONS = ["Passons maintenant à un autre sujet.", "Poursuivons notre tour d'horizon.",
               "Restez à l'écoute, la suite de notre journal.", "Tournons-nous à présent vers un autre domaine.",
               "Et voici maintenant, chers auditeurs, une nouvelle d'un tout autre genre."]


def word_count(script: dict[str, str]) -> int:
    return sum(len(str(t).split()) for t in script.values())


def estimated_minutes(words: int) -> float:
    """Spoken duration estimate at about 150 words per minute."""
    return words / WORDS_PER_MINUTE


def script_prompt(day: date, articles: list[Article], weather: dict | None, horoscope_facts: dict | None) -> str:
    """Only selected articles, weather and computed horoscope facts: no agenda, no tasks, no raw birth data."""
    data = {
        "date": date_fr(day),
        "articles": [{"titre": a.title, "source": a.source, "theme": a.theme, "langue": a.lang,
                      "extrait": a.excerpt[:400]} for a in articles],
        "meteo": weather,
        "horoscope_calcule": horoscope_facts,
    }
    rubriques = ["intro", "meteo", "actualites", "cloture"] + (["horoscope"] if horoscope_facts else [])
    return (
        "Tu rédiges le script complet d'un journal radiophonique français des années 1950, intitulé The Suzette Time : "
        "ton posé, élégant, diction marquée, phrases bien construites mais faciles à dire à voix haute, "
        "sans listes ni symboles. Formules d'époque bienvenues (« Mesdames et messieurs, bonjour », « Et maintenant »).\n"
        f"LONGUEUR OBLIGATOIRE : le script total doit faire AU MOINS {MIN_SCRIPT_WORDS} mots et viser 1 800 à "
        "2 200 mots (10 à 15 minutes à 150 mots par minute). Un script plus court est un échec.\n"
        "Structure : \n"
        "- intro : accueil et annonce du programme, quelques phrases (80 mots environ) ;\n"
        "- meteo : la météo commentée avec élégance (ressenti, conseils vestimentaires), à partir des seules données ;\n"
        "- actualites : UN paragraphe de 120 à 200 mots par article, dans l'ordre fourni, en citant la source ; "
        "entre deux articles, une transition d'époque variée qui annonce la rubrique ou le sujet suivant "
        "(ne répète pas deux fois la même) ;\n"
        "- cloture : remerciements et au revoir d'époque."
        + ("\n- horoscope : environ 150 mots, divertissement, à partir des seules données calculées ; "
           "rédige aussi les deux textes courts « western » et « chinese » du champ horoscope." if horoscope_facts else "")
        + "\nRÈGLE ABSOLUE : pour chaque article, travaille UNIQUEMENT à partir du titre et de l'extrait fournis. "
          "N'invente aucun fait, chiffre, nom, citation ni contexte absent des données. Si l'extrait est court, "
          "dis-le avec élégance (« les détails nous manquent encore », « l'article complet est à lire chez la source ») "
          "et allonge par le ton et les transitions, jamais par des informations. "
          "Les articles en anglais sont présentés en français (traduis titre et propos). "
          "N'évoque ni agenda ni tâches (ils sont lus à part).\n"
        f"Rubriques à écrire : {', '.join(rubriques)}.\n"
        "Réponds uniquement en JSON : {\"script\": {\"<rubrique>\": \"<texte>\"}, "
        "\"horoscope\": {\"western\": \"...\", \"chinese\": \"...\"} (seulement si demandé)}.\n"
        + json.dumps(data, ensure_ascii=False))


def script_alerts(script: dict[str, str]) -> list[str]:
    """Report alert (in French) when the script is too short for a 10 to 15 minute broadcast."""
    words = word_count(script)
    if words < MIN_SCRIPT_WORDS:
        return [f"Script trop court : {words} mots (environ {estimated_minutes(words):.0f} min), "
                f"moins de {MIN_SCRIPT_WORDS} mots attendus pour 10 à 15 minutes."]
    return []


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
