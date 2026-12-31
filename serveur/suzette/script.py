"""AI requests (triage, dossiers, long summaries, journal script) and the template journal without AI."""
from __future__ import annotations

import json
import re
from datetime import date
from pathlib import Path

from .config import CONFIG_DIR
from .models import Article

# Journal of 10 o'clock (F32, F34): the audio is written by section, each with its own introduction and conclusion
DOSSIERS = 3
JOURNAL_SEGMENTS = [("intro", "Générique"), ("dossier_1", "Premier dossier"), ("dossier_2", "Deuxième dossier"),
                    ("dossier_3", "Troisième dossier"), ("en_bref", "En bref"), ("cloture", "Clôture")]
HOROSCOPE_SEGMENT = ("horoscope_semaine", "L'horoscope de la semaine")  # Sundays only (F47), before the closing


def journal_segments(sunday: bool = False) -> list[tuple[str, str]]:
    """Order of the journal's sections; on Sundays the weekly horoscope comes just before ``cloture``."""
    if not sunday:
        return list(JOURNAL_SEGMENTS)
    return [*JOURNAL_SEGMENTS[:-1], HOROSCOPE_SEGMENT, JOURNAL_SEGMENTS[-1]]
MONTHS = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre",
          "novembre", "décembre"]
WEEKDAYS = ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"]


def date_fr(day: date) -> str:
    return f"{WEEKDAYS[day.weekday()]} {day.day} {MONTHS[day.month - 1]} {day.year}"


def triage_prompt(candidates: list[Article], allowed_themes: list[str] | None = None,
                  low_interest: list[str] | None = None, *, portrait: str = "",
                  deep: list[str] | None = None) -> str:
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
            "(ex. « présidentielle 2027 »). "
            + (("Sujets qui n'intéressent pas la lectrice (note 0,15 au plus) : " + " ; ".join(low_interest) + ". ")
               if low_interest else "")
            + (("Sujets de fond que la lectrice veut davantage (note d'importance plus haute, à valeur égale) : "
                + " ; ".join(deep) + ". ") if deep else "")
            + (("Portrait de la lectrice (ses goûts et attentes, à respecter pour la note d'importance) : "
                + " ".join(portrait.split()) + ". ") if portrait and portrait.strip() else "")
            + "Réponds uniquement en JSON : {\"notes\": {\"<id>\": <note>}, "
            "\"themes\": {\"<id>\": \"<theme>\"}, \"etiquettes\": {\"<id>\": [\"<sujet suivi>\", \"<étiquette>\"]}}.\n"
            + json.dumps(items, ensure_ascii=False))


WORDS_PER_MINUTE = 150
TARGET_WORDS = 1300  # about 8.7 min: the journal lasts about 10 min
MAX_MINUTES = 10.0
MAX_WORDS = int(MAX_MINUTES * WORDS_PER_MINUTE)  # never more than 10 minutes
LINKS = ["Notre premier grand sujet de ce matin.", "Poursuivons, si vous le voulez bien, avec un deuxième sujet.",
         "Tournons-nous à présent vers un dernier grand dossier."]


def word_count(script: dict[str, str]) -> int:
    return sum(len(re.sub(r"</?en>", "", str(t), flags=re.IGNORECASE).split()) for t in script.values())


def estimated_minutes(words: int) -> float:
    """Spoken duration estimate at about 150 words per minute."""
    return words / WORDS_PER_MINUTE


def follow_up_phrase(a: Article) -> str:
    """"Nous vous en parlions le lundi 7 décembre." when the subject was already treated this month (F29)."""
    if not a.follow_up:
        return ""
    try:
        d = date.fromisoformat(a.follow_up["date"])
    except (KeyError, ValueError, TypeError):
        return ""
    return f"Nous vous en parlions le {WEEKDAYS[d.weekday()]} {d.day} {MONTHS[d.month - 1]}."


