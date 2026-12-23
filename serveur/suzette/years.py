"""Guard on the years of the radio texts (F6): the year read is the real one.

The voice reads figures well (« 2026 » gives « deux mille vingt-six »): « 1926 » and « 1936 » were WRITTEN by the AI,
which plays a 1930s radio host (17, 21 and 23 December 2026). Two rules, applied before synthesis:
today's date (« mercredi 23 décembre … ») always carries today's year; a year of 1920-1949 absent from the source
texts and one century (or 90 years) away from the real one is put back.
"""
from __future__ import annotations

import re
from datetime import date

_UNITS = ["zéro", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "onze", "douze",
          "treize", "quatorze", "quinze", "seize", "dix-sept", "dix-huit", "dix-neuf"]
_TENS = {20: "vingt", 30: "trente", 40: "quarante", 50: "cinquante", 60: "soixante", 80: "quatre-vingt"}
_MONTHS = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre",
           "novembre", "décembre"]
_WEEKDAYS = ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"]


def number_words(n: int) -> str:
    """French words of 0..99."""
    if n < 20:
        return _UNITS[n]
    base = n // 10 * 10
    if base in (70, 90):
        base -= 10
    rest, stem = n - base, _TENS[base]
    if rest == 0:
        return stem + ("s" if base == 80 else "")
    link = " et " if rest in (1, 11) and base != 80 else "-"
    return f"{stem}{link}{_UNITS[rest]}"


def _key(words: str) -> str:
    return " ".join(words.casefold().replace("-", " ").split())


_BY_WORDS = {_key(number_words(n)): n for n in range(100)}
_TAIL = "|".join(r"[\s-]+".join(map(re.escape, k.split())) for k in sorted(_BY_WORDS, key=len, reverse=True))
_YEAR = (rf"(?:(?<![\d,.])(?:19|20)\d\d(?!\d|[,.]\d)|2100"
         rf"|\b(?:(?:mil(?:le)?[\s-]+neuf|dix[\s-]+neuf)[\s-]+cent|deux[\s-]+mille)(?:[\s-]+(?:{_TAIL}))?(?![\w-]))")
_YEAR_RE = re.compile(_YEAR, re.IGNORECASE)
_SEP = r"[\s-]+"


def _value(found: str) -> int:
    if found.isdigit():
        return int(found)
    words = _key(found)
    for head, base in (("mil neuf cent", 1900), ("mille neuf cent", 1900), ("dix neuf cent", 1900),
                       ("deux mille", 2000)):
        if words.startswith(head):
            return base + _BY_WORDS.get(words[len(head):].strip(), 0)
    raise ValueError(found)


def years_in(text: str) -> list[int]:
    """Years (1900-2100) written in a text, in figures or in words."""
    return [_value(m.group(0)) for m in _YEAR_RE.finditer(text)]


def fix_years(text: str, day: date, sources: str = "") -> str:
    """``text`` with the wrong years of the edition put right. ``sources``: the texts the AI wrote from."""
    words = ["premier"] if day.day == 1 else _key(number_words(day.day)).split()
    number = rf"(?:{day.day}(?:er)?|{_SEP.join(words)})"
    today = re.compile(rf"(\b{_WEEKDAYS[day.weekday()]}\s+{number}\s+{_MONTHS[day.month - 1]}\s+)({_YEAR})",
                       re.IGNORECASE)
    text = today.sub(lambda m: m.group(1) + (m.group(2) if _value(m.group(2)) == day.year else str(day.year)), text)
    known = set(years_in(sources))

    def put_back(m: re.Match) -> str:
        year = _value(m.group(0))
        if not 1920 <= year <= 1949 or year in known:
            return m.group(0)
        if year + 100 in known | {day.year}:
            return str(year + 100)
        return str(day.year) if year + 90 == day.year else m.group(0)

    return _YEAR_RE.sub(put_back, text)
