"""Listening feedback on the 11 December 2026 edition: briefs, definitions, transitions, topics of low interest."""
from suzette import script as scr
from suzette.config import load_settings, CONFIG_DIR


def test_A155_en_bref_list_becomes_one_paragraph_per_brief():
    template = {k: "x." for k in ("intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "cloture")}
    ai = {**template, "en_bref": ["Venons-en aux autres nouvelles. Un.", " ", "Changeons d'horizon. Deux."]}
    texts, alerts = scr.check_journal(ai, [], template)
    assert texts["en_bref"] == "Venons-en aux autres nouvelles. Un.\nChangeons d'horizon. Deux." and not alerts


def test_A155_too_long_journal_drops_whole_briefs_never_half_of_one():
    # Regression (11 December): sentences were cut inside the "en bref", the Turner Prize brief vanished and the
    # octopus brief lost its opening ("Des spécimens ont notamment été observés…").
    briefs = ["Du côté des arts, le prix Turner récompense une performance. " + "mot " * 40,
              "Changeons d'horizon, une pieuvre vit dans des bouteilles. Des spécimens ont été observés. " + "mot " * 40]
    texts = {"intro": "Bonjour.", "dossier_1": "Un. Deux. Trois.", "en_bref": "\n".join(briefs), "cloture": "Fin."}
    cut, was_cut = scr.fit_duration(texts, max_words=scr.word_count(texts) - 5)
    assert was_cut and cut["en_bref"] == briefs[0]
    for brief in cut["en_bref"].split("\n"):
        assert brief.startswith(("Du côté", "Changeons"))


def test_A156_instructions_ask_for_transitions_definitions_and_one_greeting():
    text = (CONFIG_DIR / "consignes-radio.md").read_text(encoding="utf-8")
    for phrase in ["**une seule fois**", "Chaque brève commence par une phrase de transition",
                   "**à sa première mention**", "Phrases de **25 mots au plus**", "**Une virgule à chaque respiration**",
                   '"en_bref": ['] :
        assert phrase in text, phrase
    dossier = (CONFIG_DIR / "consignes-dossier.md").read_text(encoding="utf-8")
    assert "la première mention** du terme" in dossier


def test_A157_low_interest_topics_reach_the_triage_and_travel_means_destinations():
    settings = load_settings()
    assert any("pannes informatiques" in t for t in settings.low_interest_topics)
    prompt = scr.triage_prompt([], ["voyage"], settings.low_interest_topics)
    assert "Sujets qui n'intéressent pas la lectrice (note 0,15 au plus)" in prompt and "annulations de vols" in prompt
    assert "n'intéressent pas" not in scr.triage_prompt([], ["voyage"])
    import yaml
    travel = yaml.safe_load((CONFIG_DIR / "themes.yaml").read_text(encoding="utf-8"))["voyage"]
    assert "compagnies aériennes" not in travel["fr"] and "airlines" not in travel["en"]
