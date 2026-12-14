# The Suzette Time — évolutions V3 (10 au 14 décembre 2026)

Complète `cahier-des-charges.md` (F1 à F24) et `evolutions-v2.md` (F25 à F39). Origine : les essais et les retours
d'écoute de `rapports/` (2026-12-10 à 2026-12-14). Scénarios : `tests/ACCEPTATION.md`, A-147 à A-175.

## Exigences

| Id | Exigence | Origine |
|---|---|---|
| F40 | **Secours de l'IA.** Quand Gemini est saturé ou en panne, Nemotron Ultra (NVIDIA, gratuit) rédige à sa place, sans raisonnement et avec un budget de temps. Chaque relais est noté dans le rapport de l'édition. Flash-Lite reste le dernier recours. | `2026-12-10-essai-nemotron.md` |
| F41 | **Écran du réveil.** Quand le réveil sonne, un écran plein écran (aussi sur l'écran verrouillé) montre la rubrique en cours, avec « Pause » et « Arrêter ». La notification du réveil porte les mêmes actions. Un bouton « Rallumer le réveil », distinct de « Lancer la radio », relance la radio du réveil du jour. | `2026-12-14-retours-edition.md` |
| F42 | **Portrait de lectrice.** Texte libre de 4 000 caractères au plus, saisi dans les réglages (« Mon portrait de lectrice ») et envoyé au serveur avec le profil (`portrait`). Il guide le tri (note d'importance), les dossiers, les versions longues et le journal, sans être cité à l'antenne. Les thèmes et les sujets sans intérêt de `reglages.yaml` suivent ce portrait. | idem |
| F43 | **Diversité des sources.** Au plus 1 article par source et par édition (2 pour la région), sans laisser l'édition courte. Une source retenue les 3 derniers jours perd 0,05 de note par article retenu, au plus 0,15. | idem |
| F44 | **Résumés et fiction écartés.** Les lettres d'information multi-sujets (« Daily briefing », « The Download », revues de presse, « ce qu'il faut retenir ») et les nouvelles de fiction sont écartées dès la collecte (règles dans `reglages.yaml`, `content_exclusions`). | idem |
| F45 | **Rédaction.** Un dossier traite un seul sujet, celui du titre ; une fiction n'est jamais présentée comme un fait. Seuls les termes techniques sont définis, à leur première mention ; l'encyclopédie sert de contexte et n'est jamais citée. Une information importante qui manque est signalée une fois, sans supposition. | `2026-12-11-retours-edition.md`, `2026-12-14-retours-edition.md` |

## Réglages correspondants (`serveur/config/reglages.yaml`)

| Réglage | Valeur | Exigence |
|---|---|---|
| `llm_backup`, `nemotron_model` | `nemotron`, Nemotron 3 Ultra | F40 |
| `max_per_source`, `max_per_source_by_theme` | 1, `{region_bfc: 2}` | F43 |
| `source_rotation_days`, `source_rotation_penalty`, `source_rotation_cap` | 3, 0,05, 0,15 | F43 |
| `content_exclusions` | résumés et fiction (titres, adresses, extraits, catégories) | F44 |
| `low_interest_topics` | sujets que la lectrice ne veut pas (note de l'IA 0,15 au plus) | F42 |

## Thèmes (`serveur/config/themes.yaml`)

- `voyage` : cultures du monde, anthropologie, monuments étrangers, effets du tourisme, guides de pays (plus les
  compagnies aériennes ni les aéroports). Thème de fond, fenêtre de 15 jours.
- `animes_bd_series` (nouveau) : animés, mangas, BD, séries, cinéma ; famille « art et culture ».
- `architecture_design` : patrimoine, restauration, vitraux, débats architecturaux.
- `sciences_nature` : reçoit l'espace (jamais `informatique`), sujet classé sans intérêt pour la lectrice.
