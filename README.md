# Aube

Mod de rendu LOD pour Minecraft Java. Le dépôt regroupe le moteur indépendant,
les sources adaptées à une ligne Minecraft et les configurations de chargeur.
La branche de développement reste `dev`; les versions publiées sont gérées par
GitHub Releases.

## Organisation

```text
core/
  terrain/                 algorithmes voxel Java sans dépendance Minecraft
versions/
  mc1_21_1/
    common/                code commun aux chargeurs de cette version
    sodium/                intégration Sodium utilisable par Fabric et NeoForge
    fabric/                entrée, événements et ressources Fabric
    forge/                  entrée, événements et ressources Forge
    neoforge/               entrée, événements et ressources NeoForge
loaders/
  fabric/ forge/ neoforge/  builds et dépendances propres à chaque chargeur
```

Les builds des chargeurs incluent `core` comme build Gradle composite et
dépendent de `dev.aude:terrain`. Le code commun Minecraft reste sous sa ligne de
version; le module Core ne dépend pas des classes de jeu. Les wrappers des
chargeurs sont conservés, car leurs plugins Gradle n’acceptent pas tous la même
version de Gradle.

## Compiler

Depuis la racine, avec un JDK 21 :

```powershell
.\gradlew.bat buildCore
.\gradlew.bat buildMc1_21_1Fabric
.\gradlew.bat buildMc1_21_1Forge
.\gradlew.bat buildMc1_21_1NeoForge
.\gradlew.bat buildMc1_21_1
.\gradlew.bat buildFabric
.\gradlew.bat buildForge
.\gradlew.bat buildNeoForge
.\gradlew.bat build
```

Fabric peut aussi être compilé avec son wrapper dédié. Forge et NeoForge se
compilent depuis la racine avec `-p loaders/forge` ou `-p loaders/neoforge`.
Les builds ciblés ne compilent que le chargeur demandé et ses dépendances, dont
Core. Les JAR se trouvent dans `loaders/<chargeur>/build/libs`.
La liste complète des commandes Gradle est dans [`doc/gradle-commands.md`](doc/gradle-commands.md).

Pour lancer les clients de développement :

```powershell
.\gradlew.bat runFabric
.\gradlew.bat runForge
.\gradlew.bat runNeoForge
```

Les variantes `runMc1_21_1Fabric`, `runMc1_21_1Forge` et
`runMc1_21_1NeoForge` sont également disponibles.

## Ajouter une version Minecraft

1. Créer `versions/mc<version>/common` et les dossiers des chargeurs pris en
   charge, en reprenant les sources adaptées de la version la plus proche.
2. Créer une configuration Gradle de chargeur qui inclut `../../core` et
   dépend de `dev.aude:terrain:0.1.0`.
3. Renseigner les dépendances Minecraft et du chargeur sans modifier les
   versions déjà prises en charge.
4. Ajouter à la racine des tâches ciblées `buildMc<version><Loader>` et
   `runMc<version><Loader>`.
5. Compiler et lancer uniquement les nouvelles tâches, puis ajouter cette
   version à la validation complète si elle doit être incluse dans `build`.

Les sources du moteur indépendant sont modifiées une seule fois dans `core`;
chaque nouvelle intégration les consomme par dépendance Gradle.

## Worktrees Git

Les worktrees Minecraft sont placés directement sous `Aube/`, à côté du
worktree principal `Aube/dev/`. Le script PowerShell vérifie les branches et
les chemins avant d'ajouter les worktrees manquants; il ne pousse et ne
supprime aucune branche.

Sur un nouveau PC Windows, clone le dépôt dans `Aube/dev/`, puis lance d'abord
la simulation et ensuite la configuration :

```powershell
New-Item -ItemType Directory -Force Aube | Out-Null
git clone https://github.com/mioxyky/Aube.git Aube/dev
Set-Location Aube/dev
.\setup-worktrees.ps1 -DryRun
.\setup-worktrees.ps1
```

Toutes les branches Minecraft attendues doivent déjà être publiées sur
`origin`. Si une branche manque, le script l'affiche et s'arrête avant de
créer les worktrees. Dans GitHub Desktop, ajoute `Aube/dev` comme dépôt local;
Desktop détecte ensuite les worktrees associés.

## Fonctionnement LOD

Les chunks visités en solo sont copiés sous forme de sections de 16³ blocs.
Un worker construit cinq niveaux de détail, de 16³ à 1³. Le calcul de la
pyramide de mipmaps est dans `core/terrain`; la capture des blocs, les modèles,
les textures et le rendu Minecraft restent dans la ligne de version. Les
maillages sont regroupés par tuiles de 4 × 4 chunks et leur transfert vers le
GPU est limité par image.

Les modèles non cubiques, les transparences, l’éclairage et les transitions
entre niveaux restent approximatifs. Iris peut charger un pack sur Fabric, mais
l’intégration du rendu LOD au pipeline des shaders reste à approfondir.

Le cache se trouve dans `aude/lod-v4` à la racine du monde, avec un dossier par
dimension. Les caches v1 à v3 restent lisibles. Les volumes en mémoire sont
limités à environ 384 Mio; les chunks évincés peuvent utiliser leur surface de
secours.
