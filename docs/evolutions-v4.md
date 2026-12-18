# Évolutions V4 — réveil séparé et horoscope hebdomadaire (décision du 18 décembre 2026)

Étude préalable : [rapports/2026-12-18-separation-reveil.md](rapports/2026-12-18-separation-reveil.md) (solution C retenue, « très simple »).

## F46 — Le réveil devient une application à part : « Suzette Réveil »
- Module Gradle `android/reveil` (paquet `com.example.suzettereveil`), même dépôt, même clé de signature. Les fichiers
  sont copiés depuis `app` (pas de module partagé, pour rester simple).
- Séquence inchangée : sonnerie d'alarme en fondu pendant `musicMinutes`, puis la voix (même voix siwis que le
  journal, repli sur la voix du téléphone) : salutation et heure, météo, agenda du jour, tâches avec conseils, clôture.
  Rappel 9 min, écran verrouillé, bouton « Rallumer », replanification au démarrage.
- **Météo** : Open-Meteo directement depuis le téléphone (gratuit, sans clé), texte par modèle. Plus d'IA.
- **Agenda et tâches** : **LifeQuest** quand une adresse et un jeton d'appareil sont réglés
  (`GET {url}/api/v1/day/{date}`, `GET {url}/api/v1/tasks/today`, en-tête du jeton d'appareil du BFF). Lecture la
  veille au soir et juste avant la sonnerie, dernière réponse gardée en cache. Repli : agenda du téléphone
  et ContentProvider de ToDoToday (lecteurs actuels).
- Pas d'horoscope, pas de nouvelles, pas d'allusion au journal dans la clôture.
- La prononciation des noms propres n'est pas prioritaire (pas de lexique sur le téléphone).

## F47 — Horoscope hebdomadaire approfondi (dans le journal)
- Plus d'horoscope quotidien (ni au réveil ni dans l'édition : `horoscope` vaut toujours `null`).
- Chaque **dimanche**, la génération de nuit rédige une chronique de la semaine (dimanche → samedi) :
  occidentale et chinoise, nuancée et approfondie (tendances, pistes de réflexion, jamais de prédiction
  catégorique), fondée sur les transits calculés contre le thème natal. **Un seul appel Flash par semaine.**
- Pour chaque jour : une humeur (`favorable`, `neutre`, `delicat`), une phrase, et 1 à 3 points de vigilance
  par domaine avec un niveau (1 à 3).
- **Lue une fois par semaine** : rubrique `horoscope_semaine` en fin de radio du journal du dimanche (avant `cloture`).
- **Onglet « Horoscope »** dans l'application du journal : vue de la semaine (une carte par jour, couleur selon
  l'humeur, icônes des domaines à surveiller, jour courant mis en avant), chronique complète, bouton d'écoute.
- Le réveil quotidien ne consomme plus d'appel IA (l'ancien appel Flash-Lite est supprimé).
