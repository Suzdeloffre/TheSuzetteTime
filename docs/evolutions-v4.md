# Évolutions V4 — journal seul et horoscope hebdomadaire (décision du 18 décembre 2026)

## F46 — The Suzette Time ne garde que le journal et sa radio
- Les fonctions qui sonnaient le matin, avec la lecture de l'agenda et des tâches, ont quitté ce dépôt
  (31 décembre 2026). La seule alarme de l'application est celle de la lettre.
- Une ancienne alarme laissée par une version précédente est annulée ; les anciens réglages sont ignorés.

## F47 — Horoscope hebdomadaire approfondi (dans le journal)
- Plus d'horoscope quotidien (`horoscope` vaut toujours `null` dans l'édition).
- Chaque **dimanche**, la génération de nuit rédige une chronique de la semaine (dimanche → samedi) :
  occidentale et chinoise, nuancée et approfondie (tendances, pistes de réflexion, jamais de prédiction
  catégorique), fondée sur les transits calculés contre le thème natal. **Un seul appel Flash par semaine.**
- Pour chaque jour : une humeur (`favorable`, `neutre`, `delicat`), une phrase, et 1 à 3 points de vigilance
  par domaine avec un niveau (1 à 3).
- **Lue une fois par semaine** : rubrique `horoscope_semaine` en fin de radio du journal du dimanche (avant `cloture`).
- **Onglet « Horoscope »** dans l'application du journal : vue de la semaine (une carte par jour, couleur selon
  l'humeur, icônes des domaines à surveiller, jour courant mis en avant), chronique complète, bouton d'écoute.
