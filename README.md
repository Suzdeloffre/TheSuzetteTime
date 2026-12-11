# The Suzette Time

Journal personnel pour Android, en deux rendez-vous, dans un univers steampunk. Projet personnel, gratuit à l'usage.

- **Le réveil**, à l'heure choisie : une musique monte, puis une voix d'époque donne la météo, l'agenda, les tâches de
  ToDoToday et l'horoscope (calculé d'après les astres, pour le divertissement). Pas de nouvelles.
- **Le journal de 10 h** : une notification « lettre » s'ouvre sur une une de 10 articles choisis parmi 188 flux RSS
  de 23 thèmes, dont 3 dossiers détaillés (qui, quoi, où, quand, pourquoi, conséquences) croisés entre plusieurs
  sources gratuites, et sur une radio d'une dizaine de minutes au ton de la TSF des années 1930, qui démarre seule
  à l'ouverture de la lettre.

## Fonctionnement

- **Chaque nuit à 4 h**, un job Cloud Run collecte les flux, classe chaque article par son **contenu** (pas par sa
  source), note l'intérêt, la nouveauté, l'importance, la fraîcheur et la fiabilité, équilibre les thèmes sur la
  semaine, puis fait rédiger les dossiers et la radio par une IA et synthétise la voix. **À 9 h 30**, une mise à jour
  remplace un article si une nouvelle nettement plus importante est arrivée.
- **IA** : Gemini Flash (offre gratuite, 10 appels par jour au plus). Quand Gemini est saturé ou en panne, **Nemotron
  Ultra** (NVIDIA, gratuit) prend le relais ; chaque relais est noté dans le rapport de l'édition (V3, 10 décembre 2026).
- **Voix** : Piper, la même sur le serveur et sur le téléphone (hors ligne), avec un lexique de prononciation
  modifiable et des pauses marquées aux virgules et aux points.
- **Mémoire d'un mois** : redites écartées, liens « Nous vous en parlions ». Les votes 👍 / 👎 de l'application
  ajustent les thèmes ; les sujets qui n'intéressent pas sont listés dans les réglages.
- Le journal ne réécrit pas les articles à l'écrit (titre, extrait, lien, version longue neutre) ; seule la radio a le
  ton d'époque.

## Dossiers

- `android/` : application (Kotlin, Jetpack Compose, Room, Media3, sherpa-onnx pour la voix hors ligne).
- `serveur/` : génération (Python 3.11, FastAPI, Gemini, Nemotron, fastembed, Piper) ; déploiement dans
  `serveur/deploy/` (Cloud Run, Cloud Storage, Secret Manager, Cloud Scheduler).
- `serveur/config/` : réglages modifiables sans toucher au code : `reglages.yaml` (poids, budget IA, sujets écartés),
  `sources.yaml`, `themes.yaml`, `consignes-radio.md`, `consignes-dossier.md`, `prononciation.yaml` (mots anglais),
  `prononciation-fr.yaml` (mots français ou noms propres mal lus).
- `docs/` : `cahier-des-charges.md`, `evolutions-v2.md`, `contrat-edition.md` (serveur ↔ application), `sources.md`,
  `tests/ACCEPTATION.md` (scénarios A-01 à A-158), `rapports/` (analyses, essais et retours d'écoute).

## Tests

`scripts/tests.sh --build` : tests du serveur (pytest), tests de l'application sur la JVM (Robolectric), construction
de l'APK, puis liste des scénarios à vérifier à la main sur le téléphone.

## Crédits

- Voix française : Piper `fr_FR-siwis-medium` (jeu de données SIWIS).
- Extraction du texte des articles : trafilatura (Apache 2.0).
- IA : Gemini (Google), Nemotron (NVIDIA).
