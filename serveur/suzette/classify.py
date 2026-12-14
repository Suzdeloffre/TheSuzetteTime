"""Theme by content and multiple labels (V2, lot A, F25 and F26).

Rule of the user: the CONTENT decides first, then the title, then the source.
- Places of Bourgogne-Franche-Comté are found deterministically (config/lieux_bfc.yaml).
- Other themes come from the similarity between the article and short descriptions (config/themes.yaml);
  the theme of the feed keeps a bonus and is left only when another theme wins clearly.
- An article is never dropped here, only relabelled.
Labels (secondary themes, places, countries, people, organisations, followed subject) serve sorting and links, not display.
"""
from __future__ import annotations

import re
import unicodedata
from functools import lru_cache
from pathlib import Path
from typing import Any

import numpy as np
import yaml

from .config import CONFIG_DIR, Settings
from .embed import Embedder
from .models import Article

BFC = "region_bfc"
INTERNATIONAL = "international_geo"
FRANCE = "france"
GEOGRAPHIC_THEMES = {BFC, FRANCE, INTERNATIONAL}  # say where, not what (general feeds)

# Defaults of the ``classification`` block of reglages.yaml (every key is optional there).
DEFAULTS: dict[str, Any] = {
    "feed_bonus": 0.04,          # a priori in favour of the theme of the feed (added to its similarity)
    "switch_margin": 0.06,       # another theme must beat the feed theme (with bonus) by this much to replace it
    "min_similarity": 0.15,      # below this best similarity the content says nothing: keep the feed theme
    "secondary_threshold": 0.35,  # similarity from which a theme becomes a secondary theme
    "max_secondary": 2,
    "max_tags": 12,
    # Geography says WHERE, not WHAT: a feed outside these never becomes france / international_geo / region_bfc
    # by similarity or by the country rule (geography goes to secondary themes and tags). BFC places keep their rule.
    "general_feeds": [BFC, FRANCE, INTERNATIONAL],
    "thematic_margin": 0.15,     # margin needed to move a thematic feed to another subject theme
    # A general feed (france, international...) only hints at a theme: to leave it for a SUBJECT theme the content
    # must win by this margin (13-14 December: a Harry Potter article went to "sciences_nature" on a 0.09 lead)
    "general_subject_margin": 0.10,
    # Feeds whose theme is a news desk: foreign countries or other French places in the text reclassify them.
    "news_feeds": [BFC, FRANCE],
    # With a BFC place in the text, these feed themes become region_bfc; the others keep their theme and get it as secondary.
    "bfc_override_feeds": [BFC, FRANCE, INTERNATIONAL, "environnement", "economie_finance",
                           "economie_alternative", "sciences_nature", "verification_faits"],
    # Keywords of themes.yaml (mots_cles): each distinct keyword found adds this bonus to the theme's similarity,
    # up to keyword_max_hits keywords. A theme marked "obligatoire" is never chosen by the content without one.
    "keyword_bonus": 0.12,
    "keyword_max_hits": 2,
    "places_file": "lieux_bfc.yaml",
    "themes_file": "themes.yaml",
}

GEO_THEMES = {BFC, FRANCE, INTERNATIONAL}
LEADING_WORDS = {"mort", "pourquoi", "comment", "quand", "voici", "voila", "par", "follow", "investisseur", "chef", "pdg",
                 "patron", "president", "ministre", "selon", "apres", "avant", "avec", "sans", "sous", "vers", "chez",
                 "entre", "que", "qui", "quoi", "why", "how", "what", "when", "after", "before", "with", "from", "new",
                 "nouveau", "nouvelle", "exclusif", "video", "photos", "direct", "live", "breaking",
                 "le", "la", "les", "un", "une", "des", "the", "a", "an", "l", "d", "au", "aux", "du", "de", "en", "et",
                 "ce", "cette", "ces", "pour", "dans", "sur"}
MAX_RUN_WORDS = 5   # a longer run of capitalised words is a title fragment, not a name
MAX_TITLECASE_RUN = 4
CAP_WORD = r"[A-ZÉÈÀÂÊÎÔÛÇ][\w'’\-]*"
CAP_RUN = re.compile(rf"{CAP_WORD}(?:\s+(?:(?:de|du|des|la|le|van|von|of|d['’])\s*)?{CAP_WORD})+")
ACRONYM = re.compile(r"\b[A-Z][A-Z0-9]{2,}\b")


