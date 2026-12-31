# Contrat de l'édition quotidienne (serveur → application)

Format partagé entre le serveur (`serveur/`) et l'application (`android/`). Toute évolution incrémente `schema_version`
et met à jour **les deux** côtés et l'exemple `serveur/exemples/edition-exemple.json` dans le même commit.

Fichier : `edition.json` (UTF-8). Accès V1 : `GET /v1/editions/{date}` (jeton Firebase). En V0, fichier local.

| Champ | Type | Description |
|---|---|---|
| `schema_version` | entier | 1 |
| `date` | `AAAA-MM-JJ` | Jour de l'édition (heure de Paris) |
| `generated_at` | ISO 8601 | Fin de génération |
| `fallback` | booléen | `true` si édition de secours (F5) |
| `articles[]` | liste (≤ 10, 6 par défaut) | `id`, `title`, `excerpt`, `source`, `theme`, `url`, `lang` (`fr`/`en`), `published_at`, `paywall` (bool), `score` (0-1), `also_covered_by[]` (noms de sources), `summary` (optionnel : `{ "text": "…", "sources": ["franceinfo", …] }` ou `null` ; résumé écrit par l'IA pour un article payant, d'après les sources gratuites citées ; absent = pas de résumé) |
| `weather` | objet ou `null` | `place`, `summary_fr`, `t_min`, `t_max`, `precip_mm`, `weather_code` |
| `horoscope` | objet ou `null` | `western`, `chinese` (textes), `disclaimer` = « Divertissement, rédigé par l'IA » (ou « Divertissement, calculé d'après les astres » sans IA) ; `null` sans données de naissance |
| `radio.segments[]` | liste ordonnée | `id` ∈ `intro`, `meteo`, `actualites`, `horoscope`, `cloture` ; `title`, `audio` (chemin relatif ou URL), `duration_s`, `subtitles[]` (`start_s`, `end_s`, `text`). `audio` vide (`""`) si la synthèse a échoué : l'application lit alors le texte des sous-titres avec la voix du téléphone |
| `report` | objet | `json` et `markdown` : chemins relatifs des rapports |
| `alerts[]` | liste de textes | Sources en erreur, quota IA, etc. |

Les rubriques **agenda** et **tâches** ne viennent jamais du serveur : l'application les insère après `actualites`
et les lit avec la voix du téléphone (ordre F6 : intro, météo, actualités, agenda, tâches, horoscope, clôture).

## Version 2 du contrat (journal de 10 h, F32 à F38)

`schema_version` passe à **2**. Tous les champs ajoutés sont **facultatifs** : une édition version 1 reste lisible
(champs absents = comportement V1), et l'application version 1 ignore les champs inconnus.

| Champ | Type | Description |
|---|---|---|
| `revision` | entier, défaut 1 | 1 = édition de la nuit ; 2 et plus = mise à jour de 9 h 30 (F31) |
| `updated_at` | ISO 8601 ou absent | Fin de la dernière mise à jour |
| `wake` | objet ou absent | Ancien champ, supprimé en version 3 et ignoré par l'application |
| `radio.segments[]` (journal) | liste ordonnée | Journal de 10 h (F32, F34), environ 10 min au total : `id` ∈ `intro`, `dossier_1`, `dossier_2`, `dossier_3`, `en_bref`, `cloture`. Chaque rubrique contient sa propre introduction (lien avec la précédente) et sa conclusion. Une édition V1 garde ses anciens `id` (`meteo`, `actualites`, `horoscope`…) |
| `articles[].dossier` | entier 0 à 3, défaut 0 | Rang du dossier audio de l'article (1 à 3), 0 sinon |
| `articles[].long_summary` | objet ou absent | Version longue écrite pour la une (F33) : `{ "paragraphs": ["…", "…"], "sources": ["franceinfo", …], "author": "…" }` (`author` : auteur et expertise si connus, sinon absent) ; neutre, sans balise `<en>` |
| `articles[].follow_up` | objet ou absent | Sujet déjà traité dans le mois (F29) : `{ "date": "AAAA-MM-JJ", "title": "…", "url": "…" }` |

**Journal (F32).** À l'heure de la lettre (10 h par défaut, réglable), l'application télécharge la dernière
révision, affiche la notification « lettre », puis la une et la radio `radio.segments[]` (sans agenda ni tâches).

## API du serveur (V1)

