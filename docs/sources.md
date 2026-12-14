# The Suzette Time — sources

Fichier généré par `serveur/scripts/gen_sources_md.py` depuis `serveur/config/sources.yaml` : modifier le YAML, puis relancer le script.

207 flux RSS ou Atom, 24 thèmes, vérifiés le 3 décembre 2026 (réponse correcte et article récent).
Le poids est la priorité de départ du thème (0 à 1), réglable dans l'application. « Payant » : articles souvent réservés aux abonnés ; le journal affiche alors l'extrait du flux et le lien. « Fiabilité » (0 à 1) : 0,95 revue scientifique à comité de lecture ; 0,9 agence, service public, institution ; 0,85 quotidien ou hebdomadaire de référence ; 0,75 magazine spécialisé ou presse régionale ; 0,6 média d'opinion ou militant ; 0,5 presse luxe, mode ou lifestyle souvent sponsorisée.

Les sites de la liste de veille sans flux utilisable (et la raison) sont dans [sources-non-retenues.md](sources-non-retenues.md). Pour contrôler les flux : `serveur/.venv/bin/python serveur/scripts/verifier_flux.py`.

Horoscope : aucune source fiable ; il est calculé (éphémérides, calendrier chinois) puis rédigé par l'IA, en divertissement (exigence F22).

## Voyage (poids 1.0)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Le Figaro Voyages | FR | 0.75 |  | <https://www.lefigaro.fr/rss/figaro_voyages.xml> |
| Le Monde M Voyage | FR | 0.75 |  | <https://www.lemonde.fr/m-voyage/rss_full.xml> |
| 20 Minutes Voyage | FR | 0.7 |  | <https://www.20minutes.fr/feeds/rss-voyage.xml> |
| Condé Nast Traveler | EN | 0.6 |  | <https://www.cntraveler.com/feed/rss> |
| Atlas Obscura | EN | 0.75 |  | <https://www.atlasobscura.com/feeds/latest> |
| The Guardian Travel | EN | 0.85 |  | <https://www.theguardian.com/travel/rss> |
| BBC Travel | EN | 0.9 |  | <https://www.bbc.com/travel/feed.rss> |
| Atout France | FR | 0.9 |  | <https://www.atout-france.fr/rss.xml> |
| ONU Tourisme | EN | 0.9 |  | <https://www.unwto.org/rss.xml> |
| Journal du Japon | FR | 0.7 |  | <https://journaldujapon.com/feed/> |
| UNESCO Patrimoine mondial | EN | 0.9 |  | <https://whc.unesco.org/en/news/rss> |

## Région Bourgogne-Franche-Comté (poids 0.8)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| France 3 BFC | FR | 0.85 |  | <https://france3-regions.franceinfo.fr/bourgogne-franche-comte/rss> |
| L'Est Républicain Besançon | FR | 0.75 | oui | <https://www.estrepublicain.fr/edition-besancon/rss> |
| macommune.info | FR | 0.7 |  | <https://www.macommune.info/feed/> |
| Le Bien Public | FR | 0.75 | oui | <https://www.bienpublic.com/cote-d-or/rss> |
| Le Trois | FR | 0.7 |  | <https://www.letrois.info/feed/> |
| Le Progrès Jura | FR | 0.75 | oui | <https://www.leprogres.fr/jura/rss> |

## animes_bd_series (poids 0.8)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| ActuaBD | FR | 0.75 |  | <https://www.actuabd.com/spip.php?page=backend> |
| Le Monde BD | FR | 0.8 |  | <https://www.lemonde.fr/bande-dessinee/rss_full.xml> |
| Bodoï | FR | 0.65 |  | <https://www.bodoi.info/feed> |
| franceinfo Séries | FR | 0.75 |  | <https://www.francetvinfo.fr/culture/series.rss> |

