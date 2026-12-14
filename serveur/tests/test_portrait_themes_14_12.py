"""Second feedback of 14 December 2026: missing information, travel theme, interests and topics to avoid."""
from pathlib import Path

import yaml

from suzette.config import load_settings
from suzette.llm import NEMOTRON_SYSTEM

CONFIG = Path(__file__).resolve().parents[1] / "config"


def test_A173_missing_important_information_is_said_once():
    assert "ne commente jamais" not in NEMOTRON_SYSTEM
    assert "manque" in NEMOTRON_SYSTEM and "une fois" in NEMOTRON_SYSTEM
    dossier = (CONFIG / "consignes-dossier.md").read_text(encoding="utf-8")
    radio = (CONFIG / "consignes-radio.md").read_text(encoding="utf-8")
    assert "## Ce qui manque (le dire)" in dossier and "Ne comble jamais un manque" in dossier
    assert "Quand une information importante manque" in radio and "jamais de supposition" in radio


def test_A174_travel_means_cultures_not_airlines():
    themes = yaml.safe_load((CONFIG / "themes.yaml").read_text(encoding="utf-8"))
    travel = themes["voyage"]["fr"]
    for word in ("cultures", "anthropologie", "monuments", "tourisme", "guide"):
        assert word in travel
    assert "croisières" not in travel and "compagnie" not in travel
    settings = load_settings()
    assert "voyage" in settings.deep_themes  # cultural pieces are not daily news: 15-day window


def test_A175_reader_interests_have_a_theme_and_avoided_topics_are_listed():
    themes = yaml.safe_load((CONFIG / "themes.yaml").read_text(encoding="utf-8"))
    assert {"manga", "BD", "séries"} <= set(themes["animes_bd_series"]["mots_cles"])
    assert "vitraux" in themes["architecture_design"]["mots_cles"]
    assert "flamenco" in themes["danse"]["fr"] and "street jazz" in themes["danse"]["fr"]
    assert "jazz" in themes["musique"]["fr"] and "classique" in themes["musique"]["fr"]
    settings = load_settings()
    low = " | ".join(settings.low_interest_topics)
    for topic in ("conquête spatiale", "énergie", "faits divers", "mouvements de bourse", "promotion ordinaire de films"):
        assert topic in low
    assert "Bourgogne-Franche-Comté" in low  # regional news items stay possible
    assert "animes_bd_series" in settings.deep_themes
    assert "animes_bd_series" in settings.balance["families"]["art_culture"]
