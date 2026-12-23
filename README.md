# Carnet de jeux

Application Android qui range ton historique Steam par année : temps de jeu, 100 %, backlog et heures jour par jour.

## Ce qu'elle fait

- **Journal** : tes jeux par année, avec les heures, les 100 %, les séries, les succès par mois et un bilan en image à partager.
- **Jours** : le temps joué chaque jour, relevé depuis l'installation.
- **Succès** : les jeux presque finis, les succès manquants avec leur rareté, et une notification quand un jeu à 100 % reçoit de nouveaux succès.
- **Backlog** : en cours, à faire, jamais lancés.
- **Ajouter** : le catalogue Steam, ou un ajout à la main pour les autres jeux.

## Installer

1. Ouvre la page [Releases](../../releases/latest) sur un téléphone Android 8 ou plus récent.
2. Télécharge `carnet-de-jeux.apk` et ouvre-le. Android demande d'autoriser l'installation.
3. Dans l'application, connecte Steam avec ta propre [clé Steam](https://steamcommunity.com/dev/apikey). Les « Détails des jeux » de ton profil doivent être publics.

## Tes données

Le carnet et la clé Steam restent sur le téléphone. La clé n'est envoyée qu'à Steam et ne figure pas dans les exports. L'application contacte aussi GitHub pour savoir si une nouvelle version existe.

## Comment les heures sont calculées

Steam donne la date de chaque succès, mais seulement un temps de jeu total. Pour le passé, le temps d'un jeu joué sur plusieurs années est donc réparti selon les succès débloqués chaque année (signe ≈). Après l'installation, l'application relève le compteur plusieurs fois par jour : ces heures sont réelles.

## Compiler

Chaque envoi sur `main` lance `.github/workflows/apk.yml`, qui compile l'APK et le publie dans les Releases. Il faut un secret `CLE_SIGNATURE` au format `motdepasse:keystore-en-base64`, avec une clé nommée `carnet`.

- `app/src/main/assets/index.html` : les écrans et les calculs.
- `app/src/main/java/fr/carnetdejeux/` : la partie Android (réseau, stockage, lecture en arrière-plan, notifications).

La vérification des mises à jour pointe vers ce dépôt (constante `DEPOT` dans `index.html`).

## Licence

La police Bricolage Grotesque est sous licence SIL OFL 1.1, voir `LICENCE-POLICE.txt`. Cette licence ne couvre que la police.

Application non officielle, sans lien avec Valve.
