# Moni-vie pour iPhone

Envoie votre santé de l'iPhone et de l'Apple Watch vers **Moni-vie** et **Moni-sport** sur Android, par le Wi-Fi de la maison. Rien ne passe par Internet.

<p align="center"><img src="docs/1-accueil.png" width="260" alt="Moni-vie pour iPhone"></p>

- **Moni-vie** reçoit la santé : pas, sommeil, cœur, poids, mesures, nutrition, séances (sans tracé GPS).
- **Moni-sport** reçoit les entraînements, leur tracé GPS et le poids.
- Jumelage sans caméra : les deux écrans affichent le même code à 6 chiffres. Envoi chiffré ; après le premier envoi, seuls les derniers jours repartent.

## Installer

Le fichier `.ipa` n'est **pas signé** : il ne contient aucun compte Apple. Pour l'installer, signez-le avec **votre** compte Apple (un compte gratuit suffit) :

- **[Mac Wi-Fi Signer](https://github.com/TmzVQS/MacWiFiSigner)** (Mac) : glissez le `.ipa` dans la fenêtre. Il le signe et le réinstalle tout seul par le Wi-Fi avant la fin des 7 jours d'un compte gratuit.
- ou AltStore, Sideloadly…

L'appareil doit avoir le **mode développeur** activé (Réglages › Confidentialité et sécurité).

Fichier : [`Monivie-iOS.ipa`](Monivie-iOS.ipa) — version 1.4.2. L'appli Android est sur la branche [`main`](../../tree/main).
