# The Suzette Time — Cahier des charges

2026-12-02 (v2) · suzanne

## Vision et objectifs

The Suzette Time est une application mobile, Android en premier, qui livre chaque matin, à l'heure choisie, un journal personnalisé en deux formats : un journal « papier » de 6 articles par jour par défaut (réglable de 5 à 10) et une émission de radio parlée (météo, grandes lignes de l'actualité, agenda du jour, 3 premières tâches, horoscope), lancée automatiquement si l'option radio est activée.

Principes directeurs :

- **Sobre** : 6 articles par jour par défaut, variés, classés par importance pondérée.
- **Transparent** : chaque choix d'article est expliqué dans un rapport (log) consultable et exportable.
- **Contrôlable** : sources, centres d'intérêt, liste noire, heure, voix et mode réveil se règlent dans l'application.
- **Vérifiable** : chaque article renvoie à sa source. Les articles ne sont pas réécrits : la une affiche le titre et l'extrait officiel du flux. L'IA rédige seulement le script de la radio, qui s'appuie sur le texte complet des articles gratuits.

Le nom du projet est « The Suzette Time » (anciennement « Prompt Journal »).

## Hypothèses et points réglés

Le tableau reprend tes précisions et les décisions validées.

| Élément | Décision retenue | Reste à confirmer |
| --- | --- | --- |
| ToDoToday | Application Android de to-do list. Elle expose un ContentProvider `content://com.example.todotoday.provider/tasks` (permission `com.example.todotoday.permission.READ_TASKS`, niveau normal). Plus besoin du widget. | Rien. |
| Retrofutur | C'est ton lanceur d'écran d'accueil. The Suzette Time est une **application séparée**. Retrofutur affiche l'enveloppe sur son écran d'accueil (voir F24). | Rien. |
| Plateforme | Android d'abord ; le serveur est une API que d'autres projets pourront réutiliser ; iOS plus tard, hors V1. Téléphone Samsung (One UI). | Version d'Android. |
| Langue | Interface en français ; sources en français et en anglais. La radio est toujours en français, y compris pour les articles anglais. Sur la une, les articles anglais gardent leur titre et leur extrait d'origine. | Rien. |
| Lieu de la météo | Lieu choisi dans les réglages (ville fixe). | Position automatique en option ? Comportement en voyage. |
| Diffusion | Usage personnel. Pas de Play Store ; l'application est signée avec ta clé personnelle. Le serveur reste privé. | Un autre projet utilisant l'API changerait-il ce point ? |
| Budget | Gratuit (voir « Choix techniques »). | Rien. |

## Parcours utilisateur

Le toucher décide : sur la lettre, le journal s'ouvre ; à côté, la lettre attend dans les notifications.

```mermaid
flowchart LR
    A[Heure réglée] --> B[Enveloppe affichée]
    B --> C{Toucher ?}
    C -- sur la lettre --> D[Lettre ouverte]
    C -- à côté --> E[Rangée dans les notifications]
    E -- toucher plus tard : rouvre la lettre --> D
    D --> F[Journal ouvert]
    F --> G[Lecture article]
```

Si l'option radio est activée, l'audio démarre automatiquement à l'ouverture de la lettre ; sinon, la radio se lance à la demande. Avec le mode réveil actif, une musique d'intro de N minutes précède la radio. La forme exacte de l'enveloppe dépend de la version d'Android (section suivante).

## Contraintes de plateforme

L'enveloppe qui apparaît « au milieu de l'écran » n'est pas une fonction standard : elle est possible sous conditions sur Android, première cible du projet, et, à ma connaissance, pas telle quelle sur iOS (hors V1). Le cahier la spécifie donc comme une notification riche qui ouvre l'application, avec un affichage plein écran optionnel. Comme Retrofutur est ton lanceur, il peut aussi dessiner l'enveloppe sur l'écran d'accueil, à partir de l'état de l'édition que The Suzette Time lui fournit (voir F24).