CONSIGNES_PATH = CONFIG_DIR / "consignes-radio.md"
DOSSIER_CONSIGNES_PATH = CONFIG_DIR / "consignes-dossier.md"
# Used only when the files cannot be read: the edition must never fail for that.
FALLBACK_CONSIGNES = (
    "Tu es le présentateur de The Suzette Time, journal radiophonique de la TSF des années 1930. Écris un texte très "
    "articulé, au vocabulaire soutenu et savant, fait pour être lu à voix haute, avec des connecteurs logiques "
    "(ainsi, en effet, dès lors, par conséquent, toutefois). Chaque rubrique commence par une introduction qui la "
    "relie à la précédente et finit par une conclusion. N'ajoute rien qui soit absent du texte fourni. "
    "Entoure de <en>…</en> les passages à prononcer à l'anglaise. Ne parle ni d'agenda ni de tâches. "
    "Réponds uniquement en JSON : {\"intro\": \"…\", \"dossier_1\": \"…\", \"dossier_2\": \"…\", "
    "\"dossier_3\": \"…\", \"en_bref\": [\"…\", \"…\"], \"cloture\": \"…\"}.")
FALLBACK_DOSSIER_CONSIGNES = (
    "Tu es journaliste. Écris un dossier neutre et fidèle, uniquement d'après les textes fournis (article, textes "
    "croisés, encyclopédie). Un dossier traite un seul sujet, celui du titre. On ne définit que les termes techniques "
    "ou spécialisés qu'une lectrice cultivée ne connaît pas, jamais les mots courants, les lieux, les personnes ou "
    "institutions connues ni « intelligence artificielle ». Une fiction n'est jamais présentée comme un fait. Réponds uniquement en JSON : "
    "{\"analyse\": {...}, \"long_summary\": {\"paragraphs\": [...], \"author\": \"\"}, \"notes_radio\": \"…\"}.")


def _read_consignes(path: Path, fallback: str) -> str:
    try:
        text = path.read_text(encoding="utf-8").strip()
    except OSError:
        return fallback
    if "\n---\n" in text:  # the part above the first rule is a note for the humans who edit the file
        text = text.split("\n---\n", 1)[1].strip()
    return text or fallback


def load_consignes(path: Path | None = None) -> str:
    """Instructions of the journal (config/consignes-radio.md), editable without touching the code."""
    return _read_consignes(path or CONSIGNES_PATH, FALLBACK_CONSIGNES)


def load_dossier_consignes(path: Path | None = None) -> str:
    """Instructions of the dossiers and written summaries (config/consignes-dossier.md)."""
    return _read_consignes(path or DOSSIER_CONSIGNES_PATH, FALLBACK_DOSSIER_CONSIGNES)


def portrait_block(portrait: str = "") -> str:
    """Reader portrait for the writing prompts: it guides tone and what is developed, and is never quoted on air."""
    portrait = " ".join((portrait or "").split())
    if not portrait:
        return ""
    return ("PORTRAIT DE LA LECTRICE (ses goûts et attentes : ils guident le ton et ce qu'on développe ; ne le cite "
            "jamais, ni à l'antenne ni dans les textes, et n'invente rien pour lui plaire) : " + portrait)


def _with_portrait(head: str, portrait: str) -> str:
    block = portrait_block(portrait)
    return f"{head.strip()}\n\n{block}" if block else head


def _data_block(head: str, data: dict) -> str:
    return f"{head.strip()}\n\n---\n\nDONNÉES DU JOUR (JSON) :\n{json.dumps(data, ensure_ascii=False)}"


def _item(a: Article, full_texts: dict[str, str], cross_texts: dict[str, list[dict]]) -> dict:
    item = {"id": a.id, "titre": a.title, "source": a.source, "theme": a.theme, "langue": a.lang,
            "payant": a.paywall, "extrait": a.excerpt[:400], "etiquettes": a.tags[:6]}
    if a.id in full_texts:
        item["texte"] = full_texts[a.id]
    if cross_texts.get(a.id):
        item["textes_croises"] = cross_texts[a.id]
    if a.follow_up:
        item["deja_traite"] = {"date": a.follow_up.get("date"), "titre": a.follow_up.get("title"),
                               "phrase": follow_up_phrase(a)}
    return item


def dossier_prompt(day: date, article: Article, rank: int, full_text: str | None = None,
                   cross: list[dict] | None = None, context: list[dict] | None = None, author: str = "",
                   consignes: str | None = None, portrait: str = "") -> str:
    """One Flash call per dossier: 5W + consequences + author analysis, the written long version and notes for the radio."""
    item = _item(article, {article.id: full_text} if full_text else {}, {article.id: cross} if cross else {})
    data = {"date": date_fr(day), "rang_du_dossier": rank, "article": item,
            "auteur_connu": author or None, "encyclopedie": context or []}
    head = consignes if consignes is not None else load_dossier_consignes()
    return _data_block(_with_portrait(head, portrait), data)