Authentification : en-tête `Authorization: Bearer <jeton>`. Le jeton personnel est comparé à la variable
d'environnement `SUZETTE_API_TOKEN` du serveur (Secret Manager sur Cloud Run) ; il est saisi une fois dans les
réglages de l'application. Choix V1 : plus simple et gratuit que Firebase Authentication pour une seule utilisatrice.

| Méthode et chemin | Rôle |
|---|---|
| `GET /v1/sante` | Sans jeton : `{"ok": true}` |
| `GET /v1/editions/latest` | Dernière édition (`edition.json`), 404 s'il n'y en a pas |
| `GET /v1/editions/{date}` | Édition du jour `date` |
| `GET /v1/editions/{date}/fichiers/{chemin}` | Fichier de l'édition : audio (`audio/…`), `rapport.md`, `rapport.json` |
| `GET /v1/rapports?jours=90` | Liste des dates disponibles avec le résumé de l'entonnoir |
| `PUT /v1/profil` | Corps JSON : `naissance` (`date`, `heure`, `lieu`, `latitude`, `longitude`, `fuseau`) ou `null`, `meteo` (`lieu`, `latitude`, `longitude`), `nombre_articles`, `portrait` (texte libre de la lectrice, 4 000 caractères au plus : goûts, attentes, sources ; guide le tri et la rédaction). Stocké côté serveur hors du dépôt Git ; remplace `config/naissance.yaml` |
| `PUT /v1/retours/{article_id}` | Vote 👍 / 👎 sur un article (F28). Corps JSON : `{"vote": 1 \| -1 \| 0, "date": "AAAA-MM-JJ", "theme": "...", "source": "...", "raison": "...", "titre": "..."}` (`raison` et `titre` facultatifs, voir « Raisons du vote ») ; `0` annule le vote. `article_id` est l'`id` de l'article dans `edition.json` (lettres, chiffres, `-`, `_`, 64 caractères au plus). Réponse `{"ok": true}` ; 422 si le corps est invalide. Un nouveau vote sur le même article remplace le précédent. Stocké dans `retours.json` (`{"votes": {id: {article_id, vote, date, theme, source, raison, titre}}}`) |
| `GET /v1/retours` | Relit `retours.json` : `{"votes": {...}}` (vide : `{"votes": {}}`) |

Dans `edition.json` servi par l'API, `radio.segments[].audio` et `report.*` restent des chemins relatifs :
l'application les résout en `/v1/editions/{date}/fichiers/{chemin}`.
Stockage : dossier local (`SUZETTE_STOCKAGE=/chemin`) ou compartiment Cloud Storage (`SUZETTE_STOCKAGE=gs://…`).

## ContentProvider pour Retrofutur (F24)

L'application expose l'état de l'édition du jour en **lecture seule** (aucune écriture : `insert`, `update` et `delete` lèvent une exception).