## France (poids 0.7)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| franceinfo | FR | 0.9 |  | <https://www.francetvinfo.fr/titres.rss> |
| Le Monde à la une | FR | 0.85 | oui | <https://www.lemonde.fr/rss/une.xml> |
| Mediapart | FR | 0.85 | oui | <https://www.mediapart.fr/articles/feed> |
| Les Jours | FR | 0.8 | oui | <https://lesjours.fr/rss.xml> |
| Libération | FR | 0.85 | oui | <https://www.liberation.fr/arc/outboundfeeds/rss-all/collection/accueil-une/?outputType=xml> |
| La Croix | FR | 0.85 |  | <https://www.la-croix.com/feed> |
| France Inter | FR | 0.9 |  | <https://www.radiofrance.fr/franceinter/rss> |
| France Culture | FR | 0.9 |  | <https://www.radiofrance.fr/franceculture/rss> |
| Public Sénat | FR | 0.9 |  | <https://www.publicsenat.fr/feed> |
| LCP Assemblée nationale | FR | 0.9 |  | <https://lcp.fr/rss.xml> |
| Contexte | FR | 0.85 | oui | <https://www.contexte.com/articles/rss> |
| Arrêt sur images | FR | 0.75 | oui | <https://api.arretsurimages.net/api/public/rss/all-content> |
| Disclose | FR | 0.7 |  | <https://disclose.ngo/feed/> |
| StreetPress | FR | 0.6 |  | <https://www.streetpress.com/rss.xml> |
| Ouest-France | FR | 0.75 | oui | <https://www.ouest-france.fr/rss/une> |
| Le Canard enchaîné | FR | 0.75 | oui | <https://www.lecanardenchaine.fr/rss/index.xml> |

## International et géopolitique (poids 0.6)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Courrier international | FR | 0.85 | oui | <https://www.courrierinternational.com/feed/all/rss.xml> |
| Le Grand Continent | FR | 0.85 | oui | <https://legrandcontinent.eu/fr/feed/> |
| Le Monde diplomatique | FR | 0.85 | oui | <https://www.monde-diplomatique.fr/rss> |
| Diploweb | FR | 0.75 |  | <https://www.diploweb.com/spip.php?page=backend> |
| The Conversation International | FR | 0.85 |  | <https://theconversation.com/fr/international/articles.atom> |
| BBC News | EN | 0.9 |  | <https://www.bbc.com/news/rss.xml> |
| Deutsche Welle | EN | 0.9 |  | <https://rss.dw.com/xml/rss-en-all> |
| France 24 | FR | 0.9 |  | <https://www.france24.com/fr/rss> |
| RFI | FR | 0.9 |  | <https://www.rfi.fr/fr/rss> |
| Al Jazeera | EN | 0.75 |  | <https://www.aljazeera.com/xml/rss/all.xml> |
| The Guardian International | EN | 0.85 |  | <https://www.theguardian.com/international/rss> |
| The New York Times World | EN | 0.85 | oui | <https://rss.nytimes.com/services/xml/rss/nyt/World.xml> |
| Financial Times | EN | 0.85 | oui | <https://www.ft.com/rss/home> |
| The Economist | EN | 0.85 | oui | <https://www.economist.com/international/rss.xml> |
| Politico Europe | EN | 0.8 |  | <https://www.politico.eu/feed/> |
| Jeune Afrique | FR | 0.75 | oui | <https://www.jeuneafrique.com/feed> |
| El País English | EN | 0.85 |  | <https://feeds.elpais.com/mrss-s/pages/ep/site/english.elpais.com/portada> |

