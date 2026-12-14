# Moni-vie pour iPhone (privé)

Envoie les données de **Santé** (iPhone et Apple Watch) aux applis Android, par le **Wi-Fi de la maison**, chiffrées : la santé à **Moni-vie**, les entraînements et leur tracé GPS à **Moni-sport**. Chacune est reliée à part (ou une seule) et ne reçoit que ce qui la concerne. Rien ne passe par Internet ni par un serveur.

| | |
|---|---|
| 📲 **Ce qui part** | Totaux du jour (pas, distance, étages, minutes d'exercice, calories actives et de base, nutrition, eau), moyennes du jour (pouls avec mini/maxi, pouls au repos, VFC, oxygène, respiration, température au poignet), pesées, masse grasse, tension, glycémie, VO₂ max, taille, **sommeil et ses phases**, **entraînements** (sport, durée, distance, calories, pouls moyen et maxi) et leur **tracé GPS avec le pouls point par point** (le tracé et le poids seulement à Moni-sport, avec les entraînements ; tout le reste seulement à Moni-vie). |
| 🔐 **Sécurité** | Jumelage sans caméra : échange de clés Diffie-Hellman (P-256) sur le Wi-Fi, puis les deux écrans affichent le même code à 6 chiffres (confirmé sur Android). Clé de 256 bits gardée dans le trousseau de l'iPhone. Chaque envoi : compressé, chiffré AES-256-GCM, authentifié. |
| 📶 **Réseau** | Le téléphone Android est trouvé par Bonjour (`_monivie._tcp`), ou par son adresse affichée sur Android. |
| 🔄 **Envois** | Tout l'historique au premier envoi puis une fois par mois ; sinon les 7 derniers jours. Après un entraînement, une nuit ou une pesée, Santé réveille l'appli qui envoie en arrière-plan (si Android est joignable : « Toujours prêt »). |
| ⚡ **Léger** | Santé calcule les totaux du jour (dédoublonnés entre iPhone et montre) : quelques Mo pour des années. Les tracés GPS déjà reçus ne sont jamais renvoyés ; les nouveaux partent par paquets de 20. |

## Utiliser

1. Sur Android : Moni-vie (ou Moni-sport) › Réglages › **iPhone et Apple Watch** › **Relier un iPhone**.
2. Sur l'iPhone : **Relier Moni-vie** (ou **Relier Moni-sport**), choisir le téléphone, vérifier que les deux codes sont identiques et toucher « Oui, relier » sur Android. Autoriser Santé (« Tout activer ») et le réseau local.
3. Le premier envoi reprend tout l'historique (quelques minutes). Ensuite, l'envoi part tout seul à l'ouverture de l'appli (au plus une fois par heure), ou avec **Envoyer maintenant**.

L'appli Android doit être ouverte pendant l'envoi, ou l'option « Toujours prêt » activée.

## Installer

Projet généré par [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`xcodegen` dans ce dossier) ; ton équipe Apple va dans `local.xcconfig` (jamais versionné : `DEVELOPMENT_TEAM = …`).
Avec **Mac Wi-Fi Signer** : *Ajouter un projet Xcode…* › `Monivie.xcodeproj`, schéma **Monivie**, puis *Signer maintenant*.

## Développement

- `MoniKit/` : format d'export, zip, chiffrement, lien de jumelage (`cd MoniKit && swift test`). Le test `testReferenceEnvoi` écrit l'envoi de référence lu par les tests de Moni-vie Android (`MONIKIT_FIXTURE=…/iphone-envoi.bin`).
- Versions de test seulement : `-relier <adresse>` (jumelage par code sans toucher l'écran) et `-demo` (données inventées) pour les essais au simulateur, avec `adb forward tcp:47821 tcp:47821` (Moni-vie) ou `tcp:47822` (Moni-sport, avec `-cible sport`) vers l'émulateur Android.
