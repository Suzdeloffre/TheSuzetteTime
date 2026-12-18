# The Suzette Time

Journal personnel pour Android, en deux rendez-vous, dans un univers steampunk. Projet personnel, gratuit à l'usage.

- **Le réveil**, dans une application à part, **Suzette Réveil** (V4, 18 décembre 2026) : à l'heure choisie, une
  musique monte, puis une voix d'époque donne l'heure, la météo (Open-Meteo), l'agenda et les tâches du jour lus dans
  **LifeQuest** (repli : agenda du téléphone et ToDoToday). Pas de nouvelles ni d'horoscope. Écran du réveil, aussi
  sur l'écran verrouillé : pause, rappel dans 9 minutes, arrêt ; bouton « Rallumer le réveil ».
- **Le journal de 10 h** : une notification « lettre » s'ouvre sur une une de 10 articles choisis parmi 207 flux RSS
  de 24 thèmes, dont 3 dossiers détaillés (qui, quoi, où, quand, pourquoi, conséquences) croisés entre plusieurs
  sources gratuites, et sur une radio d'une dizaine de minutes au ton de la TSF des années 1930, qui démarre seule
  à l'ouverture de la lettre.
- **L'horoscope de la semaine**, chaque dimanche : une chronique occidentale et chinoise nuancée, calculée d'après les
  astres puis rédigée par l'IA, lue à la fin du journal du dimanche ; l'onglet « Horoscope » montre les sept jours et
  ce à quoi faire attention chaque jour.

## Fonctionnement

- **Chaque nuit à 4 h**, un job Cloud Run collecte les flux, classe chaque article par son **contenu** (pas par sa
  source), note l'intérêt, la nouveauté, l'importance, la fraîcheur et la fiabilité, équilibre les thèmes sur la
  semaine, puis fait rédiger les dossiers et la radio par une IA et synthétise la voix. **À 9 h 30**, une mise à jour
  remplace un article si une nouvelle nettement plus importante est arrivée.
- **IA** : Gemini Flash (offre gratuite, 10 appels par jour au plus). Quand Gemini est saturé ou en panne, **Nemotron
  Ultra** (NVIDIA, gratuit) prend le relais ; chaque relais est noté dans le rapport de l'édition (V3, 10 décembre 2026).
- **Voix** : Piper, la même sur le serveur et sur le téléphone (hors ligne), avec un lexique de prononciation
  modifiable et des pauses marquées aux virgules et aux points.
- **Portrait de lectrice** : un texte libre écrit dans les réglages de l'application (goûts, attentes, sujets à
  éviter) guide le tri des articles et la rédaction, sans être lu à l'antenne (V3, 14 décembre 2026).
- **Variété** : au plus un article par source et par édition (deux pour la région), et une source déjà retenue les
  jours précédents est un peu pénalisée. Les lettres d'information multi-sujets et la fiction sont écartées.
- **Rédaction** : un dossier par sujet ; seuls les termes techniques sont définis ; une information importante qui
  manque est signalée.
- **Mémoire d'un mois** : redites écartées, liens « Nous vous en parlions ». Les votes 👍 / 👎 de l'application
  ajustent les thèmes ; les sujets qui n'intéressent pas sont listés dans les réglages.
- Le journal ne réécrit pas les articles à l'écrit (titre, extrait, lien, version longue neutre) ; seule la radio a le
  ton d'époque.

## Dossiers

- `android/app` : application du journal (Kotlin, Jetpack Compose, Room, Media3, sherpa-onnx pour la voix hors ligne).
- `android/reveil` : application Suzette Réveil (`com.example.suzettereveil`, même voix, même clé de signature).
- `serveur/` : génération (Python 3.11, FastAPI, Gemini, Nemotron, fastembed, Piper) ; déploiement dans
  `serveur/deploy/` (Cloud Run, Cloud Storage, Secret Manager, Cloud Scheduler).
- `serveur/config/` : réglages modifiables sans toucher au code : `reglages.yaml` (poids, budget IA, sujets écartés,
  diversité des sources, résumés et fiction écartés),
  `sources.yaml`, `themes.yaml`, `consignes-radio.md`, `consignes-dossier.md`, `prononciation.yaml` (mots anglais),
  `prononciation-fr.yaml` (mots français ou noms propres mal lus).
- `docs/` : `cahier-des-charges.md` (F1 à F24), `evolutions-v2.md` (F25 à F39), `evolutions-v3.md` (F40 à F45),
  `contrat-edition.md` (serveur ↔ application), `sources.md` et `sources-non-retenues.md`,
  `tests/ACCEPTATION.md` (scénarios A-01 à A-175), `rapports/` (analyses, essais et retours d'écoute).

## Tests

`scripts/tests.sh --build` : tests du serveur (pytest), tests de l'application sur la JVM (Robolectric), construction
de l'APK, puis liste des scénarios à vérifier à la main sur le téléphone.

## Crédits

- Voix française : Piper `fr_FR-siwis-medium` (jeu de données SIWIS).
- Extraction du texte des articles : trafilatura (Apache 2.0).
- IA : Gemini (Google), Nemotron (NVIDIA).
