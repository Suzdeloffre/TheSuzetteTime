# 2026-12-23 — Journal : « Nous vous en parlions », années, prononciation

Branche `journal-suivis-prononciation` (issue de `journal`). Retours de l'utilisatrice du 23/12.

## Causes trouvées dans les éditions du 15 au 23/12
- **Faux « Nous vous en parlions »** : une étiquette IA commune suffisait pour créer un lien, quelle que soit la
  ressemblance (Brésil/poulpe 0,09, Stellantis/chiffrement 0,08). Une forte ressemblance sans même sujet passait aussi
  (Lac des cygnes/Ravel 0,74).
- **« 1926 » au lieu de « 2026 »** : c'est l'IA qui écrit « 1926 » (17 et 23/12) ou « 1936 » (15 et 21/12), parce
  qu'elle joue une radio des années 1930. La voix lit bien « 2026 ».
- **Prononciation** : espeak lisait « IA » comme « ja », « Bercy » comme « beurci », « Allegro » comme « algro », et
  « CO2 » comme « co deux ».

## Corrections
- `suzette/entities.py`, `memory.py`, `reglages.yaml` : un lien demande des noms propres communs (2 noms et une
  ressemblance d'au moins 0,45, ou 1 nom et au moins 0,60).
  - Rejoué sur 9 jours : 3 liens, tous justes (Bolloré, Ferrari/Vasseur, abattement des retraités).
  - Une vraie suite peut être perdue (Ginette Kolinka, 0,47 avec un seul nom).
- `suzette/years.py`, `generate.py`, `consignes-radio.md` :
  - la date du jour porte toujours l'année réelle ;
  - une année de 1920 à 1949 absente des sources, et 90 ou 100 ans avant une année réelle, est remise à sa valeur
    (texte lu et sous-titres seulement).
- Lexique `prononciation-fr.yaml` : ia, co2, asml, piezo, gemini, stellantis, dezeen, jazeera, netanyahu, netanyahou,
  xi jinping, wei, von der leyen, carney, lula, eisenkot, meijer, baszucki, takagi, turner, beethoven, walthéry,
  magaly, bercy, lens, chamonix, guggenheim, utah, lualaba, aedes, allegro.
  - Ces mots n'ont pas encore été écoutés.
- Tests A-236 à A-246.
- A97 inversé : une étiquette seule ne crée plus de lien. C'était l'exigence en cause dans le retour.

## Reste
- Corrigé le même soir (A-252) : la mise à jour de 9 h 30 (`_same_subject`) applique la même règle des noms propres ; une dépêche quasi identique (`same_story_sim`, 0,90) suffit sans nom. Ne rapproche plus deux articles sur une étiquette
  commune.
- Déploiement à faire.