## Sciences (revue Nature) (poids 0.6)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Nature | EN | 0.95 |  | <https://www.nature.com/nature.rss> |
| Science | EN | 0.95 |  | <https://www.science.org/rss/news_current.xml> |
| Scientific American | EN | 0.85 |  | <https://www.scientificamerican.com/platform/syndication/rss/> |
| Pour la Science | FR | 0.85 | oui | <https://www.pourlascience.fr/feed> |
| Sciences et Avenir | FR | 0.75 |  | <https://www.sciencesetavenir.fr/rss.xml> |
| Futura | FR | 0.75 |  | <https://www.futura-sciences.com/rss/actualites.xml> |
| GEO | FR | 0.75 |  | <https://feed.prismamediadigital.com/v1/geo/rss?limit=20> |
| CNRS Le journal | FR | 0.9 |  | <https://lejournal.cnrs.fr/rss> |
| Inserm | FR | 0.9 |  | <https://www.inserm.fr/feed> |
| NASA | EN | 0.9 |  | <https://www.nasa.gov/feed/> |
| ESA | EN | 0.9 |  | <https://www.esa.int/rssfeed/TopNews> |
| Our World in Data | EN | 0.85 |  | <https://ourworldindata.org/atom.xml> |

## Hôtellerie de luxe (poids 0.6)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Hotel Management | EN | 0.75 |  | <https://www.hotelmanagement.net/rss.xml> |
| Hotel Designs | EN | 0.6 |  | <https://www.hoteldesigns.net/feed/> |
| Hospitality Net | EN | 0.75 |  | <https://www.hospitalitynet.org/rss/news.xml> |
| Skift | EN | 0.75 | oui | <https://skift.com/feed/> |
| Hotel News Resource | EN | 0.6 |  | <https://www.hotelnewsresource.com/feeds/latest.xml> |
| Boutique Hotel News | EN | 0.6 |  | <https://boutiquehotelnews.com/feed/> |
| eHotelier | EN | 0.6 |  | <https://insights.ehotelier.com/feed/> |

## Économie alternative (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Alternatives économiques | FR | 0.85 | oui | <https://www.alternatives-economiques.fr/rss.xml> |
| Basta! | FR | 0.6 |  | <https://basta.media/spip.php?page=backend> |
| The Conversation Économie | FR | 0.85 |  | <https://theconversation.com/fr/economie/articles.atom> |

## Économie et finance (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Le Monde Économie | FR | 0.85 | oui | <https://www.lemonde.fr/economie/rss_full.xml> |
| La Tribune | FR | 0.8 | oui | <https://www.latribune.fr/feed.xml> |
| Challenges | FR | 0.75 | oui | <https://www.challenges.fr/rss.xml> |
| Capital | FR | 0.7 |  | <https://feed.prismamediadigital.com/v1/cap/rss?limit=20> |
| L'Agefi | FR | 0.75 | oui | <https://www.agefi.fr/index.rss> |
| Bloomberg Markets | EN | 0.85 | oui | <https://feeds.bloomberg.com/markets/news.rss> |
| Banque centrale européenne | EN | 0.9 |  | <https://www.ecb.europa.eu/rss/press.xml> |

## Environnement (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Reporterre | FR | 0.6 |  | <https://reporterre.net/rss> |
| Vert | FR | 0.6 |  | <https://vert.eco/feed/> |
| Bon Pote | FR | 0.6 |  | <https://bonpote.com/feed/> |
| Carbon Brief | EN | 0.85 |  | <https://www.carbonbrief.org/feed> |
| Mongabay | EN | 0.75 |  | <https://news.mongabay.com/feed/> |
| The Guardian Environment | EN | 0.85 |  | <https://www.theguardian.com/environment/rss> |
| GIEC / IPCC | EN | 0.9 |  | <https://www.ipcc.ch/feed/> |
| IPBES | EN | 0.9 |  | <https://www.ipbes.net/rss.xml> |

