# Retours d'écoute sur l'édition du vendredi 11 décembre 2026

Branche `retours-edition-11-12`. Cette nuit, Gemini était saturé : Nemotron (secours V3) a rédigé le dossier 1 et le
journal ; génération en 587 s, alerte « Journal raccourci pour tenir en 10 minutes ».

## Constats et causes

| Retour | Cause trouvée | Correction | Scénario |
|---|---|---|---|
| Shoah, Insee, OpenAI mal lus | espeak « fr » devine de l'anglais : « ʃəʊ » (show), « ɪnsiː », « əʊpən » ; la voix française n'a jamais appris ces sons | Sons anglais convertis en sons français avant toute synthèse ; mots ajoutés au lexique | A-154 |
| Auschwitz, Maryland, ChatGPT, airline | « w » anglais, « d » final perdu, « cha » au lieu de « tchat », « èrline » | `config/prononciation-fr.yaml` | A-154 |
| diffuse | « z » final avalé (« difu »), comme « gaz » le 10/12 | Voyelle d'appui « difˈyzə » | A-154 |
| Silence entre deux mots | Devant un mot corrigé, « le » était lu comme un pronom accentué (« lˈə- ») ; ailleurs, seules les occlusives (« p », « k ») ralenties par la diction lente font des blancs de 0,2 s | L'article rejoint le bloc de phonèmes, avec la liaison | A-154 |
| Pas de vraie pause aux points et virgules | Pauses de 0,25 s (virgule) et 0,45 s (point) | 0,2 s (variante B choisie à l'écoute : environ 0,65 s de silence avec les marges de la voix), 0,7 s, 1,1 s entre deux paragraphes ou brèves ; consigne « une virgule à chaque respiration », phrases de 25 mots au plus | A-156 |
| Brèves enchaînées sans transition, une brève sans début | Le journal (1 500 mots) a été raccourci en retirant des phrases au milieu du « en bref » : le prix Turner a disparu, la brève sur la pieuvre a perdu son début | « en bref » rédigé en liste, une brève par paragraphe ouverte par une transition ; on retire des brèves entières | A-155, A-156 |
| Définitions à la fin des dossiers | Les consignes des dossiers plaçaient « ce qui vient de l'encyclopédie » après les faits | Définition à la première mention, en incise | A-156 |
| Trop de « chère auditrice » | Aucune limite | Une seule fois, dans l'introduction | A-156 |
| Panne Amadeus au Japon retenue | Le thème « voyage » décrivait les « compagnies aériennes » | Réglage `low_interest_topics` (note 0,15 au plus, donc écarté) ; « voyage » recentré sur les destinations | A-157 |
| La radio ne démarre pas à l'ouverture de la lettre | Lecture seulement au toucher du sceau | Démarrage automatique, une fois par ouverture | A-153 |

Échantillon d'écoute (59,7 s, nouvelles pauses et prononciations) généré en local, hors dépôt.

## Ce qui reste à vérifier à l'écoute (A-158)

- La prochaine édition sur le téléphone : pauses, mots du 11/12, transitions, définitions.
- Si un silence entre deux mots persiste, noter la phrase exacte : ce n'est pas reproductible sans exemple.
- Limite connue de l'application : si l'audio n'est pas encore téléchargé à l'ouverture de la lettre, rien ne joue ;
  le sceau relance la radio une fois l'édition arrivée.
