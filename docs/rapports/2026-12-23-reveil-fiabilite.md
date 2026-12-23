# 2026-12-23 — Suzette Réveil : réveil muet, plantage, secondes, fondus, préparation

Branche `reveil-fiabilite` (issue de `reveil`). Diagnostic fait à partir des journaux du téléphone (usagestats,
exit-info, tombstone).

## Causes
- **23/12, 10 h, voix jamais entendue** : le service démarre au premier plan à 10:00:04, puis le perd à 10:01:05,
  à la fin de la minute de musique.
  - Media3 jugeait que rien ne jouait pendant la fabrication de la voix et retirait le premier plan, avec la même
    notification (id 42) que le réveil.
  - Écran éteint, Samsung gelait alors le processus, d'où l'écran qui « charge en boucle ».
  - La voix passait en outre sur le volume « média », qui peut être à zéro.
- **19/12, 8 h 37, plantage natif** (SIGABRT dans libonnxruntime) : le modèle de voix était libéré pendant
  qu'une synthèse tournait encore sur un autre fil.

## Corrections
- Premier plan gardé de la sonnerie à la fin de la voix : `onUpdateNotification` et `onTaskRemoved` neutralisés
  pendant le réveil, notification Media3 passée en id 43.
- Voix sur le flux **alarme** (`USAGE_ALARM`), avec un focus audio demandé à la main.
- Voix sherpa sur un seul fil ; la libération passe après la synthèse en cours.
- Musique réglable en **secondes** (0, ou 10 s à 60 min). L'ancien réglage en minutes est repris × 60.
- **Fondu enchaîné** : la musique continue tant que la voix n'est pas prête, puis baisse sur 4 s pendant que la voix
  monte sur 1,5 s. Fondu de 0,8 s sur Arrêter et Rappel.
- **Préparation 15 min avant** : LifeQuest, météo et toute la voix sont fabriqués à l'avance et mis en cache. À la
  sonnerie, la voix démarre aussitôt. Sinon (rappel, préparation ratée), elle est fabriquée en direct.
- Tests A-221 à A-233 et A-251 ; scénarios manuels A-234 et A-235.

## Vérifié
- `:reveil:testDebugUnitTest :reveil:assembleDebug` : 67 tests, sans échec ; APK avec armeabi-v7a.

## Non vérifié
- Le comportement sur le téléphone : gel Samsung, préparation en veille par Tailscale, fondu à l'oreille.

## Limites
- Agenda et météo figés 15 min avant la sonnerie.
- Un réveil entre 00:00 et 00:15 n'est pas préparé à l'avance.
- Pas de fondu à la fin naturelle de la voix.
- Un appel entrant ne met plus la voix en pause.
