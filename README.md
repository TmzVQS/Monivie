# Moni-vie

**Votre santé expliquée simplement, sur Android, iPhone et iPad, sans compte.** Moni-vie rassemble toutes vos mesures de santé — sommeil, cœur, tension, poids, activité, nutrition — les compare dans le temps et en fait un rapport PDF à montrer à votre médecin. Il ne demande ni le GPS ni le Bluetooth : le sport au GPS (enregistrement, cartes, parcours, classement) est dans une appli à part, **[Moni-sport](#moni-sport)**, pour que ce qui surveille votre santé ne partage jamais rien. Pensé pour GrapheneOS, il fonctionne sur tout Android avec Health Connect. Sur iPhone et iPad, il lit l'app Santé et l'Apple Watch.

[![Dernière version](https://img.shields.io/github/v/release/TmzVQS/Monivie?label=version&color=e5484d)](../../releases/latest)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)
[![Licence GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-blue)](LICENSE)

**Sur Android**

<table><tr>
<td align="center"><img src="docs/screenshots/1-aujourdhui.png" width="190" alt="Aujourd'hui sur Android"><br><sub>La journée en trois scores</sub></td>
<td align="center"><img src="docs/screenshots/2-coeur-corps.png" width="190" alt="Corps, activité, respiration"><br><sub>Cœur et corps</sub></td>
<td align="center"><img src="docs/screenshots/3-tendances.png" width="190" alt="Tendances de la semaine"><br><sub>Les tendances</sub></td>
<td align="center"><img src="docs/screenshots/4-detail.png" width="190" alt="Détail d'une mesure sur un mois"><br><sub>Une mesure en détail</sub></td>
</tr></table>

**Sur iPhone et iPad**

<table><tr>
<td align="center"><img src="docs/iphone/1-resume.png" width="190" alt="Résumé du jour sur iPhone"><br><sub>Le résumé du jour</sub></td>
<td align="center"><img src="docs/iphone/2-sante.png" width="190" alt="Toutes les mesures"><br><sub>Toutes les mesures</sub></td>
<td align="center"><img src="docs/iphone/3-prises-de-sang.png" width="190" alt="Prises de sang"><br><sub>Les prises de sang</sub></td>
<td align="center"><img src="docs/iphone/7-conseils.png" width="190" alt="Conseils"><br><sub>Des conseils clairs</sub></td>
</tr></table>

<sub>Captures faites avec des données inventées.</sub>

## Télécharger

| Appareil | Fichier | Il faut |
|---|---|---|
| **Android** | [Dernière version](https://github.com/TmzVQS/Monivie/releases/latest) : `Moni-vie-….apk` | Android 9 ou plus récent |
| **iPhone et iPad** | [Monivie-iOS.ipa](https://github.com/TmzVQS/Monivie/releases/latest/download/Monivie-iOS.ipa) | iOS 17 ou plus récent, et un outil de signature comme [Mac Wi-Fi Signer](https://github.com/TmzVQS/MacWiFiSigner) |
| **Sport au GPS (Android)** | [Moni-sport](https://github.com/TmzVQS/Moni-sport/releases/latest) | Android 9 ou plus récent |

## Moni-vie sur iPhone et iPad

- **Résumé** : récupération, sommeil et entraînement en un mot chacun, et ce qui a changé cette semaine.
- **Plus de 60 mesures** de l'app Santé et de l'Apple Watch, chacune expliquée en une phrase.
- **Prises de sang** : ajoutez le compte rendu du laboratoire (PDF ou photo). Chaque résultat est situé dans les valeurs de référence et comparé à la fois d'avant.
- **Conseils** : quoi faire pour aller mieux, et quand en parler à votre médecin.
- **Envoi facultatif** vers Moni-vie sur Android ou DomoTech sur Mac, chiffré, par le Wi-Fi de la maison.

Tout est calculé sur l'appareil, rien ne passe par Internet. Présentation complète et code : branche [`iOS`](https://github.com/TmzVQS/Monivie/tree/iOS).

<p align="center"><img src="docs/iphone/8-ipad.png" width="640" alt="Le résumé sur un iPad tenu à l'horizontale"></p>

## Ce que fait Moni-vie sur Android

- **L'essentiel** : en haut de l'écran, les mesures que vous choisissez (poids, pas, sommeil…) avec leur dernière valeur et la courbe des 30 derniers jours ; un appui ouvre le détail.
- **Aujourd'hui** : trois scores sur 100 (récupération, sommeil, effort) expliqués, la nuit en détail (profond, paradoxal, léger, éveils), puis chaque mesure comparée à votre moyenne des 30 derniers jours.
- **Résumé de la semaine** : trois à six phrases simples (sommeil, cœur, tension, activité, poids, repas), chacune avec ses chiffres, comparées à vos 30 jours d'avant. Écrit par des règles fixes sur le téléphone, sans IA : une hausse ou une baisse n'est dite que si elle dépasse vos variations normales. Semaines précédentes accessibles, partage en texte.
- **Plus de 60 mesures** : sommeil, fréquence cardiaque, VFC, tension, SpO₂, température, respiration, poids, masse grasse/musculaire/osseuse, hydratation, VO₂ max, pas, distance, calories, étages, exercice, apport calorique et macronutriments, glycémie…
- **Tendances et comparaisons** : jour, semaine, mois, année ; période précédente, même période l'an dernier, 30 derniers jours, 12 derniers mois. **Sur le long terme** : tout l'historique mois par mois, comparaison avec il y a 1, 2, 3 ans et plus, avec vos débuts et la moyenne depuis le début, records haut et bas datés.
- **Rapport pour le médecin** (PDF) : synthèse par catégorie avec évolution, tension classée selon les seuils de la Société européenne d'hypertension (mesure à domicile 135/85), tableau des mesures, sommeil et index d'apnées, courbes, vos notes. **Envoi chiffré** au soignant : le PDF part chiffré d'un côté, la clé de l'autre (lien ou QR code), ouvert dans le navigateur avec [Pli](https://tmzvqs.github.io/Pli/). Ou **envoi à [Carnet](https://github.com/TmzVQS/Carnet)** : le téléphone relié une fois (un QR code), « Envoyer à … » range le rapport et les courbes dans votre dossier sur l'ordinateur du soignant ou de la famille. **Export CSV** de toutes les données.
- **Séances** : vos séances (course, vélo, natation, musculation…) venues de Health Connect (Moni-sport compris), de Withings ou de l'iPhone, sans doublon, avec bilan par semaine, mois ou année. Les calories brûlées sont celles de l'appareil quand il les mesure ; sinon Moni-vie les calcule d'après votre fréquence cardiaque (équation de Keytel), votre vitesse (équations de l'ACSM) ou le type d'activité (tables MET), et dit toujours comment. Une séance peut être ajoutée à la main et enregistrée aussi dans Health Connect.
- **Saisie manuelle** : tension, poids, glycémie, température, SpO₂… avec contrôle des valeurs.
- **Sauvegarde chiffrée** : tout Moni-vie (données, historique Health Connect, réglages, accès Withings) dans un seul fichier protégé par votre mot de passe. À envoyer vers Proton Drive ou ailleurs en un geste, ou automatique chaque jour vers un dossier et/ou un NAS (WebDAV). Restauration sur un nouveau téléphone.
- **Thème clair et sombre.**

<img src="docs/screenshots/5-rapport.png" width="200" alt="Préparation du rapport" />
<img src="docs/screenshots/9-rapport-pdf.png" width="283" alt="Rapport PDF pour le médecin" />
<img src="docs/screenshots/8-sombre.png" width="200" alt="Thème sombre" />
<img src="docs/screenshots/10-sport.png" width="200" alt="Séances de sport" />
<img src="docs/screenshots/11-long-terme.png" width="200" alt="Sur le long terme" />

## Moni-sport

L'appli sport, à côté : **[télécharger Moni-sport](https://github.com/TmzVQS/Moni-sport/releases/latest)** (même code source, dans ce dépôt). Elle n'a accès qu'au sport : séances, fréquence cardiaque, poids et taille pour les calories. Ses séances arrivent dans Moni-vie par Health Connect. Au premier lancement, elle propose de **reprendre les sorties GPS, parcours et réglages sport** de Moni-vie (les deux applis doivent être signées par la même clé : rien d'autre ne peut les lire), puis Moni-vie propose d'effacer ses propres copies des traces.

- **Enregistrer une activité au GPS**, comme Strava mais sans compte : course, trail, marche, rando, vélo, VTT, roller, skate, ski, kayak… Carte en direct, gros chrono, distance, allure ou vitesse, dénivelé (baromètre du téléphone s'il en a un), pause automatique quand vous vous arrêtez, et l'enregistrement continue écran éteint. Ensuite : la carte de la sortie, le profil d'altitude, chaque kilomètre (allure, D+, pouls), vos **meilleurs efforts** (1 km, 5 km, 10 km, semi…) et vos **records**.
- **Explorer autour de soi** : sur la carte, les **itinéraires balisés** (GR, PR, circuits VTT, véloroutes, parcours santé) et les **lieux de sport** : salles, street workout, **skateparks**, piscines, escalade, terrains, pistes d'athlétisme, parcs, points d'eau, avec adresse, horaires, revêtement, éclairage… (données OpenStreetMap). Un bouton **Catégories** ouvre la liste à cocher (randonnée, VTT, vélo, course…), et **Autour de moi** cherche dans un rayon de 1 à 100 km (par morceaux, les plus proches d'abord ; elle continue appli fermée ou écran verrouillé, une notification dit quand c'est fini), en plus de la recherche dans la zone affichée. Un itinéraire se garde en un geste, avec son dénivelé.
- **Débuter** : un onglet pour se lancer dans une activité selon son niveau (jamais fait, un peu, régulier) : randonnée, course, trail, vélo, VTT, natation, renforcement, roller, escalade. Comment ça se passe, la première sortie, quatre semaines pour progresser, ce qu'il faut prévoir (liste à cocher), conseils et sécurité, puis « Où pratiquer près de moi » ouvre Explorer sur les bons lieux.
- **Parcours** : gardez ceux d'OpenStreetMap, de vos sorties, ou **importez ceux de Visorando, AllTrails, Komoot, Wikiloc, UtagawaVTT, Strava, Garmin…** (fichiers **GPX, KML, KMZ, TCX, FIT, GeoJSON** : « Ouvrir avec » ou « Partager » → Moni-sport). Puis **suivez-les** pendant l'enregistrement (distance restante, alerte hors parcours), exportez-les en GPX ou ouvrez-les dans Organic Maps.
- **Me proposer un parcours** : choisissez rando, course, balade, vélo, VTT ou roller et une distance ; Moni-sport calcule trois **boucles** qui partent de là où vous êtes et y reviennent, par les chemins et petites routes (avec dénivelé et durée estimée), et montre les **itinéraires balisés** proches de cette longueur. **Sans réseau** si l'appli libre [BRouter](https://f-droid.org/packages/btools.routingapp/) est installée avec les données de votre région : les boucles et le créateur de parcours sont alors calculés sur le téléphone.
- **Capteurs Bluetooth** : ceinture ou brassard **cardio**, capteur de **cadence**/vitesse vélo, capteur de **puissance**, capteur de **foulée** (norme Bluetooth : Polar, Garmin, Wahoo, Decathlon…). Pouls, cadence et puissance en direct et dans la trace ; **zones cardio** de chaque sortie.
- **Cartes hors ligne** : gardez sur le téléphone la zone de votre choix (fond clair et sombre, jusqu'aux chemins).
- **Coach vocal** : dans les écouteurs, tous les 500 m à 5 km ou toutes les 5 à 30 minutes : distance, temps, allure ou vitesse, dernier kilomètre, pouls ; la musique baisse le temps de la phrase. Voix du téléphone, hors ligne.
- **Fractionné guidé** : 30/30, 4 × 4 min, 6 × 400 m, marche/course pour débuter… ou votre propre séance ; chaque étape est annoncée et le téléphone vibre. **Bouton Tour** pendant l'enregistrement, et tableau des tours ensuite.
- **Progrès** : **objectifs** par semaine, mois ou année (distance, durée, dénivelé, sorties, pour un sport ou tous), **série** de semaines actives, courbe **forme et fatigue** (charge d'entraînement d'après le pouls, ou le sport et la vitesse), **effort** de chaque sortie, **calendrier** du mois, **records** de tous les temps, **temps possibles** sur 5 km, 10 km, semi et marathon, **VO₂max** estimée, et **bilan de l'année** (totaux, mois par mois, sports, habitudes, écart avec l'année d'avant).
- **Segments** : choisissez un morceau d'une sortie (une côte, un tour de lac) ; chaque passage, passé ou à venir, est chronométré et classé. Votre classement personnel, sans serveur.
- **Matériel** : chaussures et vélos, km cumulés, alerte d'usure, choisis d'office selon le sport.
- **Montées** de chaque sortie (pente, dénivelé, catégorie, m/h), **chiffres au choix** sur l'écran d'enregistrement, **tour automatique** (1, 5 ou 10 km), **plans d'entraînement** 5 km et 10 km (8 semaines), semi-marathon (12 semaines) et marathon (16 semaines), guidés à la voix, **image à partager** de chaque sortie, **sorties similaires** (vos temps sur le même parcours), **course contre votre record** en suivant un parcours, **alertes d'allure et de pouls** à la voix, **temps de récupération** après chaque sortie, **créateur de parcours** sur la carte (en suivant les chemins, ou en ligne droite hors ligne), **reprise de tout l'historique Strava** depuis son archive .zip, **widget** d'écran d'accueil (la semaine, l'objectif, un bouton pour partir), **carnet de séance sans GPS** : escalade (voies, blocs, cotations), street workout et muscu (séances guidées à la voix, séries, records, minuteur de repos), piscine (compteur de longueurs, séances guidées à la voix), figures en skate, BMX et roller.
- **Sécurité, sans internet** : si vous restez immobile pendant une sortie (5 à 30 min, au choix), le téléphone sonne ; sans réponse dans la minute, un **SMS part vers votre contact** avec votre position et la batterie. Bouton **Ma position** pendant l'enregistrement. **Avant la nuit** : si le retour au départ risque de finir après le coucher du soleil (calculé sans réseau), l'appli prévient à l'écran et à la voix. **Revenir par le même chemin** en un geste, et la voix prévient si vous **quittez le parcours**. **Dénivelé restant** sur un parcours suivi. **Prise en main** dans l'onglet Débuter : chaque onglet expliqué et les mots du sport en clair, plus une fiche par sport (BMX compris). **Mini-topo d'escalade** : les voies d'OpenStreetMap d'une falaise avec cotation, longueur et dégaines. **Fiches « Comment faire »** pour chaque exercice de street workout et de musculation : silhouette animée, points clés, erreurs fréquentes, progressions. **Dynamique de course** : longueur de foulée et cadence kilomètre par kilomètre, avec un conseil sur la fatigue. **Météo** des prochaines heures avec le meilleur créneau et des conseils (orage, vent, chaleur, gel), gardée pour le hors-ligne et notée sur chaque sortie. **Photos** sur chaque sortie (liens vers la galerie, rien n'est copié). **Balise par SMS** (sa position au contact toutes les 15, 30 ou 60 min, sans internet). **Rappels d'entraînement** (jours et heure au choix). **Jeu de S.K.A.T.E.** (ou B.I.K.E.) entre amis. **Défis du mois et trophées**, calculés sur le téléphone. **Métronome de cadence** en course. **Minuteur de poutre** guidé à la voix pour l'escalade. **Ressenti** (1 à 10) et notes sur chaque sortie, qui affinent l'effort sans cardio. **Alerte orage** au baromètre, sans réseau. **Cadence** comptée par le téléphone, sans capteur. **Sauts** en BMX, skate, roller et VTT (nombre, temps en l'air, hauteur). **Segments en direct** : départ annoncé, chrono à l'écran, temps et record à l'arrivée. Les **vitesses max** (meilleures 5 s) s'affichent pour le skate, le BMX, le roller et le VTT.
- **Carte de chaleur** de toutes vos traces, **rogner** une sortie (GPS oublié en route), et **export GPX sans le début ni la fin** pour ne pas montrer d'où vous partez.

Pourquoi ces fonctions, et ce qui a été laissé de côté : [audit face à Strava et aux autres](docs/AUDIT-MONISPORT.md).

<p>
<img src="docs/screenshots/18-fractionne-tours.png" width="200" alt="Fractionné guidé et tours pendant l'enregistrement" />
<img src="docs/screenshots/19-progres.png" width="200" alt="Objectifs, forme et fatigue, calendrier" />
<img src="docs/screenshots/20-coach.png" width="200" alt="Réglages du coach vocal" />
</p>

## D'où viennent les données

| Source | Ce qu'elle apporte |
|---|---|
| **Health Connect** | Toutes les applis qui y écrivent (Withings, MyFitnessPal, montres…). Moni-vie gère les autorisations et les applis connectées depuis ses réglages, sans fouiller dans ceux d'Android. Lecture seule. |
| **Withings** (en direct) | Via l'API officielle et votre propre accès développeur gratuit : balance, Sleep Analyzer, tensiomètre, montres. Score de sommeil, VFC nocturne, index d'apnées, température… que Health Connect ne transmet pas toujours. Sans abonnement. |
| **iPhone et Apple Watch** | L'appli **Moni-vie pour iPhone** lit Santé et l'envoie à ce téléphone **par le Wi-Fi de la maison**, chiffré : pas, sommeil, cœur, poids, nutrition, et les entraînements avec leurs calories et leur pouls. Les **tracés GPS** vont à Moni-sport, relié à part. Jumelage sans caméra : les deux écrans affichent le même code à 6 chiffres, à confirmer (Réglages › iPhone et Apple Watch). Après le premier envoi, seuls les derniers jours repartent. Rien ne passe par Internet. |
| **Apple Santé** | Ou import du fichier `export.zip` de l'iPhone (historique iPhone + Apple Watch ; les tracés GPS s'importent dans Moni-sport). |
| **Saisie manuelle** | Ce que vous mesurez vous-même. |

Quand plusieurs sources donnent la même mesure le même jour, l'ordre de priorité se règle dans *Réglages › Sources et données*.

<img src="docs/screenshots/6-health-connect.png" width="200" alt="Gestion de Health Connect" />
<img src="docs/screenshots/7-withings.png" width="200" alt="Connexion Withings" />

### Withings : mise en place (une seule fois)

1. Créez un compte gratuit sur le [tableau de bord développeur Withings](https://developer.withings.com/dashboard/) et une application « Public API integration ».
2. Dans *Callback URL*, collez l'adresse donnée par Moni-vie (`https://example.com/monivie/withings` : elle n'est jamais ouverte, l'appli intercepte la réponse).
3. Recopiez le *Client ID* et le *Client Secret* dans *Réglages › Withings*, puis connectez-vous.

### Apple Santé

Sur l'iPhone : *Santé › photo de profil › Exporter toutes les données de santé*, envoyez `export.zip` sur le téléphone Android, puis *Réglages › Sources et données › Importer*.

## Sauvegarde

Health Connect et Moni-vie gardent tout sur le téléphone : s'il est perdu, l'historique l'est aussi. *Réglages › Sauvegarde* :

1. **Mot de passe** : il chiffre chaque sauvegarde (PBKDF2-SHA256 210 000 itérations, AES-256-GCM). Sans lui, le fichier est illisible, y compris pour Moni-vie : gardez-le dans un gestionnaire de mots de passe.
2. **Sauvegarder et partager** : crée le fichier `Moni-vie-AAAA-MM-JJ_HHhMM.monivie` et ouvre le menu de partage (Proton Drive, e-mail, autre cloud…).
3. **Automatique** : une fois par jour, après la synchro qui suit l'ouverture de l'appli (rien en arrière-plan), vers un dossier du téléphone et/ou un **NAS en WebDAV** (UGREEN, Synology, Nextcloud…). Les 7 dernières sont gardées. Sur le réseau de la maison, `http://` est accepté (le fichier est chiffré) ; ailleurs, `https://` est exigé.
4. **Restaurer** : sur un nouveau téléphone, choisir le fichier et entrer le mot de passe. L'historique Health Connect de l'ancien téléphone devient la source « Sauvegarde restaurée » (la synchro ne l'efface pas) ; Withings et Health Connect sont relus.
5. **DomoTech** : [DomoTech](https://github.com/TmzVQS/DomoTech) envoie les sauvegardes de Moni-vie et de Moni-sport (`Moni-sport-AAAA-MM-JJ_HHhMM.monivie`, même format, son propre mot de passe) vers l'ordinateur de la maison, et en affiche les statistiques sur le téléphone et l'ordinateur.

<img src="docs/screenshots/12-sauvegarde.png" width="200" alt="Sauvegarde" />

## Confidentialité

Les données restent sur le téléphone, dans le stockage privé de l'appli (sauvegarde Android désactivée) ; elles n'en sortent que dans une sauvegarde chiffrée, là où vous l'envoyez. Pas de compte, pas de publicité, pas de statistiques. Moni-vie ne demande ni la position ni le Bluetooth. Ses seules connexions : l'API Withings si vous la reliez, votre NAS si vous en réglez un, GitHub pour vérifier les mises à jour.

Moni-sport, lui, utilise les cartes [OpenFreeMap](https://openfreemap.org), les lieux et itinéraires [OpenStreetMap](https://www.openstreetmap.org) (serveurs Overpass) et l'altitude des parcours [Open-Meteo](https://open-meteo.com), et les boucles proposées sont calculées par [BRouter](https://brouter.de) (point de départ et distance seulement) : ils ne reçoivent que la zone affichée, jamais vos traces. Son **classement public** ([Podium](https://github.com/TmzVQS/Podium), bientôt) sera facultatif, et chacun y choisit ce qu'il montre : son pseudo, « anonyme » ou rien du tout (invisible), son département, sa tranche d'âge, les sports partagés. Il ne reçoit que des totaux par jour (km, dénivelé, sorties) : jamais de tracé GPS. Le GPS ne sert que pendant un enregistrement.

Cartes © [OpenMapTiles](https://openmaptiles.org) · données © contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright) (ODbL) · altitude Copernicus DEM via Open-Meteo.

> Moni-vie n'est pas un dispositif médical. Les scores sont des estimations ; parlez de vos mesures à un professionnel de santé.

## Installation

Téléchargez `Moni-vie-x.y.z.apk` dans les [releases](../../releases/latest) et ouvrez-le ; pour le sport, `Moni-sport-x.y.z.apk` dans [celles de Moni-sport](https://github.com/TmzVQS/Moni-sport/releases/latest) (ou, plus léger, `Moni-sport-x.y.z-arm64-v8a.apk` pour presque tous les téléphones récents). Chaque appli se met ensuite à jour elle-même (désactivable).

## Compiler

```
./gradlew :app:assembleVieDebug :app:assembleSportDebug   # versions de test (app.monivie.debug, app.monisport.debug)
./gradlew :app:testVieDebugUnitTest :app:testSportDebugUnitTest
./gradlew :app:connectedVieDebugAndroidTest               # tests sur émulateur (Health Connect réel, faux serveur Withings, PDF)
scripts/release.sh 1.0.1 "notes"                          # Moni-vie signé + release GitHub
scripts/release-sport.sh 1.0.1 "notes"                    # Moni-sport signé + release dans TmzVQS/Moni-sport
```

## Licence

[GPL-3.0](LICENSE)
