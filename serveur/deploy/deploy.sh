#!/usr/bin/env bash
# Déploiement de The Suzette Time sur Google Cloud (niveau gratuit).
# À lancer depuis le dossier serveur/ :  PROJET=mon-projet COMPTE_FACTURATION=XXXXXX-XXXXXX-XXXXXX deploy/deploy.sh
# Prérequis : gcloud installé et connecté (gcloud auth login), projet créé avec facturation activée.
# Le script peut être relancé : les étapes déjà faites sont ignorées ou mises à jour.
# Les secrets sont demandés au clavier et ne sont écrits dans aucun fichier.
set -euo pipefail

PROJET="${PROJET:?Indiquer PROJET=identifiant-du-projet}"
COMPTE_FACTURATION="${COMPTE_FACTURATION:?Indiquer COMPTE_FACTURATION=XXXXXX-XXXXXX-XXXXXX (gcloud billing accounts list)}"
REGION="${REGION:-europe-west9}"             # Paris
COMPARTIMENT="${COMPARTIMENT:-${PROJET}-suzette}"
IMAGE="${REGION}-docker.pkg.dev/${PROJET}/suzette/serveur:latest"
COMPTE_SERVICE="$(gcloud projects describe "$PROJET" --format='value(projectNumber)')-compute@developer.gserviceaccount.com"

gcloud config set project "$PROJET"

echo "== 1. Activation des services Google nécessaires"
gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com \
  secretmanager.googleapis.com cloudscheduler.googleapis.com storage.googleapis.com billingbudgets.googleapis.com

echo "== 2. Compartiment Cloud Storage (éditions, historique, profil)"
gcloud storage buckets describe "gs://${COMPARTIMENT}" >/dev/null 2>&1 \
  || gcloud storage buckets create "gs://${COMPARTIMENT}" --location="$REGION" --uniform-bucket-level-access
gcloud storage buckets add-iam-policy-binding "gs://${COMPARTIMENT}" \
  --member="serviceAccount:${COMPTE_SERVICE}" --role=roles/storage.objectAdmin >/dev/null
# Cycle de vie : audio (.ogg) supprimé à 30 jours, reste des éditions gardé 365 jours (profil, historique, archives et réserve sont à la racine : ils restent)
cat > /tmp/suzette-cycle.json <<JSON
{"rule":[{"action":{"type":"Delete"},"condition":{"age":30,"matchesPrefix":["20"],"matchesSuffix":[".ogg"]}},{"action":{"type":"Delete"},"condition":{"age":365,"matchesPrefix":["20"]}}]}
JSON
gcloud storage buckets update "gs://${COMPARTIMENT}" --lifecycle-file=/tmp/suzette-cycle.json
rm -f /tmp/suzette-cycle.json

echo "== 3. Secrets (Secret Manager)"
creer_secret() {  # $1 = nom, $2 = question posée
  if ! gcloud secrets describe "$1" >/dev/null 2>&1; then
    gcloud secrets create "$1" --replication-policy=automatic
  fi
  if [ -z "$(gcloud secrets versions list "$1" --limit=1 --format='value(name)')" ]; then
    read -r -s -p "$2 : " valeur; echo
    printf '%s' "$valeur" | gcloud secrets versions add "$1" --data-file=-
  else
    echo "Le secret $1 existe déjà (pour le changer : gcloud secrets versions add $1 --data-file=-)"
  fi
  gcloud secrets add-iam-policy-binding "$1" \
    --member="serviceAccount:${COMPTE_SERVICE}" --role=roles/secretmanager.secretAccessor >/dev/null
}
creer_secret SUZETTE_API_TOKEN "Jeton personnel de l'application (une longue phrase au hasard)"
creer_secret GEMINI_API_KEY "Clé Gemini (Google AI Studio)"
creer_secret NVIDIA_API_KEY "Clé NVIDIA (build.nvidia.com), secours de Gemini"

echo "== 4. Construction de l'image (piper et fastembed sont téléchargés ici)"
gcloud artifacts repositories describe suzette --location="$REGION" >/dev/null 2>&1 \
  || gcloud artifacts repositories create suzette --repository-format=docker --location="$REGION"
