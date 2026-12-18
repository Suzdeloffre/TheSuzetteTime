# 2026-12-18 — Séparer le réveil des actualités et l'intégrer à LifeQuest

Étude seulement : aucun code n'a été modifié. Elle s'appuie sur trois explorations en lecture seule
(réveil de TheSuzetteTime, prononciation, LifeQuest).

## 1. État actuel

### Réveil (~1 600 lignes, tests exclus)
- **Android** : `alarm/AlarmScheduler.kt` (réveil **et** lettre de 10 h), `AlarmReceiver`, `BootReceiver`,
  `wake/WakeSequence.kt`, `ui/WakeActivity.kt`, `ui/WakeScreen.kt`, `radio/WakeTexts.kt`, `radio/RadioPlaylist.kt:23`.
  Le service `radio/RadioService.kt` est **commun** au réveil et au journal.
- **Données** : l'agenda vient du téléphone (`CalendarReader.kt`), les tâches de ToDoToday (`TodoTodayReader.kt`).
  La météo (Open-Meteo) et l'horoscope (Gemini Flash-Lite) sont produits par le serveur dans l'édition de la nuit
  (`wake.segments`, `generate.py:321-350`).
- **Voix** : la météo et l'horoscope sont synthétisés par Piper sur le serveur, **avec** les lexiques. La salutation,
  l'agenda, les tâches et la clôture sont dits par sherpa-onnx sur le téléphone, **sans aucun lexique**.

### Couplages à défaire
- Un seul `RadioService`, une seule `MediaSession` et un seul canal de notification.
- `AlarmScheduler`, `AlarmReceiver` et `BootReceiver` replanifient les deux alarmes.
- Le réveil est stocké dans l'édition JSON : sans édition de la nuit, il n'y a ni météo ni horoscope.
- `WakeTexts.closing` cite l'heure de la lettre. Réglages et permissions sont communs.

### Prononciation des noms propres
- `serveur/config/prononciation-fr.yaml` (~57 entrées : lieux de BFC, Nancy, Jeanmonnot, Puigdemont, Lavrov,
  marques…) et `prononciation.yaml` (5 mots anglais), appliqués par `serveur/suzette/voice.py`
  (`french_words`, élisions, `join_articles`, `frenchify_phonemes`).
- Dernières corrections : 10/12, 11/12 et **14/12** (33 entrées, dont les lieux BFC, Jeanmonnot et Puigdemont).
  Celles du 14/12 n'ont **pas encore été écoutées** (A-172, manuel).
- `config/lieux_bfc.yaml` n'est pas lu par `voice.py`.
- Le lexique couvre l'actualité, pas les noms de l'agenda (personnes, lieux de rendez-vous).

### LifeQuest
- `GET /api/v1/day/:date` (BFF) agrège déjà l'agenda du jour. `GET /v1/tasks/today` existe dans planning.
- L'app mobile Capacitor 8 existe (notifications locales, `USE_EXACT_ALARM` déclaré). Il n'y a pas encore de plugin
  Kotlin ; un plugin est prévu pour le ContentProvider de Retrofutur. L'étape B du mobile (hors-ligne/synchro) reste à faire.
- Le service `ai` est 100 % local (embeddings), sans TTS ni LLM. Règle : aucune donnée chiffrée vers une IA externe.
- Aucune notion de réveil, de briefing ni de voix.

## 2. Solutions

### A. Réveil dans l'app mobile LifeQuest, voix sur le téléphone
Un plugin Kotlin dans `clients/mobile/android` (alarme exacte, écran verrouillé, sonnerie, sherpa-onnx) reprend
`WakeSequence`, `WakeActivity` et `WakeTexts`. Le texte du réveil est bâti à partir du cache hors-ligne
(`/day/:date`, tâches du jour).
- Prononciation : porter `french_words` en Kotlin et embarquer le lexique, ou le télécharger depuis LifeQuest.
  Il faut vérifier que sherpa 1.x accepte les phonèmes bruts `[[ ]]`. Sinon, ajouter au lexique une graphie
  « à l'oreille » (ex. « Auxerre » → « Ausserre »), qui fonctionne aussi avec la voix de repli Android.
