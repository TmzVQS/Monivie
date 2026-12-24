# Audit de Moni-sport face à Strava et aux autres applis de sport

*Décembre 2026 — Moni-sport 1.2.0 à 1.3.35*

Le but : une appli de sport très utile, **hors ligne, gratuite, fluide**, sans compte ni serveur. Nous avons regardé ce que font Strava, Komoot, Runkeeper, Garmin Connect, Nike Run Club, et deux applis libres, OpenTracks et FitoTrack. Puis nous avons ajouté à Moni-sport ce qui lui manquait et qui peut se faire sur le téléphone seul.

## Où en sont les autres (fin 2026)

- **Strava** a remplacé son abonnement Summit par un abonnement unique avec des « packs ». Le créateur de parcours est désormais payant. En 2026 sont arrivés des outils de randonnée (juin), des séances de renforcement guidées (octobre) et le bilan « Year in Sport ». Les segments, les objectifs, la courbe de forme et la carte de chaleur personnelle sont presque tous réservés aux abonnés, et tout passe par un compte et des serveurs.
  Sources : t3.com (Strava en 2026), 9to5mac (Year in Sport), the5krunner (outils de randonnée).
- **Komoot** : planification de parcours et navigation ; les cartes hors ligne sont payantes par région.
- **Runkeeper et Nike Run Club** : coach vocal, fractionnés guidés, objectifs ; un compte est obligatoire.
- **Garmin Connect** : charge d'entraînement, VO₂max, prédictions de course, suivi du matériel ; il faut une montre Garmin.
- **OpenTracks et FitoTrack** : libres et hors ligne, avec un coach vocal et des intervalles (FitoTrack), mais sans segments ni objectifs ni courbe de forme.
  Source : alternativeto.net.

## Ce que Moni-sport avait déjà

- Enregistrement GPS écran éteint, avec pause automatique et baromètre.
- Capteurs Bluetooth : cardio, cadence, puissance et foulée.
- Kilomètre par kilomètre, meilleurs efforts et records, zones cardio.
- Import de GPX, KML, KMZ, TCX, FIT et GeoJSON ; suivi d'un parcours avec alerte hors parcours.
- Boucles proposées, itinéraires et lieux OpenStreetMap, cartes hors ligne.
- Guides pour débuter, sauvegarde chiffrée, classement facultatif.

## Ce qui manquait, et qui est maintenant là