def summaries_prompt(day: date, articles: list[Article], full_texts: dict[str, str] | None = None,
                     cross_texts: dict[str, list[dict]] | None = None, consignes: str | None = None,
                     portrait: str = "") -> str:
    """One Flash-Lite call: the written long versions (several paragraphs) of the articles that are not dossiers."""
    full_texts, cross_texts = full_texts or {}, cross_texts or {}
    data = {"date": date_fr(day), "articles": [_item(a, full_texts, cross_texts) for a in articles]}
    head = consignes if consignes is not None else load_dossier_consignes()
    task = ("TÂCHE DE CET APPEL : écris, pour chaque article de `articles`, sa version longue écrite (`paragraphs`, "
            "2 à 4 paragraphes, neutre) uniquement d'après `texte`, `textes_croises` ou, à défaut, `extrait`. "
            "Ignore le format de réponse des dossiers. Réponds uniquement en JSON : {\"resumes\": {\"<id>\": "
            "{\"paragraphs\": [\"…\"], \"author\": \"auteur s'il est connu, sinon vide\"}}}.")
    return _data_block(_with_portrait(f"{head.strip()}\n\n{task}", portrait), data)


def journal_prompt(day: date, articles: list[Article], dossiers: dict[str, dict],
                   brief: dict[str, list[str]] | None = None, consignes: str | None = None,
                   portrait: str = "") -> str:
    """One Flash call writing all the audio of the journal. ``articles`` are in rank order (the first three are the
    dossiers, described by ``dossiers`` = {id: {"analyse", "notes_radio"}}); ``brief`` maps the other articles to their
    long-version paragraphs. No agenda, no tasks, no weather, no horoscope (they are not part of this text; the weekly horoscope has its own)."""
    brief = brief or {}
    dossier_items = []
    for rank, a in enumerate(articles[:DOSSIERS], 1):
        d = dossiers.get(a.id, {})
        dossier_items.append({"rang": rank, "id": a.id, "titre": a.title, "source": a.source, "theme": a.theme,
                              "extrait": a.excerpt[:300], "analyse": d.get("analyse"),
                              "notes_radio": d.get("notes_radio"), "deja_traite": follow_up_phrase(a) or None})
    bref_items = [{"id": a.id, "titre": a.title, "source": a.source, "theme": a.theme,
                   "texte": " ".join(brief.get(a.id, [])[:2]) or a.excerpt[:400],
                   "deja_traite": follow_up_phrase(a) or None} for a in articles[DOSSIERS:]]
    data = {"date": date_fr(day), "rubriques": [seg for seg, _ in JOURNAL_SEGMENTS], "mots_vises": TARGET_WORDS,
            "mots_maximum": MAX_WORDS, "dossiers": dossier_items, "en_bref": bref_items}
    head = consignes if consignes is not None else load_consignes()
    return _data_block(_with_portrait(head, portrait), data)


def _clean_paragraphs(value) -> list[str]:
    if isinstance(value, str):
        value = [p for p in re.split(r"\n\s*\n", value) if p.strip()]
    if not isinstance(value, list):
        return []
    return [" ".join(re.sub(r"</?en>", "", p, flags=re.IGNORECASE).split())
            for p in value if isinstance(p, str) and p.strip()]


def parse_long_version(value) -> dict | None:
    """{"paragraphs": [...], "author": ...} from a string, a list or such an object; None when empty. No <en> tags."""
    author = ""
    if isinstance(value, dict):
        author = value.get("author") if isinstance(value.get("author"), str) else ""
        value = value.get("paragraphs", value.get("text"))
    paragraphs = _clean_paragraphs(value)
    if not paragraphs:
        return None
    out: dict = {"paragraphs": paragraphs}
    if author.strip():
        out["author"] = " ".join(author.split())
    return out


