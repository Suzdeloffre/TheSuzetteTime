#!/bin/bash
# À lancer sur le serveur : demande les réglages sans les afficher et les range dans secrets/.
set -eu
cd "$(dirname "$0")/.."
umask 077
mkdir -p secrets cache
read -rp "Adresse du serveur The Suzette Time (https://…) : " url
case "$url" in https://*) ;; *) echo "L'adresse doit commencer par https://"; exit 1 ;; esac
read -rsp "Jeton de The Suzette Time (rien ne s'affiche) : " jeton; echo
[ -n "$jeton" ] || { echo "Jeton vide"; exit 1; }
code=$(printf 'header = "Authorization: Bearer %s"\n' "$jeton" | curl -s -m 60 -o /dev/null -w '%{http_code}' -K - "${url%/}/v1/editions/latest" || true)
[ "$code" = 200 ] || { echo "The Suzette Time a refusé (code $code) : rien n'est enregistré."; exit 1; }
printf '%s' "${url%/}" > secrets/suzette_url
printf '%s' "$jeton" > secrets/suzette_jeton
[ -s secrets/lecteur_jeton ] || python3 -c 'import secrets; print(secrets.token_urlsafe(36))' > secrets/lecteur_jeton
echo "Réglages enregistrés."
