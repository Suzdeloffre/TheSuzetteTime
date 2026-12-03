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
| `PUT /v1/profil` | Corps JSON : `naissance` (`date`, `heure`, `lieu`, `latitude`, `longitude`, `fuseau`) ou `null`, `meteo` (`lieu`, `latitude`, `longitude`), `nombre_articles`. Stocké côté serveur hors du dépôt Git ; remplace `config/naissance.yaml` |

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
