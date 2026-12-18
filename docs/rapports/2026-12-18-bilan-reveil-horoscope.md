# 2026-12-18 — Bilan : Suzette Réveil (F46) et horoscope hebdomadaire (F47)

Branche `reveil-separe-horoscope-hebdo`. Décisions : solution C (« très simple »), plus d'horoscope quotidien,
chronique hebdomadaire approfondie lue le dimanche avec un onglet à part.

## Fait
- **Serveur** :
  - plus de `wake` ni d'appel « réveil » ; contrat `schema_version` 3 ;
  - `suzette/weekly.py` : le dimanche, un appel Flash rédige la semaine (7 jours, humeur, points de vigilance) d'après les
    transits calculés, avec un repli calculé si l'IA échoue ;
  - rubrique `horoscope_semaine` avant `cloture` ;
  - `GET /v1/horoscope/latest`.
  - Budget : 6 appels par nuit en semaine et 7 le dimanche (au lieu de 7 chaque nuit).
- **Journal (`android/app`)** :
  - réveil, agenda, tâches et notification plein écran retirés ;
  - onglet « Horoscope » (7 cartes, détail du jour, chroniques, écoute, cache hors ligne) ;
  - correction : un segment sans audio ne fait plus échouer le téléchargement.
- **Suzette Réveil (`android/reveil`, `com.example.suzettereveil`)** :
  - copie du réveil, avec la même voix siwis et sherpa 1.13.8 en armeabi-v7a ;
  - météo par Open-Meteo directement ;
  - agenda et tâches LifeQuest (`/api/v1/day`, `/api/v1/tasks/today`, jeton d'appareil `Bearer`), lus la veille à
    21 h et avant la sonnerie, avec cache ; repli sur l'agenda du téléphone et ToDoToday ;
  - réveil désactivé par défaut ; trafic en clair interdit (LifeQuest en HTTPS par `tailscale serve`).

## Vérifié
- `scripts/tests.sh --build` : pytest vert, 131 tests pour le journal et 48 pour Réveil, sans échec ; les deux APK sont
  construites (145 et 143 Mo) avec armeabi-v7a.
- Scénarios A-176 à A-217 ; scénarios du réveil quotidien et de l'horoscope quotidien marqués « Retiré V4 ».
- **Bug corrigé** (signalé le 18/12, A-218, A-219) : après la sonnerie, la voix était ajoutée derrière la sonnerie arrêtée et ne jouait jamais ; aucun verrou anti-veille. Corrigé dans Suzette Réveil.
- **Non vérifié** sur le téléphone : la sonnerie et la voix, l'onglet, la chronique d'un vrai dimanche et
  l'accès à LifeQuest (le téléphone n'a pas encore Tailscale). Pas encore déployé.

## Reste à faire
- Déployer le serveur et installer les deux APK (`adb install -r`), puis régler Suzette Réveil.
- Tailscale sur le téléphone et `tailscale serve` sur le serveur LifeQuest (session du serveur), puis créer un jeton
  d'appareil.
- Plus tard : l'app du journal embarque encore sherpa et la voix (~120 Mo), qui ne servent plus qu'au repli de lecture.
  On pourrait la remplacer par la voix du téléphone. `hour` et `days` restent dans les réglages du journal pour le
  téléchargement anticipé.

## Agents
- 3 explorations Sonnet (~140 000 tokens, < 1 min chacune).
- 3 agents de réalisation Sonnet :
  - serveur : 131 000 tokens, 8 min ;
  - journal : 187 000 tokens, 8 min ;
  - Réveil : 201 000 tokens, 11 min, dans un worktree.
- Total ≈ 660 000 tokens.
- À éviter :
  - le worktree est parti de `main` au lieu de la branche : il aurait fallu commiter la branche avant de le créer
    depuis le bon point ;
  - le chemin audio n'était pas fixé dans le contrat (écart corrigé à la relecture) ;
  - la numérotation des tests de Réveil a été renommée à la main.