**Android.** Depuis Android 14, la permission d'intention plein écran ne peut être accordée par défaut qu'aux applications d'appel et de réveil ; le Play Store la retire aux autres au moment de l'installation ([Android Open Source Project](https://source.android.com/docs/core/permissions/fsi-limits)). Depuis Android 10, le système limite aussi le lancement d'écrans depuis l'arrière-plan ([documentation Android](https://developer.android.com/guide/components/activities/background-starts)). Une surcouche « afficher par-dessus d'autres applis » (permission SYSTEM\_ALERT\_WINDOW) reste une exception listée, mais elle est aussi un vecteur d'attaque connu ([OWASP](https://mas.owasp.org/MASTG/demos/android/MASVS-PLATFORM/MASTG-DEMO-0104/MASTG-DEMO-0104/)). Sans Play Store, la règle du magasin ne s'applique pas : à tester sur ton téléphone.

**iOS.** Hors V1 (Android d'abord). iOS 26 introduit AlarmKit : les applications tierces peuvent programmer de vraies alarmes sur l'écran de verrouillage et la Dynamic Island ([Apple, WWDC25](https://developer.apple.com/wwdc25/230) ; [MacRumors](https://www.macrumors.com/2025/06/11/ios-26-third-party-alarm-apps/)). Un développeur signale des alarmes tardives ou manquées en cas de programmation dense ([forum Apple](https://developer.apple.com/forums/thread/825427)) : cas isolé, non officiel. Je n'ai pas trouvé de source officielle sur l'absence de surcouche personnalisée sur iOS : à vérifier avant de développer.

| Comportement voulu | Android | iOS | Spécification retenue |
| --- | --- | --- | --- |
| Enveloppe au milieu de l'écran, hors application | Intention plein écran si l'app est classée « réveil », sinon surcouche à permission spéciale | Non, à ma connaissance | Notification riche avec visuel d'enveloppe ; plein écran seulement si le mode réveil est actif ; enveloppe aussi sur l'écran d'accueil de Retrofutur |
| Toucher l'enveloppe ouvre le journal | Toucher une notification ouvre l'app | Idem | Lien direct vers l'écran « lettre » |
| Toucher à côté range la lettre dans les notifications | Comportement natif d'une notification | Idem | Natif ; si surcouche, publier une notification à la fermeture |
| Radio comme réveil | Alarme exacte (`AlarmManager.setAlarmClock`) et service audio | AlarmKit (iOS 26 ou plus) | À prototyper en V0a : enchaîner musique puis radio longue |

Les cellules sans lien relèvent de ma connaissance générale, non revérifiée ici.

## Spécifications fonctionnelles

Les exigences ci-dessous reprennent ton texte et les décisions validées.

### Déclencheur et enveloppe

| ID | Exigence |
| --- | --- |
| F1 | L'heure d'envoi et les jours de la semaine sont réglables. Si l'option radio est activée, l'audio de la radio se lance automatiquement à l'ouverture de la lettre. |
| F2 | À l'heure dite, une enveloppe animée apparaît (forme exacte : voir contraintes de plateforme). |
| F3 | Toucher l'enveloppe ouvre la lettre ; l'ouvrir affiche le journal (et lance la radio si l'option radio est activée, voir F1). |
| F4 | Toucher à côté range la lettre dans les notifications ; elle reste ouvrable plus tard. |
| F5 | Si la génération échoue, l'enveloppe arrive quand même avec un contenu de secours (agenda, tâches, météo en cache) et l'erreur est consignée. |

### Radio

| ID | Exigence |
| --- | --- |
| F6 | Une voix de style radio vintage lit dans l'ordre : météo, grandes lignes de l'actualité, agenda du jour, les 3 premières tâches de ToDoToday (priorité, quelle que soit l'échéance, annoncée pour chacune), horoscope (voir F22). |
| F7 | Contrôles : pause, reprise, rubrique suivante, vitesse ; sous-titres. |
| F8 | L'audio est préparé à l'avance et mis en cache ; lisible hors ligne. |

### Journal « papier »

| ID | Exigence |
| --- | --- |
| F9 | Une de journal d'aspect papier, avec 6 articles par jour par défaut (réglable de 5 à 10). Chaque article affiche le titre, l'extrait officiel du flux, la source, la rubrique et le lien. Les articles ne sont pas réécrits. Un encart d'horoscope complète la une (voir F22). |
| F10 | Toucher un article ouvre sa lecture : elle affiche l'extrait du flux et un bouton « Lire l'original ». Les articles anglais gardent leur titre et leur extrait d'origine. |
| F11 | Chaque article affiche sa source et renvoie vers l'original. |
| F12 | Avis par article : utile, pas utile, masquer la source (alimente l'affinage, voir « Rapports de sélection (logs) »). |

### Réglages

| ID | Exigence |
| --- | --- |
| F13 | Sources : voir la liste, activer ou désactiver, ajouter, mettre en liste noire ; sources françaises et anglaises. |
| F14 | Centres d'intérêt avec un niveau de priorité (poids) chacun. |
| F15 | Heure et jours du journal. |
| F16 | Mode réveil oui ou non ; si oui, durée de musique d'intro en minutes et choix de la musique (fichiers libres de droits, bibliothèque musicale ou sons du téléphone). |
| F17 | Voix : choix et vitesse ; défaut = style radio années 50, diction marquée. |
| F18 | Accès aux rapports de sélection (voir « Rapports de sélection (logs) »). |
| F19 | Demande des permissions (agenda, tâches de ToDoToday, notifications, alarmes ; localisation seulement si la position automatique est activée) avec une explication de l'usage de chacune. |
| F20 | Lieu de la météo choisi dans les réglages. |
| F21 | Option radio : lancement automatique de l'audio à l'ouverture de la lettre (voir F1). |

### Horoscope, naissance et intégration avec Retrofutur

| ID | Exigence |
| --- | --- |
| F22 | **Horoscope (divertissement).** Rubrique en fin de radio et encart sur la une. Occidental : le serveur calcule les positions planétaires du jour (bibliothèque d'éphémérides) et les transits par rapport à ton thème natal (signe solaire, ascendant, Lune, planètes de naissance). Chinois : le serveur donne le jour du calendrier (tronc céleste, branche terrestre, animal, avec la bibliothèque `lunar_python`, licence MIT) et le compare à ton animal et à ton élément de naissance. Gemini rédige à partir de ces seules données. Mention obligatoire : « Divertissement, rédigé par l'IA ». |
| F23 | **Données de naissance.** Date, heure et lieu de naissance se saisissent dans les réglages de l'application. Elles sont stockées sur le téléphone et sur le serveur privé, jamais dans le dépôt Git. |
| F24 | **Enveloppe sur Retrofutur (V1).** The Suzette Time expose l'état de l'édition du jour par un ContentProvider. Retrofutur lit cet état et affiche l'enveloppe sur son écran d'accueil. |

Les exigences suivantes sont dans [evolutions-v2.md](evolutions-v2.md) (F25 à F39 : thèmes, équilibre, dossiers, réveil en texte suivi) et [evolutions-v3.md](evolutions-v3.md) (F40 à F45 : secours de l'IA, écran du réveil, portrait de lectrice, diversité des sources, rédaction) et [evolutions-v4.md](evolutions-v4.md) (F46 : réveil dans l'application Suzette Réveil, reliée à LifeQuest ; F47 : horoscope hebdomadaire du dimanche, qui remplace l'horoscope quotidien de F22).

## Moteur éditorial

Le moteur retient chaque jour 6 articles par défaut (réglable de 5 à 10) en quatre temps : collecter, filtrer, noter, composer. Il tourne la nuit sur le serveur.

1. **Collecte** : flux (RSS ou API) des sources actives : articles des 5 derniers jours pour l'actualité, des 15 derniers jours pour les centres d'intérêt hors actualité (articles scientifiques et culturels) ; les articles déjà diffusés (même adresse, ou sujet très proche) sont écartés. La liste vérifiée des sources est dans `docs/sources.md` (voir « Sources »).
2. **Filtrage** : liste noire, doublons (un même événement couvert par plusieurs sources = un seul article, les autres sources notées en complément).
3. **Notation** : chaque article reçoit un score pondéré (formule ci-dessous). Un premier tri automatique réduit les candidats ; l'IA fait le tri final et note l'importance G(a).
4. **Composition** : sélection de proche en proche du meilleur score, avec pénalité de redondance. Rotation non stricte : pas de quota strict par thème, seulement au plus 2 articles du même thème.
5. **Présentation** : aucune réécriture. La une reprend le titre, l'extrait officiel du flux, la source, la rubrique et le lien.
6. **Rapport** : écriture du log (voir « Rapports de sélection (logs) »).

```latex
S(a) = w_i \, I(a) + w_n \, N(a) + w_g \, G(a) + w_f \, F(a) + w_r \, R(s_a) + w_t \, T(\theta_a) - w_d \, D(a, C)
```

| Terme | Signification | Poids de départ |
| --- | --- | --- |
| I(a) | Pertinence par rapport à tes centres d'intérêt et leur priorité (0 à 1) | 0,25 |
| N(a) | Valeur de nouveauté (0 à 1) : information absente des éditions des 7 derniers jours, mesurée par la similarité avec les articles déjà retenus. La nouveauté de l'information pèse le plus. | 0,25 |
| G(a) | Importance : nombre de titres similaires (toutes sources, tous jours de la fenêtre : 1 titre 0,2 … 5 ou plus 1,0), en moyenne avec le jugement de l'IA (0 à 1) ; même règle pour les centres d'intérêt | 0,20 |
| F(a) | Fraîcheur (0 à 1), graduelle : 1 jusqu'à 24 heures puis décroissance douce jusqu'à 0 à 5 jours pour l'actualité ; 1 jusqu'à 2 jours puis 0 à 15 jours pour les centres d'intérêt | 0,10 |
| R(s) | Fiabilité de la source, note que tu règles (0 à 1) | 0,10 |
| T(θ) | Bonus de rotation du thème θ : il croît avec le nombre de jours depuis sa dernière apparition, avec un plafond (0 à 1) | 0,10 |
| D(a, C) | Redondance avec les articles déjà retenus C (0 à 1), soustraite | 0,10 |

Ces poids de départ sont arbitraires : ils servent de base à calibrer avec les rapports. Un vieux sujet très couvert peut ainsi battre un sujet frais isolé. La pénalité de redondance s'apparente à la méthode MMR (Carbonell et Goldstein, 1998), référence que je n'ai pas revérifiée ici.

Garde-fous : l'IA ne produit que deux choses, la note d'importance G(a) lors du tri final et le script de la radio. Tout score attribué par l'IA est consigné dans le rapport. Les articles ne sont jamais réécrits.

## Sources

La liste vérifiée est dans `docs/sources.md`, générée depuis `serveur/config/sources.yaml`. Elle compte 72 flux répartis en 17 thèmes. Le voyage passe en priorité (poids 1,0). Tu règles ensuite chaque source et chaque thème dans l'application (F13, F14).

## Rapports de sélection (logs)

Chaque journée produit un rapport qui explique pourquoi chaque article a été retenu ou écarté, lisible sur le téléphone et exportable vers l'ordinateur.

Contenu d'un rapport :

- **En-tête** : date, copie des réglages utilisés (poids, sources, liste noire), durée de génération, nombre d'appels IA.
- **Entonnoir** : nombre d'articles collectés, filtrés (avec la raison), notés, retenus.
- **Articles retenus** : titre, source, thème, score total et détail par terme, raison du choix en une phrase.
- **Meilleurs refusés** : les dix suivants au classement, avec la raison (limite de 2 articles par thème, doublon, score).
- **Alertes** : source en erreur, flux vide, quota IA atteint.

Formats : Markdown pour la lecture, JSON pour l'exploitation. Accès : écran « Rapports » classé par date ; export par le partage du téléphone ou un fichier vers l'ordinateur. Conservation : 90 jours par défaut.

```json
{
  "date": "2026-12-03",
  "settings_snapshot": {"max_articles": 6, "max_per_theme": 2},
  "funnel": {"collected": 212, "blacklisted": 9, "duplicates": 31, "scored": 172, "kept": 6},
  "kept": [{
    "title": "...", "source": "...", "theme": "...",
    "score": 0.78,
    "components": {"interest": 0.9, "novelty": 0.8, "importance": 0.7, "freshness": 0.8, "source": 0.8, "rotation": 0.5, "redundancy": 0.1},
    "reason": "Fort intérêt, information nouvelle, couvert par 4 sources"
  }],
  "rejected_top": [{"title": "...", "score": 0.71, "reason": "déjà 2 articles de ce thème"}],
  "alerts": []
}
```

Boucle d'affinage : tu lis le rapport, tu ajustes poids, sources et liste noire dans les réglages ; les avis par article (F12) servent de signal. En version ultérieure, l'IA peut proposer des réglages à partir de ces avis, que tu valides un par un.

## Audio : radio, voix et mode réveil

L'émission est générée la nuit sur le serveur, puis mise en cache sur le téléphone : au réveil, aucune attente réseau n'est nécessaire.

- **Script** : la radio est la seule partie rédigée par l'IA (Gemini Flash). Elle écrit le script en français, y compris pour les articles anglais, à partir de données structurées (météo, horoscope, et pour chaque article retenu : titre, extrait et, s'il est gratuit, texte complet, récupéré après la sélection, au plus 6 pages, environ 6 000 caractères par article ; échec = repli sur l'extrait, avec alerte). Les articles payants ne sont jamais récupérés. Le script est un résumé fidèle, sans rien ajouter d'absent du texte. Structure : générique, météo, actualités, agenda, tâches, horoscope, clôture. Durée : celle que demande le contenu, sans minimum ni objectif fixe. Le texte complet sert à la radio seulement : il n'est ni affiché, ni écrit dans l'édition ou les rapports.
- **Voix** : synthèse vocale gratuite sur le serveur (Kokoro, licence Apache 2.0, ou Piper), puis un filtre ffmpeg « radio années 50 » : passe-bande de 300 à 3 400 Hz, compression, léger souffle. Voix de secours : voix système du téléphone. Vigilance : ne pas imiter la voix d'une personne réelle identifiable.
- **Confidentialité** : l'agenda et les tâches sont lus localement par la voix du téléphone (Android TextToSpeech). Ils ne sont jamais envoyés au cloud.
- **Mode réveil** : réglage oui ou non. Si oui, la musique d'intro dure N minutes (réglable), avec fondu d'entrée, puis la radio démarre ; boutons arrêt et report. Si non, seule l'enveloppe est envoyée, et la radio démarre à l'ouverture de la lettre si l'option radio est activée. La faisabilité est testée en V0a.
- **Musique** : fichiers libres de droits, bibliothèque musicale de l'utilisatrice ou sons du téléphone (par exemple l'alarme par défaut d'un Samsung).
- **Repli** : si l'audio manque, le journal s'ouvre avec la voix système lisant le texte.

## Intégrations

| Source | Données | Méthode prévue | Statut |
| --- | --- | --- | --- |
| Agenda du téléphone | Événements du jour | API native du système (calendrier), lecture seule, lu localement | Faisable ; permission à demander |
| ToDoToday | Tâches du jour | ContentProvider `content://com.example.todotoday.provider/tasks`, permission `com.example.todotoday.permission.READ_TASKS` (niveau normal) | Confirmé |
| Retrofutur | État de l'édition du jour | ContentProvider exposé par The Suzette Time ; Retrofutur affiche l'enveloppe sur l'écran d'accueil | Confirmé (F24, V1) |
| Météo | Prévisions du jour pour le lieu choisi | Open-Meteo, sans clé | Choisi |
| Actualités | Titres, extraits, liens | Flux RSS, 72 flux listés dans `docs/sources.md` | Liste vérifiée |
| IA (texte) | Tri final (note G), script radio, texte d'horoscope | Gemini Flash et Flash-Lite, offre gratuite (Google AI Studio), 10 appels par jour au plus dont 6 sur Flash (V2), côté serveur | Choisi ; clé seulement sur le serveur |
| Éphémérides et calendrier chinois | Positions planétaires, transits, jour du calendrier chinois | Bibliothèque d'éphémérides et `lunar_python` (MIT), côté serveur | Choisi |
| Synthèse vocale | Audio de l'émission | Kokoro ou Piper sur le serveur, filtre ffmpeg ; voix du téléphone pour agenda et tâches | Choisi |

Le journal ne reproduit pas les articles (titre, extrait officiel et lien seulement). Le texte complet des articles gratuits n'est lu que par le serveur, pour écrire un résumé radio ; il n'est ni republié ni conservé. Bibliothèque d'extraction : trafilatura (Apache 2.0).

## Direction artistique steampunk

L'interface adopte un univers steampunk, confirmé, avec son propre design system (pas celui de Retrofutur).

- **Polices gratuites** : IM Fell English (titres), Old Standard TT (texte), Special Elite (rapports).
- **Couleurs** : laiton, cuivre, papier vieilli, encre sépia.

| Écran | Intention visuelle |
| --- | --- |
| Enveloppe | Enveloppe qui apparaît avec une animation courte ; cachet ou sceau comme point d'appui du toucher |
| Lettre ouverte | Transition d'ouverture, puis lancement de la radio |
| Radio | Poste de radio d'époque version steampunk : cadran, indicateur de rubrique, sous-titres |
| Une du journal | Mise en page papier en colonnes, typographie de presse, grain, rubriques, encart d'horoscope |
| Article | Lecture sobre : extrait, source, date et bouton « Lire l'original » |
| Réglages et rapports | Mêmes composants que le reste de l'interface ; lisibilité d'abord (rapports en Special Elite) |

Exigences d'accessibilité : contraste suffisant, taille de texte système respectée, option de réduction des animations, sous-titres de la radio.

## Choix techniques

- **Application** : Android natif, Kotlin, Jetpack Compose, Room, Media3, WorkManager et `AlarmManager.setAlarmClock`.
- **Serveur** : Python 3.11, FastAPI et feedparser. Un job de nuit et une petite API sur Cloud Run, région europe-west9.
- **Accès à l'API** : Firebase Authentication.
- **Budget** : gratuit. Alerte budgétaire à 1 € sur le projet cloud.
- **IA** : Gemini Flash, offre gratuite. La clé reste sur le serveur.
- **Voix** : Kokoro ou Piper sur le serveur, filtre ffmpeg ; voix du téléphone pour l'agenda et les tâches.

## Architecture et exigences non fonctionnelles

L'application garde l'agenda et les tâches ; un serveur léger prépare chaque nuit le journal, le script et l'audio.

```mermaid
flowchart LR
    subgraph T[Application - téléphone]
        T1[Enveloppe et alerte]
        T2[Journal papier]
        T3[Lecteur radio, cache]
        T4[Agenda, ToDoToday]
        T5[Réglages, rapports]
    end
    subgraph S[Serveur léger]
        S1[Planificateur]
        S2[Collecte, filtrage]
        S3[Notation, sélection]
        S4[Script radio, horoscope]
        S5[Logs de sélection]
    end
    T <--> S
    S --> E1[Flux de presse]
    S --> E2[Open-Meteo]
    S --> E3[Gemini Flash]
    S --> E4[Voix Kokoro ou Piper]
```

Le téléphone envoie ses réglages et ses avis au serveur, et reçoit le journal, l'audio et le rapport. Le serveur interroge les flux et l'IA ; aucune clé n'est stockée dans l'application. Le serveur est conçu comme une API réutilisable par un autre projet ; cela suppose une authentification et une configuration par projet.

| Exigence | Spécification |
| --- | --- |
| Fiabilité | Génération planifiée avec marge avant l'heure d'envoi ; contenu de secours si échec ; une source en erreur n'arrête pas le journal. |
| Confidentialité | Agenda et tâches lus localement et jamais envoyés au cloud. Les données de naissance restent sur le téléphone et sur le serveur privé, jamais dans le dépôt Git. |
| Droits des contenus | Le journal ne reproduit rien : titre, extrait officiel du flux, source et lien. Le texte complet des articles gratuits sert seulement à écrire le résumé radio (jamais stocké ni publié). |
| Coûts | Gratuit : offre gratuite de Gemini, voix sur le serveur, Open-Meteo sans clé. Alerte budgétaire à 1 €. |
| Hors ligne | Journal, audio et rapport du jour consultables sans réseau. |
| Données locales | Réglages, sources, liste noire, avis et rapports stockés sur le téléphone ; sauvegarde à décider. |

## Découpage et critères d'acceptation

Le critère de passage d'une version à l'autre est un test réel.

| Version | Contenu | Critère d'acceptation |
| --- | --- | --- |
| V0a : faisabilité sur le téléphone | Alarme exacte ; notification enveloppe ; mode réveil (musique puis radio) ; lecture des tâches de ToDoToday et de l'agenda ; lecture d'une émission d'exemple | La notification arrive 7 matins de suite à l'heure, y compris écran verrouillé ; le mode réveil enchaîne musique puis voix ; les 3 premières tâches et l'agenda sont lus ; l'émission d'exemple se lit en entier ; ou l'impossibilité de l'un de ces points est documentée |
| V0b : faisabilité serveur | Collecte des 72 flux ; sélection ; script Gemini ; voix ; rapport JSON et Markdown ; une édition complète générée en local | Une édition complète (6 articles, script, audio, rapport) est produite en local sans erreur, avec la formule à 7 termes appliquée |
| V1 : cœur du produit | Enveloppe, option radio, journal papier de 6 articles, sources françaises et anglaises, agenda, ToDoToday, horoscope et données de naissance (F22, F23), enveloppe sur Retrofutur (F24), réglages de base, rapports Markdown | Chaque matin : 6 articles, au moins 3 thèmes différents chaque jour, chaque article avec source et lien ; tout thème de poids supérieur à 0 apparu au moins une fois en 14 jours (cible indicative) ; un rapport lisible pour chaque journée |
| V2 : affinage | Poids réglables, avis par article, export JSON, suggestions de réglages par l'IA | Tu modifies un poids, et le rapport du lendemain montre l'effet sur le classement |

Critères transverses : génération complète avant l'heure réglée dans au moins 95 % des jours (cible à confirmer, arbitraire) ; l'IA n'écrit que le script radio et l'horoscope, et le script ne contient aucune information absente des données fournies (contrôle par échantillon de 10 émissions).

## Développement et tests

Le code vit dans le dépôt GitHub `TheSuzetteTime`. Les scénarios d'acceptation, reliés aux exigences, sont dans `docs/tests/ACCEPTATION.md`. L'ancien « prompt prêt à l'emploi » est supprimé.

## Questions ouvertes

- [x] ToDoToday : ContentProvider `content://com.example.todotoday.provider/tasks`, plus besoin du widget.
- [x] Retrofutur : c'est ton lanceur ; The Suzette Time est une application séparée, avec son propre design system.
- [x] Liste des sources : 72 flux, 17 thèmes, voir `docs/sources.md`.
- [x] Langue : radio en français pour tous les articles ; les articles anglais gardent titre et extrait d'origine.
- [x] Budget : gratuit (Gemini Flash gratuit, Cloud Run, voix sur le serveur), alerte à 1 €.
- [x] Agenda et tâches : lus localement par la voix du téléphone, jamais envoyés au cloud.
- [x] Mode de développement : Android natif (Kotlin, Compose), développé avec un assistant IA.
- [x] Version d'Android : Samsung Galaxy A13 (SM-A137F), Android 14 (API 34). La permission plein écran est accordée à l'installation hors Play Store (vérifié le 2026-12-02).
- [ ] Données de naissance (date, heure, lieu) : à saisir dans l'application (F23).
- [ ] Quelle durée par défaut pour la musique d'intro (durée de la radio variable selon le contenu) ?
- [ ] L'API réutilisable pour un autre projet : quel projet, et quelles contraintes (utilisateurs, droits, authentification) ?
- [ ] Comportement en voyage : fuseau horaire et lieu de la météo ?