| Fonction | Chez les autres | Dans Moni-sport |
|---|---|---|
| **Coach vocal** | Runkeeper, NRC, Strava (Android), FitoTrack | Annonces tous les 500 m à 5 km ou toutes les 5 à 30 min : distance, temps, allure ou vitesse, dernier km, pouls, pause et reprise. Synthèse vocale du téléphone, hors ligne ; la musique baisse le temps de la phrase. |
| **Fractionné guidé** | Runkeeper, NRC, Garmin, FitoTrack | 6 séances classiques (30/30, 1 min/1 min, 4 × 4 min, 6 × 400 m, 5 × 1 000 m, marche/course pour débuter) et les vôtres. Chaque étape est annoncée, avec deux vibrations. La séance reprend où elle en était si l'appli est relancée. |
| **Tours** | Garmin, Strava, OpenTracks | Bouton « Tour » pendant l'enregistrement, et tableau des tours (distance, allure, pouls, temps). |
| **Objectifs** | Strava (abonnés), Runkeeper, NRC | Par semaine, mois ou année ; en distance, durée, dénivelé ou nombre de sorties ; pour un sport ou pour tous. Indique si vous êtes en avance ou ce qu'il reste. |
| **Série** | Strava, NRC | Nombre de semaines d'affilée avec au moins une sortie. |
| **Effort d'une sortie** | Strava « Effort relatif » (abonnés), Garmin | TRIMP de Banister si le pouls est mesuré, sinon estimé d'après le sport et la vitesse (MET). |
| **Forme et fatigue** | Strava « Forme » (abonnés), Garmin | Charge sur 42 jours (forme) et sur 7 jours (fatigue), avec la fraîcheur et un conseil simple. Aucun avis n'est donné tant qu'il n'y a pas assez de recul. |
| **Calendrier** | Strava, Garmin | Le mois en cases, une pastille par jour de sport, plus grosse quand l'effort est grand. |
| **Prédictions et VO₂max** | Garmin, Runkeeper | Temps possibles sur 5 km, 10 km, semi et marathon (formule de Riegel) et VO₂max (Daniels et Gilbert), d'après vos meilleurs temps de course. |
| **Segments** | Strava (classements réservés aux abonnés) | Créés depuis une sortie. Un passage compte si le départ et l'arrivée sont à moins de 25 m, dans le bon sens, et que toute la trace reste à moins de 40 m du segment : un raccourci ne compte pas. Les sorties passées sont aussitôt parcourues ; vous avez votre classement et votre record. |
| **Matériel** | Strava, Garmin | Chaussures et vélos : km cumulés, alerte d'usure (700 km par défaut pour des chaussures), choix d'office selon le sport, changement dans la sortie. |
| **Carte de chaleur** | Strava (abonnés) | Toutes vos traces superposées, par sport, calculées sur le téléphone. |
| **Rogner une sortie** | Strava | Garder une partie de la trace ; distance, temps, dénivelé, records et segments sont recalculés. |
| **Zone privée** | Strava | À l'export GPX, le début et la fin de la trace sont retirés (200 m, 500 m ou 1 km). |
| **Montées** | Strava, Garmin ClimbPro | Les montées de chaque sortie : début, longueur, pente moyenne, dénivelé, catégorie (de la 4e à hors catégorie), vitesse d'ascension (m/h). Un long replat (plus de 400 m) les sépare. Touchez une montée pour la voir sur la carte. |
| **Chiffres au choix** | Garmin, Strava, OpenTracks | Les trois grands chiffres de l'écran d'enregistrement se choisissent : distance, allure ou vitesse, moyenne, D+, pouls, temps en mouvement, altitude, cadence, temps du tour. |
| **Tour automatique** | Garmin, Strava | Un tour tous les 1, 5 ou 10 km, en plus du bouton. |
| **Plans d'entraînement** | Runkeeper, Nike Run Club, Garmin Coach | « Courir 5 km » (du canapé aux 5 km en 8 semaines) et « Courir 10 km » (8 semaines : footing, fractionné, sortie longue). La séance du jour est en tête du choix du fractionné, la voix la guide, et le plan passe à la suivante quand la sortie est enregistrée. |
| **Image à partager** | Strava, Nike Run Club | Une image carrée de la sortie (tracé, distance, temps, allure, D+), dessinée sur le téléphone sans fond de carte en ligne ; la zone privée cache le départ et l'arrivée. |
| **Sorties similaires** | Strava (Matched Runs), Garmin | Chaque sortie liste les autres fois sur le même parcours (même départ, même arrivée, même tracé, distance à ±8 %), du plus rapide au plus lent, avec son rang. Sans créer de segment. |
| **Course contre son record** | Garmin (Virtual Partner), Strava (Live Segments, payant) | En suivant un parcours déjà fait, l'écran d'enregistrement montre l'avance (en vert) ou le retard (en orange) sur votre meilleure fois, à la même distance. |
| **Bilan de l'année** | Strava « Year in Sport » | Sorties, km, heures, D+, jours actifs, plus longue série de jours, mois par mois, sports, jour et moment préférés, plus longue sortie, et l'écart avec l'année d'avant. Calculé sur le téléphone, pour chaque année. |
| **Alertes d'allure et de pouls** | Garmin, Runkeeper, Polar | Une zone d'allure (course, marche) et une zone de pouls : la voix dit « Trop vite… Ralentissez » ou « Pouls 172, au-dessus de votre zone » et le téléphone vibre, après 15 s hors de la zone, redit toutes les minutes tant que ça dure. Muettes pendant un fractionné et à l'arrêt. |
| **Temps de récupération** | Garmin, Polar | Après une sortie, les heures de repos conseillées (6 à 72 h) selon son effort comparé à votre forme, dans « Forme et fatigue ». |
| **Créateur de parcours** | Strava (payant), Komoot | « Tracer un parcours sur la carte » : chaque touche ajoute un point. Les points suivent les chemins (BRouter sur OpenStreetMap, gratuit et sans compte, s'il y a du réseau) ou se relient en ligne droite, hors ligne, pratique hors sentier ; si le calcul échoue, le tronçon passe en ligne droite. On peut revenir en arrière, boucler vers le départ et choisir le sport. Distance et D+ en direct ; le parcours gardé se suit comme les autres. |
| **Reprendre son historique Strava** | Garmin, Runkeeper, FitoTrack (fichier par fichier) | L'archive .zip que Strava donne sur demande est lue sur le téléphone, d'un coup : traces GPX, TCX et FIT (même compressées), sport, nom, et les séances sans GPS (salle, saisies à la main). L'archive est parcourue en flux, sans la charger en mémoire ; on peut relancer sans doublons. Le matériel n'est pas compté pour l'historique. |
| **Widget d'écran d'accueil** | Strava, Garmin, Nike Run Club | Les km et les sorties de la semaine, la barre du premier objectif, et un bouton pour partir tout de suite. Redessiné seulement quand une sortie change (et toutes les 3 h pour passer au lundi) : aucune minuterie, rien pour la batterie. |
| **Carnet de séance sans GPS** | Strava (séances manuelles), Hevy/Strong (muscu), Vertical-Life/KAYA (escalade), MySwimPro (piscine) | Pour les sports où le GPS ne dit rien. **Escalade** : voies et blocs, cotation française de 3 à 9c, style (à vue, flash, enchaînée, essai), cotation max. **Street workout et musculation** : séries, répétitions ou secondes tenues, lest, record signalé tout de suite, minuteur de repos qui vibre. **Natation en bassin** : gros bouton « +1 longueur », bassin 25, 33 ou 50 m, allure aux 100 m. **Skate, BMX, roller** : figures réussies ou ratées, celles déjà maîtrisées. Figures et exercices personnalisés. La séance est gardée à chaque geste (rien de perdu si l'appli est fermée) et l'écran reste allumé. « Vos records » réunit le tout, et « Vos progrès » montre la courbe de chaque exercice, de la cotation max (voie et bloc), de l'allure en bassin et des figures acquises, de la première séance à la dernière. |
| **BMX et street workout** | Strava | Deux sports en plus : le BMX s'enregistre aussi au GPS, comme le skate et le roller ; les deux partent vers Health Connect (vélo, callisthénie). |
| **Escalade en plein air** | Vertical-Life, theCrag | Explorer › Escalade montre aussi les falaises et blocs naturels d'OpenStreetMap (climbing=crag/area/boulder), avec cotations, nombre de voies, hauteur et rocher quand ils sont renseignés. Skateparks, pistes de BMX et de roller, parcs de street workout et piscines y étaient déjà. |
| **Sécurité** | Strava Beacon, Garmin LiveTrack et détection d'incident, Komoot | Sans internet : si vous restez immobile (10 min par défaut) pendant une sortie, le téléphone sonne même en silencieux ; sans « Je vais bien » dans la minute, un SMS part vers votre contact avec la position (lien de carte) et la batterie. Un bouton « Ma position » pendant l'enregistrement prépare le SMS. La pause demandée ne déclenche rien. Réglage dans Coach et sécurité. |
| **Avant la nuit** | Gaia GPS, Komoot (heure du coucher), Garmin (alerte coucher du soleil) | Calculé sur le téléphone, sans réseau : heure du coucher du soleil là où vous êtes, et temps pour revenir au départ d'après votre vitesse moyenne. Si le retour risque de finir de nuit, un bandeau « Nuit dans 35 min · retour ~50 min » s'affiche et le coach le dit une fois, même coupé. « Avant la nuit » et « Retour au départ » se choisissent aussi parmi les chiffres de l'écran d'enregistrement. |
| **Retour par le même chemin, hors parcours à la voix** | Garmin TracBack, Komoot et Gaia (alerte sonore hors itinéraire) | Pendant une sortie, « Revenir par le même chemin » retourne la trace déjà faite : elle devient le parcours à suivre, avec la distance qui reste. Sur ce retour comme sur un parcours choisi au départ, la voix prévient « Vous avez quitté le parcours » (à plus de 60 m, trois fois d'affilée, pour ignorer un saut du GPS) puis « De retour sur le parcours », écran éteint et même coach coupé. |
| **Segments en direct** | Strava Live Segments (abonnés, réseau, montre ou téléphone) | En passant au départ d'un de vos segments, la voix dit « Segment Côte, c'est parti. Record : 3 minutes 20 » et l'écran affiche le chrono du segment ; à l'arrivée, le temps et l'écart avec le record. Abandonné en silence si vous quittez le segment. Le passage officiel est toujours recalculé après la sortie. |
| **Dénivelé restant** | Komoot, Gaia GPS | Sur un parcours suivi qui a des altitudes : « Reste 0,82 km · ↑81 m », la montée qui reste jusqu'à l'arrivée. |
| **Sauts** | Trace (appli de ski et snowboard), Woo (capteur payant) | En BMX, skate, roller et VTT, l'accéléromètre repère chaque saut : chute libre puis choc d'atterrissage (sans choc, ce n'était pas un saut). Compteur en direct, puis sur la sortie : nombre de sauts, plus long temps en l'air et hauteur estimée. Le capteur ne tourne que pour ces sports. |
| **Cadence sans capteur** | Strava et NRC (podomètre du téléphone), Garmin (montre) | En course, trail, marche et rando, l'accéléromètre compte les pas quand aucun capteur Bluetooth ne donne la cadence : pas/min en direct (chiffre au choix) et cadence moyenne de la sortie. Aucune permission demandée. |
| **Séances guidées** | Strava (renforcement guidé, octobre 2026, abonnés), Nike Training Club, Freeletics (payant) | En street workout et en salle : 7 programmes, du débutant à l'avancé (« Premiers pas », « Tout le corps », « Haut du corps », « Gainage et abdos », « Force avancée », « Salle : débuter », « 5 × 5 »). L'exercice et l'objectif s'affichent seuls, le repos est réglé, et la voix annonce chaque tour et l'exercice suivant. Les séries comptent dans les records et les progrès. Sans vidéo, hors ligne. |
| **Alerte orage** | Garmin (alerte orage au baromètre), Suunto | Sans réseau, avec le baromètre du téléphone (s'il en a un) : la pression est ramenée au niveau de la mer avec l'altitude GPS, pour qu'une montée ne passe pas pour une dépression. Si elle baisse de plus de 2 hPa par heure, un bandeau et la voix préviennent une fois. Testé sur des mesures simulées (baisse, montée de 1 200 m, dérive lente) ; il faut une sortie d'au moins 45 min pour juger. |
| **Ressenti et notes** | Strava (« Effort perçu » et description privée) | Sur chaque sortie : ressenti de 1 à 10 (« Facile », « Difficile »…) et une note libre (sensations, météo, terrain). Sans cardio, l'effort et la courbe de forme se calculent d'après le ressenti (méthode de Foster, comme Strava) plutôt que d'après le seul sport. Effacés avec la sortie. |
| **Poutre (escalade)** | Crimpd, Beastmaker (gratuits mais en ligne ou à part) | Dans la séance d'escalade : minuteur de poutre guidé à la voix, avec 4 protocoles (« Découverte » 5/5, « Répétitions 7/3 », « Suspensions max » 10 s, « Endurance 10/5 »). Décompte, « Suspendu ! », « Pause », repos entre séries. |
| **Plans semi et marathon** | Runna, Strava (plans d'entraînement, abonnés), Garmin Coach | En plus des plans 5 et 10 km : semi-marathon en 12 semaines (3 séances, sortie longue jusqu'à 1 h 50) et marathon en 16 semaines (4 séances, sortie longue jusqu'à 3 h), avec fractionné au km et allure seuil en alternance, et un allègement avant la course. Chaque séance se lance guidée à la voix. |
| **Métronome de cadence** | Runna, Garmin (métronome), applis payantes | En course (route, trail, tapis) : un bip court à chaque pas, de 120 à 210 pas/min, mêlé à la musique sans la couper, arrêté pendant les pauses. Rythme tenu sur un fil à part, sans dérive (vérifié : un bip toutes les 354 ms à 170 pas/min). |
| **Défis et trophées** | Strava (défis mensuels, trophées ; en ligne, avec compte) | Sur l'accueil : 4 défis du mois (100 km, 12 séances, 1 000 m de montée, 15 jours actifs) avec leur barre. Une vingtaine de trophées datés : premiers 5 km, 10 km, semi, marathon, 50 et 100 km à vélo, grande rando, 1 000 m de montée, cumuls (100 à 5 000 km, « Everest »), régularité, lève-tôt, et selon le carnet : premier 6a et 7a, 100 voies, 1 000 répétitions, 1 km et 10 km à la nage, 10 figures. Calculés sur le téléphone, sans compte. Une sortie qui fait gagner un trophée l'affiche en doré sur sa fiche. |
| **Jeu de S.K.A.T.E.** | Applis de skate dédiées (souvent avec pub) | Dans le carnet de figures (skate, roller ; « B.I.K.E. » en BMX) : 2 à 6 joueurs, le meneur propose une figure de la liste, chacun la refait ou prend une lettre, éliminations, vainqueur, revanche et retour en arrière. |
| **Natation guidée** | Garmin (séances de natation), MySwimPro (payant) | Avec le compteur de longueurs : 4 séances (« Découverte » 350 m, « Un kilomètre », « Vitesse » 1 300 m, « Fond 2 000 m »). À chaque répétition terminée, la voix annonce le repos et la suite, le repos est décompté, puis « C'est reparti ». Comptées en longueurs entières, aussi en bassin de 33 m. |
| **Rappels d'entraînement** | Runna, Nike Run Club, Garmin Coach | Dans « Coach et sécurité » : jours (L à D) et heure. Une notification « C'est l'heure de bouger » avec la séance du plan en cours (« Courir 5 km : 8 × 1 min de course »), rien si une séance est déjà faite ce jour-là. Dans les 10 min qui suivent l'heure, reprogrammé au redémarrage du téléphone. Vérifié sur l'émulateur avec l'alarme réelle. |
| **Balise par SMS** | Strava Beacon (abonnés, internet), Garmin LiveTrack (internet) | Sans internet : le contact de sécurité reçoit un SMS au départ (« je pars, je suis ici ») puis toutes les 15 min, 30 min ou 1 h : distance, durée, lien de carte et batterie. Rien pendant les pauses. Vérifié sur l'émulateur (SMS de départ reçu). |
| **Photos des sorties** | Strava (photos sur l'activité, envoyées sur ses serveurs) | Ajoutées depuis la galerie avec le sélecteur de photos d'Android (aucune permission, accès limité aux photos choisies). Rien n'est copié ni envoyé : l'appli garde un lien, la photo reste dans la galerie. Vignettes sur la fiche, ouverture dans la galerie, retrait. |
| **Itinéraires sans réseau** | Komoot, OsmAnd, Locus (routage hors ligne) | Si l'appli libre BRouter (F-Droid, Google Play) est installée avec les données de la région, le créateur de parcours et les boucles proposées (rando, course, balade, vélo, VTT, roller) sont calculés sur le téléphone, sans réseau, avec les mêmes profils qu'en ligne (le profil course et balade est livré avec Moni-sport). Sinon, le serveur brouter.de prend le relais. Vérifié en mode avion : tracé de 1,45 km, boucles course de 8 km et VTT de 25 km. |
| **Météo** | Strava (météo de la sortie), Garmin, Komoot | Carte « Météo » sur l'accueil : prochaines heures (température, pluie, vent), meilleur créneau de la journée et conseils (orage, pluie, rafales, chaleur, gel, UV). Open-Meteo, gratuit et sans compte ; la position envoyée est arrondie à 10 km. La prévision est gardée : elle reste lisible hors ligne et sert à noter le temps qu'il faisait sur chaque sortie (« 9 °C · nuageux · vent 11 km/h »), même sans réseau. Ouverte hors ligne, la carte se met à jour toute seule dès que le réseau revient (1.3.33). |
| **Dynamique de course** | Garmin (longueur de foulée, analyse de la foulée), Coros | Sur chaque course : longueur de foulée (vitesse GPS ÷ cadence du capteur ou du téléphone), cadence en courant, tableau kilomètre par kilomètre (allure, cadence, foulée) et conseil : cadence basse, foulée qui raccourcit ou cadence qui baisse en fin de sortie (fatigue), ou endurance tenue. Les arrêts et la marche sont écartés. |
| **Fiches technique** | Freeletics, Nike Training Club, Caliverse (vidéos de démonstration) | « Comment faire » sous chaque exercice de street workout et de musculation (23 fiches, toutes animées depuis 1.3.31, dont le muscle-up en trois temps) : silhouette animée dessinée par l'appli (aucune vidéo, rien à télécharger), muscles travaillés, points clés, erreurs fréquentes, version plus facile et plus dure. |
| **Longueurs comptées toutes seules** | Garmin Swim, Apple Watch, FORM (montre ou lunettes) | « Compter tout seul (essai) » en natation : téléphone dans une pochette étanche à la ceinture ou dans le dos, le capteur d'orientation repère chaque demi-tour au mur (cap lissé pour effacer les mouvements de bras, virage confirmé 2,5 s, durée minimale par longueur selon le bassin). Marche écran éteint. Validé sur une nage simulée ; pas encore essayé dans l'eau. |
| **Mini-topo d'escalade** | theCrag, 27 Crags, Vertical-Life (topos, souvent payants) | Sur la fiche d'une falaise ou d'un site de blocs : les voies d'OpenStreetMap à moins de 400 m, avec nom, cotation (française, sinon UIAA ou Font), longueur et nombre de dégaines, triées par difficulté. Données libres déjà gardées avec la carte : rien de plus à télécharger. Vérifié sur l'émulateur hors ligne avec un site de 12 voies : liste triée de 4b à 7a, « Voir les autres », fiche qui défile. |
| **Vitesse max** | Strava, Garmin | Sur chaque sortie GPS : la meilleure moyenne sur 5 s (un saut du GPS ne compte pas). C'est le chiffre du skate, du BMX, du roller et du VTT en descente. Masquée si la trace ne colle pas à la distance annoncée par la montre. |

Tout est rangé dans la base de l'appli (table `sport_kv`), donc dans les sauvegardes chiffrées.

## Bilan par sport

| Sport | Ce que Moni-sport fait | Ce qui reste hors de portée |
|---|---|---|
| **Course** | GPS écran éteint, coach vocal, fractionné, plans 5 km, 10 km, semi-marathon et marathon, tours, alertes d'allure et de pouls, meilleurs efforts, prédictions, VO₂max, forme et fatigue, segments en direct, course contre son record, capteurs de foulée et cardio, cadence mesurée par le téléphone, métronome de cadence | Temps de contact au sol et oscillation verticale (il faut une montre ou un capteur dédié ; ils sont affichés s'ils viennent d'une montre importée) ; la cadence vient du téléphone et la longueur de foulée en est déduite (1.3.29) |
| **VTT** | Itinéraires balisés, boucles proposées, cartes hors ligne, montées, dénivelé restant, vitesse max, capteurs de cadence et de puissance, segments, retour par le même chemin, avant la nuit | Calcul d'itinéraire sans réseau avec BRouter installé (1.3.27) |
| **BMX** | Sport à part entière, jeu de B.I.K.E. entre amis : sorties GPS avec vitesse max, sauts comptés (temps en l'air, hauteur), carnet de figures (réussies, ratées, maîtrisées), skateparks proches | Reconnaissance des figures (il faudrait un capteur fixé à la planche ou au vélo) |
| **Skate** | Jeu de S.K.A.T.E. entre amis, sorties GPS, vitesse max, sauts comptés, carnet de figures et progression, skateparks proches | Pareil : pas de reconnaissance des figures |
| **Randonnée** | Itinéraires GR et PR, cartes hors ligne, dénivelé restant, temps estimé à votre rythme, avant la nuit, retour par le même chemin, hors parcours à la voix, alerte d'immobilité par SMS, balise par SMS, envoyer sa position, alerte orage au baromètre | Prévisions météo en direct sans aucun réseau (impossible) : la dernière prévision est gardée et lisible hors ligne (1.3.28), et l'alerte orage au baromètre marche hors ligne |
| **Natation** | Séances guidées à la voix, piscine : compteur de longueurs, bassin 25, 33 ou 50 m, allure aux 100 m, progrès ; eau libre au GPS | Comptage automatique fiable (il faut une montre) ; un comptage par le téléphone en pochette étanche est à l'essai depuis 1.3.32 |
| **Street workout** | Séances guidées à la voix, séries, répétitions, secondes tenues, lest, records, minuteur de repos, courbe par exercice, parcs de street workout proches | Vidéos filmées (trop lourdes pour rester hors ligne et léger) : remplacées par des silhouettes animées et des fiches technique (1.3.30) |
| **Roller** | Sorties GPS, vitesse max, boucles proposées, carnet de figures | Rien de notable |
| **Escalade** | Minuteur de poutre guidé à la voix, voies et blocs, cotations 3 à 9c, style (à vue, flash, enchaînée), cotation max et progrès ; salles et sites naturels proches avec cotations, nombre de voies, hauteur et rocher | Topos complets avec schémas (données sous licence) : un mini-topo des voies d'OpenStreetMap est sur la fiche du site depuis 1.3.34 |

Tout cela marche sans compte, sans abonnement et sans réseau, sauf la recherche de lieux et d'itinéraires (OpenStreetMap), le suivi des chemins quand l'appli BRouter n'est pas installée et le téléchargement des cartes.

## Fluidité

- **Records** : chaque sortie garde ses meilleurs temps une fois calculés. Avant, ouvrir une sortie relisait toutes les traces de l'historique ; maintenant, elle ne lit que ces petits résultats.
- **Segments** : une sortie loin du segment est écartée tout de suite, d'après le cadre du segment. La comparaison se fait sur une trace simplifiée, avec un point de contrôle tous les 25 m.
- **Carte de chaleur** : les traces sont simplifiées (15 m) et mises dans une seule couche de la carte. Chaque trace simplifiée est gardée dès l'enregistrement ou l'import : avec 405 sorties, la carte se calcule en 0,26 s au lieu de 3,1 s. Elle est cadrée sur là où vous sortez le plus, sans dézoomer pour une sortie lointaine.
- **Sorties similaires et course contre son record** : avant de relire une trace, le départ et l'arrivée sont comparés d'après la trace simplifiée ; 158 ms → 43 ms avec 400 sorties.
- **Grande police** (accessibilité, ×1,3) : les textes d'une ligne finissent par « … » au lieu d'être coupés net, le titre d'objectif de l'accueil passe sur deux lignes, et les boutons grandissent avec leur texte au lieu de le rogner.
- **Capteurs économes** : le baromètre (1 mesure/s) et l'accéléromètre (cadence, sauts) livrent leurs mesures par paquets de 5 s et 2 s, gardés par la puce des capteurs : le processeur dort entre deux paquets au lieu d'être réveillé 5 à 50 fois par seconde. L'accéléromètre ne tourne que pour les sports qui s'en servent.
- **Téléchargement plus léger** : la carte embarque du code natif pour chaque type de processeur (43 Mo en tout). Depuis la 1.3.13, chaque version publie aussi un APK par architecture ; la mise à jour intégrée prend celui du téléphone : 19,5 Mo sur un téléphone récent (arm64), 16 Mo sur un ancien (32 bits). Même signature, mise à jour vérifiée sur l'émulateur.
- **Gros historique** : 400 sorties d'une archive Strava (8,9 Mo) importées en 28 s sur l'émulateur ; la page Progrès reste immédiate.
- **Coach** : aucun calcul en plus pendant l'enregistrement, sauf quand une annonce est due ; il n'y a pas de minuterie à part.

- **Records vraisemblables** : un effort plus rapide que les records du monde (saut du GPS, fichier abîmé) n'est jamais retenu comme record ni pour les prédictions.

## Audit technique de la 1.3.35

Après 35 versions de nouveautés, un passage complet pour chercher les bugs et les lenteurs :

- **Analyse automatique Android (lint)** : 6 erreurs relevées.
  - **Vibrations muettes (bug réel)** : la permission de vibrer manquait. Fin du repos, étapes du fractionné et alarme de sécurité ne vibraient jamais (l'erreur était avalée sans bruit). Corrigé.
  - Thème lu sans suivi dans Réglages et dans la connexion Withings : corrigé.
  - Le reste était sans effet : caractères BOM écrits en clair (remplacés par leur code), déclaration de l'écran principal déjà présente dans le manifeste commun, contexte d'application gardé exprès pour BRouter.
- **Longueurs automatiques** : l'écran restait allumé pendant le comptage. Dans l'eau, les gouttes sur l'écran appuyaient sur « +1 » : de fausses longueurs. L'écran peut maintenant s'éteindre pendant le comptage, et la consigne le dit.
- **Parcours suivi** : à chaque position GPS, les distances du parcours étaient recalculées trois fois sur le fil de l'écran. Elles le sont maintenant une fois par parcours (un GR de 50 000 points ne fait plus saccader l'écran d'enregistrement).
- **Réglages** : la clé de liaison iPhone était déchiffrée à chaque affichage (le coffre Android est lent). Elle est gardée en mémoire tant qu'elle ne change pas.
- **StrictMode** (version de test seulement) : signale tout accès disque ou réseau fait sur le fil de l'écran. Seules restent de petites lectures de réglages au lancement.
- **Mesures sur l'émulateur** : démarrage à froid en 0,9 s (version de test, non optimisée) ; défilement des onglets avec 2 à 4 % d'images en retard ; une sortie vélo de 4 h (15 000 points GPS, cardio, cadence) s'ouvre en moins d'une demi-seconde et défile jusqu'en bas avec 3 % d'images en retard.
- **Débuter** : un **tutoriel de prise en main** (dix étapes, chaque onglet expliqué avec un lien pour l'ouvrir, et les mots du sport : allure, D+, cadence, FC, fractionné, charge, segment, cotation, hors ligne), et la **fiche BMX** qui manquait.

## Laissé de côté, exprès

- **Classements publics de segments, fil d'actualité, clubs, défis** : il faudrait un serveur et des comptes. Le classement Podium, facultatif, reste limité à des totaux.
- ~~**Créateur de parcours entièrement hors ligne qui suit les chemins**~~ : fait en 1.3.27 avec l'appli libre BRouter (les données de la région, environ 100 Mo par carré de 5°, sont téléchargées dans BRouter, pas dans Moni-sport).
- **Analyse vidéo, nutrition, sommeil** : c'est le rôle de Moni-vie.
- **Montres connectées** : Moni-sport lit les séances des montres par Health Connect, et les capteurs Bluetooth standards. Il n'y a pas d'appli pour montre.

## Vérifié

- **Tests JVM** : 13 tests pour ces calculs (montées, forme et fatigue, prédictions, VO₂max, série, objectifs, matériel, tours, segments, y compris un aller-retour et un raccourci, zone privée, fractionné, phrases du coach, rythme des annonces). Avec le reste, l'appli sport compte 174 tests et Moni-vie 34 ; tous passent.
- **Sur l'émulateur**, avec un GPS simulé :
  - balise SMS toutes les 15 min (1.3.25) : SMS de départ, puis « tout va bien, 1,3 km en 15 min » avec la position à jour, reçu 15 min pile après (au numéro de l'émulateur lui-même) ;
  - coach activé et voix française trouvée ;
  - fractionné 30/30 : l'échauffement se décompte en temps de mouvement ;
  - trois tours ;
  - segment créé et passage chronométré aussitôt ;
  - objectif et carte d'accueil, calendrier, carte de chaleur ;
  - matériel ajouté et compté d'office ;
  - rognage recalculé.