def parse_dossier_answer(answer: dict) -> dict | None:
    """Keep {"analyse": dict, "long": {...} | None, "notes_radio": str}; None when the answer holds no usable text."""
    if not isinstance(answer, dict):
        return None
    long_version = parse_long_version(answer.get("long_summary"))
    notes = answer.get("notes_radio")
    if isinstance(notes, list):
        notes = " ".join(str(n) for n in notes)
    notes = notes.strip() if isinstance(notes, str) else ""
    if not long_version and not notes:
        return None
    analyse = answer.get("analyse") if isinstance(answer.get("analyse"), dict) else {}
    return {"analyse": analyse, "long": long_version, "notes_radio": notes}


def template_dossier(rank: int, article: Article, dossier: dict | None = None) -> str:
    """Deterministic text of one dossier without AI (or when the AI left it out): introduction, facts, conclusion."""
    paragraphs = ((dossier or {}).get("long") or article.long_summary or {}).get("paragraphs") or []
    body = " ".join(paragraphs[:2]) or article.excerpt or "L'article complet est à lire dans le journal."
    return " ".join(p for p in [LINKS[min(rank, 3) - 1], f"{article.title}. Selon {article.source}.",
                                follow_up_phrase(article), body, "Ainsi s'achève ce dossier."] if p)


def template_journal(day: date, articles: list[Article], dossiers: dict[str, dict] | None = None) -> dict[str, str]:
    """Deterministic journal without AI, built only from the data: intro, three dossiers, en bref, closing."""
    dossiers = dossiers or {}
    out = {"intro": f"Mesdames et messieurs, bonjour, ici The Suzette Time. Nous sommes le {date_fr(day)}. "
                    "Voici votre journal de dix heures, avec trois grands sujets, puis les autres nouvelles en bref."}
    for rank, a in enumerate(articles[:DOSSIERS], 1):
        out[f"dossier_{rank}"] = template_dossier(rank, a, dossiers.get(a.id))
    rest = articles[DOSSIERS:]
    if rest:
        bits = ["Et maintenant, les autres nouvelles, en bref."]
        for a in rest:
            first = ((a.long_summary or {}).get("paragraphs") or [a.excerpt])[0]
            bits.append(" ".join(f"{a.title}. Selon {a.source}. {follow_up_phrase(a)} {first}".split()))
        bits.append("Voilà pour les nouvelles en bref.")
        out["en_bref"] = " ".join(bits)
    out["cloture"] = "Voilà qui termine ce journal. Merci de votre écoute, et excellente journée."
    return out


def check_journal(ai: dict, articles: list[Article], template: dict[str, str]) -> tuple[dict[str, str], list[str]]:
    """Journal texts: the AI's, except for a dossier missing or empty in its answer (template text and an alert)."""
    ai = ai if isinstance(ai, dict) else {}
    texts = dict(template)
    alerts: list[str] = []
    for key in texts:
        value = ai.get(key)
        if isinstance(value, list):
            # "en_bref" is a list of briefs (11 December): one paragraph each, a long pause between two.
            value = "\n".join(v.strip() for v in value if isinstance(v, str) and v.strip())
        if isinstance(value, str) and value.strip():
            texts[key] = value.strip()
        elif key.startswith("dossier_"):
            alerts.append(f"Dossier absent ou vide dans la réponse de l'IA ({key}) : texte modèle utilisé")
    return texts, alerts


def fit_duration(texts: dict[str, str], max_words: int = MAX_WORDS) -> tuple[dict[str, str], bool]:
    """Cut the journal to ``max_words``, from the longest section: in the "en bref", the last whole brief (one per
    line); elsewhere the second-to-last sentence (the opening and the conclusion stay). A brief is never cut in the
    middle: on 11 December, cutting sentences dropped the Turner Prize and left the octopus brief without its
    opening. Returns (texts, was_cut)."""
    texts = dict(texts)
    cut = False
    while word_count(texts) > max_words:
        for key in sorted(texts, key=lambda k: len(texts[k].split()), reverse=True):
            if key == "en_bref":
                briefs = [b for b in texts[key].split("\n") if b.strip()]
                if len(briefs) >= 2:
                    texts[key] = "\n".join(briefs[:-1])
                    break
                continue
            sentences = re.split(r"(?<=[.!?…])\s+", texts[key].strip())
            if len(sentences) >= 3:
                del sentences[-2]
                texts[key] = " ".join(sentences)
                break
        else:
            break
        cut = True
    return texts, cut
