# Poids et votes : bilan du 9 au 31 décembre 2026

Sources : lecture seule du stockage du serveur (votes, éditions et rapports quotidiens du 2 au 31 décembre) et code local du dépôt. Rien n'a été modifié.

## En bref

- Vos votes **ne changent pas le poids des thèmes**. Ils changent la **place visée** de 8 grandes familles de thèmes sur 7 jours, et donnent un très petit coup de pouce aux journaux que vous aimez.
- 93 votes : 81 👍 et 12 👎.
- Plus forte hausse : Sciences, innovation, écologie (25,0 % → 31,5 %), puis Économie (15 % → 18,9 %). Plus fortes baisses : Voyage (10 % → 5,2 %) et International (10 % → 7,1 %).
- Sciences et Économie sont au plafond : de nouveaux 👍 n'y changent presque plus rien.

## 1. Comment un vote agit

Un article reçoit une note faite de plusieurs critères (réglages : intérêt du thème 0,30 ; nouveauté 0,20 ; équilibre 0,25 ; importance 0,10 ; fraîcheur 0,10 ; fiabilité de la source 0,05 ; une pénalité de répétition est retirée). Les votes n'agissent que sur le critère **équilibre**.

| Règle | Détail | Où dans le code |
|---|---|---|
| Place visée d'une famille | part de base + 2 points par 👍, − 2 points par 👎 | `serveur/suzette/balance.py:106-115` |
| Effet qui s'efface | un vote compte moitié moins au bout de 30 jours, un quart au bout de 60 ; il ne disparaît jamais tout à fait | `balance.py:93-98` |
| Bornes | entre la moitié et le double de la part de base, puis tout est recalculé pour faire 100 % | `balance.py:116-135` |
| Effet sur la note | famille en retard sur sa place visée (sur 7 jours) : bonus ; en avance : malus (de 0 à 1, neutre à 0,5) | `balance.py:157-177`, `scoring.py:124-135`, `selection.py` |
| Source | ± 0,03 par vote sur ce journal, limité à ± 0,10 sur le critère équilibre, soit au plus ± 0,025 sur la note finale | `balance.py:138-143` |
| Intérêt du thème | fixé dans `serveur/config/sources.yaml`, **jamais touché par les votes** | `scoring.py:22-23` |

Deux précisions :

