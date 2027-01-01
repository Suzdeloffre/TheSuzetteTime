# La radio sur l'enceinte

Joue la radio de The Suzette Time sur l'enceinte Bluetooth de la maison, depuis le petit serveur. Satanael (ordinateur) et,
plus tard, l'application du téléphone ne font qu'envoyer « lecture », « pause » et « arrêt ».

Fait partie de The Suzette Time, dans son propre conteneur : réseau et secrets séparés de LifeQuest, de Satanael et de
Gargouille.

- `lecteur/` : le programme (Python, bibliothèque standard, et mpv pour le son).
- `hote/` : hors Docker, lit le bouton de l'enceinte (`touches.py`) ; un appui met en pause ou reprend, deux arrêtent.
- `compose.yaml`, `scripts/suzette-enceinte.service` : le conteneur, lancé par la session de l'utilisateur du serveur.
- [INSTALLATION.md](INSTALLATION.md), [SECURITE.md](SECURITE.md).

Tests : `python3 -m unittest discover -s tests -t .` (lancés aussi par `scripts/tests.sh` du projet).

## Commandes
Toutes demandent `Authorization: Bearer <jeton du lecteur>`.

| Route | Effet |
|---|---|
| `GET /v1/etat` | `etat` (`lecture`, `pause`, `arret`), `rubrique`, `secondes`, `edition`, `enceinte` (allumée ou non) |
| `POST /v1/lecture` | lance la radio du jour, ou reprend ; 409 `enceinte_eteinte` si l'enceinte est éteinte |
| `POST /v1/lecture` avec `{"rubrique": titre, "secondes": n}` | commence à cet endroit : la radio vient d'un autre appareil |
| `POST /v1/pause` | met en pause |
| `POST /v1/arret` | arrête ; `reprise` donne la rubrique et les secondes où elle en était |
| `POST /v1/touche` | bouton de l'enceinte : pause ou reprise ; ne démarre jamais la radio |
| `POST /v1/touche/double` | deux appuis : arrêt complet |
| `GET /v1/emission` | liste des rubriques et de leurs fichiers, pour écouter sur un autre appareil |

Le son inaudible de Gargouille (« Gargouille veille »), qui garde l'enceinte allumée la nuit, ne compte pas comme une
enceinte occupée.

L'enceinte éteinte pendant l'écoute met la radio en pause. Rien ne sort jamais des haut-parleurs du serveur.
