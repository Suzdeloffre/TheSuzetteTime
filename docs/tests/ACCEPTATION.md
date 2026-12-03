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
| A-58 | F6 | Script contenant des passages `<en>…</en>` | Les passages anglais restent dans la phrase française et sont lus par la même voix (siwis) en phonèmes bruts Piper `[[ … ]]` : lexique d'abord, sinon phonèmes espeak anglais ramenés vers des sons français ; aucune voix anglaise | Auto: test_voice.py (voir A-71 à A-74) | V1 |
| A-59 | F6 | Gemini renvoie des balises `<en>` dans le script ou l'horoscope | Aucune balise dans les sous-titres, l'horoscope ni edition.json ; le prompt demande les balises sans changer le budget (au plus 3 appels) | Auto: test_pipeline.py::test_english_tags_never_reach_the_edition ; test_radio_script.py ; test_voice.py | V1 |
| A-60 | F6 | Écouter la radio d'une vraie édition | Diction claire et articulée malgré le filtre ; mots anglais (Nature, Guardian…) compréhensibles avec un accent français discret, sans mots collés ni pauses fausses | Manuel | V1 |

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

## Résumés et démarrage de la radio (Android)

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-70 | Résumés | Une et lettre avec un article payant ayant `summary` | Le texte du résumé s'affiche sous l'article, avec « Résumé d'après A et B » (noms joints à la française : « A », « A et B », « A, B et C ») | Auto: JournalSummaryTest#A70_paywalledArticleShowsSummaryWithItsSources, JournalSummaryTest#A70_sourcesAreJoinedTheFrenchWay, JournalSummaryTest#A70_summaryIsShownInTheLetterToo | V1 |
| A-71 | Résumés | Article sans `summary` (absent ou `null`), article gratuit, ancienne édition | Affichage inchangé ; l'édition est lue sans erreur | Auto: JournalSummaryTest#A71_noSummaryLeavesDisplayUnchanged, JournalSummaryTest#A71_summaryOnFreeArticleIsNotShown, JournalSummaryTest#A71_oldEditionWithoutSummaryFieldParses | V1 |
| A-72 | Radio | Lancer la radio alors que la voix du téléphone (agenda, tâches) n'est pas prête | Les rubriques du serveur sont dans la file et en lecture tout de suite, sans attendre la synthèse | Auto: RadioLoaderTest#A72_radioStartsBeforeTheAgendaIsRendered ; sur le téléphone : Manuel (le son démarre aussitôt après le sceau) | V1 |
| A-73 | Radio | Agenda et tâches prêts après le début de la lecture ; synthèse en échec | Insérés à leur place (après les actualités, agenda avant tâches) ; si la lecture a déjà dépassé cette place, juste après la rubrique en cours ; en cas d'échec ou d'exception, la radio continue sans eux | Auto: RadioLoaderTest#A73_*, RadioPlaylistTest#A73_insertPositionIsPureAndKeepsBroadcastOrder | V1 |

## Croisement des sources, résumés, consignes et optimisations (serveur)

