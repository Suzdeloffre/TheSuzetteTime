from datetime import date

from conftest import FakeLLM, make_article
from suzette import script as scr
from suzette.llm import GeminiLLM, LLMError, NoLLM
import pytest

DAY = date(2026, 12, 3)
WEATHER = {"place": "Besançon", "summary_fr": "Pluie faible", "t_min": 2.0, "t_max": 8.5, "precip_mm": 3.2,
           "weather_code": 61}


def test_without_api_key_uses_template(monkeypatch):
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    llm = GeminiLLM("gemini-flash-latest")
    assert not llm.available
    with pytest.raises(LLMError):
        llm.ask_json("bonjour")
    assert llm.calls == 0
    text = scr.template_script(DAY, [make_article("Titre un", excerpt="Extrait un.")], WEATHER, False)
    assert set(text) == {"intro", "meteo", "actualites", "cloture"}
    assert "Titre un" in text["actualites"] and "Besançon" in text["meteo"]
    assert not NoLLM().available


def test_call_cap_is_enforced():
    llm = GeminiLLM("m", max_calls=3, api_key="fake")
    llm.calls = 3
    assert not llm.available
    with pytest.raises(LLMError):
        llm.ask_json("x")


def test_prompt_contains_only_allowed_data():
    facts = {"date": "2026-12-03", "chinese": {"day": "Jia-Zi"}, "western": {"natal_sun_sign": "Capricorne"}}
    prompt = scr.script_prompt(DAY, [make_article("Titre un")], WEATHER, facts)
    low = prompt.lower()
    assert "titre un" in low and "besançon" in low and "capricorne" in low
    for forbidden in ("naissance", "1990", "latitude", "longitude"):
        assert forbidden not in low
    assert '"agenda"' not in low and '"taches"' not in low and '"tâches"' not in low


def test_transient_error_is_retried_once_on_fallback_model(monkeypatch):
    """Regression (real run 2026-12-02): an overloaded main model must fall back to the lighter model."""
    llm = GeminiLLM("main", max_calls=3, api_key="fake", fallback_model="lite")
    llm.retry_delay_s = 0
    answers = iter([RuntimeError("503 UNAVAILABLE"), '{"ok": 1}'])
    used = []

    def fake_generate(prompt, model=None):
        used.append(model)
        a = next(answers)
        if isinstance(a, Exception):
            raise a
        return a

    monkeypatch.setattr(llm, "_generate", fake_generate)
    assert llm.ask_json("x") == {"ok": 1}
    assert used == ["main", "lite"]
    assert llm.calls == 1 and llm.attempts == 2  # only successful calls count in the budget


def test_prompt_demands_length_and_forbids_invention():
    prompt = scr.script_prompt(DAY, [make_article("Titre un", excerpt="Court.")], WEATHER, None)
    assert f"AU MOINS {scr.MIN_SCRIPT_WORDS} mots" in prompt and scr.MIN_SCRIPT_WORDS >= 1200
    low = prompt.lower()
    assert "uniquement à partir du titre et de l'extrait" in low
    assert "n'invente aucun fait" in low
    assert "120 à 200 mots" in low and "150 mots" in low
    assert "présentés en français" in low


def test_short_script_raises_alert_and_long_one_does_not():
    short = {"intro": "Bonjour.", "actualites": "Peu de mots."}
    alerts = scr.script_alerts(short)
    assert len(alerts) == 1 and "trop court" in alerts[0]
    long = {"actualites": " ".join(["mot"] * scr.MIN_SCRIPT_WORDS)}
    assert scr.script_alerts(long) == []
    assert scr.estimated_minutes(1500) == 10


def test_template_script_covers_all_sections_with_full_excerpts_and_transitions():
    arts = [make_article(f"Titre {i}", excerpt=f"Extrait complet numéro {i}, avec sa fin.") for i in range(3)]
    text = scr.template_script(DAY, arts, WEATHER, True, {"western": "Texte ouest.", "chinese": "Texte chinois."})
    assert set(text) == {"intro", "meteo", "actualites", "horoscope", "cloture"}
    for i in range(3):
        assert f"Extrait complet numéro {i}, avec sa fin." in text["actualites"]
    assert scr.TRANSITIONS[0] in text["actualites"]