def norm(text: str) -> str:
    """Lowercase, no accents; hyphens and apostrophes become spaces; one space between words."""
    s = unicodedata.normalize("NFKD", text.lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    return " ".join(re.sub(r"[^\w]+", " ", s.replace("_", " ")).split())


def _opts(settings: Settings) -> dict[str, Any]:
    return {**DEFAULTS, **(settings.classification or {})}


def _path(name: str) -> Path:
    p = Path(name)
    return p if p.is_absolute() else CONFIG_DIR / p


def _pattern(terms: list[str]) -> re.Pattern | None:
    words = sorted({norm(t) for t in terms if norm(t)}, key=len, reverse=True)
    if not words:
        return None
    return re.compile(r"(?<!\w)(?:" + "|".join(re.escape(w) for w in words) + r")(?!\w)")


class Places:
    """Compiled content of lieux_bfc.yaml."""

    def __init__(self, data: dict[str, Any]):
        sure = data.get("sure") or data.get("sur") or {}
        self.sure = [t for group in sure.values() for t in group]
        self.weak = list(data.get("faibles") or [])
        self.exclusions = {norm(k): [norm(w) for w in v] for k, v in (data.get("exclusions") or {}).items()}
        other = data.get("autres_lieux_france") or {}
        self.other_france = [t for group in other.values() for t in group]
        self.countries = list(data.get("pays") or [])
        self.sure_re, self.weak_re = _pattern(self.sure), _pattern(self.weak)
        self.other_re, self.country_re = _pattern(self.other_france), _pattern(self.countries)

    def _found(self, pattern: re.Pattern | None, text: str) -> list[str]:
        if pattern is None:
            return []
        found = []
        for m in pattern.finditer(text):
            term = m.group(0)
            if any(x in text for x in self.exclusions.get(term, [])):
                continue
            if term not in found:
                found.append(term)
        return found

    def bfc(self, text: str) -> list[str]:
        """Places of the region found in ``text`` (normalised); weak terms only count next to a sure one."""
        sure = self._found(self.sure_re, text)
        if not sure:
            return []
        return sure + [w for w in self._found(self.weak_re, text) if w not in sure]

    def other_places(self, text: str) -> list[str]:
        return self._found(self.other_re, text)

    def foreign_countries(self, text: str) -> list[str]:
        return self._found(self.country_re, text)


@lru_cache(maxsize=4)
def _load_places(path: str) -> Places:
    try:
        return Places(yaml.safe_load(Path(path).read_text(encoding="utf-8")) or {})
    except OSError:
        return Places({})


@lru_cache(maxsize=4)
def _load_descriptions(path: str) -> dict[str, list[str]]:
    try:
        data = yaml.safe_load(Path(path).read_text(encoding="utf-8")) or {}
    except OSError:
        return {}
    return {t: [str(v) for k, v in d.items() if v and k not in KEYWORD_KEYS] for t, d in data.items() if isinstance(d, dict)}


KEYWORD_KEYS = {"mots_cles", "obligatoire"}


@lru_cache(maxsize=4)
def _load_keywords(path: str) -> dict[str, tuple[re.Pattern, bool]]:
    """themes.yaml: theme -> (pattern of its keywords, keyword required). Themes without keywords are absent.
    (Real case, 10 December 2026: the similarity model put a Houthi attack in "moto" and Nvidia's CEO pay in "f1".)"""
    try:
        data = yaml.safe_load(Path(path).read_text(encoding="utf-8")) or {}
    except OSError:
        return {}
    out = {}
    for t, d in data.items():
        if isinstance(d, dict) and (pattern := _pattern([str(w) for w in d.get("mots_cles") or []])):
            out[t] = (pattern, bool(d.get("obligatoire")))
    return out


def keyword_adjusted(sims: dict[str, float], text: str, keywords: dict[str, tuple[re.Pattern, bool]],
                     bonus: float, max_hits: int, keep: str = "") -> dict[str, float]:
    """Similarities corrected by the keywords found in ``text`` (normalised). A required theme without any of its
    keywords is removed: it can then be neither the main theme nor a secondary one. The feed's own theme (``keep``)
    is never removed: a motorcycle magazine needs no keyword to stay in "moto"."""
    out = dict(sims)
    for t, (pattern, required) in keywords.items():
        if t not in out:
            continue
        hits = len({m.group(0) for m in pattern.finditer(text)})
        if required and not hits and t != keep:
            del out[t]
        else:
            out[t] += bonus * min(hits, max_hits)
    return out


def _is_title_case(title: str) -> bool:
    """English-style title (every word capitalised): its capital letters carry no information."""
    words = [w for w in title.split() if len(w) > 3]
    return len(words) >= 4 and sum(w[0].isupper() for w in words) / len(words) >= 0.7


def extract_tags(a: Article, places: Places, bfc_found: list[str], max_tags: int) -> list[str]:
    """Places of the region, foreign countries, then runs of capitalised words (people, organisations), lowercase."""
    text = f"{a.title}. {a.excerpt}"
    tags: list[str] = []

    def add(tag: str) -> None:
        tag = " ".join(tag.lower().split()).strip(" -'’")
        if len(tag) > 2 and tag not in tags:
            tags.append(tag)

    for p in bfc_found:
        add(p)
    for c in places.foreign_countries(norm(text)):
        add(c)
    title_case = _is_title_case(a.title)
    for source, chunk in (("title", a.title), ("excerpt", a.excerpt)):
        for m in CAP_RUN.finditer(chunk):
            words = [re.sub(r"^[dDlL]['’]", "", w) for w in m.group(0).split()]
            while words and norm(words[0]) in LEADING_WORDS:
                words.pop(0)
            limit = MAX_TITLECASE_RUN if source == "title" and title_case else MAX_RUN_WORDS
            if 2 <= len(words) <= limit:
                add(" ".join(words))
    for m in ACRONYM.finditer(text):
        add(m.group(0))
    return tags[:max_tags]


def _theme_vectors(embedder: Embedder, descriptions: dict[str, list[str]]) -> tuple[list[str], list[tuple[int, int]], np.ndarray]:
    names = list(descriptions)
    texts, spans = [], []
    for n in names:
        spans.append((len(texts), len(texts) + len(descriptions[n])))
        texts.extend(descriptions[n])
    return names, spans, np.asarray(embedder.embed(texts)) if texts else np.zeros((0, 1))


def classify_articles(articles: list[Article], settings: Settings, embedder: Embedder,
                      theme_weights: dict[str, float]) -> dict[str, int]:
    """Fill ``theme`` (main), ``themes`` (main first, then secondary) and ``tags``; ``feed_theme`` stays as collected.

    Returns counters for the edition report. Nothing is dropped.
    """
    o = _opts(settings)
    places = _load_places(str(_path(o["places_file"])))
    descriptions = _load_descriptions(str(_path(o["themes_file"])))
    keywords = _load_keywords(str(_path(o["themes_file"])))
    known = set(theme_weights) | set(descriptions) | {a.feed_theme or a.theme for a in articles}
    descriptions = {t: d for t, d in descriptions.items() if t in known and d}
    stats = {"reclassified_to_bfc": 0, "reclassified_out_of_bfc": 0, "reclassified_other": 0,
             "kept": 0, "with_secondary_themes": 0}
    if not articles:
        return stats

    names, spans, theme_vecs = _theme_vectors(embedder, descriptions)
    missing = [i for i, a in enumerate(articles) if a.vector is None]
    fresh = np.asarray(embedder.embed([articles[i].text for i in missing])) if missing and names else None
    fresh_of = {i: fresh[k] for k, i in enumerate(missing)} if fresh is not None else {}

    for i, a in enumerate(articles):
        feed = a.feed_theme or a.theme
        text = norm(f"{a.title}. {a.excerpt}")
        bfc_found = places.bfc(text)
        sims: dict[str, float] = {}
        if names:
            vec = a.vector if a.vector is not None else fresh_of[i]
            raw = theme_vecs @ np.asarray(vec)
            sims = {n: float(raw[s:e].max()) for n, (s, e) in zip(names, spans)}
            sims = keyword_adjusted(sims, text, keywords, o["keyword_bonus"], o["keyword_max_hits"],
                                    keep=feed)

        main = feed
        if bfc_found and feed in o["bfc_override_feeds"]:
            main = BFC
        elif feed in o["news_feeds"] and not bfc_found and places.foreign_countries(text):
            main = INTERNATIONAL
        elif feed in o["news_feeds"] and not bfc_found and places.other_places(text):
            main = FRANCE
        elif sims:
            general = feed in o["general_feeds"]
            # A thematic feed keeps to subject themes: geography only goes to secondary themes and tags.
            scores = {t: s for t, s in sims.items() if (t != BFC or bfc_found) and (general or t not in GEO_THEMES)}
            best = max(scores, key=scores.get, default=feed)
            feed_score = sims.get(feed, 0.0) + o["feed_bonus"]
            if not general:
                margin = o["thematic_margin"]
            else:
                margin = o["switch_margin"] if best in GEO_THEMES else o["general_subject_margin"]
            if best != feed and scores[best] >= o["min_similarity"] and scores[best] > feed_score + margin:
                main = best

        # An international feed talking about foreign countries and no French place stays international: the
        # similarity must not turn a Belgian government crisis into French politics (A-166)
        if main == FRANCE and feed == INTERNATIONAL and not bfc_found and places.foreign_countries(text) \
                and not places.other_places(text):
            main = INTERNATIONAL

        secondary = [t for t, s in sorted(sims.items(), key=lambda kv: -kv[1])
                     if t != main and s >= o["secondary_threshold"] and (t != BFC or bfc_found)]
        if bfc_found and main != BFC and BFC not in secondary:
            secondary.insert(0, BFC)
        if main != INTERNATIONAL and INTERNATIONAL not in secondary and places.foreign_countries(text):
            secondary.insert(1 if secondary[:1] == [BFC] else 0, INTERNATIONAL)
        secondary = secondary[: o["max_secondary"]]

        a.theme = main
        a.themes = [main] + secondary
        a.tags = extract_tags(a, places, bfc_found, o["max_tags"])
        if secondary:
            stats["with_secondary_themes"] += 1
        if main == feed:
            stats["kept"] += 1
        elif main == BFC:
            stats["reclassified_to_bfc"] += 1
        elif feed == BFC:
            stats["reclassified_out_of_bfc"] += 1
        else:
            stats["reclassified_other"] += 1
    return stats


def _clean_label(label: Any) -> str:
    return " ".join(str(label).lower().split()).strip(" .,;:-'\"")[:60]


def apply_llm_labels(articles: list[Article], answer: dict, allowed_themes: list[str]) -> int:
    """Apply the AI's last word on the shortlist: ``answer["themes"][id]`` and ``answer["etiquettes"][id]``.

    An unknown theme is ignored, and so is a theme the content does not make plausible: the AI may only pick
    among the article's own themes (main, secondary, feed's), plus, for a general feed, the three geographic ones.
    (Real case, 9 December 2026: Flash-Lite answered "moto" for a Houthi attack and "f1" for grounded Airbus planes;
    the weekly balance then favoured those late families.) The first label is the followed subject (put first in
    ``tags``). Returns the number of articles changed.
    """
    if not isinstance(answer, dict):
        return 0
    themes = answer.get("themes") if isinstance(answer.get("themes"), dict) else {}
    labels = answer.get("etiquettes") if isinstance(answer.get("etiquettes"), dict) else {}
    allowed = set(allowed_themes)
    changed = 0
    for a in articles:
        touched = False
        theme = themes.get(a.id)
        plausible = {a.theme, a.feed_theme, *a.themes}
        if a.feed_theme in GEOGRAPHIC_THEMES:
            plausible |= GEOGRAPHIC_THEMES
        else:  # a thematic feed never leaves for a geographic theme (A-102), even on the AI's word
            plausible = {t for t in plausible if t not in GEOGRAPHIC_THEMES or t == a.theme}
        if isinstance(theme, str) and theme in allowed and theme in plausible and theme != a.theme:
            a.themes = [theme] + [t for t in a.themes if t not in (theme, a.theme)] + [a.theme]
            a.theme = theme
            touched = True
        raw = labels.get(a.id)
        if isinstance(raw, str):
            raw = [raw]
        if isinstance(raw, list):
            new = []
            for label in raw:
                c = _clean_label(label)
                if c and c not in new:
                    new.append(c)
            merged = new + [t for t in a.tags if t not in new]
            if merged != a.tags:
                a.tags = merged[:16]
                touched = True
        changed += touched
    return changed
