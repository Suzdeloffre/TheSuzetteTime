# Sortie de la radio : téléphone ou enceinte (31/12/2026)

- Le bouton Gargouille de la lettre joue sur la sortie par défaut : « à la maison » (enceinte Flip 6, jouée par le
  Swift) ou « ailleurs » (téléphone). La maison se reconnaît au Wi-Fi mémorisé par « Ce Wi-Fi est la maison ».
- Une ligne sous Gargouille dit où joue la radio et permet de changer en cours d'écoute (même rubrique, même seconde).
- L'action « Écouter » de la notification (id 1) joue toujours sur le téléphone (accord avec Satanael), A-315.
- Enceinte éteinte ou lecteur injoignable : aucun son ailleurs, la lettre propose « Jouer ici ».
- Tests A-300 à A-315 (A-313 et A-314 à la main) ; 162 tests JVM passent.
- Dépend du lecteur de l'enceinte (branche `journal-enceinte`) et du `tailscale serve` du port 8444, pas encore fait.
- Fait par un agent Sonnet (environ 150 k jetons, 14 min avec la correction d'« Écouter »).
