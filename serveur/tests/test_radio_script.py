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


def test_prompt_gives_full_text_and_forbids_adding():
    art = make_article("Titre un", excerpt="Court.")
    prompt = scr.script_prompt(DAY, [art], WEATHER, None, {art.id: "Texte complet MARQUEUR_TEXTE de l'article."})
    low = prompt.lower()
    assert "MARQUEUR_TEXTE" in prompt and '"texte"' in prompt
    assert "résumé radio fidèle" in low and "n'ajoute rien qui soit absent du texte" in low
    assert "aucun fait, chiffre, nom, citation ni contexte inventé" in low
    assert "présentés en français" in low


def test_prompt_without_full_text_falls_back_to_excerpt_and_has_no_fixed_length():
    prompt = scr.script_prompt(DAY, [make_article("Titre un", excerpt="Court.")], WEATHER, None)
    low = prompt.lower()
    assert '"texte"' not in prompt and "court." in low
    assert "celle que demande le contenu" in low and "au moins" not in low and "10 à 15" not in low
    assert not hasattr(scr, "MIN_SCRIPT_WORDS") and not hasattr(scr, "script_alerts")
    assert scr.estimated_minutes(1500) == 10


def test_template_script_covers_all_sections_with_full_excerpts_and_transitions():
    arts = [make_article(f"Titre {i}", excerpt=f"Extrait complet numéro {i}, avec sa fin.") for i in range(3)]
    text = scr.template_script(DAY, arts, WEATHER, True, {"western": "Texte ouest.", "chinese": "Texte chinois."})
    assert set(text) == {"intro", "meteo", "actualites", "horoscope", "cloture"}
    for i in range(3):
        assert f"Extrait complet numéro {i}, avec sa fin." in text["actualites"]
    assert scr.TRANSITIONS[0] in text["actualites"]


def test_overload_retries_patiently_alternating_models(monkeypatch):
    """Regression (server run 2026-12-03): the script call got 503 on both models; retry up to 4 times."""
    llm = GeminiLLM("main", max_calls=3, api_key="fake", fallback_model="lite")
    llm.retry_delay_s = 0
    answers = iter([RuntimeError("503 UNAVAILABLE"), RuntimeError("503 UNAVAILABLE"),
                    RuntimeError("429 RESOURCE_EXHAUSTED"), '{"ok": 1}'])
    used = []

    def fake_generate(prompt, model=None):
        used.append(model)
        a = next(answers)
        if isinstance(a, Exception):
            raise a
        return a

    monkeypatch.setattr(llm, "_generate", fake_generate)
    assert llm.ask_json("x") == {"ok": 1}
    assert used == ["main", "lite", "main", "lite"]
    assert llm.calls == 1 and llm.attempts == 4


def test_non_transient_error_is_not_retried(monkeypatch):
    import pytest
    from suzette.llm import LLMError
    llm = GeminiLLM("main", max_calls=3, api_key="fake", fallback_model="lite")
    llm.retry_delay_s = 0

    def fake_generate(prompt, model=None):
        raise RuntimeError("400 INVALID_ARGUMENT")

    monkeypatch.setattr(llm, "_generate", fake_generate)
    with pytest.raises(LLMError):
        llm.ask_json("x")
    assert llm.attempts == 1 and llm.calls == 0


def test_answer_with_trailing_text_is_still_read():
    """Regression (server run 2026-12-03): 'Extra data' after the JSON made the whole script unusable."""
    from suzette.llm import parse_json_answer
    assert parse_json_answer('{"script": {"intro": "Bonjour"}}\n{"note": "fin"}') == {"script": {"intro": "Bonjour"}}
    assert parse_json_answer('```json\n{"a": 1}\n```') == {"a": 1}
    assert parse_json_answer('Voici : {"a": 1} merci') == {"a": 1}


def test_deadline_exceeded_is_retried(monkeypatch):
    """Regression (server run 2026-12-03): 504 DEADLINE_EXCEEDED was not retried."""
    llm = GeminiLLM("main", max_calls=3, api_key="fake", fallback_model="lite")
    llm.retry_delay_s = 0
    answers = iter([RuntimeError("504 DEADLINE_EXCEEDED"), '{"ok": 1}'])

    def fake_generate(prompt, model=None):
        a = next(answers)
        if isinstance(a, Exception):
            raise a
        return a

    monkeypatch.setattr(llm, "_generate", fake_generate)
    assert llm.ask_json("x") == {"ok": 1} and llm.attempts == 2


def test_prompt_asks_for_english_tags():
    prompt = scr.script_prompt(DAY, [make_article("Titre un")], WEATHER, None)
    assert "<en>" in prompt and "</en>" in prompt and "Mots étrangers" in prompt
    assert "jamais dans `western`" in prompt  # horoscope texts stay untagged


def test_word_count_ignores_tags():
    assert scr.word_count({"a": "Selon <en>Nature</en> aujourd'hui"}) == 3


def test_instructions_ask_for_french_names_and_commas():
    prompt = scr.script_prompt(DAY, [make_article("Titre un")], WEATHER, None)
    for phrase in ("la Formule 1", "Jamais l'article anglais « The »", "Au plus un ou deux mots anglais par phrase",
                   "annoncé par un mot français", "Une virgule à chaque respiration naturelle"):
        assert phrase in prompt, phrase
