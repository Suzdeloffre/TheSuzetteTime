# Scénarios d'acceptation The Suzette Time

Un scénario par exigence du cahier des charges (`docs/cahier-des-charges.md`). Écrits **avant** le code.
Type **Auto** : test lancé par `scripts/tests.sh` (JVM Robolectric pour l'application, pytest pour le serveur).
Type **Manuel** : à vérifier sur le téléphone, sans jamais lancer `connectedAndroidTest`.
Colonne **Version** : étape où le scénario doit passer (V0a téléphone, V0b serveur, V1, V2).

Les tests de l'application sont dans `android/app/src/test/…` (`Classe#méthode`) ;
ceux du serveur dans `serveur/tests/` (`fichier::fonction`).

## Déclencheur, enveloppe, lettre

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-01 | F1, F15 | Régler 7 h 00, du lundi au vendredi ; demander la prochaine alarme un vendredi à 8 h, puis la veille d'un changement d'heure | Prochaine alarme lundi 7 h 00 ; 7 h 00 heure locale après le changement d'heure | Auto: AlarmSchedulerTest#nextTrigger_skipsDisabledDays, AlarmSchedulerTest#nextTrigger_keepsLocalTimeAcrossDst | V0a |
| A-02 | F1, F15, F16, F21 | Enregistrer heure, jours, mode réveil, durée de musique, option radio ; relire | Valeurs relues à l'identique, valeurs par défaut correctes au premier lancement | Auto: SettingsRepositoryTest#savesAndReadsBackSettings, SettingsRepositoryTest#defaultsOnFirstLaunch | V0a |
| A-03 | F2 | Déclencher le récepteur d'alarme | Une notification « enveloppe » est publiée avec l'image de l'enveloppe et un lien vers l'écran Lettre ; l'alarme suivante est reprogrammée | Auto: EnvelopeNotificationTest#postsEnvelopeWithLetterIntent, EnvelopeNotificationTest#reschedulesNextAlarm | V0a |
| A-04 | F2 | Redémarrer le téléphone | L'alarme est reprogrammée au démarrage | Auto: BootReceiverTest#rescheduleOnBoot | V0a |
| A-05 | F2 | Laisser l'alarme sonner 7 matins de suite, écran verrouillé | L'enveloppe arrive chaque jour à l'heure (à une minute près) | Manuel | V0a |
| A-06 | F3, F21 | Ouvrir l'écran Lettre et toucher le sceau, option radio activée puis désactivée | Le journal s'affiche ; la radio démarre seulement si l'option est activée | Auto: LetterFlowTest#openingLetter_showsJournal, LetterFlowTest#radioStartsOnlyWhenOptionEnabled | V0a |
| A-07 | F4 | Toucher à côté de l'enveloppe, puis rouvrir depuis les notifications | La lettre reste dans les notifications et se rouvre | Manuel | V0a |
| A-08 | F5 | Pas d'édition du jour disponible (serveur en panne) | L'application construit une édition de secours : agenda, tâches, dernière météo connue, avec un message d'erreur | Auto: EditionRepositoryTest#noEdition_buildsFallbackFromLocalData | V1 |
| A-09 | F5 | La génération échoue côté serveur (Gemini ou flux en erreur) | Une édition est quand même écrite (articles sans script IA, script modèle) et l'erreur figure dans les alertes du rapport | Auto: test_pipeline.py::test_generation_failure_still_writes_fallback_edition | V0b |

## Radio et mode réveil

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-10 | F6 | Construire la liste de lecture à partir d'une édition et des données locales | Ordre : générique, météo, actualités, agenda, tâches, horoscope, clôture | Auto: RadioPlaylistTest#segmentsInBroadcastOrder | V0a |
| A-11 | F6, confidentialité | Construire les rubriques agenda et tâches | Elles sont lues par la voix du téléphone, jamais demandées au serveur | Auto: RadioPlaylistTest#agendaAndTasksUseLocalSpeech | V0a |
| A-12 | F7 | Pause, reprise, rubrique suivante, vitesse 1,25 | L'état du lecteur suit chaque commande ; « suivante » passe au début de la rubrique d'après | Auto: RadioControllerTest#pauseResumeNextAndSpeed | V0a |
| A-13 | F7 | Écouter avec les sous-titres | Le sous-titre affiché correspond au passage en cours | Auto: SubtitleTrackTest ; RadioScreenTest (affichage du cadran et des sous-titres à vérifier à l'œil) | V1 |
| A-14 | F8 | Télécharger l'édition la nuit puis couper le réseau | Journal et audio restent lisibles hors ligne | Auto: EditionDownloadWorkerTest#downloadsEditionAndAudioToCache ; hors ligne réel : Manuel | V1 |
| A-15 | F16 | Mode réveil activé, musique de 2 minutes | La musique démarre en fondu, la radio enchaîne après 2 minutes ; boutons arrêt et report | Auto: WakeSequenceTest#musicThenRadioAfterConfiguredMinutes | V0a |
| A-16 | F16 | Mode réveil sur le téléphone, écran verrouillé | Écran plein écran, musique puis radio | Manuel | V0a |
| A-17 | F17 | Changer la voix et la vitesse dans les réglages | La radio suivante utilise ces réglages | Auto: LocalSpeechTest#usesConfiguredVoiceAndRate (voix entendue à vérifier sur le téléphone) | V1 |
| A-55 | F6 | Générer l'édition du jour (Auto + Manuel) puis écouter la radio | Radio fidèle au texte complet des articles gratuits, d'une durée adaptée au contenu (ni minimum de mots ni durée imposée), sans information absente du texte ; articles payants jamais récupérés ; repli sur l'extrait avec alerte non bloquante ; texte complet absent de l'édition et des rapports | Auto: test_radio_script.py::test_prompt_gives_full_text_and_forbids_adding, test_prompt_without_full_text_falls_back_to_excerpt_and_has_no_fixed_length, test_template_script_covers_all_sections_with_full_excerpts_and_transitions ; test_fulltext.py::test_extract_text_keeps_article_and_drops_menu_and_footer, test_paywalled_articles_are_never_requested, test_at_most_six_pages_with_delay_between_them, test_failure_or_empty_page_falls_back_to_excerpt_with_alert ; test_pipeline.py::test_full_text_reaches_the_prompt_but_never_edition_or_reports, test_page_fetch_failure_keeps_excerpt_with_non_blocking_alert, test_short_script_is_not_an_alert_and_report_has_word_count ; fidélité et durée réelles : Manuel | V1 |
| A-56 | F9 | Une nouvelle édition (date J) est téléchargée alors que l'application est ouverte ou en arrière-plan | La une, la radio, la lettre (même ouverte avant la fin du téléchargement) et l'enveloppe montrent toutes l'édition J, sans redémarrer l'application ; jamais l'édition de démonstration quand une édition téléchargée existe | Auto: FrontPageFreshnessTest ; TodayEditionTest#letterOpenedTooEarly_followsTheDownload ; EditionRepositoryTest (signal de téléchargement, effacement de l'historique) ; EditionDownloadWorkerTest#missingEditionOfTheDay_isDownloadedNow (édition du jour absente : téléchargement immédiat) | V1 |
| A-57 | F6 | Synthétiser un segment de plusieurs phrases et paragraphes | Diction posée : voix ralentie (length_scale 1,15), pause d'environ 0,35 s entre phrases et 0,8 s entre paragraphes, consonnes gardées par le filtre radio (300-4500 Hz) | Auto: test_voice.py | V1 |
| A-58 | F6 | Script contenant des passages `<en>…</en>` | Les passages anglais sont lus par la voix anglaise (en_GB-alba-medium), puis raccordés à la voix française ; sans voix anglaise, la voix française les lit | Auto: test_voice.py | V1 |
| A-59 | F6 | Gemini renvoie des balises `<en>` dans le script ou l'horoscope | Aucune balise dans les sous-titres, l'horoscope ni edition.json ; le prompt demande les balises sans changer le budget (au plus 3 appels) | Auto: test_pipeline.py::test_english_tags_never_reach_the_edition ; test_radio_script.py ; test_voice.py | V1 |
| A-60 | F6 | Écouter la radio d'une vraie édition | Diction claire et articulée malgré le filtre ; mots anglais (Nature, Formula One…) prononcés en anglais | Manuel | V1 |

## Journal

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-18 | F9 | Lire une édition d'exemple | La une affiche au plus 6 articles (réglable de 5 à 10), chacun avec titre, extrait, source et rubrique | Auto: EditionParserTest#parsesSampleEdition, JournalScreenTest#showsTitleExcerptSourceTheme | V0a |
| A-19 | F10, F11 | Toucher un article puis « Lire l'original » | L'extrait s'affiche, puis le lien d'origine s'ouvre dans le navigateur | Auto: ArticleScreenTest#openOriginalLaunchesBrowser | V1 |
| A-20 | F12 | Marquer un article « utile », « pas utile », « masquer la source » | L'avis est enregistré et envoyé au serveur ; une source masquée disparaît des éditions suivantes | Auto: FeedbackRepositoryTest#storesAndQueuesFeedback, test_filter.py::test_hidden_source_excluded | V2 |

## Moteur éditorial (serveur)

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-21 | Collecte | Collecter avec un flux en erreur et un flux vide | L'édition se poursuit ; les deux problèmes figurent dans les alertes | Auto: test_collect.py::test_failing_feed_is_reported_not_fatal | V0b |
| A-22 | Collecte | Collecter des articles d'actualité et de fond | Fenêtre de 24 h pour l'actualité, de 30 jours pour les thèmes de fond | Auto: test_collect.py::test_time_windows_per_theme_kind | V0b |
| A-23 | F13 | Une source désactivée, une source en liste noire | Aucun de leurs articles n'est retenu ; la raison apparaît dans l'entonnoir | Auto: test_filter.py::test_disabled_and_blacklisted_sources_excluded | V0b |
| A-24 | Filtrage | Même événement couvert par trois sources (dont une en anglais) | Un seul article retenu, les autres sources notées en complément | Auto: test_filter.py::test_duplicates_merged_across_sources | V0b |
| A-25 | F14 | Augmenter le poids d'un thème | Le score de ses articles augmente, les autres scores ne changent pas | Auto: test_scoring.py::test_theme_weight_raises_interest | V0b |
| A-26 | Nouveauté N(a) | Un article proche d'un article retenu dans les 7 derniers jours | Sa valeur de nouveauté baisse fortement ; un article inédit garde 1 | Auto: test_scoring.py::test_novelty_penalizes_already_covered | V0b |
| A-27 | Rotation T(θ) | Un thème absent depuis 1, 5 puis 30 jours | Le bonus croît puis plafonne | Auto: test_scoring.py::test_rotation_bonus_grows_then_caps | V0b |
| A-28 | Composition | Composer une édition à partir de 200 candidats | Au plus 6 articles, au plus 2 par thème, au moins 3 thèmes, chaque article avec source et lien | Auto: test_selection.py::test_edition_respects_limits | V0b |
| A-29 | Redondance D | Deux candidats très proches avec de bons scores | Le second est pénalisé et n'est pas retenu | Auto: test_selection.py::test_redundancy_penalty | V0b |
| A-30 | Budget | Générer une édition complète | Au plus 3 appels à Gemini ; sans clé d'API, l'édition est produite avec un script modèle | Auto: test_pipeline.py::test_gemini_calls_at_most_three, test_radio_script.py::test_without_api_key_uses_template | V0b |
| A-31 | Garde-fou IA | Construire la demande envoyée à Gemini pour le script | Elle ne contient que les articles retenus, la météo et l'horoscope calculé : ni agenda, ni tâches, ni données de naissance brutes | Auto: test_radio_script.py::test_prompt_contains_only_allowed_data | V0b |
| A-32 | F20 | Lire une réponse Open-Meteo d'exemple pour le lieu réglé | Météo du jour : minimum, maximum, pluie, description en français | Auto: test_weather.py::test_parses_open_meteo_response | V0b |
| A-33 | Voix | Synthétiser une rubrique et appliquer le filtre « radio années 50 » | Fichier audio non vide ; énergie fortement réduite sous 300 Hz et au-dessus de 3 400 Hz | Auto: test_voice.py::test_vintage_filter_band_limits | V0b |
| A-34 | Contrat | Produire une édition | Le JSON respecte `docs/contrat-edition.md` (schéma) et l'application lit le même fichier d'exemple | Auto: test_contract.py::test_edition_matches_schema, EditionParserTest#parsesSampleEdition | V0b, V0a |
| A-35 | V0b | `python -m suzette.generate --date AAAA-MM-JJ` avec les 72 flux réels | Une édition complète (JSON, audio, rapports) est écrite en local en moins de 10 minutes | Manuel | V0b |

## Rapports

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-36 | F18, rapports | Générer une édition | Rapport JSON et Markdown : copie des réglages, entonnoir, retenus avec le détail des 7 termes du score, 10 meilleurs refusés avec raison, alertes | Auto: test_report.py::test_report_contains_funnel_components_and_rejected | V0b |
| A-37 | F18 | Ouvrir l'écran Rapports, exporter | Rapports classés par date, partage du fichier | Auto: ReportsScreenTest#listsReportsByDateAndShares | V1 |
| A-38 | V2 | Modifier un poids, générer l'édition du lendemain | Le rapport montre le changement de classement | Manuel | V2 |

## Horoscope (divertissement)

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-39 | F22 | Calculer le jour chinois pour une date connue | Tronc céleste, branche terrestre et animal exacts (comparés à un calendrier de référence) | Auto: test_horoscope.py::test_chinese_day_for_known_date | V0b |
| A-40 | F22 | Calculer les transits du jour pour un thème natal fictif | Positions planétaires et aspects aux planètes natales, cohérents avec une éphéméride de référence (à 1° près) | Auto: test_horoscope.py::test_transits_against_natal_chart | V0b |
| A-41 | F22 | Générer l'horoscope | Texte rédigé par Gemini : mention « Divertissement, rédigé par l'IA » ; sans Gemini : « Divertissement, calculé d'après les astres » ; sans données de naissance, la rubrique est omise | Auto: test_horoscope.py::test_disclaimer_and_omitted_without_birth_data, test_horoscope.py::test_template_disclaimer_does_not_claim_ai | V0b |
| A-42 | F23 | Saisir date, heure et lieu de naissance dans les réglages | Données enregistrées sur le téléphone, jamais dans le dépôt Git | Auto: SettingsRepositoryTest#storesBirthData ; dépôt : `git grep` ne trouve aucune donnée de naissance réelle | V1 |

## Intégrations et confidentialité

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-43 | ToDoToday | Lire les tâches depuis un curseur du ContentProvider | Les 3 premières tâches non terminées, **quelle que soit leur échéance** (priorité ToDoToday, puis échéance la plus proche, puis ordre manuel), lues avec leur échéance (« échéance dépassée », « à faire aujourd'hui », « échéance le 9 décembre ») | Auto: TodoTodayReaderTest#readsTopThreeActiveTasksWhateverTheDeadline, TodoTodayReaderTest#tasksAreSpokenWithTheirDeadline | V0a |
| A-44 | ToDoToday | Sur le téléphone, avec ToDoToday installée | Les 3 premières vraies tâches sont lues à la radio, même si leur échéance n'est pas aujourd'hui | Manuel | V0a |
| A-45 | Agenda | Lire les événements du jour (CalendarContract simulé) | Événements du jour triés par heure, journées entières en premier | Auto: CalendarReaderTest#readsTodayEvents | V0a |
| A-46 | F19 | Premier lancement | Chaque permission (notifications, alarmes exactes, agenda, tâches ToDoToday, plein écran) est demandée avec une phrase d'explication | Manuel | V0a |
| A-47 | F24 | Lire le ContentProvider de l'édition depuis une autre application | État de l'édition du jour (absente, non lue, lue) ; Retrofutur affiche l'enveloppe | Auto: EditionProviderTest#exposesTodayEditionState ; Retrofutur : Manuel | V1 |
| A-48 | Secrets | Parcourir le dépôt | Aucune clé d'API, aucun mot de passe, aucune donnée de naissance réelle | Auto: test_repo_hygiene.py::test_no_secrets_committed | V0b |
| A-49 | Style | Parcourir enveloppe, lettre, radio, une | Direction steampunk : laiton, papier vieilli, polices IM Fell English et Old Standard TT ; texte lisible avec la taille système | Manuel | V1 |
| A-50 | API V1 | Appeler une route (hors `/v1/sante`) sans jeton, avec un faux jeton ou sans jeton configuré côté serveur | 401 ; `/v1/sante` répond sans jeton | Auto: test_api.py::test_missing_or_wrong_token_is_401, test_api.py::test_unconfigured_server_refuses_everything, test_api.py::test_health_needs_no_token | V1 |
| A-51 | API V1 | Demander `/v1/editions/latest`, une édition par date, un fichier audio ou rapport, la liste des rapports | Dernière édition, édition du jour, fichier avec le bon type, 404 si absent | Auto: test_api.py::test_latest_edition_and_files, test_api.py::test_reports_list | V1 |
| A-52 | API V1 | Demander un fichier avec `..` dans le chemin (y compris encodé) | Refusé (400 ou 404), aucun fichier hors de l'édition n'est lu | Auto: test_api.py::test_dotdot_paths_are_refused, test_storage.py::test_local_storage | V1 |
| A-53 | F23 | `PUT /v1/profil` (naissance, météo, nombre d'articles), puis génération | Profil validé et stocké dans `profil.json` ; la génération suivante utilise sa météo, son nombre d'articles et son horoscope ; `naissance: null` retire l'horoscope | Auto: test_api.py::test_put_profile_validates_and_stores, test_api.py::test_generation_uses_the_stored_profile | V1 |
| A-54 | Stockage | Écrire, lire, lister les dates avec le dossier local et avec un faux Cloud Storage | Même comportement des deux ; chemins dangereux refusés ; choix selon `SUZETTE_STOCKAGE` | Auto: test_storage.py | V1 |
