# Mettre The Suzette Time en ligne (Google Cloud, gratuit)

Ce qui sera créé : un petit serveur (l'API que l'application interroge), une tâche qui prépare l'édition
chaque nuit à 4 h 00 (heure de Paris), une mise à jour à 9 h 30 (`suzette-maj`), un espace de stockage pour les éditions, et une alerte si les frais
dépassent 1 €. Dans l'usage prévu (une personne, une édition par jour), tout reste dans les offres gratuites.

## Avant de commencer (une seule fois)

1. Avoir un compte Google et ouvrir la console : https://console.cloud.google.com
2. Créer un projet (par exemple `suzette-time`) et noter son **identifiant**.
3. Activer la facturation sur ce projet (carte bancaire demandée par Google, mais rien n'est débité tant
   qu'on reste dans le gratuit ; l'alerte à 1 € vous prévient en cas de souci).
4. Installer l'outil `gcloud` : https://cloud.google.com/sdk/docs/install
5. Se connecter : `gcloud auth login`
6. Noter le **compte de facturation** : `gcloud billing accounts list` (une ligne du genre `XXXXXX-XXXXXX-XXXXXX`).
7. Obtenir une clé Gemini gratuite sur https://aistudio.google.com/apikey (ne la partagez jamais).
8. Choisir un **jeton personnel** : une longue phrase au hasard (20 caractères ou plus). Il sera aussi saisi
   dans les réglages de l'application.

## Déployer

Dans un terminal, depuis le dossier `serveur/` du projet :

```
PROJET=suzette-time COMPTE_FACTURATION=XXXXXX-XXXXXX-XXXXXX deploy/deploy.sh
```

Le script pose deux questions : le jeton personnel, puis la clé Gemini (ce que vous tapez n'apparaît pas à
l'écran et n'est écrit dans aucun fichier). Il dure une dizaine de minutes (la construction de l'image est
la partie longue). À la fin il affiche l'**adresse de l'API**.

## Vérifier

- Adresse de santé (sans jeton) : `https://…run.app/v1/sante` doit répondre `{"ok":true}`.
- Lancer une première édition sans attendre la nuit :
  `gcloud run jobs execute suzette-generation --region europe-west9 --wait`
- Voir l'édition : `curl -H "Authorization: Bearer VOTRE_JETON" https://…run.app/v1/editions/latest`

## Dans l'application

Réglages : saisir l'adresse de l'API et le jeton. Ensuite, envoyer son profil (naissance, ville de la météo,
nombre d'articles) depuis les réglages : il est gardé sur le serveur, jamais dans le dépôt Git.

## Bon à savoir

- Relancer `deploy.sh` met à jour le service sans rien perdre.
- Changer le jeton : `printf 'nouveau' | gcloud secrets versions add SUZETTE_API_TOKEN --data-file=-`, puis
  relancer `deploy.sh` (ou `gcloud run services update suzette-api --region europe-west9`).
- Heure de la génération : `gcloud scheduler jobs update http suzette-nuit --location europe-west9 --schedule "0 5 * * *"`.
- Mise à jour de 9 h 30 : même job, avec les arguments `--mise-a-jour` (tâche Cloud Scheduler `suzette-maj`).
  Elle relit l'édition du jour, refait une collecte et, si un article nettement plus important est arrivé, le fait
  remplacer le moins pertinent ou compléter l'article du même sujet ; sinon rien n'est réécrit. Heure :
  `gcloud scheduler jobs update http suzette-maj --location europe-west9 --schedule "45 9 * * *"`.
- Budget Gemini (offre gratuite) : au plus 10 appels par jour, dont 6 sur Flash (nuit : 7 appels dont 4 sur Flash ;
  mise à jour : 3 appels dont 2 sur Flash). Réglages `max_llm_calls`, `max_flash_calls`, `update_max_llm_calls`,
  `update_max_flash_calls` dans `config/reglages.yaml`.
- Secours de Gemini (V3) : quand Gemini est saturé, Nemotron Ultra (NVIDIA, gratuit) rédige à la place de Flash-Lite ;
  le rapport le signale dans les alertes. Clé : secret `NVIDIA_API_KEY` (`printf 'nvapi-…' | gcloud secrets versions add
  NVIDIA_API_KEY --data-file=-`). Sans ce secret, tout fonctionne comme avant. Les appels de secours comptent dans les
  10 appels du jour, jamais dans les 6 sur Flash. Si le rapport affiche « Secours … HTTP 410 », NVIDIA a retiré le
  modèle : changer `nemotron_model` dans `config/reglages.yaml`.
- Si un jour la facture dépasse 1 € : `gcloud scheduler jobs pause suzette-nuit --location europe-west9`
  (et `suzette-maj`) arrête les générations.
- Au-delà de 30 jours, l'audio (`.ogg`) d'une édition est supprimé automatiquement ; le texte (édition, rapport) est gardé 365 jours.
