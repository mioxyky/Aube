# Aude

Mod de rendu LOD pour Minecraft Java 1.21.1. Les branches du dépôt regroupent
les chargeurs d'une version de Minecraft.

## Organisation

- `src/main` contient la capture, les volumes, les maillages et le stockage.
- `src/fabric`, `src/forge` et `src/neoforge` contiennent les intégrations.
- `src/sodium` contient les réglages partagés par Fabric et NeoForge.
- `loaders` contient les compilations indépendantes.

## Rendu

Les chunks visités en solo sont copiés sous forme de sections de 16³ blocs.
Un worker construit cinq niveaux de détail, de 16³ à 1³. Le rendu émet les faces
exposées, utilise les sprites des modèles de blocs disponibles et regroupe les
maillages par tuiles de 4 × 4 chunks. La construction des maillages se fait en
arrière-plan et leur transfert vers le GPU est limité par image.

Les modèles non cubiques, les transparences, l'éclairage et les transitions
entre niveaux restent approximatifs. Le moteur ne reproduit pas encore toutes
les fonctions de Voxy. Iris peut charger un pack sur Fabric, mais l'intégration
du rendu LOD au pipeline des shaders reste à approfondir.

Le LOD reste affiché jusqu'à la compilation des sections de surface du chunk
réel. Le brouillard des effets sous l'eau, de lave et de cécité reste actif.

## Stockage

Le cache se trouve dans `aude/lod-v4` à la racine du monde, avec un dossier par
dimension. Les fichiers `r.X.Z.lod` conservent les anciennes surfaces par
régions de 32 × 32 chunks. Les fichiers `layers/r.X.Z.layers` contiennent un
index par chunk, la palette de textures, les couches de secours et les volumes
compressés. Les écritures et lectures passent par un thread dédié. Ces fichiers
de région peuvent grossir après plusieurs écritures du même chunk.

Les caches v1 à v3 restent lisibles. Un chunk revisité reçoit son volume.
Les volumes en mémoire sont limités à environ 384 Mio. Les chunks évincés de
cette limite peuvent utiliser leur surface de secours.

## Lancer le jeu

Installer un JDK 21. Depuis la racine sous Windows

```powershell
.\gradlew.bat runFabric
.\gradlew.bat runForge
.\gradlew.bat runNeoForge
```

Fabric et NeoForge chargent Sodium 0.8.15 et Reese's Sodium Options dans les
jeux de développement. Les réglages Aude apparaissent dans le menu vidéo
Sodium. F8 ouvre aussi les réglages sur chaque chargeur.

Fabric charge Iris 1.8.14 Beta 1. La copie de développement adaptée par Loom
et ses bibliothèques sont préparées dans `loaders/fabric/build/generated`.
Place un pack de shaders dans `loaders/fabric/run/shaderpacks`.

Pour voir les LOD, réduis la distance de rendu de Minecraft, explore puis
éloigne-toi des chunks visités. Le journal signale le premier volume dessiné.

## Compiler

```powershell
.\gradlew.bat build
.\gradlew.bat buildFabric
.\gradlew.bat buildForge
.\gradlew.bat buildNeoForge
```

Les JAR se trouvent dans `loaders/<chargeur>/build/libs`. Fabric utilise son
propre wrapper Gradle dans `loaders/fabric`. Les autres chargeurs utilisent
le wrapper racine. Les commentaires du code sont en français.
