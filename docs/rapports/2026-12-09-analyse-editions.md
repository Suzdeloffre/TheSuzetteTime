# Analyse des éditions du 2 au 9 décembre 2026

Source : `edition.json` et `rapport.json` des 8 éditions du compartiment `gs://…-suzette` (lecture seule).
Objet : préparer les améliorations demandées (thèmes, poids, radio en deux temps, abonnement Gemini, résumés croisés).

## Constats chiffrés

| Constat | Preuve |
|---|---|
| Le thème vient du **flux**, jamais du contenu (`collect.py`, `theme=feed.theme`). | Le Bien Public (`bienpublic.com/rss`) est le fil national du groupe : « Allemagne. L'extrême droite… » (9/12), « Nidal Hasan fusillé » aux États-Unis (6/12), « Fabien Roussel dans le Pas-de-Calais » (7/12), tous classés `region_bfc`. Israël classé `france` (franceinfo, 7/12), EPR2 classé `informatique` (Next, 9/12), Air France-KLM classé `hotellerie_luxe` (Skift, 4/12). |
| `region_bfc` est sur-représenté par des faux positifs. | 7 articles `region_bfc` sur 52, dont 3 hors région. |
| Les thèmes « fond » sont écrasés par l'actualité. | Sur 52 articles : `france` 10, `international_geo` 6, `voyage` 6 (poids 1,0) ; couture, danse, musique, architecture : 0. L'importance G (titres similaires) favorise les sujets repris par les 16 flux « France » ; un article de couture a toujours G = 0,2. |
| Le poids du thème pèse peu. | `interest` = 0,25 × poids : un thème à 1,0 et un à 0,5 ne diffèrent que de 0,125, moins que l'écart d'importance entre un sujet repris partout et un sujet de niche (0,16). |
| Redondance trop faible. | 9/12 : deux articles AfD (Bien Public + Deutsche Welle) et deux EPR2 (Reporterre + Next) gardés. Poids redondance 0,1. |
| Gemini tourne surtout sur le modèle de secours. | `flash-lite` pour les deux appels 6 jours sur 7 ; le 2/12, 402 RESOURCE_EXHAUSTED (script modèle). |
| La radio est courte et incomplète. | 281 à 745 mots, 1,9 à 5 min. Le 9/12, 10 articles retenus mais la rubrique nouvelles n'en lit que 5 (232 mots). Sortie de Gemini : 730 à 1 065 jetons seulement. |
| Consignes non suivies. | « mil neuf cent quarante-cinq » alors que les années restent en chiffres ; consignes-radio.md contient un paragraphe dupliqué et une ligne cassée (« Pas d'émojis… (%, €, °) ## Mots étrangers »). |
| Pas de mémoire du contenu passé. | `historique.json` ne garde que titre, thème, URL sur 30 jours : impossible de dire « suite de l'affaire évoquée mardi ». |

## Historique disponible

8 éditions (2 au 9 décembre). Un mois complet sera disponible vers le 2 janvier ; le compartiment garde 120 jours.
Les rapports ne gardent que les 10 premiers rejetés : pour analyser les choix, il faudrait garder les 25 candidats.

## Pistes (à arbitrer)

1. Classement par le contenu : filtre géographique BFC (communes, départements 21-25-39-58-70-71-89-90), thèmes
   multiples par similarité avec une description de chaque thème, étiquettes et thème vérifiés par l'appel de tri.
2. Remplacer les flux généralistes classés « région » par les éditions locales.
3. Poids : interest à la hausse, importance G relative au thème (comparée aux autres articles du même thème).
4. Historique enrichi : résumé, étiquettes, entités, vecteur ; liens « suite de » entre éditions.
5. Radio en deux temps : flash du réveil, journal de 10 h.
6. Gemini : un appel par rubrique plutôt qu'un seul ; nom de modèle figé plutôt que `-latest` ; contrôle du nombre
   d'articles lus et nouvel essai si un article manque.

## Décisions du 9 décembre (réponses aux questions)

- Thème : le **contenu** prime sur le titre et la source. Un article national qui parle de la BFC est classé BFC ;
  un article du Bien Public sur l'Allemagne est **reclassé** (international), pas écarté.
- Plusieurs étiquettes par article ; elles servent au tri et aux liens, pas à l'affichage.
- Équilibre sur la semaine en pourcentages (proposition de départ : 15 % politique, 30 % sciences et innovation,
  30 % art et culture, 20 % international, 10 % autres) ; préférences : économie, culture, écologie, voyage, puis politique.
- Boutons 👍 / 👎 par article pour ajuster les poids.
- **Réveil** (heure et musique réglables) : météo, agenda, tâches, horoscope plus précis ; pas de nouvelles.
- **Journal de 10 h** : notification lettre, version papier et audio d'environ 10 min, 3 sujets détaillés en dossiers
  (qui, quoi, où, quand, pourquoi, conséquences, auteur et expertise), résumés de plusieurs paragraphes à l'écrit.
- Liens avec le passé sur un mois ; au-delà, archivage.
- Garder les 25 candidats dans chaque rapport pour l'analyse d'un mois.
- Ton : diction de la radio des années 30, vocabulaire très soutenu, savant, avec liens et connecteurs logiques.
  Exemples de l'utilisatrice : `inspiration/reveil.txt`, `inspiration/radionews.txt`.

## Constat complémentaire : horoscope répétitif

`compute_facts` garde les 6 transits les plus serrés (orbe 3°) : ce sont surtout les planètes lentes, qui ne changent
presque pas d'un jour à l'autre ; la Lune, seule à bouger vraiment chaque jour, en sort souvent. Ni phase lunaire,
ni maisons, ni domaine de vie (travail, argent, relations), ni mémoire des horoscopes précédents.

## Lot B : simulation de l'équilibre et poids (9 décembre)

### Résultat de la simulation de l'A-90 (graine 3, 42 articles)

| Famille | Cible (sur 42) | Avec l'équilibre | Sans l'équilibre |
|---|---|---|---|
| Art et culture | 8,4 | 8 | 8 |
| Sciences, innovation, écologie | 10,5 | 11 | 10 |
| Économie | 6,3 | 6 | 1 |
| International | 4,2 | 4 | 2 |
| Voyage et art de vivre | 4,2 | 5 | 13 |
| F1, moto, mécanique | 4,2 | 4 | 1 |
| Politique française | 2,1 | 2 | 3 |
| Région BFC | 2,1 | 2 | 4 |

Écart maximal : 0,8 article avec l'équilibre, 8,8 sans (voyage).

### Poids proposés (`reglages.yaml`)

`interest` 0,30 (avant 0,25), `novelty` 0,20, `importance` 0,10 (0,20), `freshness` 0,10, `source` 0,05 (0,10),
`rotation` 0 (0,10, remplacée par l'équilibre), `redundancy` 0,20 (0,10), `balance` 0,25. Somme des termes positifs : 1,0.

## Bilan des lots A, B, C (9 décembre)

- Trois agents Sonnet en parallèle, chacun dans son worktree, avec des fichiers séparés ; contrats communs posés avant
  (champs d'`Article`, blocs `classification`, `balance`, `memory` des réglages). Environ 400 000 jetons au total
  (A environ 110 000, en deux passes ; B environ 150 000 ; C environ 75 000), 8 à 10 minutes chacun.
- Intégration par la session principale : `generate.py` (réserve, classement, votes, liens, réserve sauvegardée, rapport),
  test du pipeline A-101, archives copiées pour tous les mois de l'historique (A-105).
- Calibrage du classement avec le vrai modèle sur les 52 articles de la semaine : les 3 faux BFC sortent, Israël passe en
  international ; restent discutables Jensen Huang → `verification_faits`, EPR2 (Next) en `informatique`. Le tri par
  Gemini (thème et étiquettes de la shortlist) corrige ensuite les 25 candidats.
- À éviter la prochaine fois : deux worktrees sont partis de `main` et non de la branche des contrats (les agents ont
  dû se recaler) ; les numéros de scénarios doivent être réservés par lot avant le lancement (A-90/A-91 en double).

## Bilan des lots D et E (9 décembre)

- Quatre agents Sonnet en parallèle (réveil serveur, journal serveur, réveil appli, journal appli), environ 540 000 jetons
  (journal serveur environ 240 000, 19 minutes ; les autres 70 000 à 125 000, 3 à 7 minutes). Contrat V2 posé avant
  (`docs/contrat-edition.md`, `Edition.kt`, `RadioMode.kt`).
- Relecture de la session principale :
  - conseils sur les tâches : « vous occuper de le dossier » (faute que le test validait), reformulés avec deux-points ;
  - textes parlés du réveil : les balises de prononciation anglaise étaient retirées avant la synthèse ;
  - l'horoscope parlé n'était pas mémorisé pour éviter les répétitions ;
  - deux tests dépendaient du vrai `naissance.yaml` : aucun test ne lit plus ce fichier (conftest) ;
  - audio du réveil non téléchargé par l'application (signalé par un agent, corrigé par un autre, A-141).
- Déploiement : sans `.gcloudignore`, `gcloud builds submit` envoyait tout le dossier `serveur/` (1,3 Go : `.venv`,
  modèles, `sortie/`, `naissance.yaml`) dans le compartiment Cloud Build du projet. Ajout de `serveur/.gcloudignore`
  (45 fichiers envoyés désormais). Les anciennes archives restent dans `gs://…_cloudbuild/source/`.
- À éviter : les worktrees partent de `main` (f2d4837) et non de la branche courante ; chaque agent a dû se recaler.

## Première génération réelle V2 (9 décembre, 17 h)

Édition version 2 complète : 7 appels Gemini (5 sur Flash-Lite, Flash étant surchargé), 1 122 mots, 7 min 30 de
journal en 6 rubriques, réveil en 2 rubriques audio. Deux défauts de sélection, corrigés (A-145, A-146) :
- le tri Flash-Lite a réécrit le thème de 25 candidats sans rapport avec le contenu (Houthis → `moto`, Airbus → `f1`) ;
  l'équilibre de la semaine a ensuite favorisé ces familles en retard : l'attaque des Houthis est devenue dossier n° 2 ;
- « Bonjour chez vous ! » (programme télé du flux Public Sénat), noté 0,1 par l'IA, a été retenu.
