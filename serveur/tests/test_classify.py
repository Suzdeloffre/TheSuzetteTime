"""Lot A: theme by content and multiple labels (F25, F26). Scenarios A-85 to A-89."""
from __future__ import annotations

import json

import yaml

from suzette import script as scr
from suzette.classify import apply_llm_labels, classify_articles
from suzette.config import CONFIG_DIR
from tests.conftest import make_article

WEIGHTS = {"voyage": 1.0, "region_bfc": 0.8, "france": 0.7, "international_geo": 0.6, "informatique": 0.5}


def run(articles, settings, embedder):
    return classify_articles(articles, settings, embedder, WEIGHTS)


def test_A85_national_feed_articles_leave_region_bfc(settings, embedder):
    """The three real Bien Public titles that were wrongly classed BFC."""
    de = make_article("Allemagne. L'extrême droite au pouvoir en Saxe-Anhalt", "region_bfc", "Le Bien Public")
    us = make_article("États-Unis. Nidal Hasan fusillé", "region_bfc", "Le Bien Public")
    fr = make_article("Fabien Roussel dans le Pas-de-Calais", "region_bfc", "Le Bien Public")
    stats = run([de, us, fr], settings, embedder)
    assert (de.theme, us.theme, fr.theme) == ("international_geo", "international_geo", "france")
    assert de.feed_theme == "region_bfc" and de.themes[0] == "international_geo"
    assert stats["reclassified_out_of_bfc"] == 3


def test_A85_bfc_place_in_a_national_feed_gives_region_bfc(settings, embedder):
    a = make_article("Un octogénaire retrouvé mort à Mercey-le-Grand (Doubs)", "france", "franceinfo")
    stats = run([a], settings, embedder)
    assert a.theme == "region_bfc" and a.feed_theme == "france" and stats["reclassified_to_bfc"] == 1
    assert "doubs" in a.tags


def test_A85_bfc_article_stays_bfc_and_foreign_country_in_france_feed_is_reclassified(settings, embedder):
    a = make_article("Dermatose nodulaire : un an après le foyer du Doubs", "region_bfc", "France 3 BFC")
    b = make_article("Israël frappe le sud du Liban", "france", "franceinfo")
    run([a, b], settings, embedder)
    assert a.theme == "region_bfc" and b.theme == "international_geo"


def test_A85_ambiguous_places(settings, embedder):
    swiss = make_article("Le canton du Jura vote sur la fusion", "france", "Source")
    river = make_article("Crue de la Saône : vigilance", "france", "Source")
    sure = make_article("Nevers : le chantier du pont", "france", "Source")
    belfort = make_article("Belfort accueille un festival", "france", "Source")
    run([swiss, river, sure, belfort], settings, embedder)
    assert swiss.theme == "france" and river.theme != "region_bfc"  # weak/ambiguous terms alone are not enough
    assert sure.theme == belfort.theme == "region_bfc"


def test_A85_article_without_clue_keeps_the_feed_theme_and_is_never_dropped(settings, embedder):
    a = make_article("Titre", "voyage")
    stats = run([a], settings, embedder)
    assert a.theme == "voyage" and a.themes == ["voyage"] and stats["kept"] == 1


def test_A85_content_beats_the_feed_with_a_clear_margin(settings, embedder):
    a = make_article("Les moteurs et la mécanique des voitures", "voyage", excerpt="ateliers de restauration de véhicules")
    run([a], settings, embedder)
    assert a.theme == "mecanique" and a.feed_theme == "voyage"


def test_A85_every_theme_of_sources_has_a_description():
    sources = yaml.safe_load((CONFIG_DIR / "sources.yaml").read_text(encoding="utf-8"))["themes"]
    described = yaml.safe_load((CONFIG_DIR / "themes.yaml").read_text(encoding="utf-8"))
    for theme in sources:
        assert theme in described and described[theme]["fr"] and described[theme]["en"], theme


