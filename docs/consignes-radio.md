# Consignes à Gemini pour le journal audio

Les consignes sont dans deux fichiers que lit le serveur (`serveur/suzette/script.py`) et qui sont copiés dans
l'image Docker avec le reste de `serveur/config/` :

- **`serveur/config/consignes-radio.md`** : le journal audio de 10 h (ton TSF des années 1930, rubriques avec
  introduction et conclusion, 1 300 mots environ, règles d'écriture pour la voix de synthèse, balises `<en>`) ;
- **`serveur/config/consignes-dossier.md`** : les dossiers et les versions longues écrites (neutres, fidèles aux sources).

Les modifier suffit à changer le ton, les longueurs ou les règles, sans toucher au code.
