"""A-168 to A-171: retours des 12-14 décembre sur la rédaction (définitions, un seul sujet, prononciation, portrait)."""
from datetime import date

from conftest import make_article
from suzette import context, script as scr, voice

DAY = date(2026, 12, 14)
PORTRAIT = "Aime les sciences, les arts verriers et la Franche-Comté ; peu de sport."
BFC_CONFIG = voice.CONFIG_DIR / "lieux_bfc.yaml"


def _dossier_consignes():
    return scr.load_dossier_consignes().lower()


def _radio_consignes():
    return scr.load_consignes().lower()


def test_A168_definitions_only_for_technical_terms():
    for text in (_dossier_consignes(), _radio_consignes()):
        assert "seulement les termes techniques" in text
        for example in ("bio-lixiviation", "metalense", "soumission chimique"):
            assert example in text
        for never in ("astronaute", "eau", "mosquée", "milwaukee", "intelligence artificielle"):
            assert never in text
        assert "jamais « selon l'encyclopédie" in text  # the encyclopedia is context, not a definition to say
        assert "en cas de doute, ne définis pas" in text
    assert "une définition tirée de l'encyclopédie se place" not in scr.FALLBACK_DOSSIER_CONSIGNES
    assert "ne définit que les termes techniques" in scr.FALLBACK_DOSSIER_CONSIGNES
    assert "chaque définition ou présentation tirée de l'encyclopédie" not in _dossier_consignes()


def test_A168_common_subjects_are_never_fetched_and_context_is_marked():
    for label in ("intelligence artificielle", "IA", "Eau", "astronaute", "Mosquée"):
        assert context.is_common_subject(label)
    assert not context.is_common_subject("bio-lixiviation")
    asked = []

    def fetch(url, timeout):
        asked.append(url)
        return b'{"title": "Sujet", "extract": "Un texte.", "type": "standard"}'

    art = make_article("Titre", tags=["intelligence artificielle", "eau", "astronaute", "bio-lixiviation"])
    items, _ = context.fetch_context(art, fetch=fetch, sleep=lambda s: None)
    assert len(asked) == 1 and "Bio-lixiviation" in asked[0]
    assert items and all("ne jamais le réciter comme une définition" in i["usage"] for i in items)


def test_A169_one_subject_per_dossier_and_fiction_is_never_a_fact():
    for text in (_dossier_consignes(), _radio_consignes()):
        assert "un seul sujet" in text and "celui du titre" in text
        assert "relie jamais artificiellement" in text
        assert "intelligence artificielle, l'eau et l'iran" in text
        assert "fiction" in text and "jamais présentée comme un fait" in text
    dossier = _dossier_consignes()
    assert "lettre d'information" in dossier and "se rattache au sujet du titre" in dossier
    assert "un seul sujet, celui du titre" in scr.FALLBACK_DOSSIER_CONSIGNES
    assert "fiction n'est jamais présentée comme un fait" in scr.FALLBACK_DOSSIER_CONSIGNES


def test_A170_doubs_has_no_silent_letters_sounded():
    lexicon = voice.load_french_lexicon()
    assert lexicon["doubs"] == "dˈu"
    text = voice.french_words("Dans le Doubs, à Pontarlier. Le Haut-Doubs aussi.", lexicon)
    assert "[[ dˈu, ]]" in text and "[[ dˈu. ]]" not in text.replace("[[ dˈu, ]]", "")
    assert text.count("dˈu") == 2


def test_A170_bfc_names_are_in_the_lexicon_without_english_sounds():
    lexicon = voice.load_french_lexicon()
    for name in ("doubs", "montbéliard", "auxerre", "lons-le-saunier", "is-sur-tille", "tournus", "clamecy", "cluny",
                 "jeanmonnot", "puigdemont", "mouthe", "decize"):
        assert name in lexicon, name
    assert "kˈoːtdˈɔʁ" not in lexicon.values()
    for key, phonemes in lexicon.items():
        for english, _ in voice._ENGLISH_ONLY:
            assert english not in phonemes or key in {"openai", "airline", "airlines", "japan airlines"}, (key, english)


def test_A170_every_phoneme_exists_in_the_voice_model():
    import json
    model = voice.MODELS_DIR / "piper" / "fr_FR-siwis-medium.onnx.json"
    if not model.exists():
        return
    known = set(json.loads(model.read_text(encoding="utf-8"))["phoneme_id_map"]) | {" "}
    for key, phonemes in voice.load_french_lexicon().items():
        assert set(phonemes) <= known, (key, set(phonemes) - known)


def test_A171_triage_prompt_carries_the_portrait_only_when_given():
    arts = [make_article("Titre un", excerpt="Extrait.")]
    assert "Portrait de la lectrice" not in scr.triage_prompt(arts)
    assert "Portrait de la lectrice" not in scr.triage_prompt(arts, portrait="   ")
    prompt = scr.triage_prompt(arts, portrait=PORTRAIT)
    assert ("Portrait de la lectrice (ses goûts et attentes, à respecter pour la note d'importance) : "
            + PORTRAIT) in prompt
    assert prompt.index("Portrait de la lectrice") < prompt.index("Réponds uniquement en JSON")


def test_A171_portrait_guides_dossier_summaries_and_journal_prompts_without_being_quoted():
    art = make_article("Titre un", excerpt="Extrait.")
    for prompt in (scr.dossier_prompt(DAY, art, 1, portrait=PORTRAIT), scr.summaries_prompt(DAY, [art], portrait=PORTRAIT),
                   scr.journal_prompt(DAY, [art], {}, portrait=PORTRAIT)):
        assert "PORTRAIT DE LA LECTRICE" in prompt and PORTRAIT in prompt
        assert "ne le cite jamais" in prompt
        assert prompt.index(PORTRAIT) < prompt.index("DONNÉES DU JOUR")
    for prompt in (scr.dossier_prompt(DAY, art, 1), scr.summaries_prompt(DAY, [art]), scr.journal_prompt(DAY, [art], {})):
        assert "PORTRAIT DE LA LECTRICE" not in prompt
