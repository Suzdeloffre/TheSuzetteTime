# CLAUDE.md — The Suzette Time

S'ajoute au `CLAUDE.md` du dossier `projet/`.

- Cahier des charges : `docs/cahier-des-charges.md`, complété par `docs/evolutions-v2.md`, `docs/evolutions-v3.md` et `docs/evolutions-v4.md` ; scénarios : `docs/tests/ACCEPTATION.md` ; contrat serveur ↔ application : `docs/contrat-edition.md`.
- `android/app` : application du journal Kotlin + Compose (package `com.example.thesuzettetime`) ; clé lue depuis `../../cles`. Le réveil est devenu le projet Gargouille (31/12/2026).
- `serveur/` : Python 3.11, paquet `suzette`, tests pytest ; sources dans `serveur/config/sources.yaml`, puis `python3 serveur/scripts/gen_sources_md.py` pour `docs/sources.md`.
- Vérifier : `scripts/tests.sh --build`.
- Budget gratuit : au plus 10 appels Gemini par jour, dont 6 sur Flash (décision du 9 décembre 2026, `docs/evolutions-v2.md`) ; clé `GEMINI_API_KEY` en variable d'environnement seulement.
- Secours (V3, 10 décembre 2026) : Nemotron Ultra (NVIDIA) remplace Flash-Lite quand Gemini est saturé ; clé `NVIDIA_API_KEY`
  (`cles/nvidia.env`, secret du même nom) ; essai et choix dans `docs/rapports/2026-12-10-essai-nemotron.md`.
- Données de naissance réelles : jamais dans le dépôt (`serveur/config/naissance.yaml` est ignoré par Git).
- **Branches** : le journal se travaille sur `journal` (sous-branche par tâche), fusionné dans `main` seulement sur demande.
