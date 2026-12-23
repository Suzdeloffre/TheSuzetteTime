"""Feedback of 23 December 2026: wrong « Nous vous en parlions », « 1926 » on the radio, pronunciation (A-236 to
A-250). Titles and excerpts are shortened from the real editions; similarities are those measured with the real model."""
from datetime import date, timedelta

import numpy as np
import pytest

from suzette import voice, years
from suzette.config import Settings
from suzette.entities import shared_names
from suzette.generate import Timer, _build_journal
from suzette.history import HistoryEntry
from suzette.memory import link_follow_ups
from suzette.script import load_consignes
from tests.conftest import FakeLLM, make_article

DAY = date(2026, 12, 23)


class _Fixed:
    """Embedder giving exactly the similarity ``sim`` between the article and the history entry."""

    def __init__(self, sim):
        self.sim = sim

    def embed(self, texts):
        if len(texts) == 1 and texts[0].startswith("NEW"):
            return np.array([[1.0, 0.0]], dtype=np.float32)
        return np.array([[self.sim, (1 - self.sim ** 2) ** 0.5]] * len(texts), dtype=np.float32)


def _linked(new, old, sim, tags=()):
    a = make_article("NEW", excerpt="")
    a.vector = np.array([1.0, 0.0], dtype=np.float32)
    a.title, a.excerpt = new
    a.tags = list(tags)
    entry = HistoryEntry(DAY - timedelta(days=5), old[0], "france", "https://old.test/x", tags=list(tags),
                         excerpt=old[1])
    return link_follow_ups([a], [entry], DAY, Settings(), _Fixed(sim)) == 1


FALSE_LINKS = [  # (new, old, measured similarity, common label)
    (("Au Brésil, la semaine de travail de cinq jours entre en vigueur", ""),
     ("Octopus species now living in plastic bottles in Brazil ocean pollution ‘warning’", ""), 0.09, "brésil"),
    (("The free Gemini Agent begins rolling out in Gemini app today", "Google rolls out Gemini Agent."),
     ("AI keeps stranding hikers in the wilderness: ‘Talk to a human’", ""), 0.30, "intelligence artificielle"),
    (("Aux États-Unis, bras de fer entre Donald Trump et le Congrès", ""),
     ("Google paie un milliard de dollars pour solder les poursuites sur l'IA", "Aux États-Unis, Google paie."),
     0.09, "etats unis"),
    (("« Le Lac des cygnes » par Rachel Beaujean pour le Ballet de l'Opéra de Bordeaux", ""),
     ("Opéra de Paris : Lalo, Ravel et Stravinsky magnifiés par le ballet", "Chorégraphie de Serge Lifar."),
     0.74, "ballet"),
    (("Cyberattaque contre la Commission de la carte de presse", "Les données de journalistes fuitent."),
     ("Le ministère de l'Economie de nouveau victime d'une cyberattaque", "La direction générale du Trésor."),
     0.60, "cyberattaque"),
    (("Les Canaries, nouvelle plateforme de tri migratoire", ""),
     ("Au large du Sénégal, un nouveau drame migratoire fait plus de 200 morts", ""), 0.65, "migration"),
]


@pytest.mark.parametrize("new, old, sim, tag", FALSE_LINKS)
def test_A236_same_theme_is_not_the_same_subject(new, old, sim, tag):
    assert not _linked(new, old, sim, [tag])


BOLLORE = (("La machine à cash des ports africains au cœur du procès Bolloré",
            "Vincent Bolloré est jugé pour corruption au Togo."),
           ("Pourquoi Vincent Bolloré est renvoyé devant le tribunal pour « corruption » au Togo", ""))
FERRARI = (("What Ferrari wants in its next team principal", "After Fred Vasseur's exit, Ferrari looks ahead."),
           ("Ferrari drivers react to Vasseur's exit", ""))
BUDGET = (("Abattement fiscal des retraités : les mesures du budget 2027 adopté vendredi", ""),
          ("Budget 2027 : combien manque-t-il pour arriver à un déficit de 5 % ?", ""))


@pytest.mark.parametrize("pair, sim", [(BOLLORE, 0.79), (FERRARI, 0.49), (BUDGET, 0.74)])
def test_A237_a_real_sequel_is_still_linked(pair, sim):
    assert _linked(*pair, sim)


def test_A238_names_and_similarity_are_both_required():
    assert not _linked(*BOLLORE, 0.40)  # two names, too different
    assert not _linked(*BUDGET, 0.55)  # one name only needs 0.60
    assert shared_names(["La France et les États-Unis"], ["La France quitte les États-Unis"]) == 0
    assert shared_names(["Un entretien avec Ginette Kolinka"], ["Hommage à Ginette Kolinka"]) == 1
    assert not _linked(("Une chose sans nom propre", ""), ("Une chose sans nom propre aussi", ""), 0.85)


