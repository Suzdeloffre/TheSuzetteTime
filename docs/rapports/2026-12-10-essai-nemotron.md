# Essai de Nemotron (NVIDIA) à la place de Gemini — 10 décembre 2026

Branche `essai-nemotron` (partie de `v2-journal`). Rien n'est déployé : Cloud Run et le téléphone utilisent toujours Gemini.

## 1. Analyse théorique

| | Gemini Flash (offre gratuite) | Nemotron (build.nvidia.com) |
|---|---|---|
| Coût | Gratuit, projet sans facturation | Gratuit, compte développeur NVIDIA |
| Quota | ~10 appels/jour en pratique ; Flash-Lite 6 jours sur 7 la première semaine, une erreur 402 le 2/12 | Pas de quota journalier publié ; environ 40 requêtes/minute, sans hausse possible |
| Modèles | Fermés, noms `-latest` changeants | Poids ouverts ; Ultra 550B (principal), 3.5 Lightning 30B (léger) |
| Français | Très bon | Officiellement pris en charge ; scores multilingues un peu sous la concurrence |
| JSON | Mode JSON natif | Consigne + nettoyage (`<think>`, blocs ```) ; aucun échec pendant l'essai |
| Durabilité | Google a déjà exigé des crédits prépayés | « Trial » ; **Nemotron 3 Super a été retiré le 3/10/2026**, 7 mois après sa sortie |

Voix (Magpie TTS Multilingual, 10 voix françaises) : écartée pour l'instant. L'auto-hébergement exige une carte graphique d'au moins 16 Go
(impossible gratuitement sur Cloud Run) ; l'API d'essai limite chaque requête à environ 30 s ; on perdrait la voix
commune avec l'agenda du téléphone (sherpa-onnx hors ligne) et le lexique de prononciation Piper.

## 2. Essai réel

Édition du 10/12 générée en local avec Nemotron (`SUZETTE_IA=nemotron`, aucune clé Gemini chargée), avec l'historique,
les retours et le profil du compartiment (lecture seule ; les entrées du 10/12 sont retirées de la copie de l'historique).
Comparée à l'édition Gemini produite par Cloud Run à 4 h. Flux lus vers 9 h : 3 articles sur 10 sont communs ;
les dossiers 1 et 2 portent sur les mêmes sujets (superbulles de la Voie lactée, carcasse d'éléphant).

| Mesure | Gemini (nuit) | Nemotron (9 h) |
|---|---|---|
| Appels IA / échecs | 7 / 0 | 7 / 0 (aucune erreur 429) |
| Durée totale | 423 s | 422 s |
| Appels principaux (dossiers, journal) | 39 à 68 s | 45 à 103 s (raisonnement réduit, ~1 000 jetons) |
| Appels légers (tri, réveil, résumés) | 1,4 à 4,5 s | 3,5 à 11 s |
| Radio : mots / durée | 1 307 mots, 10 min 17 | 1 121 mots, 8 min 46 |
| Versions longues | 10/10 | 9/10 (Lightning en a oublié une) |
| Connecteurs logiques | 15 | 9 |

### Respect des consignes de la radio (`config/consignes-radio.md`)

- **Années en chiffres** : Gemini les respecte ; Nemotron les écrit en lettres partout (« deux mille vingt-six »).
- **Noms français** : Gemini traduit (« superbulles », « l'onde de Radcliffe ») ; Nemotron garde l'anglais
  (« superbubbles », « Radcliffe Wave », « NeuroView »).
- **Fidélité** : Nemotron date des décès de 2026 dans le dossier sur le paludisme, alors que le recensement porte sur 2025 :
  erreur probable, faite dès l'étape du dossier.
- **Ton** : Gemini est plus soutenu (« non point », « s'avèrent ») ; Nemotron est clair, dense en chiffres, mais plus neutre,
  et prend une métaphore maladroite (« les ateliers des maîtres-verriers de l'astronomie »).
- Les deux commentent les données manquantes à l'antenne (« dont les noms ne figurent pas dans les données »).
- Météo du réveil : Nemotron lit « huit degrés et sept dixièmes », « six millimètres et six centièmes ».
- Horoscope : équivalent, Nemotron un peu plus précis (opposition de Pluton).

## 3. Conclusion

- **Technique : concluant.** Aucun échec, aucun quota, même durée totale. Le quota disparaît, ce qui permettrait
  des appels par rubrique ou un nouvel essai quand un article manque.
- **Qualité : non concluant pour remplacer Gemini Flash.** Trois consignes de la maison sont enfreintes dès le premier
  essai, la radio est plus courte et une version longue manque.
- **Recommandation :** garder Gemini comme IA principale. Nemotron Ultra pourrait **remplacer Flash-Lite comme secours**
  quand Flash est saturé (le cas le plus fréquent la première semaine) : son français reste meilleur que celui de Flash-Lite.
  Ce serait à décider, puis à vérifier sur plusieurs nuits, avec une relance des consignes sur les années et les noms français.
- Ne jamais figer un nom de modèle NVIDIA sans surveillance : prévoir une alerte dans le rapport si l'API répond 410 (modèle retiré).

## Fichiers de l'essai

- `serveur/suzette/llm.py` : `NemotronLLM` (même budget, niveaux et nouvelles tentatives que `GeminiLLM`).
- `serveur/suzette/config.py` : `llm_provider` (`gemini` par défaut), `nemotron_model`, `nemotron_fallback_model`.
- `serveur/suzette/generate.py` : `make_llm()`.
- `serveur/tests/test_nemotron.py` et scénario A-147.
- Clé : `cles/nvidia.env` (`NVIDIA_API_KEY`), hors dépôt.
