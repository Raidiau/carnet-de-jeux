# Carnet de jeux

Application Android personnelle : ton historique Steam rangé par année, avec le temps de jeu, les 100 % et ton backlog.

## Obtenir l'APK

1. Crée un dépôt GitHub **privé**.
2. Dans `Settings > Secrets and variables > Actions`, crée le secret `CLE_SIGNATURE` et colle dedans tout le contenu de `cle-de-signature.txt`.
3. Envoie le contenu de ce dossier dans le dépôt (branche `main`), y compris le dossier `.github`.
4. L'onglet `Actions` compile l'application. L'APK apparaît ensuite dans `Releases`.
5. Ouvre la page `Releases` sur ton téléphone, télécharge `carnet-de-jeux.apk` et installe-le.

Garde une copie de `cle-de-signature.txt`. Sans elle, une mise à jour oblige à désinstaller, donc à perdre le carnet s'il n'a pas été exporté. Ne mets jamais ce fichier dans le dépôt.

## Organisation

- `app/src/main/assets/index.html` : toute l'application (écrans, calculs, synchronisation).
- `app/src/main/java/fr/carnetdejeux/MainActivity.java` : la coquille Android (réseau, stockage, partage).
- `.github/workflows/apk.yml` : la compilation.

Application non officielle, sans lien avec Valve.
