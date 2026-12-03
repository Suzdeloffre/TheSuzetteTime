# The Suzette Time

Journal personnel du matin pour Android : une enveloppe arrive à l'heure choisie, elle s'ouvre sur une une « papier »
de 6 articles choisis parmi 72 sources, et sur une émission de radio au ton des années 50 (météo, nouvelles, agenda,
tâches, horoscope pour le divertissement). Univers steampunk. Projet personnel, gratuit à l'usage.

- `docs/cahier-des-charges.md` : exigences ; `docs/sources.md` : sources ; `docs/tests/ACCEPTATION.md` : scénarios.
- `android/` : application (Kotlin, Jetpack Compose, Room, Media3).
- `serveur/` : génération nocturne (Python, FastAPI, Gemini Flash, synthèse vocale libre).

Tests : `scripts/tests.sh`.

## Crédits

- Voix française : Piper `fr_FR-siwis-medium` (jeu de données SIWIS).
- Voix anglaise : Piper `en_GB-alba-medium`, jeu de données Alba, Université d'Édimbourg, licence CC BY 4.0.
- Extraction du texte des articles : trafilatura (Apache 2.0).
