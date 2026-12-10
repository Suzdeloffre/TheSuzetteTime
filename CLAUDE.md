# CLAUDE.md — The Suzette Time

S'ajoute au `CLAUDE.md` du dossier `projet/`.

- Cahier des charges : `docs/cahier-des-charges.md` ; scénarios : `docs/tests/ACCEPTATION.md` ; contrat serveur ↔ application : `docs/contrat-edition.md`.
- `android/` : application Kotlin + Compose (package `com.example.thesuzettetime`), clé lue depuis `../../cles`.
- `serveur/` : Python 3.11, paquet `suzette`, tests pytest ; sources dans `serveur/config/sources.yaml`, puis `python3 serveur/scripts/gen_sources_md.py` pour `docs/sources.md`.
- Vérifier : `scripts/tests.sh --build`.
- Budget gratuit : au plus 10 appels Gemini par jour, dont 6 sur Flash (décision du 9 décembre 2026, `docs/evolutions-v2.md`) ; clé `GEMINI_API_KEY` en variable d'environnement seulement.
- Données de naissance réelles : jamais dans le dépôt (`serveur/config/naissance.yaml` est ignoré par Git).