gcloud builds submit . --tag "$IMAGE" --timeout=1800

echo "== 5. Service Cloud Run : l'API (descend à zéro quand personne ne l'utilise)"
gcloud run deploy suzette-api --image "$IMAGE" --region "$REGION" \
  --allow-unauthenticated \
  --min-instances=0 --max-instances=2 --memory=512Mi --cpu=1 \
  --set-env-vars="SUZETTE_STOCKAGE=gs://${COMPARTIMENT}" \
  --set-secrets="SUZETTE_API_TOKEN=SUZETTE_API_TOKEN:latest"
# --allow-unauthenticated : l'accès Google est ouvert, c'est le jeton Bearer de l'API qui protège les données.

echo "== 6. Job Cloud Run : la génération de l'édition"
# 4 Go : pic de mémoire mesuré à 2,3 Go (embeddings et voix) ; 2 Go provoquait un arrêt (signal 9).
gcloud run jobs deploy suzette-generation --image "$IMAGE" --region "$REGION" \
  --command=python --args=-m,suzette.generate,--date,today \
  --memory=4Gi --cpu=1 --task-timeout=20m --max-retries=1 \
  --set-env-vars="SUZETTE_STOCKAGE=gs://${COMPARTIMENT}" \
  --set-secrets="GEMINI_API_KEY=GEMINI_API_KEY:latest,NVIDIA_API_KEY=NVIDIA_API_KEY:latest"

echo "== 7. Cloud Scheduler : chaque nuit à 4 h 00, heure de Paris"
gcloud run jobs add-iam-policy-binding suzette-generation --region "$REGION" \
  --member="serviceAccount:${COMPTE_SERVICE}" --role=roles/run.invoker >/dev/null
URL_JOB="https://run.googleapis.com/v2/projects/${PROJET}/locations/${REGION}/jobs/suzette-generation:run"
if gcloud scheduler jobs describe suzette-nuit --location="$REGION" >/dev/null 2>&1; then ACTION=update; else ACTION=create; fi
gcloud scheduler jobs "$ACTION" http suzette-nuit --location="$REGION" \
  --schedule="0 4 * * *" --time-zone="Europe/Paris" \
  --uri="$URL_JOB" --http-method=POST \
  --oauth-service-account-email="$COMPTE_SERVICE"

echo "== 7 bis. Cloud Scheduler : mise à jour chaque jour à 9 h 30, heure de Paris (F31)"
# Même job, autres arguments : nouvelle collecte, remplacement ou complément d'un article, journal audio refait.
# Sans changement, rien n'est réécrit. Au plus 3 appels Gemini (2 sur Flash) en plus de la nuit : 10 par jour au total.
CORPS_MAJ='{"overrides":{"containerOverrides":[{"args":["-m","suzette.generate","--date","today","--mise-a-jour"]}]}}'
if gcloud scheduler jobs describe suzette-maj --location="$REGION" >/dev/null 2>&1; then ACTION=update; else ACTION=create; fi
gcloud scheduler jobs "$ACTION" http suzette-maj --location="$REGION" \
  --schedule="30 9 * * *" --time-zone="Europe/Paris" \
  --uri="$URL_JOB" --http-method=POST \
  --headers="Content-Type=application/json" --message-body="$CORPS_MAJ" \
  --oauth-service-account-email="$COMPTE_SERVICE"

echo "== 8. Alerte budgétaire à 1 €"
gcloud billing budgets create --billing-account="$COMPTE_FACTURATION" \
  --display-name="Suzette Time 1 EUR" --budget-amount=1EUR \
  --filter-projects="projects/${PROJET}" \
  --threshold-rule=percent=0.5 --threshold-rule=percent=1.0 \
  || echo "Budget déjà présent ou non créé : à vérifier dans la console Google Cloud (Facturation > Budgets)."

echo
echo "Terminé. Adresse de l'API (à saisir dans l'application) :"
gcloud run services describe suzette-api --region "$REGION" --format='value(status.url)'
echo "Première édition tout de suite : gcloud run jobs execute suzette-generation --region $REGION"
