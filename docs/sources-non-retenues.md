# Sources de la liste de veille sans flux utilisable

Sites de `veille_informationnelle_sources.md` qui n'ont pas été intégrés à `serveur/config/sources.yaml`, avec la raison.
Contrôle du 3 décembre 2026 (page d'accueil, balises `alternate`, chemins usuels `/feed`, `/rss`, `/rss.xml`, puis adresses connues).
Pour réessayer : `serveur/.venv/bin/python serveur/scripts/verifier_flux.py --discover <liste.md>`.

## Pas de flux RSS public (ou flux refusé : 403/404)
- **Actualité** : Blast, Brut, Arte, Reuters (flux public supprimé), Associated Press (aucun flux officiel actif ; le relais tiers feedx.net est figé depuis 85 jours), Nikkei Asia, Les Échos et Investir (403), La Recherche, Epsiloon, Le Monde de la photo (flux figé depuis 257 jours).
- **Institutions** : INSEE, Banque de France, OCDE (403), FMI (403), CEA, INRAE, CERN, ADEME, PNUE/UNEP (403), HAS, Santé publique France, ANSSI (cyber.gouv.fr), Cochrane Library, APA et PsycINFO (le chemin `/rss` renvoie une page HTML), British Psychological Society, ACM.
- **Presse spécialisée** : SAE International et Automotive Engineering, L'Usine Nouvelle (403), ASME, Techniques de l'Ingénieur, Automobile Magazine, National Geographic, Danse : Dance Europe, The Dance Enthusiast, Ballet Magazine, Tanz, Opéra national de Paris, Numeridanse, On the Boards. Musique : Les Inrockuptibles, Resident Advisor, Trax, Qobuz Magazine, Music Week, IFPI. Mode : The Business of Fashion (403), FashionNetwork, FashionUnited, The Impression, SHOWstudio, Tagwalk, Première Vision, IFM. Luxe : Journal des Palaces, Luxury Tribune, Europa Star. Hôtellerie : Hospitality ON, L'Hôtellerie-Restauration, Hospitality Technology, Travel + Leisure, Guide MICHELIN, STR. Design : Domus, AIGA Eye on Design.
- **Vérification** : CheckNews (Libération), PubPeer, Journalism Trust Initiative.

## Flux mort ou sans actualité récente
- AFP Factuel : dernier article du flux il y a plus de 1 200 jours (un seul élément).
- Les Observateurs de France 24 : flux figé depuis plus de 450 jours.
- Aviation Week : dernier article il y a 247 jours.
- The Luxury Conversation : un seul élément, vieux de 121 jours.
- JCK et HOTELS Magazine : seul le flux des commentaires existe.
- Deutsche Welle en français : flux sans dates (rejeté par le collecteur) ; la version anglaise est retenue.
- Formula 1 (déjà dans l'ancienne liste) : le flux officiel `formula1.com/en/latest/all.xml` ne donne plus aucune date, il est retiré ; il reste trois autres flux F1.

## Bases de données, dépôts et outils (pas d'actualité éditoriale)
- PubMed, Google Scholar, ScienceDirect, Crossref (le blog existe mais parle d'infrastructure de DOI), arXiv (flux de prépublications, plus de 400 articles par jour, non relus : trop de bruit).
- Outils : Feedly, Inoreader, Google Alerts, Notion (rubrique 15, volontairement exclue).

## Déjà couverts par un autre flux
- Vogue Business : seul le flux de Vogue (retenu) est proposé. CNRS : le flux `cnrs.fr` est figé depuis 262 jours, remplacé par CNRS Le journal.
- La Terrasse est classée en danse, ResMusica en musique.

## À noter
- Certains sites (The Guardian) refusent un User-Agent de navigateur mais acceptent celui du serveur (`TheSuzetteTime/0.1`) ; `verifier_flux.py` utilise donc celui du serveur par défaut.

## Ajouts du 14 décembre 2026 : flux écartés
- Air Journal et TourMaG (retirés du thème voyage) : actualité commerciale du transport aérien, hors des attentes de la lectrice (14/12).
- Sapiens (anthropologie) : dernier article il y a 363 jours. Smithsonian Travel : 12 jours ; Smithsonian Arts et culture : 5 jours mais hors sujet (général). Le Monde Archéologie : 9 jours. Textile Artist : 8 jours. Animeland : 14 jours.
- The Conversation Tourisme : dernier article il y a plus de 750 jours. Télérama Séries : 802 jours. Le Monde Big Browser : 1 459 jours. Craftsmanship.net : 269 jours. Dance Media : 2 412 jours.
- Sans article daté ou vide : OpenEdition Terrain, Batiactu, ICOMOS, ActuaLitté, Crunchyroll, Télérama BD, Embroidery.org, The Textile Blog, France Inter Culture, HeritageDaily.
- Introuvables (404/403/erreur) : National Geographic France, Géo, Routard, Lonely Planet FR, Fondation du patrimoine, Manga-news, Sceneario, Flamenco World, Tango Magazine.
- Non retenus faute de besoin : Dance Spirit et Pointe (ballet et danse scolaire anglo-saxonne, promotion), Anime News Network (volume de 146 articles, annonces commerciales), Interweave (promotion de patrons).