- le vote est rattaché au **thème de l'article**, puis compté pour toute sa famille : un 👎 sur la danse baisse tout « Art et culture » (musique, animés, architecture...), pas la danse seule ;
- un vote compte à partir de l'édition du lendemain. Appuyer de nouveau sur le même pouce l'annule, et il est alors effacé (on n'en garde pas de trace).

## 2. Les votes reçus

### Par thème

| Thème | Famille | 👍 | 👎 | Solde |
|---|---|---|---|---|
| psychologie | Sciences, innovation, écologie | 11 | 0 | +11 |
| économie alternative | Économie | 9 | 0 | +9 |
| innovation | Sciences, innovation, écologie | 8 | 0 | +8 |
| économie et finance | Économie | 7 | 0 | +7 |
| sciences et nature | Sciences, innovation, écologie | 7 | 0 | +7 |
| environnement | Sciences, innovation, écologie | 6 | 0 | +6 |
| informatique | Sciences, innovation, écologie | 5 | 1 | +4 |
| animés, BD, séries | Art et culture | 4 | 1 | +3 |
| art | Art et culture | 4 | 1 | +3 |
| vérification des faits | Sciences, innovation, écologie | 3 | 0 | +3 |
| france | Politique française | 3 | 1 | +2 |
| luxe | Art et culture | 2 | 0 | +2 |
| mécanique | F1, moto, mécanique | 2 | 0 | +2 |
| région BFC | Région Bourgogne-Franche-Comté | 2 | 0 | +2 |
| architecture et design | Art et culture | 1 | 0 | +1 |
| f1 | F1, moto, mécanique | 2 | 1 | +1 |
| international | International et géopolitique | 1 | 0 | +1 |
| moto | F1, moto, mécanique | 1 | 1 | +0 |
| musique | Art et culture | 1 | 1 | +0 |
| couture, crochet, broderie | Art et culture | 0 | 1 | -1 |
| danse | Art et culture | 0 | 1 | -1 |
| voyage | Voyage et art de vivre | 2 | 3 | -1 |

Aucun vote : hôtellerie de luxe, mode.

## 3. Évolution des poids

### Poids par thème (intérêt)

Le poids de base et le poids appliqué sont **identiques** pour tous les thèmes, du premier au dernier jour (aucun remplacement dans les réglages notés par les rapports : `theme_weights` est vide). Les rapports ne recopient pas les poids de `sources.yaml` eux-mêmes ; les valeurs ci-dessous sont celles du fichier actuel.

| Poids | Thèmes |
|---|---|
| 1,0 | voyage |
| 0,8 | région BFC, animés, BD, séries |
| 0,7 | france |
| 0,6 | international, sciences et nature, hôtellerie de luxe |
| 0,5 | économie alternative, économie et finance, environnement, psychologie, informatique, innovation, f1, moto, luxe, art |
| 0,4 | mécanique, danse, musique, mode, couture, crochet, broderie, architecture et design, vérification des faits |

### Place visée par famille : base → appliquée (au 31 décembre)

| Famille | 👍 / 👎 | Base | Au 31/12 | Écart |
|---|---|---|---|---|
| Sciences, innovation, écologie | 40 / 1 | 25,0 % | 31,5 % | +6,5 |
| Économie | 16 / 0 | 15,0 % | 18,9 % | +3,9 |
| Région Bourgogne-Franche-Comté | 2 / 0 | 5,0 % | 4,9 % | -0,1 |
| F1, moto, mécanique | 5 / 2 | 10,0 % | 9,8 % | -0,2 |
| Art et culture | 12 / 5 | 20,0 % | 19,1 % | -0,9 |
| Politique française | 3 / 1 | 5,0 % | 3,5 % | -1,5 |
| International et géopolitique | 1 / 0 | 10,0 % | 7,1 % | -2,9 |
| Voyage et art de vivre | 2 / 3 | 10,0 % | 5,2 % | -4,8 |

(Les 👍 / 👎 comptent ici les 93 votes ; les parts du 31/12 utilisent les 89 votes connus à la génération. Les 4 votes du 31 comptent à partir du 1er janvier : la politique française passera alors d'environ 3,5 % à 5,8 %.)

### Jour par jour

Chaque case : place visée en % (écart avec la base) / nombre d'articles de la famille sur les 7 derniers jours. Valeurs tirées des rapports d'édition, recalculées à partir des votes avec le même résultat (à l'arrondi près). Avant le 9 décembre, ce mécanisme n'existait pas.

| Date | Votes | Art et culture (20) | Sciences, innov., écologie (25) | Économie (15) | International (10) | Voyage (10) | F1, moto, méca (10) | Politique fr. (5) | BFC (5) |
|---|---|---|---|---|---|---|---|---|---|
| 09/12 | 0 | 20,0 (+0,0) / 5 | 25,0 (+0,0) / 11 | 15,0 (+0,0) / 7 | 10,0 (+0,0) / 5 | 10,0 (+0,0) / 5 | 10,0 (+0,0) / 2 | 5,0 (+0,0) / 8 | 5,0 (+0,0) / 3 |
| 10/12 | 3 | 18,4 (-1,6) / 7 | 27,5 (+2,5) / 13 | 15,3 (+0,3) / 7 | 10,2 (+0,2) / 4 | 10,2 (+0,2) / 6 | 10,2 (+0,2) / 4 | 3,1 (-1,9) / 6 | 5,1 (+0,1) / 3 |
| 11/12 | 11 | 20,8 (+0,8) / 8 | 30,9 (+5,9) / 16 | 14,2 (-0,8) / 6 | 11,3 (+1,3) / 5 | 9,4 (-0,6) / 6 | 5,8 (-4,2) / 4 | 2,9 (-2,1) / 6 | 4,7 (-0,3) / 3 |
| 12/12 | 17 | 20,3 (+0,3) / 9 | 34,4 (+9,4) / 19 | 14,4 (-0,6) / 7 | 10,1 (+0,1) / 5 | 8,5 (-1,5) / 6 | 5,3 (-4,7) / 4 | 2,7 (-2,3) / 5 | 4,3 (-0,7) / 3 |
| 13/12 | 20 | 19,4 (-0,6) / 10 | 35,8 (+10,8) / 21 | 13,8 (-1,2) / 8 | 9,7 (-0,3) / 6 | 9,7 (-0,3) / 7 | 5,1 (-4,9) / 3 | 2,6 (-2,4) / 4 | 4,1 (-0,9) / 3 |
| 14/12 | 25 | 18,5 (-1,5) / 11 | 37,0 (+12,0) / 24 | 14,7 (-0,3) / 9 | 9,2 (-0,8) / 6 | 7,8 (-2,2) / 7 | 5,0 (-5,0) / 3 | 2,5 (-2,5) / 2 | 5,4 (+0,4) / 4 |
| 15/12 | 26 | 18,2 (-1,8) / 13 | 37,7 (+12,7) / 26 | 14,4 (-0,6) / 9 | 9,1 (-0,9) / 6 | 7,7 (-2,3) / 7 | 5,0 (-5,0) / 4 | 2,5 (-2,5) / 1 | 5,3 (+0,3) / 4 |
| 16/12 | 27 | 19,5 (-0,5) / 14 | 36,9 (+11,9) / 27 | 14,2 (-0,8) / 7 | 9,0 (-1,0) / 6 | 7,6 (-2,4) / 6 | 5,0 (-5,0) / 4 | 2,5 (-2,5) / 2 | 5,2 (+0,2) / 4 |
| 17/12 | 32 | 16,5 (-3,5) / 12 | 38,3 (+13,3) / 27 | 14,2 (-0,8) / 9 | 9,0 (-1,0) / 6 | 7,6 (-2,4) / 6 | 6,6 (-3,4) / 4 | 2,6 (-2,4) / 2 | 5,2 (+0,2) / 4 |
| 18/12 | 39 | 16,0 (-4,0) / 11 | 37,3 (+12,3) / 26 | 18,1 (+3,1) / 10 | 8,7 (-1,3) / 6 | 6,0 (-4,0) / 6 | 6,4 (-3,6) / 4 | 2,5 (-2,5) / 3 | 5,1 (+0,1) / 4 |
| 19/12 | 43 | 15,8 (-4,2) / 11 | 36,8 (+11,8) / 25 | 19,2 (+4,2) / 12 | 8,6 (-1,4) / 5 | 5,9 (-4,1) / 6 | 6,3 (-3,7) / 5 | 2,5 (-2,5) / 2 | 5,0 (+0,0) / 4 |
| 20/12 | 50 | 14,7 (-5,3) / 12 | 34,3 (+9,3) / 24 | 20,4 (+5,4) / 12 | 8,0 (-2,0) / 4 | 6,9 (-3,1) / 6 | 7,3 (-2,7) / 6 | 2,5 (-2,5) / 2 | 5,9 (+0,9) / 4 |
| 21/12 | 53 | 15,6 (-4,4) / 14 | 33,5 (+8,5) / 21 | 19,7 (+4,7) / 12 | 7,7 (-2,3) / 5 | 6,7 (-3,3) / 7 | 8,4 (-1,6) / 6 | 2,5 (-2,5) / 2 | 5,7 (+0,7) / 3 |
| 22/12 | 58 | 14,4 (-5,6) / 12 | 33,9 (+8,9) / 21 | 20,3 (+5,3) / 13 | 7,8 (-2,2) / 5 | 6,8 (-3,2) / 7 | 8,5 (-1,5) / 6 | 2,5 (-2,5) / 2 | 5,8 (+0,8) / 4 |
| 23/12 | 60 | 14,4 (-5,6) / 10 | 33,9 (+8,9) / 24 | 20,4 (+5,4) / 13 | 7,8 (-2,2) / 6 | 6,8 (-3,2) / 8 | 8,4 (-1,6) / 4 | 2,5 (-2,5) / 1 | 5,7 (+0,7) / 4 |
| 24/12 | 66 | 15,5 (-4,5) / 12 | 33,5 (+8,5) / 24 | 20,1 (+5,1) / 12 | 7,7 (-2,3) / 6 | 6,7 (-3,3) / 6 | 8,3 (-1,7) / 3 | 2,5 (-2,5) / 2 | 5,6 (+0,6) / 5 |
| 25/12 | 66 | 15,5 (-4,5) / 12 | 33,6 (+8,6) / 22 | 20,2 (+5,2) / 13 | 7,7 (-2,3) / 5 | 6,7 (-3,3) / 6 | 8,3 (-1,7) / 4 | 2,5 (-2,5) / 2 | 5,5 (+0,5) / 6 |
| 26/12 | 66 | 15,5 (-4,5) / 11 | 33,6 (+8,6) / 23 | 20,2 (+5,2) / 11 | 7,7 (-2,3) / 5 | 6,8 (-3,2) / 6 | 8,3 (-1,7) / 5 | 2,5 (-2,5) / 3 | 5,5 (+0,5) / 6 |
| 27/12 | 71 | 15,1 (-4,9) / 11 | 32,8 (+7,8) / 24 | 19,7 (+4,7) / 11 | 7,5 (-2,5) / 5 | 5,3 (-4,7) / 5 | 10,6 (+0,6) / 7 | 3,7 (-1,3) / 3 | 5,3 (+0,3) / 4 |
| 28/12 | 71 | 15,1 (-4,9) / 11 | 32,9 (+7,9) / 24 | 19,7 (+4,7) / 11 | 7,4 (-2,6) / 5 | 5,4 (-4,6) / 5 | 10,5 (+0,5) / 8 | 3,7 (-1,3) / 3 | 5,3 (+0,3) / 3 |
| 29/12 | 74 | 16,1 (-3,9) / 12 | 32,5 (+7,5) / 23 | 19,5 (+4,5) / 12 | 7,3 (-2,7) / 4 | 5,3 (-4,7) / 4 | 10,3 (+0,3) / 8 | 3,6 (-1,4) / 2 | 5,2 (+0,2) / 5 |
| 30/12 | 82 | 17,1 (-2,9) / 12 | 32,2 (+7,2) / 22 | 19,3 (+4,3) / 12 | 7,3 (-2,7) / 4 | 5,3 (-4,7) / 5 | 10,1 (+0,1) / 8 | 3,6 (-1,4) / 2 | 5,1 (+0,1) / 5 |
| 31/12 | 89 | 19,1 (-0,9) / 13 | 31,5 (+6,5) / 22 | 18,9 (+3,9) / 11 | 7,1 (-2,9) / 5 | 5,2 (-4,8) / 5 | 9,8 (-0,2) / 7 | 3,5 (-1,5) / 3 | 4,9 (-0,1) / 4 |

### Effet visible dans les éditions

Part des articles publiés (éditions finales) par famille.

| Famille | 2-8/12 (avant votes) | 10-20/12 | 21-31/12 | Base → visée au 31/12 |
|---|---|---|---|---|
| Art et culture | 4,8 % (2) | 16,4 % (18) | 19,1 % (21) | 20,0 → 19,1 % |
| Sciences, innovation, écologie | 23,8 % (10) | 37,3 % (41) | 31,8 % (35) | 25,0 → 31,5 % |
| Économie | 9,5 % (4) | 13,6 % (15) | 17,3 % (19) | 15,0 → 18,9 % |
| International et géopolitique | 11,9 % (5) | 8,2 % (9) | 7,3 % (8) | 10,0 → 7,1 % |
| Voyage et art de vivre | 14,3 % (6) | 10,0 % (11) | 6,4 % (7) | 10,0 → 5,2 % |
| F1, moto, mécanique | 4,8 % (2) | 7,3 % (8) | 7,3 % (8) | 10,0 → 9,8 % |
| Politique française | 19,0 % (8) | 1,8 % (2) | 4,5 % (5) | 5,0 → 3,5 % |
| Région Bourgogne-Franche-Comté | 11,9 % (5) | 5,5 % (6) | 6,4 % (7) | 5,0 → 4,9 % |

Nombre d'articles : 42 en 7 éditions, puis 110 en 11, puis 110 en 11. L'édition du 9/12, jour du changement, n'est pas comptée.

**Prudence pour la comparaison avant / après** : le 9 décembre, l'édition est passée de 6 à 10 articles, la formule de note a changé et l'équilibre a été introduit ; le 15, la limite d'un article par source apparaît. La hausse des sciences ne vient donc pas que des votes. En revanche, les éditions du 21 au 31 suivent de près les places visées (Sciences 31,8 %, Économie 17,3 %, Voyage 6,4 %), et non les parts de base.

### Par thème : articles par édition, en moyenne

| Thème | 2-8/12 | 10-20/12 | 21-31/12 | Votes (👍 / 👎) |
|---|---|---|---|---|
| animés, BD, séries | 0,00 | 0,18 | 0,91 | 4 / 1 |
| psychologie | 0,14 | 0,64 | 1,00 | 11 / 0 |
| économie et finance | 0,29 | 0,64 | 0,91 | 7 / 0 |
| économie alternative | 0,29 | 0,73 | 0,82 | 9 / 0 |
| innovation | 0,14 | 0,64 | 0,64 | 8 / 0 |
| environnement | 0,14 | 0,73 | 0,55 | 6 / 0 |
| art | 0,14 | 0,73 | 0,45 | 4 / 1 |
| musique | 0,00 | 0,18 | 0,27 | 1 / 1 |
| mécanique | 0,14 | 0,27 | 0,36 | 2 / 0 |
| moto | 0,00 | 0,18 | 0,18 | 1 / 1 |
| architecture et design | 0,00 | 0,09 | 0,18 | 1 / 0 |
| informatique | 0,29 | 0,64 | 0,45 | 5 / 1 |
| vérification des faits | 0,14 | 0,18 | 0,27 | 3 / 0 |
| f1 | 0,14 | 0,27 | 0,18 | 2 / 1 |
| international | 0,71 | 0,82 | 0,73 | 1 / 0 |
| danse | 0,00 | 0,18 | 0,00 | 0 / 1 |
| mode | 0,00 | 0,00 | 0,00 | 0 / 0 |
| couture, crochet, broderie | 0,00 | 0,09 | 0,00 | 0 / 1 |
| luxe | 0,14 | 0,18 | 0,09 | 2 / 0 |
| voyage | 0,71 | 0,91 | 0,64 | 2 / 3 |
| région BFC | 0,71 | 0,55 | 0,64 | 2 / 0 |
| hôtellerie de luxe | 0,14 | 0,09 | 0,00 | 0 / 0 |
| sciences et nature | 0,57 | 0,91 | 0,27 | 7 / 0 |
| france | 1,14 | 0,18 | 0,45 | 3 / 1 |

Attention : avec 10 articles au lieu de 6, presque tous les thèmes peuvent monter en nombre.

## 4. Anomalies et limites

1. **Plafond atteint.** Avant le recalcul à 100 %, Sciences dépasse son maximum (50) depuis le 17/12 et Économie le sien (30) depuis le 22/12. Au 31/12, Sciences vaudrait 25 + 57 = 82 sans la borne. Les nouveaux 👍 sur ces familles sont sans effet sur leur chiffre avant recalcul.
2. **Des familles baissent sans avoir été rejetées.** International n'a reçu aucun 👎 (1 👍) et passe de 10 à 7,1 % ; la BFC et la moto/mécanique reçoivent des 👍 mais restent à leur base ou en dessous. C'est le recalcul à 100 % : quand une famille monte, les autres descendent. Ne pas voter revient à voter contre.
3. **Beaucoup plus de 👍 que de 👎** (81 contre 12) : les votes récompensent surtout les thèmes déjà très présents, qu'on a donc plus d'occasions d'aimer.
4. **Un 👎 n'écarte pas un thème.** Il touche la famille entière et jamais l'intérêt du thème. Exemple : « voyage » garde le poids maximal (1,0) malgré 3 👎 (pour 2 👍).
5. **Effet fort sur les familles, quasi nul sur les sources.** Le critère équilibre pèse 0,25 sur la note : quelques articles de retard suffisent pour passer de 0 à 1. Le bonus de source plafonne à 0,025, et se perd quand l'équilibre est déjà à 0 ou à 1.
6. **Suivi incomplet.** Les rapports notent les parts visées, mais ni les poids de thème ni le bonus des sources. Les rapports de mise à jour de 9 h 30 ne notent pas les parts. Les votes annulés ne laissent pas de trace. Aucun vote n'a été ignoré : le nombre pris en compte correspond chaque jour aux votes datés de la veille et avant.
7. **Des articles mal classés détournent des votes.** Un article sur les Houthis est rangé en « moto » (👎 le 10/12), un article sur le salaire du patron de Nvidia en « f1 » (👎 le 10/12), un menu du Nouvel An en « couture » (👎 le 16/12). Le vote pénalise alors une famille sans rapport avec ce qui a déplu.

Bonus de source au 1er janvier (recalculé, non noté dans les rapports) : au maximum (+0,10) pour franceinfo, Nature, France Culture, Le Monde Économie et Les Décodeurs ; les plus bas sont Dance Magazine, Science et The Guardian Travel (environ −0,03).

Projection, à titre d'illustration seulement : si les votes continuaient 30 jours au rythme de 4 par jour, répartis comme du 11 au 31/12, la place visée au 31/01 serait d'environ 28,5 % pour Sciences, 20,6 % pour Art et culture, 17 % pour Économie, 11 % pour F1/moto/mécanique, 6 % pour International et 5 % pour Voyage. L'écart avec la base s'installe durablement.

## 5. Recommandations (à décider, rien n'est modifié)

1. **Compter la préférence relative** : comparer le solde de votes d'une famille à son nombre d'articles publiés (taux de 👍), au lieu d'additionner les votes. Cela règle le plafond et la baisse des familles peu présentes.
2. **Faire agir le vote aussi sur le thème précis** (petit ajustement de son intérêt, borné, par exemple ± 0,2) pour qu'un 👎 sur la danse ne pénalise que la danse.
3. **Rendre l'effet visible** : noter dans chaque rapport les votes retenus, les parts avant recalcul et les bonus de source. En attendant, réduire le pas de 2 à 1 point ralentirait la saturation.

## Annexe : liste des votes

La date est celle du vote. Le titre vient de l'édition où l'article a été publié.

| Date | Vote | Thème | Source | Article |
|---|---|---|---|---|
| 09/12 | 👎 | art | Télérama | (titre introuvable, 10f8866bbd79) |
| 09/12 | 👍 | environnement | Reporterre | (titre introuvable, c3000156db00) |
| 09/12 | 👎 | france | franceinfo | (titre introuvable, 1796fc418a04) |
| 10/12 | 👍 | art | France Musique | L'invité du jour : le cinéaste Christophe Honoré |
| 10/12 | 👍 | environnement | Public Sénat | Agenda 2050 — Epi#004:AGENDA 2050 2026/2027 – Démographie |
| 10/12 | 👎 | f1 | The Guardian International | Jensen Huang to be paid $1 a year, Nvidia says in delayed filing |
| 10/12 | 👍 | informatique | France 24 | Le chiffrement sur internet en danger |
| 10/12 | 👍 | international | BBC News | What can Germany's far-right AfD do with its new power in the east? |
| 10/12 | 👍 | luxe | BBC News | Diana's 'revenge dress' sells for $5.8m at New York auction |
| 10/12 | 👎 | moto | Deutsche Welle | Houthis hit Saudi Arabia's iconic Kingdom Tower, 13 injuries reported |
| 10/12 | 👍 | sciences et nature | Nature | The Milky Way is blowing ‘superbubbles’ — vast map pinpoints dozens of them |
| 11/12 | 👍 | économie et finance | Public Sénat | Budget : « 3 ou 4 milliards » selon le gouvernement, « 10 à 12 milliards » pour le Sénat, mais combien manque-t-il pour arriver à un déficit de 5% en 2027 ? |
| 11/12 | 👍 | innovation | El País English | China uses automotive industry techniques to manufacture 15-minute military drones |
| 11/12 | 👍 | luxe | France Culture | Notre-Dame : la cathédrale de nos fantasmes sur le Moyen Âge ? |
| 11/12 | 👍 | psychologie | franceinfo | Age, sexe, situation familiale... Qui sont les 343 000 personnes sans domicile fixe dans l'Hexagone ? |
| 11/12 | 👍 | sciences et nature | Nature | AI researchers’ big fear: being responsible for a technology they do not control |
| 11/12 | 👍 | sciences et nature | Nature | Sperm ‘scissors’ help explain why mitochondria don’t have dad’s DNA |
| 12/12 | 👍 | informatique | CERT-FR | Multiples vulnérabilités dans le noyau Linux de Debian (11 décembre 2026) |
| 12/12 | 👍 | psychologie | Cerveau & Psycho | Trypophobie : l’origine de la peur des trous se dévoile |
| 12/12 | 👍 | voyage | ONU Tourisme | UN Tourism Announces Best Tourism Villages 2026: 49 Communities Advancing Tourism for Rural Development |
| 13/12 | 👍 | économie alternative | Le Monde Économie | « Le bitcoin pourrait devoir s’appuyer sur des mécanismes de coordination qu’il avait voulu dépasser » |
| 13/12 | 👍 | informatique | franceinfo | Le ministère de l'Economie de nouveau victime d'une cyberattaque, cette fois à la direction générale du Trésor |
| 13/12 | 👍 | région BFC | France 3 BFC | Sauveteuse en mer et infirmière : découvrez Emma Ninot candidate à Miss France 2027, qui porte les espoirs de la Franche-Comté |
| 13/12 | 👍 | sciences et nature | Nature | Ancient DNA traces the origins of European dog breeds |
| 13/12 | 👎 | voyage | TourMaG | Paris-CDG et Orly : le groupe ADP engage la modernisation de ses aéroports |
| 14/12 | 👍 | psychologie | Santé mentale | Soumission chimique : recommandations aux labos pharmaceutiques |
| 15/12 | 👍 | art | France Musique | Louis XIV : le Roi-Danseur |
| 16/12 | 👎 | couture, crochet, broderie | Modes et Travaux | Menu du Nouvel An : 4 idées de repas complets et sans stress pour le 31 décembre |
| 16/12 | 👍 | environnement | Carbon Brief | Q&A: Why China is joining ‘Corsia’ – and what it means for aviation emissions |
| 16/12 | 👍 | f1 | Autosport F1 | Ferrari drivers react to Vasseur's exit |
| 16/12 | 👎 | musique | France Musique | Soirée Les Surprises |
| 16/12 | 👍 | sciences et nature | Nature | How I’m using AI to help biologists reinvent discovery |
| 17/12 | 👍 | économie alternative | Alternatives économiques | La machine à cash des ports africains au cœur du procès Bolloré |
| 17/12 | 👍 | économie et finance | Le Monde Économie | Au Brésil, la semaine de travail de cinq jours entre en vigueur |
| 17/12 | 👍 | économie et finance | Les Décodeurs | Dans l’affaire « Cumcum », une fraude à l’impôt sur les dividendes, une victoire nette pour l’administration fiscale face à la Société générale |
| 17/12 | 👍 | informatique | IEEE Spectrum | Celebrating the IEEE Future Tech Explorers Challenge Champions |
| 17/12 | 👍 | innovation | France 24 | Google paie un milliard de dollars pour solder les poursuites sur l'IA destinée aux jeunes |
| 17/12 | 👍 | psychologie | France Culture | "C'est trop la honte" - Si présente dans l’enfance, la honte a-t-elle une fonction? |
| 17/12 | 👎 | voyage | Le Figaro Voyages | Ski en janvier : 10 beaux hôtels des Alpes à réserver à la dernière minute pour profiter des stations sans la foule |
| 18/12 | 👍 | économie alternative | France Culture | Réinventer l'amitié : Faire de l’amitié un mode de vie |
| 18/12 | 👍 | innovation | El País English | AI that turned mathematics upside down, named scientific milestone of the year |
| 18/12 | 👍 | psychologie | Nature Neuroscience | The path to brain individuality |
| 18/12 | 👍 | sciences et nature | Nature | Superconductors achieve temperature milestone after decades |
| 19/12 | 👍 | économie alternative | The Conversation Économie | Déficit commercial ou déficit public : lequel menace le plus l’avenir économique de la France ? |
| 19/12 | 👍 | économie et finance | franceinfo | Abattement fiscal des retraités, gel des APL, moyens pour les lycéens et étudiants… Voici les principales mesures qui vous concernent dans le budget 2027 adopté vendredi |
| 19/12 | 👍 | environnement | The Guardian Environment | ‘Worst dengue season in history’: El Niño fuels health emergency in Peru |
| 19/12 | 👍 | innovation | L'Agefi | Les batteries sont prêtes à révolutionner le système énergétique |
| 19/12 | 👍 | mécanique | Courrier international | Mise en pause d’usines Stellantis : “une solution de fortune” qui ne résout pas la crise |
| 19/12 | 👍 | région BFC | macommune.info | Cerrone, The Avener et MEUTE au programme du Saline Royale Live Festival 2027 |
| 19/12 | 👍 | voyage | Skift | U.S. Overseas Arrivals Drop 7%, Widening the Gap to 100 Million Visitors |
| 20/12 | 👍 | moto | Paddock GP | MotoGP, Jorge Martin n’aime-t-il pas sa 850cc Yamaha ? « On a l’impression de régresser, les 1000cc vont me manquer » |
| 20/12 | 👍 | musique | France Musique | Sonny Rollins en concert le 29 octobre 1982 au Théâtre du Châtelet à Paris (2/2) |
| 20/12 | 👍 | psychologie | Cerveau & Psycho | Burn-out : les premiers signes qui doivent alerter |
| 21/12 | 👎 | animés, BD, séries | Numerama | 6 épisodes de séries cultes à regarder absolument à Noël |
| 21/12 | 👍 | économie alternative | 01net | TikTok écope d’une amende : qu’est-ce qui pourrait changer sur le réseau social ? |
| 21/12 | 👍 | économie et finance | Le Monde Économie | Manifestations du 19 décembre : pour le dernier samedi avant Noël, les commerçants ont perdu 40 % de chiffre d’affaires par rapport à 2025, selon CCI France |
| 21/12 | 👍 | psychologie | Futura | Votre chat ressent-il votre bonheur ou votre stress ? Une étude révèle un lien hormonal étonnant |
| 21/12 | 👍 | sciences et nature | The Guardian Environment | Scientists discover first new land mammal in the US for 88 years |
| 22/12 | 👍 | innovation | Deutsche Welle | AI wedding bells set off alarm bells at OpenAI |
| 22/12 | 👍 | psychologie | Psychologies | Solstice d'hiver : pourquoi la journée la plus courte de l'année pourrait vous faire plus de bien que vous ne le pensez |
| 23/12 | 👍 | art | Deutsche Welle | Rare, massive mosaic unearthed at Alexander the Great's school |
| 23/12 | 👍 | économie alternative | Le Monde Économie | IA : comment l’Europe tente d’exister malgré la domination américaine et chinoise |
| 23/12 | 👍 | environnement | The Guardian Environment | Packed in cages, cowering and soiled – the ducks and geese force-fed and fattened for foie gras |
| 23/12 | 👍 | innovation | Ars Technica | "Pervert glasses" are just the start of the wearable surveillance nightmare |
| 23/12 | 👍 | psychologie | Nature Neuroscience | Schwann cells convert mechanical stress from nerve-invading cancer into pain |
| 23/12 | 👍 | vérification des faits | TechCrunch | FTC sues Roblox for allegedly deceiving parents about child safety |
| 26/12 | 👍 | f1 | Autosport F1 | FIA reflects on F1's 2026 rules: "Far more complex than we would like it to be" |
| 26/12 | 👍 | france | France Culture | Le Rasonque, nouveau traitement contre le cancer du pancréas |
| 26/12 | 👍 | mécanique | Car and Driver | These Are the New Cars We’re Most Excited to Drive in 2027 |
| 26/12 | 👍 | vérification des faits | Les Décodeurs | Jésus serait né en moins 7 avant lui-même, ou pourquoi nous devrions fêter l’année 2034 |
| 26/12 | 👎 | voyage | The Guardian Travel | 10 great UK winter walks with a cosy pub en route |
| 28/12 | 👍 | animés, BD, séries | El País English | Clint Eastwood’s love for (and indebtedness to) Mexico |
| 28/12 | 👍 | économie et finance | Bloomberg Markets | Trump Signals He’ll Allow China Chip Curbs to Become Law |
| 28/12 | 👍 | environnement | The Guardian Environment | Natural return: New Yorkers can now choose to be composted after death |
| 29/12 | 👍 | animés, BD, séries | Journal du Japon | Du shôjo au seinen, l’émancipation des lectrices face aux éditeurs |
| 29/12 | 👍 | économie alternative | Alternatives économiques | Atteindre le plein-emploi, le pari perdu du deuxième quinquennat Macron |
| 29/12 | 👍 | économie alternative | Le Monde Économie | Renforcement des pouvoirs des préfets : la réforme validée par le Conseil d’Etat |
| 29/12 | 👍 | économie et finance | franceinfo | Avec l'adoption du budget, 173 000 étudiants vont devoir choisir entre les aides au logement ou un avantage fiscal pour leurs parents à la rentrée 2027 |
| 29/12 | 👎 | informatique | Science | Springer Nature websites offline for days after cyberattack |
| 29/12 | 👍 | innovation | Frontiers in Psychology | Organizational trust, psychological safety, and attitudes toward artificial intelligence in educational organizations: a mixed-methods study |
| 29/12 | 👍 | psychologie | Psychologies | La psychiatre Marine Colombel nous invite à profiter de cette période entre Noël et le Nouvel An pour faire un choix déterminant pour 2027 |
| 29/12 | 👍 | vérification des faits | Les Décodeurs | Dans quelles conditions les Etats-Unis ont-ils le droit de mener une action militaire contre un autre pays ? |
| 30/12 | 👍 | animés, BD, séries | Courrier international | “Les Cœurs affamés”, de Nanni Moretti : plongée dans un tournage festif et amoureux |
| 30/12 | 👍 | architecture et design | Le Monde Patrimoine | La maison du général de Gaulle, à Colombey-les-Deux-Eglises, classée monument historique |
| 30/12 | 👍 | art | France Inter | La photographie à l'heure du smartphone et d'internet |
| 30/12 | 👎 | danse | Dance Magazine | (titre introuvable, fdfd83dd7b22) |
| 30/12 | 👍 | économie alternative | The Conversation Économie | L’ONU prépare une convention historique pour une fiscalité mondiale plus juste |
| 30/12 | 👍 | innovation | La Croix | Régulation de l’IA : cinq patrons de la tech convoqués au Congrès américain |
| 30/12 | 👍 | psychologie | Frontiers in Psychology | Sport motivation and skill learning in university elective courses: sport education model versus traditional instruction |
| 31/12 | 👍 | animés, BD, séries | Les Décodeurs | Les bandes dessinées et mangas préférés des lecteurs du « Monde » en 2026 |
| 31/12 | 👍 | france | franceinfo | Le Conseil constitutionnel valide l'essentiel du budget de l'Etat et de la Sécu pour 2027, mais censure la taxe sur les rendez-vous médicaux non honorés |
| 31/12 | 👍 | france | France Culture | Près de 190 millions d'entrées au cinéma vendues en 2026 en France, meilleure année depuis 2019 |
| 31/12 | 👍 | informatique | Deutsche Welle | Google's Gemini AI code stolen by unknown hacker |
