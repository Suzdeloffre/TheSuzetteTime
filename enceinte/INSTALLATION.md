# Installation sur le serveur

Prérequis : Docker, PipeWire dans la session de l'utilisateur (`enable-linger`), enceinte associée.

1. Copier ce dossier dans `~/suzette-enceinte`, puis `docker compose build`.
2. `.env` : `ENCEINTE=AA:BB:CC:DD:EE:FF` (adresse Bluetooth de l'enceinte).
3. `scripts/reglages.sh` : demande l'adresse et le jeton de The Suzette Time, fabrique le jeton du lecteur.
4. `cp scripts/suzette-enceinte.service ~/.config/systemd/user/`, puis `systemctl --user daemon-reload` et
   `systemctl --user enable --now suzette-enceinte`.
5. `sudo tailscale serve --bg --https=8444 http://127.0.0.1:8100`
6. Sur l'ordinateur : `scripts/relier-satanael.sh utilisateur@serveur https://serveur.reseau.ts.net:8444`
7. Bouton de l'enceinte : `cp hote/suzette-touches.service ~/.config/systemd/user/`, `systemctl --user daemon-reload`, puis
   `systemctl --user enable --now suzette-touches`. Le droit de lire les touches vient de la règle udev de Gargouille
   (`Gargouille/swift/INSTALLATION.md`, étape 8).