def test_A86_labels_are_lowercase_and_the_main_theme_comes_first(settings, embedder):
    a = make_article("Fabien Roussel rencontre Emmanuel Macron à Dijon", "france", excerpt="Le PCF et l'Élysée discutent.")
    run([a], settings, embedder)
    assert a.themes[0] == a.theme == "region_bfc"
    assert "dijon" in a.tags and "fabien roussel" in a.tags and "emmanuel macron" in a.tags
    assert all(t == t.lower() for t in a.tags)
    assert a.feed_theme == "france"


def test_A87_llm_labels_ignore_unknown_theme(settings):
    a = make_article("Un titre", "france")
    b = make_article("Autre titre", "voyage")
    answer = {"notes": {a.id: 0.5}, "themes": {a.id: "inconnu", b.id: "international_geo"},
              "etiquettes": {a.id: ["Présidentielle 2027", "PCF"], b.id: "Japon"}}
    b.themes = ["voyage", "hotellerie_luxe", "international_geo"]
    changed = apply_llm_labels([a, b], answer, ["france", "voyage", "international_geo", "hotellerie_luxe"])
    assert changed == 2
    assert a.theme == "france" and a.tags[0] == "présidentielle 2027"
    # A thematic feed (voyage) never leaves for a geographic theme, even on the AI's word (A-102, A-145)
    assert b.theme == "voyage" and b.tags == ["japon"]
    apply_llm_labels([b], {"themes": {b.id: "hotellerie_luxe"}}, ["voyage", "hotellerie_luxe"])
    assert b.theme == "hotellerie_luxe" and b.themes[0] == "hotellerie_luxe"  # a plausible subject theme applies
    assert apply_llm_labels([a], {"notes": {}}, ["france"]) == 0 and apply_llm_labels([a], "n'importe quoi", []) == 0


def test_A88_triage_prompt_asks_for_theme_and_labels_and_keeps_notes():
    arts = [make_article("Titre", "france")]
    prompt = scr.triage_prompt(arts, ["france", "region_bfc"])
    first, items = prompt.split("\n", 1)
    assert "classer des articles" in first and '"notes"' in first and '"themes"' in first and '"etiquettes"' in first
    assert "france, region_bfc" in first and "sujet suivi" in first
    assert json.loads(items)[0]["id"] == arts[0].id


def test_A89_classification_settings_override_defaults(settings, embedder):
    settings.classification = {"switch_margin": 5.0, "thematic_margin": 5.0}
    a = make_article("Les moteurs et la mécanique des voitures", "voyage", excerpt="ateliers de restauration de véhicules")
    run([a], settings, embedder)
    assert a.theme == "voyage"  # margin too large: feed theme kept


# --- Real titles of the week (feedback of the coordinator): geography says WHERE, not WHAT -------------------------

THEMATIC_CASES = [
    ("Mort d'Alain Lombard, chef d'orchestre", "art", "Télérama", "fr"),
    ("The Jensen Huang Scandal Has Only Gotten Worse", "innovation", "Wired", "en"),
    ("Le 5 décembre 1911 dans le ciel : Le mauvais temps ne fait pas peur à Lelièvre", "voyage", "Air Journal", "fr"),
    ("Inde : SpiceJet suspend ses vols réguliers", "voyage", "Air Journal", "fr"),
    ("Vacances : les Français réduisent la voilure pour leurs séjours", "voyage", "TourMaG", "fr"),
    ("Tesla et SpaceX rompent : fin des fiançailles boursières", "economie_finance", "Les Echos", "fr"),
    ("Sur quelles sources d'énergie la France pourra-t-elle s'appuyer", "verification_faits", "Les Décodeurs", "fr"),
    ("Femmes secrétaires, hommes garagistes : le travail en France", "economie_alternative", "Alternatives", "fr"),
    ("Pourquoi Vincent Bolloré est renvoyé devant le tribunal", "economie_alternative", "Alternatives", "fr"),
    ("Le gouvernement officialise huit nouveaux réacteurs EPR2 en France", "informatique", "Next", "fr"),
    ("Air France-KLM sheds corporate name after Germany deal", "hotellerie_luxe", "Skift", "en"),
]