## Psychologie (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Cerveau & Psycho | FR | 0.85 | oui | <https://www.cerveauetpsycho.fr/rss> |
| Psychologies | FR | 0.5 |  | <https://www.psychologies.com/rss> |
| PsyPost | EN | 0.7 |  | <https://www.psypost.org/feed/> |
| Association for Psychological Science | EN | 0.9 |  | <https://www.psychologicalscience.org/feed> |
| Nature Neuroscience | EN | 0.95 |  | <https://www.nature.com/neuro.rss> |
| Neuron | EN | 0.95 |  | <https://www.cell.com/neuron/current.rss> |
| Frontiers in Psychology | EN | 0.9 |  | <https://www.frontiersin.org/journals/psychology/rss> |
| British Journal of Psychology | EN | 0.95 |  | <https://bpspsychub.onlinelibrary.wiley.com/feed/20448295/most-recent> |
| Santé mentale | FR | 0.75 |  | <https://www.santementale.fr/feed> |
| Psychomédia | FR | 0.75 |  | <https://www.psychomedia.qc.ca/rss.xml> |
| Cochrane | EN | 0.9 |  | <https://www.cochrane.org/news/rss.xml> |

## Informatique (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Next | FR | 0.8 |  | <https://next.ink/feed/> |
| Numerama | FR | 0.75 |  | <https://www.numerama.com/feed/> |
| Korben | FR | 0.6 |  | <https://korben.info/feed> |
| 01net | FR | 0.7 |  | <https://www.01net.com/feed/> |
| Ars Technica | EN | 0.8 |  | <https://feeds.arstechnica.com/arstechnica/index> |
| Hacker News | EN | 0.6 |  | <https://hnrss.org/frontpage> |
| IEEE Spectrum | EN | 0.85 |  | <https://spectrum.ieee.org/feeds/feed.rss> |
| The Verge | EN | 0.75 |  | <https://www.theverge.com/rss/index.xml> |
| Le Monde Informatique | FR | 0.75 |  | <https://www.lemondeinformatique.fr/rss.xml> |
| ZDNET | EN | 0.75 |  | <https://www.zdnet.com/rss/all/> |
| TechCrunch | EN | 0.75 |  | <https://techcrunch.com/feed/> |
| Hugging Face | EN | 0.7 |  | <https://huggingface.co/blog/feed.xml> |
| OpenAI | EN | 0.7 |  | <https://openai.com/news/rss.xml> |
| Google DeepMind | EN | 0.8 |  | <https://deepmind.google/blog/rss.xml> |
| CERT-FR | FR | 0.9 |  | <https://www.cert.ssi.gouv.fr/feed/> |
| BleepingComputer | EN | 0.75 |  | <https://www.bleepingcomputer.com/feed/> |

## Innovation (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Maddyness | FR | 0.7 |  | <https://www.maddyness.com/feed/> |
| FrenchWeb | FR | 0.7 |  | <https://www.frenchweb.fr/feed> |
| Siècle Digital | FR | 0.7 |  | <https://siecledigital.fr/feed/> |
| L'ADN | FR | 0.65 |  | <https://www.ladn.eu/feed/> |
| MIT Technology Review | EN | 0.85 |  | <https://www.technologyreview.com/feed> |
| Wired | EN | 0.75 |  | <https://www.wired.com/feed/rss> |

## Formule 1 (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Motorsport.com F1 | FR | 0.75 |  | <https://fr.motorsport.com/rss/f1/news/> |
| Nextgen-Auto | FR | 0.7 |  | <https://www.nextgen-auto.com/spip.php?page=backend> |
| F1i | FR | 0.7 |  | <https://f1i.autojournal.fr/feed> |
| Autosport F1 | EN | 0.8 |  | <https://www.autosport.com/rss/f1/news> |
| RaceFans | EN | 0.75 |  | <https://www.racefans.net/feed/> |

## Moto (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Motorsport.com MotoGP | FR | 0.75 |  | <https://fr.motorsport.com/rss/motogp/news/> |
| Le Repaire des Motards | FR | 0.7 |  | <https://www.lerepairedesmotards.com/rss/actu.xml> |
| Paddock GP | FR | 0.7 |  | <https://www.paddock-gp.com/feed/> |
| Autosport MotoGP | EN | 0.8 |  | <https://www.autosport.com/rss/motogp/news> |
| Ultimate Motorcycling | EN | 0.65 |  | <https://www.ultimatemotorcycling.com/feed/> |

