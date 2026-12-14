# Consignes à l'IA (Gemini, ou Nemotron en secours) pour le journal audio

Les consignes sont dans deux fichiers que lit le serveur (`serveur/suzette/script.py`) et qui sont copiés dans
l'image Docker avec le reste de `serveur/config/` :

- **`serveur/config/consignes-radio.md`** : le journal audio de 10 h (ton TSF des années 1930, rubriques avec
  introduction et conclusion, 1 300 mots environ, règles d'écriture pour la voix de synthèse, balises `<en>`) ;
- **`serveur/config/consignes-dossier.md`** : les dossiers et les versions longues écrites (neutres, fidèles aux sources).

Les modifier suffit à changer le ton, les longueurs ou les règles, sans toucher au code.

Règles principales (détail dans les fichiers) :

- un dossier ou une brève traite un seul sujet, celui du titre ; une fiction n'est jamais présentée comme un fait ;
- seuls les termes techniques sont définis, à leur première mention ; l'encyclopédie n'est jamais citée ;
- une information importante qui manque est dite une fois, sans supposition ;
- « Chère auditrice » une seule fois, une transition avant chaque brève, des phrases courtes avec une virgule à
  chaque respiration ;
- le portrait de la lectrice (réglages de l'application) guide le ton et ce qui est développé, sans être cité.

Le secours Nemotron reçoit en plus un court message système (`serveur/suzette/llm.py`, `NEMOTRON_SYSTEM`) : années
en chiffres, noms français, aucune date ni chiffre modifié, manques signalés une fois.
