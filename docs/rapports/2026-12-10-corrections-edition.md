# Corrections après lecture de l'édition du 10 décembre 2026

Branche `corrections-edition-10-12`, partie de `v2-journal` (la version déployée).

## Retours

- Voix : « cosmo » pour cosmos, « ga » pour gaz, New York mal dit, « hitlé » pour Hitler, « airbu » pour Airbus.
- Classement : l'attaque des Houthis contre la Kingdom Tower dans **moto** ; Boeing (livraisons de novembre) dans
  **voyage** au lieu d'**économie** ; le salaire du patron de Nvidia dans **F1**.

## Causes

**Classement.** Le modèle de similarité (MiniLM multilingue) donne des scores faibles et trompeurs sur ces textes :
Houthis → moto 0,27 (international 0,14) ; Nvidia → f1 0,16 (économie 0,13) ; Boeing → f1 0,28, voyage 0,11,
économie 0,09. Un flux généraliste (Deutsche Welle, Guardian) change de thème avec une marge de 0,06 : moto et F1 l'ont
emporté. Le correctif du 9 décembre (A-145) ne filtrait que la réponse de l'IA, pas la similarité elle-même.

**Voix.** espeak (qui calcule les phonèmes de Piper) lit « cosmos » [kɔsmo], « Hitler » [itle], « qu'Airbus » sans
le s ; « New York » sortait en phonèmes anglais sans « r ». Pour « gaz », les phonèmes sont justes ([gaz]) : le « z »
final, faible chez cette voix, disparaît dans le filtre radio (coupure à 4,5 kHz).

## Correctifs

- `config/themes.yaml` : `mots_cles` par thème. **moto** et **f1** sont `obligatoire` : sans un mot du domaine
  (moto, MotoGP, Ducati… ; Formule 1, Grand Prix, écuries, pilotes connus…), ils ne sont jamais choisis par le
  contenu, ni en thème principal ni en secondaire (sauf pour leurs propres flux). **economie_finance** reçoit des
  mots-clés (livraisons, constructeur, bénéfice, quarterly report, pay, CEO…) : +0,12 par mot, deux au plus
  (`keyword_bonus`, `keyword_max_hits` dans `reglages.yaml`).
- `suzette/classify.py` : `keyword_adjusted`, appliqué aux similarités avant le choix du thème.
- `config/prononciation-fr.yaml` (nouveau) et `suzette/voice.py` : lexique de mots français, appliqué hors passages
  anglais, mots entiers, avec l'élision (« qu'Airbus »). cosmos [kɔsmɔs], gaz [gazə], Hitler [itlœʁ],
  Airbus [ɛʁbys], New York [nju jɔʁk] ; « york » ajouté au lexique anglais. Sous-titres inchangés.
- `scripts/essai_classement.py` : retrouve le thème du flux d'après `sources.yaml` (les éditions ne gardent que le
  thème final ; sans cela le rejeu ne montrait aucun reclassement).

## Vérifications

- Rejeu réel (`essai_classement.py`, 56 articles du 3 au 10 décembre) : Houthis → international, Nvidia → économie,
  Boeing → économie ; la grille du Grand Prix d'Abu Dhabi ne reçoit plus « moto » en secondaire ; seul autre
  changement : « Vacances : les Français réduisent la voilure face au pouvoir d'achat » passe de voyage à économie.
- Tests : A-148 (classement) et A-149 (voix), qui échouent sans le correctif ; `scripts/tests.sh --build` passe.
- Extraits audio avant/après rendus avec la vraie voix ; **pas encore écoutés** par l'utilisatrice (A-149, manuel).
- Non fait : déploiement et nouvelle génération de l'édition du jour.
