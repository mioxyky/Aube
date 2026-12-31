# Aude

Base neuve d'un mod LOD pour Minecraft Java 1.20. Aucun code de Voxy n'est inclus.
Cette première étape capture les chunks reçus par le client dans un cache
temporaire. Chaque chunk est résumé en 4 × 4 cellules de hauteur et de bloc
de surface. Le cache est limité à 2 048 chunks et se réinitialise au changement
de monde. Le rendu LOD et la sauvegarde restent à développer.

## Organisation

- `src/main` contient le code partagé, sans dépendance aux chargeurs.
- `src/fabric` et `src/forge` contiennent les intégrations correspondantes.
- `src/neoforge` décrit la disponibilité du chargeur pour cette version.
- `loaders` contient les compilations Gradle indépendantes.

NeoForge n'existe pas pour Minecraft 1.20. Son intégration sera développée sur
une branche compatible. Les paramètres vidéo, le rendu et les shaders ne sont
pas encore implémentés.

## Compiler

Installer un JDK 17. Sous Windows, lancer `gradlew.bat build` depuis la racine.
Pour un seul chargeur, utiliser `gradlew.bat buildFabric` ou
`gradlew.bat buildForge`. Les JAR se trouvent dans `loaders/<chargeur>/build/libs`.

Les commentaires du code expliquent les blocs importants en français.
