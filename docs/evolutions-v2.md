# The Suzette Time — évolutions V2 (spécification, 9 décembre 2026)

Complète `cahier-des-charges.md` (F1 à F24). Origine : `rapports/2026-12-09-analyse-editions.md`.
Les scénarios `A-xx` correspondants seront ajoutés à `tests/ACCEPTATION.md` avec le code de chaque lot.

## Deux rendez-vous par jour

| Rendez-vous | Heure | Contenu | Où il est fabriqué |
|---|---|---|---|
| **Réveil** | heure réglable, musique réglable (existant : F16) | Météo, agenda, tâches avec conseils, horoscope. Pas de nouvelles. | Texte de liaison sur le téléphone (agenda et tâches ne quittent jamais le téléphone) ; météo et horoscope préparés par le serveur dans la nuit. |
| **Journal de 10 h** | 10 h, notification « lettre » | Une papier (6 articles en version longue) et audio d'environ 10 min (3 dossiers détaillés). | Serveur : première édition la nuit, mise à jour vers 9 h 30. |

## Exigences

| Id | Exigence |
|---|---|
| F25 | **Thème par le contenu.** Le thème d'un article est décidé par son contenu, puis son titre, puis sa source. Un article d'un journal national qui parle de la Bourgogne-Franche-Comté est classé `region_bfc` ; un article d'un journal régional qui parle d'un autre pays est reclassé (jamais écarté pour cette seule raison). La BFC est reconnue à ses lieux : départements 21, 25, 39, 58, 70, 71, 89, 90, villes et communes. |
| F26 | **Étiquettes multiples.** Chaque article reçoit plusieurs étiquettes (thèmes secondaires, lieux, personnes, organisations, sujet suivi comme « présidentielle 2027 »). Elles servent au tri et aux liens, pas à l'affichage. |
| F27 | **Équilibre sur 7 jours** (parts réglables, cible approximative) : art et culture 20 %, sciences, innovation et écologie 25 %, économie 15 %, international et géopolitique 10 %, voyage et art de vivre 10 %, F1, moto et mécanique 10 %, politique française 5 %, région BFC 5 %. Une famille en retard sur la semaine reçoit un bonus ; une famille en avance, un malus. |
| F28 | **👍 / 👎 par article** dans l'application ; envoyés au serveur, ils ajustent peu à peu les parts et les poids, sans jamais dépasser des bornes (un thème ne disparaît pas sur un seul 👎). |
| F29 | **Mémoire d'un mois.** Pour chaque article publié : résumé, étiquettes, vecteur, date. Un nouvel article sur un sujet déjà traité dans le mois est relié (« Nous vous en parlions lundi… »). Au-delà d'un mois : archivage (texte gardé, audio supprimé). |
| F30 | **Articles en réserve.** Un article bien noté mais écarté (place, équilibre, remplacement de 9 h 30) est gardé pour le lendemain, avec sa fraîcheur qui continue de baisser. |
| F31 | **Mise à jour de 9 h 30.** Nouvelle collecte ; si une nouvelle plus importante est arrivée : elle remplace l'article le moins pertinent du jour, ou complète l'article du même sujet s'il existe (par exemple une campagne électorale déjà traitée). L'article remplacé part en réserve (F30). |
| F32 | **Trois dossiers audio.** Les 3 meilleurs articles selon l'équilibre F27 sont racontés en dossiers : qui, quoi, où, quand, pourquoi, conséquences ; auteur et, si on la connaît, son expertise ; plusieurs sources croisées. Contexte : (a) autres articles gratuits du même sujet, (c) recherche complémentaire (voir « Gemini », limites de la gratuité). Ce qui vient d'ailleurs que de l'article est dit comme tel. |
| F33 | **Une papier en version longue** : les 6 articles ont un résumé de plusieurs paragraphes ; les 3 dossiers ont aussi leur version écrite. Les résumés écrits restent neutres, sans ton radio. |
| F34 | **Audio d'environ 10 min, par rubriques.** Chaque rubrique a une introduction qui la relie à la précédente et une conclusion qui l'annonce terminée, pour comprendre à l'oreille qu'on change de sujet. Modèle : `inspiration/radionews.txt`. |
| F35 | **Ton TSF des années 30, pour l'audio seulement.** Diction très articulée, vocabulaire très soutenu et savant, phrases détaillées, connecteurs logiques entre les idées. L'esthétique visuelle actuelle ne change pas. |
| F36 | **Réveil en texte suivi.** Météo avec conseil (givre, neige, parapluie), agenda dans l'ordre, puis conseils sur les tâches selon des règles sur le téléphone (échéance proche, retard, priorité de ToDoToday), puis horoscope. Modèle : `inspiration/reveil.txt`. |
| F37 | **Horoscope plus précis et varié.** Aspects de la Lune du jour avec les points natals, phase lunaire, un domaine de vie (argent, travail, relations, santé), jour chinois (tronc, branche, élément) comparé au thème de naissance ; les horoscopes des 7 derniers jours sont fournis pour ne pas se répéter. |
| F38 | **Écran radio** : sous-titres sous le lecteur (plus par-dessus), présentation revue dans le style actuel. |
| F39 | **Rapport d'analyse** : chaque rapport garde les 25 candidats avec leur score détaillé ; analyse d'un mois vers le 2 janvier 2027. |

## Gemini : budget d'appels (offre gratuite)

Limites constatées par des tiers en octobre 2026, à vérifier dans AI Studio (page « Rate limits ») :
**Flash environ 20 requêtes par jour, Flash-Lite environ 500 par jour**, par projet. La recherche Google intégrée
(« grounding ») serait payante ou indisponible pour les nouveaux comptes gratuits : la piste (c) passera donc par une
recherche gratuite faite par le serveur (autres flux, Wikipédia pour l'auteur et le contexte), à confirmer.

| Étape | Modèle | Appels par jour |
|---|---|---|
| Nuit : classement, thèmes, étiquettes, importance des ~40 candidats | Flash-Lite | 1 |
| Nuit : horoscope | Flash-Lite | 1 |
| Nuit : analyse et résumé écrit d'un dossier | Flash | 3 |
| Nuit : résumés longs des 3 autres articles | Flash-Lite | 1 |
| Nuit : rédaction de la radio (rubriques, liens, conclusions) | Flash | 1 |
| 9 h 30 : classement des nouveautés | Flash-Lite | 1 |
| 9 h 30, seulement s'il y a un remplacement : nouveau dossier, nouvelle radio | Flash | 0 à 2 |
| **Total** | | **Flash 4 à 6, Flash-Lite 4 ; 10 au plus** |

Marge : sur 20 appels Flash, il en reste 14 pour les nouveaux essais en cas de surcharge. Le plafond
`max_llm_calls` (3 aujourd'hui) passe à un plafond par modèle et par jour.