- Pour : fonctionne sans réseau et suit l'agenda à la minute.
- Contre : APK lourde (~120 Mo de voix) et deux implémentations du lexique (Python et Kotlin) à garder alignées.
  Dépend de l'étape B du mobile.

### B. Briefing préparé par le serveur LifeQuest, alarme sur le téléphone (recommandée)
Un petit service `briefing` (Python, gabarit `services/ai`) sur le Swift :
- il lit le programme du jour par le BFF ;
- il rédige le texte par modèles (sans IA externe) ;
- il synthétise un WAV avec Piper et **le même module de voix que Suzette** (`voice.py` + lexiques extraits dans un
  paquet partagé).
Il régénère le fichier la veille au soir et à chaque modification de l'agenda ou des tâches du lendemain. Le
téléphone le télécharge par Tailscale ; un plugin Kotlin léger ne fait que sonner puis lire le fichier.
- Prononciation : **identique au journal**, avec un seul lexique, les tests A-149, A-154 et A-170 réutilisés,
  et aucun portage en Kotlin.
- Pour : APK légère (pas de sherpa) ; les données déchiffrées restent sur le réseau privé.
- Contre : sans réseau la veille, il faut un repli (texte court dit par la voix Android). Le serveur a besoin
  d'environ 60 Mo de voix et d'un peu de RAM.

### C. Application « Réveil » séparée, branchée sur LifeQuest
Scinder l'APK Suzette en deux applications : Réveil et Journal. Le Réveil garde tout son code actuel et lit
LifeQuest (ContentProvider de l'app Capacitor ou API) au lieu de ToDoToday.
- Pour : la plus rapide ; ne dépend pas de l'avancement du mobile LifeQuest.
- Contre : une troisième app à maintenir ; LifeQuest n'est pas réellement « centralisé ». Le problème de lexique
  sur le téléphone n'est pas résolu.

### Commun aux trois solutions
- **Météo** : Open-Meteo est gratuit et ne demande pas de clé. Elle passe dans LifeQuest (serveur ou téléphone).
- **Horoscope** : il utilise Gemini et les données de naissance. Soit TheSuzetteTime l'expose sur un endpoint
  `/v1/reveil` (météo + horoscope, texte et audio) que LifeQuest télécharge sans rien envoyer, soit il est rédigé
  par modèles. LifeQuest ne doit pas appeler Gemini.
- **Côté Suzette** :
  - retirer `wake` de l'édition et `mode réveil` des réglages ;
  - laisser `AlarmScheduler` gérer seulement la lettre ;
  - retirer l'heure du journal de la clôture ;
  - mettre à jour les scénarios A-02, A-15, A-16, A-112 à A-114, A-119, A-125, A-127, A-128, A-141, A-143,
    A-159 et A-160 (déplacés vers LifeQuest ou retirés).
- **Noms propres de l'agenda** :
  - brancher `lieux_bfc.yaml` sur le lexique ;
  - ajouter un bouton « mal prononcé » sur le réveil, qui ajoute le mot à une liste à corriger ;
  - détecter à la création d'un événement les noms propres absents du lexique.

## 3. Ordre proposé (solution B)
1. Extraire le module de voix et ses lexiques dans un paquet partagé, testé dans Suzette sans changement audible.
2. Créer le service `briefing` dans LifeQuest (essais uniquement avec `smoke.sh`).
3. Ajouter le plugin d'alarme Capacitor, si possible avec le plugin du ContentProvider.
4. Faire coexister les deux réveils une semaine, puis retirer le réveil de Suzette.
5. Écouter A-172 et les noms de l'agenda sur le téléphone.
