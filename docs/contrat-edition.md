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
| `articles[]` | liste (≤ 10, 6 par défaut) | `id`, `title`, `excerpt`, `source`, `theme`, `url`, `lang` (`fr`/`en`), `published_at`, `paywall` (bool), `score` (0-1), `also_covered_by[]` (noms de sources) |
| `weather` | objet ou `null` | `place`, `summary_fr`, `t_min`, `t_max`, `precip_mm`, `weather_code` |
| `horoscope` | objet ou `null` | `western`, `chinese` (textes), `disclaimer` = « Divertissement, rédigé par l'IA » (ou « Divertissement, calculé d'après les astres » sans IA) ; `null` sans données de naissance |
| `radio.segments[]` | liste ordonnée | `id` ∈ `intro`, `meteo`, `actualites`, `horoscope`, `cloture` ; `title`, `audio` (chemin relatif ou URL), `duration_s`, `subtitles[]` (`start_s`, `end_s`, `text`). `audio` vide (`""`) si la synthèse a échoué : l'application lit alors le texte des sous-titres avec la voix du téléphone |
| `report` | objet | `json` et `markdown` : chemins relatifs des rapports |
| `alerts[]` | liste de textes | Sources en erreur, quota IA, etc. |

Les rubriques **agenda** et **tâches** ne viennent jamais du serveur : l'application les insère après `actualites`
et les lit avec la voix du téléphone (ordre F6 : intro, météo, actualités, agenda, tâches, horoscope, clôture).
