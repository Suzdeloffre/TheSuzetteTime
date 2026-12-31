#!/bin/bash
# À lancer sur l'ordinateur : donne à Satanael l'adresse et le jeton du lecteur, sans les afficher.
set -eu
[ $# = 2 ] || { echo "Usage : $0 utilisateur@serveur https://adresse:8444"; exit 1; }
umask 077
mkdir -p ~/.config/satanael
ssh "$1" cat suzette-enceinte/secrets/lecteur_jeton | python3 -c '
import json, os, sys
token = sys.stdin.read().strip()
if len(token) < 32: sys.exit("Jeton du lecteur introuvable")
path = os.path.expanduser("~/.config/satanael/radio.json")
with open(path + ".part", "w") as f: json.dump({"adresse": sys.argv[1].rstrip("/"), "jeton": token}, f)
os.replace(path + ".part", path)
print("Satanael est relié au lecteur.")' "$2"