def test_A102_thematic_feed_never_leaves_for_france_or_international(settings, embedder):
    arts = [make_article(t, th, src, lang=lg) for t, th, src, lg in THEMATIC_CASES]
    run(arts, settings, embedder)
    for a in arts:
        assert a.theme not in ("france", "international_geo", "region_bfc"), (a.title, a.theme)
    # geography is kept as a secondary theme and a label
    spice = arts[3]
    assert "international_geo" in spice.themes and "inde" in spice.tags


def test_A102_thematic_feed_does_not_move_by_similarity_to_a_geographic_theme(settings, embedder):
    a = make_article("gouvernement ministres partis élections présidentielle justice", "voyage")
    run([a], settings, embedder)
    assert a.theme == "voyage" and "france" in a.themes


def test_A102_general_feed_can_still_move_to_a_subject_theme(settings, embedder):
    a = make_article("Formule 1 : Grand Prix pilotes écuries qualifications championnat", "france", "franceinfo")
    run([a], settings, embedder)
    assert a.theme == "f1"


def test_A102_bfc_place_still_wins_in_a_thematic_feed_of_the_list(settings, embedder):
    a = make_article("Crise du lait : les éleveurs du Doubs inquiets", "economie_finance", "Source")
    run([a], settings, embedder)
    assert a.theme == "region_bfc"


def test_A103_tags_drop_leading_words_and_english_title_fragments(settings, embedder):
    a = make_article("Mort d'Alain Lombard, chef d'orchestre", "art")
    b = make_article("Pourquoi Vincent Bolloré est renvoyé devant le tribunal", "economie_alternative")
    c = make_article("Crypto's Crisis Of Faith Deepens", "economie_finance", lang="en")
    d = make_article("Air France-KLM Sheds Corporate Name After Rebrand", "hotellerie_luxe", lang="en",
                     excerpt="The airline group met Ben Smith, chief executive of Skift Research.")
    e = make_article("Follow Jensen Huang and L'investisseur Elon Musk", "innovation")
    run([a, b, c, d, e], settings, embedder)
    assert "alain lombard" in a.tags and all(not t.startswith("mort") for t in a.tags)
    assert "vincent bolloré" in b.tags and not any(t.startswith("pourquoi") for t in b.tags)
    assert not any("crisis of faith" in t for t in c.tags)
    assert not any("sheds corporate" in t for t in d.tags) and "ben smith" in d.tags
    assert "jensen huang" in e.tags and "elon musk" in e.tags
    assert not any(t.startswith(("follow", "l'investisseur", "investisseur")) for t in e.tags)


def test_A145_ai_theme_outside_the_plausible_ones_is_ignored():
    """Non-regression, 9 December 2026: Flash-Lite answered "moto" for a Houthi attack (Deutsche Welle) and "f1"
    for grounded Airbus planes (La Tribune); the content classification was right and must stay."""
    from datetime import datetime, timezone
    from suzette.classify import apply_llm_labels
    from suzette.models import Article
    now = datetime(2026, 12, 9, tzinfo=timezone.utc)
    houthis = Article("Houthis hit Saudi Arabia's iconic Kingdom Tower", "", "Deutsche Welle", "international_geo",
                      "https://ex/houthis", "en", now)
    airbus = Article("Airbus : 500 A320neo immobilisés au sol", "", "La Tribune", "economie_finance",
                     "https://ex/airbus", "fr", now)
    airbus.themes = ["economie_finance", "innovation"]
    franceinfo = Article("En Israël, Gadi Eisenkot peut former un gouvernement", "", "franceinfo", "france",
                         "https://ex/israel", "fr", now)
    allowed = ["moto", "f1", "economie_finance", "innovation", "international_geo", "france"]
    answer = {"themes": {houthis.id: "moto", airbus.id: "f1", franceinfo.id: "international_geo"}}
    apply_llm_labels([houthis, airbus, franceinfo], answer, allowed)
    assert houthis.theme == "international_geo" and airbus.theme == "economie_finance"
    assert franceinfo.theme == "international_geo"  # a general feed may still move between geographic themes
    answer = {"themes": {airbus.id: "innovation"}}  # a secondary theme found by the content is plausible
    apply_llm_labels([airbus], answer, allowed)
    assert airbus.theme == "innovation"