| ID | Exigence | Étapes | Résultat attendu | Type | Version |
|---|---|---|---|---|---|
| A-61 | F6 | Fusionner des articles d'un même sujet venant de sources de fiabilité et de statut payant différents | Le représentant est l'article de la source la plus fiable **non payante** (sinon la plus fiable) ; les autres articles (titre, url, source, payant, fiabilité) restent sur lui ; `prefer_free_representative: false` rétablit « la plus fiable, payante ou non » | Auto: test_croisement.py::test_A61_representative_is_the_most_reliable_free_article_and_keeps_the_others, test_A61_without_free_article_the_most_reliable_paid_one_represents, test_A61_free_preference_can_be_turned_off | V1 |
| A-62 | F6 | Retenir un article payant ayant des doublons gratuits | Les textes complets de 2 doublons gratuits au plus (une source chacun, les plus fiables) sont téléchargés avec la même limite de caractères, avec délai entre pages et 4 pages au plus au total ; jamais une page payante ; un échec donne une alerte non bloquante | Auto: test_croisement.py::test_A62_cross_texts_two_free_sources_at_most_and_never_a_paid_page, test_A62_cross_pages_have_a_global_limit_and_failures_only_alert, test_A62_free_article_gets_no_cross_text | V1 |
| A-63 | F6 | Générer avec un article payant dont des sources gratuites ont été lues | Le prompt contient `textes_croises` et `resumes_a_ecrire` (articles payants seulement) ; l'édition porte `summary: {text, sources}` (sources gratuites réellement fournies, balises `<en>` retirées), dans le même appel que le script ; pas de `summary` si seul l'extrait existe ; schéma valide | Auto: test_croisement.py::test_A63_prompt_carries_cross_texts_and_asks_summaries_for_paid_articles_only, test_A63_summary_filled_with_free_sources_and_valid_schema, test_A63_no_summary_when_only_the_excerpt_exists, test_A63_free_representative_means_no_summary_needed | V1 |
| A-64 | F6 | Modifier `serveur/config/consignes-radio.md` | Le fichier est placé au début de la demande à Gemini, suivi des données du jour en JSON ; fichier absent : consigne de secours, l'édition ne casse pas ; le Dockerfile copie `config/` | Auto: test_croisement.py::test_A64_instructions_come_from_the_file_at_the_start_of_the_request, test_A64_real_file_has_the_rules_once_and_a_missing_file_does_not_break, test_A64_dockerfile_copies_the_config_folder | V1 |
| A-65 | Budget | Générer une édition, lire `rapport.json` et `rapport.md` | Sections « Durées » (collecte, filtre/doublons, score, tri IA, sélection, météo, textes complets, script IA, synthèse par rubrique) et « IA » (jetons d'entrée, de sortie, de réflexion et total de chaque appel) | Auto: test_croisement.py::test_A65_report_has_durations_per_step_and_ai_tokens, test_A65_gemini_usage_is_recorded_per_call | V1 |
| A-66 | Budget | Appeler Gemini avec un effort de réflexion limité (tri : aucun, script : faible), configurable | `thinking_level` envoyé, sinon `thinking_budget`, sinon rien si le modèle refuse ; l'édition ne casse jamais ; la variante acceptée est mémorisée et un refus ne compte pas dans les 3 appels | Auto: test_croisement.py::test_A66_reasoning_level_is_sent_then_budget_then_nothing, test_A66_budget_variant_accepted_for_older_models, test_A66_settings_have_reasoning_defaults_and_pipeline_passes_them | V1 |
| A-67 | Budget | Préparer le tri par l'IA | Au plus `shortlist_size` (25) articles envoyés, au moins un par thème quand c'est possible, extraits de 160 caractères | Auto: test_croisement.py::test_A67_shortlist_never_exceeds_its_size_and_keeps_a_theme_each_when_possible, test_A67_triage_prompt_sends_only_the_shortlist_with_short_excerpts | V1 |
| A-68 | F6 | Lire, sur une vraie édition, les résumés de la une et la radio d'un article payant | Résumé fidèle aux sources gratuites citées, radio qui nomme ces sources | Manuel | V1 |
| A-74 | Radio | Agenda et tâches lus par la radio, voix hors ligne Piper fr_FR-siwis-medium (sherpa-onnx), mêmes réglages que le serveur (length_scale 1,3 ; noise 0,33 ; noise_w 0,2), phrase par phrase, pause de 0,25 s après une virgule et 0,45 s après une fin de phrase ; si le modèle manque ou échoue, repli sur la voix du téléphone | Auto: RadioVoiceTest#A74_* (découpage, pauses, WAV, repli) ; rendu réel de la voix : Manuel (écouter l'agenda après le sceau : même voix que la météo) | V1 |
| A-75 | Radio | Filtre « radio des années 50 » appliqué à la voix de l'agenda et des tâches | Même filtre que le serveur (passe-bande Butterworth 300-4500 Hz ordre 4 aller-retour, normalisation, tanh, souffle -42 dB, pic à 0,9) : 1 kHz passe, 100 Hz et 8 kHz fortement atténués, pas d'écrêtage, valeurs identiques à `vintage_filter` sans souffle | Auto: RadioVoiceTest#A75_* | V1 |
| A-69 | F6 | Retenir un article payant sans doublon gratuit | Parmi tous les articles collectés, les articles gratuits d'une autre source dont la similarité dépasse `cross_sim_threshold` (0,68, inférieur au seuil des doublons) sont rattachés à l'article (`related`), 2 au plus, les plus fiables ; jamais d'article payant ; seuil réglable | Auto: test_croisement.py::test_A69_related_free_articles_are_searched_among_all_with_a_looser_threshold, test_A69_threshold_is_a_setting_and_free_duplicates_make_the_search_useless | V1 |
| A-70 | F6 | Générer avec un tel article payant | Les textes complets des articles rapprochés alimentent `textes_croises`, puis le `summary` avec leurs sources | Auto: test_croisement.py::test_A70_related_free_texts_feed_the_script_and_the_summary | V1 |
| A-71 | F6 | Synthétiser « Alors, voilà, c'est fini. » | Réglages de la voix retenue (longueur 1,3, bruit 0,33, bruit_w 0,2) ; la phrase est découpée après chaque virgule avec une pause de 0,25 s ; fin de phrase 0,45 s ; paragraphe 0,8 s ; filtre radio inchangé | Auto: test_voice.py::test_piper_settings_of_the_chosen_voice, test_pauses_between_sentences_commas_and_paragraphs | V1 |
| A-72 | F6 | Synthétiser « Selon <en>Nature</en>, une étude. » | Le passage devient `[[ nˈɛjtʃœ, ]] ` dans la phrase ; la ponctuation qui suit la balise est conservée dans le bloc et suivie d'un espace (régression : mots collés et pauses fausses) ; la pause de virgule est bien marquée ; sous-titres et édition sans phonèmes ni balises | Auto: test_voice.py::test_english_passage_stays_in_the_french_sentence_as_raw_phonemes, test_punctuation_after_english_block_is_kept_inside_it_and_a_space_follows, test_pause_after_comma_even_after_an_english_block, test_phonemes_never_reach_subtitles ; test_pipeline.py::test_english_tags_never_reach_the_edition | V1 |
| A-73 | F6 | Ajouter un mot dans `serveur/config/prononciation.yaml` | Le lexique (minuscules, ponctuation et casse ignorées) passe avant le calcul automatique ; contient au départ the, guardian, silverstone ; fichier absent sans effet sur la génération | Auto: test_voice.py::test_lexicon_has_priority_and_ignores_case_and_punctuation, test_default_lexicon_file_content | V1 |
| A-74 | F6 | Mot anglais absent du lexique | Phonèmes espeak « en », remplacés vers des sons français dans l'ordre prévu, ə final (mot de plus de 3 phonèmes) devenu œ, accent ˈ ajouté ; mot non convertible : lu en français | Auto: test_voice.py::test_french_replacements_stress_and_final_schwa, test_unknown_word_goes_through_espeak_then_french_sounds, test_word_that_cannot_be_converted_is_read_as_french_text | V1 |
| A-75 | F6 | Parcourir le code, `fetch_models.py`, le README et le Dockerfile | Plus aucune voix anglaise (Alba) | Auto: test_voice.py::test_no_english_voice_left_in_the_code | V1 |
| A-76 | F6 | Lire les consignes radio | Nom français quand il existe, jamais « The » devant un nom, un ou deux mots anglais par phrase au plus, mot français qui situe chaque mot anglais, virgule à chaque respiration | Auto: test_radio_script.py::test_instructions_ask_for_french_names_and_commas | V1 |