@pytest.mark.parametrize("day, wrong, right", [
    (23, "nous sommes le mercredi 23 décembre 1926, et vous", "nous sommes le mercredi 23 décembre 2026, et vous"),
    (15, "nous sommes ce mardi 15 décembre 1936, et", "nous sommes ce mardi 15 décembre 2026, et"),
    (17, "le jeudi 17 décembre 1926.", "le jeudi 17 décembre 2026."),
    (21, "le lundi vingt et un décembre mil neuf cent trente-six.", "le lundi vingt et un décembre 2026."),
    (23, "Depuis mille neuf cent vingt-six, et l'élection de 1927.", "Depuis 2026, et l'élection de 2027."),
])
def test_A239_the_wrong_year_written_by_the_ai_is_put_right(day, wrong, right):
    assert years.fix_years(wrong, date(2026, 12, day), "Élection présidentielle de 2027.") == right


def test_A240_years_of_the_sources_are_kept():
    text = "Le 13 décembre 1906, puis en 1936, en 1945, et en deux mille vingt-cinq ; 1 926 euros ; 19,26."
    assert years.fix_years(text, DAY, "Le Front populaire de 1936.") == text
    # even when the source holds 1936, today's date carries today's year
    assert years.fix_years("mercredi 23 décembre 1936", DAY, "1936") == "mercredi 23 décembre 2026"


def test_A241_every_year_from_1900_to_2100_reaches_the_voice_unchanged():
    lexicon = voice.load_french_lexicon()
    for year in range(1900, 2101):
        text = f"En {year}, rien."
        assert str(year) in voice.piper_text(text, voice.EnglishPhonemes(), lexicon)
        assert years.years_in(text) == [year]
        if year >= 2000:
            words = "deux mille" + (f" {years.number_words(year - 2000)}" if year < 2100 else "")
        else:
            words = "mil neuf cent" + (f" {years.number_words(year - 1900)}" if year > 1900 else "")
        if year < 2100:
            assert years.years_in(f"En {words}, rien.") == [year], words


def test_A242_voice_reads_2026_in_full():
    if not (voice.MODELS_DIR / "piper" / "fr_FR-siwis-medium.onnx").exists():
        pytest.skip("voix absente")
    heard = voice.phonemes_fr("2026").replace("ˈ", "").replace(" ", "")
    assert heard == "dømilvɛ̃tsis"


def test_A243_the_journal_is_corrected_before_synthesis():
    art = make_article("Un titre", excerpt="Extrait.")
    llm = FakeLLM(journal={"intro": "Nous sommes le mercredi 23 décembre 1926."})
    texts = _build_journal(DAY, [art], {}, Settings(), llm, [], Timer())
    assert texts["intro"] == "Nous sommes le mercredi 23 décembre 2026."


def test_A244_instructions_forbid_the_wrong_year_and_invented_reminders():
    text = " ".join(load_consignes().split())
    assert "L'année est celle du champ `date`" in text
    assert "ne prétends jamais avoir déjà parlé" in text


NEW_WORDS = ("ia", "co2", "netanyahu", "xi jinping", "bercy", "stellantis", "gemini", "lens", "chamonix", "allegro",
             "beethoven", "walthéry", "guggenheim", "utah", "von der leyen")


def test_A245_words_of_the_latest_radio_texts_are_in_the_lexicon():
    lexicon = voice.load_french_lexicon()
    for word in NEW_WORDS:
        assert word in lexicon, word
    assert lexicon["ia"] == "i ˈa"  # was read « ja »
    read = voice.french_words("L'IA à Bercy. Louis XI et J'ai lu.", lexicon)
    assert "[[ li ˈa ]]" in read and "[[ bɛʁsˈi. ]]" in read and "Louis XI et J'ai lu." in read


# --- A-252: the 9:30 update no longer puts two stories in one dossier on a shared tag -------------------------

class _FixedEmbedder:
    """Returns vectors whose dot products are the given similarities with the first text."""
    def __init__(self, sims):
        self.sims = sims

    def embed(self, texts):
        import numpy as np
        rows = [np.array([1.0, 0.0])]
        for s in self.sims:
            rows.append(np.array([s, (1 - s * s) ** 0.5]))
        return np.array(rows)


def _art(title, excerpt, tags):
    from conftest import make_article
    a = make_article(title)
    a.excerpt, a.tags = excerpt, tags
    return a


def test_A252_shared_tag_without_shared_names_is_not_the_same_subject():
    from suzette.config import Settings
    from suzette.generate import _same_subject
    s = Settings()
    new = _art("Le Brésil protège ses forêts", "Brasilia annonce un plan.", ["environnement"])
    day = [_art("Le poulpe, animal surprenant", "Une étude sur la mer.", ["environnement"])]
    assert _same_subject(new, day, s, _FixedEmbedder([0.30])) is None  # was 0: a shared tag was enough


def test_A252_shared_names_or_near_identical_text_is_the_same_subject():
    from suzette.config import Settings
    from suzette.generate import _same_subject
    s = Settings()
    new = _art("Vincent Bolloré jugé au Togo", "Le procès de Vincent Bolloré s'ouvre à Lomé.", [])
    day = [_art("Bolloré : le procès du Togo approche", "Vincent Bolloré sera jugé à Lomé.", [])]
    assert _same_subject(new, day, s, _FixedEmbedder([0.55])) == 0
    twin = [_art("Un train de nuit relie deux capitales", "La ligne rouvre.", [])]
    assert _same_subject(_art("Un train de nuit relie deux villes", "La ligne rouvre.", []), twin, s,
                         _FixedEmbedder([0.95])) == 0