- URI : `content://com.example.thesuzettetime.provider/edition`
- Permission de lecture : `com.example.thesuzettetime.permission.READ_EDITION`, de niveau `normal` (accordée à l'installation ; Retrofutur la déclare avec `<uses-permission>` et `<queries>` sur le paquet `com.example.thesuzettetime`).
- Une seule ligne, colonnes :

| Colonne | Type | Valeur |
|---|---|---|
| `state` | texte | `absente` (aucune édition du jour dans l'application), `non_lue` (téléchargée, lettre pas encore ouverte), `lue` (lettre ouverte) |
| `date` | texte | `AAAA-MM-JJ`, jour concerné (aujourd'hui) |
| `article_count` | entier | nombre d'articles de l'édition (0 si absente) |

L'ouverture de l'écran Lettre passe l'état à `lue` ; le téléchargement d'une édition et l'ouverture notifient l'URI (`ContentResolver.notifyChange`).
Sans serveur configuré, l'édition de démonstration compte comme présente.

## Retours 👍 / 👎 (F28)

- L'application garde chaque vote sur le téléphone (DataStore, pas de table Room) et l'envoie par `PUT /v1/retours/{id}` ; un envoi qui échoue (hors ligne, serveur arrêté) est retenté plus tard par WorkManager (attente du réseau, délai croissant).
- Le serveur lit `retours.json` au moment de générer : chaque vote déplace de quelques points la part de la famille de thèmes (`balance.feedback.step`, 2 points), avec un poids qui décroît selon l'âge du vote (demi-vie 30 jours) ; la part finale reste entre la moitié et le double de la part de base, puis les parts sont ramenées à 100 %. Les votes sur une source ajoutent un léger bonus ou malus (au plus 0,10) à la composante `balance`.

## Rapport (F27, F39)

`rapport.json` contient en plus : `candidates` (les 25 candidats de la liste restreinte, retenus et écartés, avec `components` détaillés, `kept`, `reason`) et `balance` (`window_days`, `total`, `families` : `label`, `count`, `share`, `target`, `adjusted_target`, et `votes`). La composante `balance` apparaît dans `components` de chaque article.

## Version 3 du contrat (F46, F47 — 18 décembre 2026)

- `schema_version` = 3. `wake` disparaît et `horoscope` vaut toujours `null`.
  Une application du journal qui reçoit une ancienne édition ignore `wake`.
- Le dimanche, `radio.segments[]` du journal contient `horoscope_semaine` juste avant `cloture`.
- Nouvel accès : `GET /v1/horoscope/latest` (même jeton que les éditions) renvoie la dernière semaine, ou 404 s'il n'y en a pas encore.
  L'audio est relatif au dossier du dimanche : `GET /v1/editions/{week_start}/fichiers/{audio}` (ex. `audio/horoscope_semaine.ogg`). Fichier stocké : `horoscope-semaine/{week_start}.json`.

| Champ | Type | Description |
|---|---|---|
| `week_start` | `AAAA-MM-JJ` | Dimanche de la semaine couverte (7 jours, dimanche → samedi) |
| `generated_at` | ISO 8601 | Fin de génération |
| `title` | texte | Titre de la semaine, court |
| `chronicle.western` | texte | Chronique occidentale (environ 250 à 400 mots, paragraphes séparés par `\n\n`) |
| `chronicle.chinese` | texte | Chronique chinoise (environ 120 à 200 mots) |
| `days[]` | 7 objets, dans l'ordre | `date`, `weekday` (« dimanche »…), `mood` ∈ `favorable`, `neutre`, `delicat`, `summary` (une phrase), `watch[]` (0 à 3 : `domain` ∈ `travail`, `argent`, `amour`, `relations`, `sante`, `energie`, `creativite`, `voyage` ; `level` 1 à 3 ; `text` une phrase) |
| `audio` | objet ou `null` | Même format qu'un segment radio : `audio`, `duration_s`, `subtitles[]` |
| `disclaimer` | texte | « Divertissement, rédigé par l'IA » (ou « … calculé d'après les astres » sans IA) |
| `ai` | booléen | `false` si la chronique a été écrite par modèle (quota épuisé) |


## Raisons du vote (31/12/2026)

Après un 👍 ou un 👎, l'application ouvre une liste déroulante facultative : on choisit **une** raison puis on valide
(« Sans raison » est possible). La raison voyage dans `raison` (identifiant ci-dessous, ou absente) ; `titre` est le titre
de l'article (200 caractères au plus), gardé pour les évolutions suivantes. Le serveur refuse (422) un identifiant inconnu
ou une raison 👍 sur un vote 👎 (et l'inverse).

| Vote | `raison` | Libellé affiché | Effet sur les poids |
|---|---|---|---|
| 👎 | `pas_mon_sujet` | pas mon sujet | famille **et** source, comme un vote sans raison |
| 👎 | `trop_court` | trop court | source seulement |
| 👎 | `manque_contexte` | pas assez de contexte | source seulement |
| 👎 | `superficiel` | superficiel | source seulement |
| 👎 | `confus` | confus ou mal expliqué | source seulement |
| 👎 | `partial` | partial | source seulement |
| 👎 | `liste` | liste | source seulement |
| 👎 | `pub` | pub | source seulement |
| 👎 | `deja_vu` | déjà vu | aucun (compté seulement) |
| 👎 | `trop_loin` | trop loin de moi | aucun (compté seulement) |
| 👍 | `bon_sujet` | bon sujet | famille **et** source, comme un vote sans raison |
| 👍 | `interessant` | intéressant | famille **et** source |
| 👍 | `complet` | complet | source seulement |
| 👍 | `original` | original | source seulement |
| 👍 | `instructif` | instructif | source seulement |
| 👍 | `bien_raconte` | bien raconté | source seulement |
| 👍 | `utile` | utile au quotidien | source seulement |
| 👍 | `leger` | léger | source seulement |

Sans raison, un vote agit comme avant (famille et source). Les votes déjà enregistrés n'ont pas de raison.
Le rapport de génération compte les raisons par famille et par source.
