# Moni-vie pour iPhone

Envoie votre santé de l'iPhone et de l'Apple Watch vers **DomoTech** sur Mac, ou vers **Moni-vie** et **Moni-sport** sur Android, par le Wi-Fi de la maison. Rien ne passe par Internet.

<p align="center"><img src="docs/1-accueil.png" width="260" alt="Moni-vie pour iPhone"></p>

- **Moni-vie** reçoit la santé : pas, sommeil, cœur, poids, mesures, nutrition, séances (sans tracé GPS).
- **DomoTech pour Mac** (un ou plusieurs Mac) ([branche macOS](https://github.com/TmzVQS/DomoTech/tree/macOS), depuis la 1.5.0) reçoit tout : santé, repas un par un (ceux que MyFitnessPal, Bevel et d'autres écrivent dans Santé), sommeil, anneaux d'activité, séances et leur tracé GPS. **Relier › Relier l'iPhone** sur le Mac, puis **DomoTech sur Mac › Relier** sur l'iPhone, et comparer les deux codes. Les rendez-vous de DomoTech arrivent en retour dans un calendrier « DomoTech » de l'app Calendrier (option, activée au départ ; du Mac vers l'iPhone seulement).
- **Moni-sport** reçoit les entraînements, leur tracé GPS et le poids.
- Jumelage sans caméra : les deux écrans affichent le même code à 6 chiffres. Envoi chiffré ; après le premier envoi, seuls les derniers jours repartent.

## Installer

Le fichier `.ipa` n'est **pas signé** : il ne contient aucun compte Apple. Pour l'installer, signez-le avec **votre** compte Apple (un compte gratuit suffit) :

- **[Mac Wi-Fi Signer](https://github.com/TmzVQS/MacWiFiSigner)** (Mac) : glissez le `.ipa` dans la fenêtre. Il le signe et le réinstalle tout seul par le Wi-Fi avant la fin des 7 jours d'un compte gratuit.
- ou AltStore, Sideloadly…

L'appareil doit avoir le **mode développeur** activé (Réglages › Confidentialité et sécurité).

Fichier : [`Monivie-iOS.ipa`](https://github.com/TmzVQS/Monivie/releases/latest/download/Monivie-iOS.ipa), dans la [dernière version](https://github.com/TmzVQS/Monivie/releases/latest) — version 1.7.0. L'appli Android est sur la branche [`main`](../../tree/main).

## En détail

| | |
|---|---|
| 📲 **Ce qui part** | Totaux du jour (pas, distance, étages, minutes d'exercice, calories actives et de base, nutrition, eau), moyennes du jour (pouls avec mini/maxi, pouls au repos, VFC, oxygène, respiration, température au poignet), pesées, masse grasse, tension, glycémie, VO₂ max, taille, **sommeil et ses phases**, **entraînements** (sport, durée, distance, calories, pouls moyen et maxi) et leur **tracé GPS avec le pouls point par point** (le tracé et le poids seulement à Moni-sport, avec les entraînements ; tout le reste seulement à Moni-vie). |
| 🔐 **Sécurité** | Jumelage sans caméra : échange de clés Diffie-Hellman (P-256) sur le Wi-Fi, puis les deux écrans affichent le même code à 6 chiffres (confirmé sur l'autre appareil). L'iPhone s'engage sur sa clé avant de voir l'autre : personne ne peut chercher une clé qui donnerait le même code. Clé de 256 bits gardée dans le trousseau. Chaque message : compressé, chiffré AES-256-GCM, numéroté et scellé ; copié ou renvoyé, il est refusé. Même protocole pour les trois applis depuis la 1.6.0 (Android : Moni-vie 1.11 et Moni-sport 1.5 au moins, **à relier une nouvelle fois**). |
| 📶 **Réseau** | Le téléphone Android est trouvé par Bonjour (`_monivie._tcp`), ou par son adresse affichée sur Android. Le Mac de même (`_domotech._tcp`, port 47823). Protocole : `MoniKit/…/MacLink.swift`. |
| 🔄 **Envois** | Tout l'historique au premier envoi puis une fois par mois ; sinon les 7 derniers jours. **Appli fermée**, l'envoi part tout seul après un entraînement, une nuit ou une pesée, environ une fois par heure quand il y a de nouveaux pas, en charge, et **à la demande du Mac** (« Demander à l'iPhone », par Bluetooth : seul le signal y passe). « Derniers envois » montre ce qui est parti, quand et pourquoi. |
| 🔒 **Limites d'iOS** | iPhone verrouillé, Santé est illisible : l'envoi attend le déverrouillage (le calendrier, lui, se met à jour). iOS choisit le moment des envois automatiques. Appli fermée en la glissant vers le haut : plus rien ne part avant sa prochaine ouverture. Pour une heure fixe : l'action **Envoyer ma santé** dans l'app Raccourcis, ou Siri. |
| ⚡ **Léger** | Santé calcule les totaux du jour (dédoublonnés entre iPhone et montre) : quelques Mo pour des années. Les tracés GPS déjà reçus ne sont jamais renvoyés ; les nouveaux partent par paquets de 20. |

## Utiliser

1. Sur Android : Moni-vie (ou Moni-sport) › Réglages › **iPhone et Apple Watch** › **Relier un iPhone**.
2. Sur l'iPhone : **Relier Moni-vie** (ou **Relier Moni-sport**), choisir le téléphone, vérifier que les deux codes sont identiques et toucher « Oui, relier » sur Android. Autoriser Santé (« Tout activer ») et le réseau local.
3. Le premier envoi reprend tout l'historique (quelques minutes). Ensuite, l'envoi part tout seul à l'ouverture de l'appli (au plus une fois toutes les 10 minutes), ou avec **Envoyer maintenant**.

L'appli Android doit être ouverte pendant l'envoi, ou l'option « Toujours prêt » activée.

## Construire

Projet généré par [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`xcodegen` après un ajout de fichier). Votre équipe Apple va dans `local.xcconfig`, jamais versionné : `DEVELOPMENT_TEAM = …`.

## Développement

- `MoniKit/` : format d'export, zip, chiffrement, lien de jumelage (`cd MoniKit && swift test`). Le test `testReferenceEnvoi` écrit l'envoi de référence lu par les tests de Moni-vie Android (`MONIKIT_FIXTURE=…/iphone-envoi.bin`).
- Versions de test seulement : `-relier <adresse>` (jumelage par code sans toucher l'écran) et `-demo` (données inventées), `-agenda-essai` (calendrier) pour les essais au simulateur, avec `adb forward tcp:47821 tcp:47821` (Moni-vie) ou `tcp:47822` (Moni-sport, avec `-cible sport`) vers l'émulateur Android.

## Licence

[GPL-3.0](LICENSE), comme le reste du dépôt.