## Luxe (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Journal du Luxe | FR | 0.5 |  | <https://www.journalduluxe.fr/rss> |
| Luxus+ | FR | 0.5 |  | <https://luxus-plus.com/feed/> |
| Robb Report | EN | 0.5 |  | <https://robbreport.com/feed> |
| Luxury Daily | EN | 0.6 |  | <https://www.luxurydaily.com/feed/> |
| Luxe.net | FR | 0.5 |  | <https://luxe.net/feed/> |
| Hodinkee | EN | 0.75 |  | <https://www.hodinkee.com/articles/rss.xml> |
| Monocle | EN | 0.75 |  | <https://monocle.com/feed/> |
| T Magazine (NYT) | EN | 0.6 | oui | <https://rss.nytimes.com/services/xml/rss/nyt/tmagazine.xml> |

## Art (poids 0.5)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Connaissance des Arts | FR | 0.75 |  | <https://www.connaissancedesarts.com/feed/> |
| Beaux Arts | FR | 0.75 |  | <https://www.beauxarts.com/feed> |
| The Art Newspaper | EN | 0.8 |  | <https://www.theartnewspaper.com/rss.xml> |
| Hyperallergic | EN | 0.6 |  | <https://hyperallergic.com/rss> |
| Artnet News | EN | 0.7 |  | <https://news.artnet.com/feed> |
| Le Journal des Arts | FR | 0.75 |  | <https://www.lejournaldesarts.fr/rss.xml> |
| Télérama | FR | 0.8 |  | <https://www.telerama.fr/rss/une.xml> |

## Mécanique (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Motor1 France | FR | 0.75 |  | <https://fr.motor1.com/rss/news/all/> |
| Auto Plus | FR | 0.7 |  | <https://www.autoplus.fr/feed> |
| Car and Driver | EN | 0.75 |  | <https://www.caranddriver.com/rss/all.xml/> |
| Hackaday | EN | 0.7 |  | <https://hackaday.com/blog/feed/> |
| Engineering.com | EN | 0.7 |  | <https://www.engineering.com/feed/> |
| Caradisiac | FR | 0.7 |  | <https://www.caradisiac.com/rss.xml> |
| FlightGlobal | EN | 0.75 |  | <https://www.flightglobal.com/feed> |

## Danse (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Danser Canal Historique | FR | 0.75 |  | <https://dansercanalhistorique.fr/rss.xml> |
| Dance Magazine | EN | 0.75 |  | <https://www.dancemagazine.com/feed/> |
| Danza&Danza | IT | 0.75 |  | <https://www.danzaedanza.com/rss.php> |
| La Terrasse | FR | 0.75 |  | <https://www.journal-laterrasse.fr/feed> |
| Centre national de la danse | FR | 0.9 |  | <https://www.cnd.fr/rss.xml> |

## Musique (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| ResMusica | FR | 0.75 |  | <https://www.resmusica.com/feed/> |
| Pitchfork | EN | 0.75 |  | <https://pitchfork.com/feed/rss> |
| Rolling Stone | EN | 0.75 |  | <https://www.rollingstone.com/feed/> |
| Billboard | EN | 0.75 |  | <https://www.billboard.com/feed/> |
| NME | EN | 0.75 |  | <https://www.nme.com/feed> |
| DJ Mag | EN | 0.75 |  | <https://djmag.com/feed> |
| Mixmag | EN | 0.75 |  | <https://mixmag.net/rss.xml> |
| Diapason | FR | 0.75 |  | <https://www.diapasonmag.fr/feed> |
| Classica | FR | 0.75 |  | <https://www.classica.fr/feed/> |
| France Musique | FR | 0.9 |  | <https://www.radiofrance.fr/francemusique/rss> |
| Jazz Magazine | FR | 0.75 |  | <https://www.jazzmagazine.com/feed/> |
| Music Business Worldwide | EN | 0.75 |  | <https://www.musicbusinessworldwide.com/feed> |
| SNEP | FR | 0.9 |  | <https://snepmusique.com/feed/> |

