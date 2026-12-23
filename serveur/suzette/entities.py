"""Proper names of an article, to tell "the same subject" from "the same theme" (F29, no AI call).

A name is a run of capitalised words ("Ginette Kolinka" is ONE name), or an election or a budget with its year. Countries, continents, big cities and
media words are too common to identify a subject and never count; neither does a word also written in lower case
(headlines in Title Case) or a capital that only opens a sentence.
"""
from __future__ import annotations

import re
import unicodedata

_WORD_RE = re.compile(r"[^\W\d_]+(?:[-’'][^\W\d_]+)*|\d+|[.!?…:;,()«»\"“”—–|]")
_SENTENCE_END = set(".!?…:«\"“(—–|")
_LINKS = {"de", "du", "des", "le", "la", "of", "von", "van", "da", "di", "del"}  # inside a name: « Le Lac des Cygnes »

# Accent-free, lower case. Too common to identify a subject.
GENERIC = frozenset("""
france francais francaise french paris europe europeen europeenne european union etats unis united states american
americain americaine amerique america usa uk royaume uni britain british angleterre england chine china chinois
chinese russie russia russian russe inde india indian japon japan japanese japonais allemagne germany german italie
italy italian espagne spain ukraine afrique africa african asie asia canada bresil brazil london londres new york
washington bruxelles brussels bourgogne franche comte dijon besancon nord sud est ouest north south
monde world international national nationale internationale gouvernement government president presidente ministre
ministere ministry minister prime senat parlement assemblee etat state
ia ai intelligence artificielle artificial internet web tech
opera ballet theatre museum musee university universite institut institute centre center festival salon
noel christmas lundi mardi mercredi jeudi vendredi samedi dimanche monday tuesday wednesday thursday friday saturday
sunday janvier fevrier mars avril mai juin juillet aout septembre octobre novembre decembre january february march
april may june july august september october november december
replay direct video photos podcast exclusif interview briefing daily
monsieur madame saint sainte
""".split())

_DATED_RE = re.compile(r"\b(budget|presidentielle|legislatives|municipales|senatoriales|europeennes|regionales|midterms)"
                       r" (20\d\d)\b")

# Words that open a sentence or a headline with a capital without being a name.
STOP = frozenset("""
le la les l un une des du de d au aux ce cet cette ces son sa ses leur leurs notre votre nos vos mon ma mes
il elle ils elles on nous vous je tu y en et ou mais donc or ni car que qui quoi dont comment pourquoi quand
combien quel quelle quels quelles si dans sur sous avec sans pour par chez vers apres avant depuis pendant entre
contre selon voici voila plus moins tres tout toute tous toutes rien aucun face alors ainsi aussi encore deja
the a an of in on at to for from with without and or but how why what when who whose which where this that these
those its his her their our your my it he she they we you i is are was were be been as by after before over under
new first last best top more most no not all one two three
""".split())


def _plain(word: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", word.casefold()) if not unicodedata.combining(c))


def _root(word: str) -> str:
    """Plain word without elision or possessive: « l'Opéra » -> opera, "Vasseur's" -> vasseur."""
    w = re.sub(r"^(?:[ldnscjmt]|qu)[’']", "", _plain(word))
    w = re.sub(r"[’']s$", "", w)
    return w


def _runs(text: str) -> list[list[tuple[str, bool]]]:
    """Capitalised runs of one text: (plain word, True when the capital opens a sentence)."""
    runs: list[list[tuple[str, bool]]] = []
    current: list[tuple[str, bool]] = []
    start, links = True, 0
    for token in _WORD_RE.findall(text):
        if not token[0].isalnum():
            start = start or token in _SENTENCE_END
            if current:
                runs.append(current)
                current = []
            continue
        bare = re.sub(r"^(?:[LDldNnSsCcJjMmTt]|[Qq]u)[’']", "", token)
        if bare[:1].isupper():
            current.append((_root(token), start))
            links = 0
        elif current and token in _LINKS and links < 2:
            links += 1
        elif current:
            runs.append(current)
            current = []
        start = False
    if current:
        runs.append(current)
    return runs


def _too_common(word: str) -> bool:
    return len(word) <= 2 or word in STOP or all(part in GENERIC for part in word.split("-"))


def _names(texts: list[str], lowercase: set[str], inside: set[str]) -> list[set[str]]:
    """Names of one article, each a set of significant words. A lone capital opening a sentence counts only if
    that word is also capitalised inside a sentence (``inside``)."""
    out: list[set[str]] = []
    for text in texts:
        # « Présidentielle 2027 », « budget 2027 »: these words and a year name one precise subject
        out += [{f"{_plain(w)} {y}"} for w, y in _DATED_RE.findall(_plain(text))]
        for run in _runs(text):
            words = {w for w, opening in run
                     if not _too_common(w) and w not in lowercase and (not opening or len(run) > 1 or w in inside)}
            if words:
                out.append(words)
    return out


def _lowercase_words(*texts: str) -> set[str]:
    return {_root(t) for text in texts for t in _WORD_RE.findall(text) if t[:1].islower()}


def shared_names(a: list[str], b: list[str]) -> int:
    """Number of distinct proper names found in both articles. Each argument lists the texts of one article
    (title, then summary or excerpt)."""
    lower = _lowercase_words(*a, *b)
    inside = {w for text in [*a, *b] for run in _runs(text) for w, opening in run if not opening}
    other: set[str] = set().union(*_names(b, lower, inside))
    # names of ``a`` met in ``b``; names sharing a word are the same one (« Vincent Bolloré », « Bolloré »)
    found: list[set[str]] = []
    for name in _names(a, lower, inside):
        if name & other:
            for same in [f for f in found if f & name]:
                found.remove(same)
                name = name | same
            found.append(name)
    return len(found)
