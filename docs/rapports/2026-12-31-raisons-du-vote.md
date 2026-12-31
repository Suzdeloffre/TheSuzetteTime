# Raisons du vote (31/12/2026)

Suite de `2026-12-31-poids-et-votes.md` : l'utilisatrice veut dire pourquoi elle vote, et que le vote ne baisse
plus toute une rubrique pour une question de forme (exemple : une liste de randonnées a fait baisser Voyage).

- Après 👍 ou 👎, une liste déroulante facultative : une raison, puis « Valider » (ou « Sans raison »).
  👎 : trop court, pas assez de contexte, déjà vu, liste, pub, superficiel, pas mon sujet, confus ou mal expliqué,
  partial, trop loin de moi. 👍 : complet, intéressant, original, instructif, bon sujet, léger, utile au quotidien,
  bien raconté (listes choisies par l'utilisatrice).
- Effet : « pas mon sujet », « bon sujet », « intéressant » et un vote sans raison bougent la famille et la source ;
  les raisons de forme bougent la source seulement ; « déjà vu » et « trop loin de moi » sont seulement comptés.
  Table unique dans `serveur/suzette/balance.py` (`REASONS`) et `docs/contrat-edition.md`.
- Le titre de l'article est gardé avec le vote, pour l'étape suivante (refus récents montrés au tri, « Pourquoi ce sujet ? »).
- Corrigé : `markSent` perdait une raison ajoutée pendant un envoi (test A-335).
- Nettoyage : fonction de l'horoscope prévue pour le réveil supprimée, mention du réveil retirée des consignes de la radio.
- Tests : A-320 à A-328 (serveur), A-330 à A-338 (app, A-338 à la main). `scripts/tests.sh --build` passe.
- Agents : deux Sonnet en parallèle (serveur environ 95 k jetons, app environ 90 k), plus un pour l'analyse (120 k).