## Mode (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Vogue France | FR | 0.5 |  | <https://www.vogue.fr/feed/rss> |
| Fashionista | EN | 0.5 |  | <https://www.fashionista.com/.rss/full/> |
| Highsnobiety | EN | 0.5 |  | <https://www.highsnobiety.com/feed/> |
| WWD | EN | 0.75 | oui | <https://wwd.com/feed/> |
| Vogue | EN | 0.5 |  | <https://www.vogue.com/feed/rss> |
| Dazed | EN | 0.5 |  | <https://www.dazeddigital.com/rss> |
| i-D | EN | 0.5 |  | <https://i-d.co/feed/> |
| Numéro | FR | 0.5 |  | <https://numero.com/feed/> |
| AnOther | EN | 0.5 |  | <https://www.anothermag.com/feed> |
| Heuritech | EN | 0.6 |  | <https://heuritech.com/feed> |

## Couture, crochet et broderie (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Modes et Travaux | FR | 0.7 |  | <https://www.modesettravaux.fr/feed> |
| Threads Magazine | EN | 0.75 |  | <https://www.threadsmagazine.com/feed> |
| SewCanShe | EN | 0.6 |  | <https://www.sewcanshe.com/feed> |
| Moogly | EN | 0.6 |  | <https://www.mooglyblog.com/feed/> |
| Petals to Picots | EN | 0.6 |  | <https://www.petalstopicots.com/feed/> |
| Needle'n Thread | EN | 0.6 |  | <https://www.needlenthread.com/feed> |

## Architecture et design (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Dezeen | EN | 0.75 |  | <https://www.dezeen.com/feed/> |
| Architectural Digest | EN | 0.6 |  | <https://www.architecturaldigest.com/feed/rss> |
| Wallpaper* | EN | 0.6 |  | <https://www.wallpaper.com/feeds.xml> |
| The World of Interiors | EN | 0.6 |  | <https://www.worldofinteriors.com/feed/rss> |
| Designboom | EN | 0.6 |  | <https://www.designboom.com/feed/> |
| ArchDaily | EN | 0.75 |  | <https://www.archdaily.com/feed> |
| Archicree | FR | 0.7 |  | <https://www.archicree.com/feed> |
| Le Monde Patrimoine | FR | 0.8 |  | <https://www.lemonde.fr/patrimoine/rss_full.xml> |
| La Tribune de l'Art | FR | 0.7 |  | <https://www.latribunedelart.com/spip.php?page=backend> |

## Vérification des faits et intégrité scientifique (poids 0.4)

| Source | Langue | Fiabilité | Payant | Flux |
| --- | --- | --- | --- | --- |
| Les Décodeurs | FR | 0.85 |  | <https://www.lemonde.fr/les-decodeurs/rss_full.xml> |
| Full Fact | EN | 0.85 |  | <https://fullfact.org/feed/> |
| franceinfo Vrai ou faux | FR | 0.85 |  | <https://www.francetvinfo.fr/vrai-ou-fake.rss> |
| 20 Minutes Fake Off | FR | 0.7 |  | <https://www.20minutes.fr/feeds/rss-fake-off.xml> |
| FactCheck.org | EN | 0.85 |  | <https://www.factcheck.org/feed/> |
| Snopes | EN | 0.75 |  | <https://www.snopes.com/feed/> |
| Bellingcat | EN | 0.8 |  | <https://www.bellingcat.com/feed/> |
| Retraction Watch | EN | 0.85 |  | <https://retractionwatch.com/feed/> |
