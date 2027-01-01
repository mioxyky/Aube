# Aude

Base neuve d'un mod LOD pour Minecraft Java 1.20. Aucun code de Voxy n'est inclus.
La V1 capture les chunks reçus en solo, les résume en 4 × 4 cellules colorées
et les sauvegarde par régions dans `aude/lod-v2` à la racine du monde.
Le rendu distant utilise trois niveaux de détail et des maillages GPU réutilisés.
Les données apparaissent au fil de l'exploration. Le cache v2 ignore les anciennes
données v1 et les conserve sur disque. Aude ne génère pas de nouveaux
chunks à distance. Le cache mémoire est limité à 16 384 chunks.

## Tester le rendu

Appuyer sur F8 pour régler la distance et la qualité. Sous Fabric, le bouton
Aude est disponible depuis Mod Menu. Dans le menu vidéo de Sodium, une page Aude
contient les réglages du rendu, de la distance et de la qualité. Iris conserve
son accès aux packs de shaders dans le menu vidéo.
Réduire la distance de rendu de Minecraft, explorer puis s'éloigner des chunks
déjà visités pour voir le terrain simplifié au-delà de cette distance.

Fabric charge Fabric API et Sodium dans l'environnement de développement.
Pour charger aussi Iris, ajouter `-PwithIris=true` à la commande Fabric.
La compatibilité visuelle des shader packs reste à valider en jeu. Forge utilise
son propre rendu, sans Sodium. Sur cette branche 1.20, les réglages Forge
restent accessibles avec F8. Embeddium ne publie pas de version Forge pour
Minecraft 1.20 exact. Son intégration au menu vidéo est prévue pour une
branche compatible, notamment 1.20.1. La V1 ne prend pas en charge le multijoueur.

## Organisation

- `src/main` contient le code partagé, sans dépendance aux chargeurs.
- `src/fabric` et `src/forge` contiennent les intégrations correspondantes.
- `src/neoforge` décrit la disponibilité du chargeur pour cette version.
- `loaders` contient les compilations Gradle indépendantes.

NeoForge n'existe pas pour Minecraft 1.20. Son intégration sera développée sur
une branche compatible. La compatibilité des shaders reste à valider en jeu.

## Compiler

Installer un JDK 17. Sous Windows, lancer `gradlew.bat build` depuis la racine.
Pour un seul chargeur, utiliser `gradlew.bat buildFabric` ou
`gradlew.bat buildForge`. Les JAR se trouvent dans `loaders/<chargeur>/build/libs`.

Les commentaires du code expliquent les blocs importants en français.
