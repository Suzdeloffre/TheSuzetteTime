"""A-273, A-274: feedback of 31 December 2026, « plus de sujets de fond » (votes 👎 on travel listicles and airport works)."""
from suzette import script as scr
from suzette.config import load_settings


def test_A273_listicles_and_airport_works_are_low_interest_but_tourism_analysis_is_not():
    low = " | ".join(load_settings().low_interest_topics)
    assert "10 hôtels à réserver" in low and "aéroports" in low
    assert "sauf vraie découverte d'un lieu" in low  # a real discovery of a place stays welcome
    assert "tourisme" not in low  # the tourism figures (Skift, 👍) are not pushed away


def test_A274_in_depth_preferences_reach_the_triage_prompt():
    settings = load_settings()
    assert any("causes et les conséquences" in d for d in settings.deep_preferences)
    prompt = scr.triage_prompt([], ["voyage"], settings.low_interest_topics, deep=settings.deep_preferences)
    assert "Sujets de fond que la lectrice veut davantage" in prompt and "découverte d'un lieu" in prompt
    assert "Sujets de fond que la lectrice" not in scr.triage_prompt([], ["voyage"], [])