class MeasuredEmbedder:
    """Gives each article the similarities measured with the real model (MiniLM) on 10 December 2026:
    one axis per theme (its first description), the article is the sum of its similarities on those axes."""

    def __init__(self, sims_by_title: dict[str, dict[str, float]]):
        self.sims_by_title = sims_by_title
        self.axes: dict[str, int] = {}

    def embed(self, texts):
        import numpy as np
        from suzette.classify import _load_descriptions
        descriptions = _load_descriptions(str(CONFIG_DIR / "themes.yaml"))
        first = {d[0]: t for t, d in descriptions.items()}
        self.axes = {t: i for i, t in enumerate(descriptions)}
        m = np.zeros((len(texts), len(self.axes)), dtype=np.float32)
        for i, text in enumerate(texts):
            if text in first:
                m[i, self.axes[first[text]]] = 1.0
            for title, sims in self.sims_by_title.items():
                if text.startswith(title):
                    for t, s in sims.items():
                        m[i, self.axes[t]] = s
        return m


def test_A148_narrow_themes_need_a_keyword_and_economy_keywords_count(settings):
    """Non-regression, 10 December 2026: the similarity model put a Houthi attack in "moto", Nvidia's CEO pay in
    "f1", and Boeing's deliveries stayed in "voyage" (feed Air Journal) instead of the economy."""
    houthis = make_article("Houthis hit Saudi Arabia's iconic Kingdom Tower, 13 injuries reported",
                           "international_geo", "Deutsche Welle", lang="en",
                           excerpt="The Kingdom Tower has become the latest target in a series of Houthi attacks.")
    nvidia = make_article("Jensen Huang to be paid $1 a year, Nvidia says in delayed filing", "international_geo",
                          "The Guardian International", lang="en",
                          excerpt="Quarterly report reveals new pay structure for CEO and retention bonuses.")
    boeing = make_article("Boeing cale en novembre avec 45 avions livrés, Airbus loin devant", "voyage", "Air Journal",
                          excerpt="Le constructeur américain rend inaccessible l'objectif de 500 livraisons de 737.")
    grille = make_article("La grille de départ du Grand Prix d'Abu Dhabi F1 2026", "international_geo", "Source")
    measured = {
        houthis.title: {"moto": 0.268, "hotellerie_luxe": 0.141, "international_geo": 0.138},
        nvidia.title: {"f1": 0.155, "economie_finance": 0.129, "international_geo": -0.014},
        boeing.title: {"f1": 0.28, "voyage": 0.105, "economie_finance": 0.088},
        grille.title: {"f1": 0.45, "moto": 0.40, "international_geo": 0.1},
    }
    run([houthis, nvidia, boeing, grille], settings, MeasuredEmbedder(measured))
    assert houthis.theme == "international_geo" and "moto" not in houthis.themes
    assert nvidia.theme == "economie_finance" and "f1" not in nvidia.themes
    assert boeing.theme == "economie_finance"
    assert grille.theme == "f1" and "moto" not in grille.themes  # F1 keywords present, no motorcycle word


def test_A148_feed_theme_is_kept_without_keyword(settings):
    """A motorcycle magazine needs no keyword to stay in "moto"."""
    a = make_article("Essai : la nouvelle routière italienne", "moto", "Moto Journal")
    run([a], settings, MeasuredEmbedder({a.title: {"moto": 0.2, "mecanique": 0.25}}))
    assert a.theme == "moto"
