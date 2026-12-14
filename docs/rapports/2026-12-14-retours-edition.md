# Retours sur les éditions du 12 au 14 décembre 2026

Demandes : un écran pour le réveil (pause, arrêt), un bouton distinct pour rallumer le réveil, des dossiers cohérents,
des thèmes justes, la prononciation de « Doubs » et des noms propres, des définitions seulement pour les termes
techniques, un portrait de lectrice pour affiner les choix, et des sources plus variées.

Travail découpé entre trois agents (Sonnet) : application, choix des articles, rédaction et voix. Le contrat commun
(champ `portrait` du profil) a été posé avant leur lancement.

## Constats sur les éditions

- Dossier « IA, eau, Iran » du 12 : l'article source était le « Daily briefing » de Nature, un résumé de cinq sujets
  sans lien. Le même jour, « The last famous astronaut » (Nature Futures) était une nouvelle de fiction, racontée comme
  une information.
- Définitions encyclopédiques de mots courants : astronaute, mosquée, Milwaukee, intelligence artificielle, eau.
- Sources sur 3 jours : France 3 BFC 4 fois, Nature 3, Le Monde Économie 3 (seule source du thème « économie
  alternative » retenue), BBC, France 24 et Guardian Environnement 2 fois chacun.
- Thèmes faux : Puigdemont classé « art », le vol spatial de l'ESA classé « informatique », Miss France et Harry Potter
  retenus.

## Changements

### Application
- Écran du réveil (`WakeActivity`, `WakeScreen`) : titre de la rubrique, gros boutons « Pause » et « Arrêter », par-dessus
  l'écran verrouillé.
- Notification du réveil avec Pause et Arrêter.
- Bouton « Rallumer le réveil » (icône réveil) dans l'onglet Radio, distinct de « Lancer la radio ».
- Réglage « Mon portrait de lectrice » (4 000 caractères), envoyé au serveur.

### Choix des articles
- Résumés multi-sujets et fiction écartés dès la collecte. Les règles sont dans `reglages.yaml` (`content_exclusions`).
- Au plus 1 article par source et par édition, 2 pour la région.
- Rotation : une source retenue ces 3 derniers jours perd 0,05 par article retenu, au plus 0,15.
- Classement : un flux général ne change de thème qu'avec une avance de 0,10. L'espace va en sciences. `art` et
  `informatique` exigent leurs mots-clés.
- Sujets sans intérêt ajoutés : concours de beauté, téléréalité, people, franchises de divertissement.
- 13 flux ajoutés, vérifiés le 14 décembre : moto, F1, innovation, architecture, vérification des faits, Le Progrès Jura.
  Le Monde Économie passe dans `economie_finance`.

### Rédaction et voix
- Définitions réservées aux termes techniques. Les sujets courants ne sont plus cherchés dans l'encyclopédie, et la
  formule « selon l'encyclopédie » est interdite.
- Un dossier traite un seul sujet, celui du titre. Une fiction n'est jamais présentée comme un fait.
- 33 entrées ajoutées au lexique de prononciation, dont Doubs (« dou »), Montbéliard, Auxerre, Lons-le-Saunier,
  Is-sur-Tille, Jeanmonnot et Puigdemont.
- Le portrait de la lectrice est passé au tri, aux dossiers, aux résumés et au journal. Il n'est jamais cité à l'antenne.

## Vérifications

- `scripts/tests.sh --build` : tout passe (pytest et Robolectric), APK construite.
- Scénarios A-159 à A-172 ajoutés.
- Pas d'appel à l'IA ni de génération réelle. Pas d'écoute des fichiers de prononciation : la phonétique est vérifiée
  par des tests.

## Limites et suites

- `economie_alternative` n'a plus que 3 flux. Aucun flux gratuit, actif et francophone trouvé : Politis est vide,
  Socialter et Novethic renvoient 404, Mouvements n'a rien publié depuis 54 jours.
- La règle « un seul sujet par dossier » repose sur les consignes, sans contrôle dans le code.
- À vérifier sur le téléphone : l'écran du réveil sur l'écran verrouillé (autorisation « plein écran » sous Android 14),
  les boutons de la notification, l'écoute de l'édition suivante (A-172).

## Second lot : portrait de lectrice (soir du 14 décembre)

Le portrait a été rédigé avec la lectrice, puis trois réglages du serveur ont été alignés sur ce portrait :

- **Ce qui manque.** La consigne du secours Nemotron (« ne commente jamais les données manquantes ») est remplacée.
  Désormais, Gemini comme Nemotron disent une fois, simplement, ce qui manque d'important. Cette règle est aussi dans
  les consignes des dossiers et de la radio (A-173).
- **Voyage.** Le thème est redéfini : cultures, anthropologie, monuments étrangers, effets du tourisme, guides de pays.
  Il passe en fenêtre de 15 jours. Air Journal et TourMaG sont retirés. Deux flux sont ajoutés : Journal du Japon et
  UNESCO Patrimoine mondial (A-174).
- **Intérêts et sujets écartés** (A-175) :
  - nouveau thème `animes_bd_series`, avec ActuaBD, Le Monde BD, Bodoï et franceinfo Séries ;
  - le patrimoine et les vitraux entrent dans l'architecture, avec deux flux : Le Monde Patrimoine et La Tribune de l'Art ;
  - les descriptions de la danse et de la musique sont précisées ;
  - nouveaux sujets sans intérêt : l'espace, l'énergie, les faits divers hors région, la bourse ordinaire et la promotion
    ordinaire de films.
- **Toujours sans flux valide** : danse de fond (tango, flamenco, street jazz), crochet et broderie, anthropologie.
  Le détail est dans `docs/sources-non-retenues.md`.
- Le portrait est écrit dans les réglages du téléphone et envoyé au serveur.
