# Commandes Gradle d’Aube

Lance les commandes depuis `Aube/dev/` avec un JDK 21. Le wrapper racine est
Gradle 8.10.2. Fabric utilise son wrapper propre, Gradle 9.5.0.

## Compiler

| Commande | Résultat |
| --- | --- |
| `.\gradlew.bat buildAll` | Compile Core et toutes les versions configurées dans `dev`. |
| `.\gradlew.bat build` | Même résultat que `buildAll`. |
| `.\gradlew.bat buildCore` | Compile uniquement le module Java indépendant de Minecraft (`core/terrain`). |
| `.\gradlew.bat build1_21_1` | Compile Minecraft 1.21.1 avec Fabric, Forge et NeoForge. |
| `.\gradlew.bat build1_21_1Fabric` | Compile uniquement l’intégration Fabric de 1.21.1. |
| `.\gradlew.bat build1_21_1Forge` | Compile uniquement l’intégration Forge de 1.21.1. |
| `.\gradlew.bat build1_21_1NeoForge` | Compile uniquement l’intégration NeoForge de 1.21.1. |

Les anciens noms restent disponibles : `buildMc1_21_1`,
`buildMc1_21_1Fabric`, `buildMc1_21_1Forge` et
`buildMc1_21_1NeoForge`.

Les tâches générales par chargeur sont aussi disponibles :

```powershell
.\gradlew.bat buildFabric
.\gradlew.bat buildForge
.\gradlew.bat buildNeoForge
```

Pour compiler directement un sous-projet :

```powershell
.\loaders\fabric\gradlew.bat -p loaders\fabric build
.\gradlew.bat -p loaders\forge build
.\gradlew.bat -p loaders\neoforge build
```

## Lancer un client de développement

```powershell
.\gradlew.bat run1_21_1
.\gradlew.bat run1_21_1Fabric
.\gradlew.bat run1_21_1Forge
.\gradlew.bat run1_21_1NeoForge
```

Noms généraux et anciens alias :

```powershell
.\gradlew.bat runFabric
.\gradlew.bat runForge
.\gradlew.bat runNeoForge
.\gradlew.bat runMc1_21_1
.\gradlew.bat runMc1_21_1Fabric
.\gradlew.bat runMc1_21_1Forge
.\gradlew.bat runMc1_21_1NeoForge
```

`audeRunDir` permet de choisir le dossier d’exécution. Fabric et NeoForge
acceptent aussi `audeQuickWorld` pour ouvrir un monde solo précis :

```powershell
.\gradlew.bat run1_21_1Fabric -PaudeRunDir=run-dev -PaudeQuickWorld="Mon Monde"
```

## Voir les tâches Gradle

```powershell
.\gradlew.bat tasks --all
```

## Versions prises en charge dans `dev`

Actuellement, la configuration Gradle de `dev` sait compiler **Minecraft
1.21.1** avec Fabric, Forge et NeoForge. `buildAll` compile donc Core et ces
trois intégrations. Les dossiers de worktree `1.20` à `26.4` sont des branches
Git séparées; leur présence ne configure pas à elle seule une version Gradle
dans `dev`.

Pour qu’une nouvelle version, comme 26.3, soit compilable depuis `dev`, il faut
d’abord ajouter ses sources et projets de chargeur, puis l’inscrire dans
`integratedMinecraftVersions` de `build.gradle`. Gradle génère ensuite la tâche
de la version et une tâche par chargeur effectivement configuré. Par exemple,
une entrée avec Fabric et NeoForge crée `build26_3`, `build26_3Fabric` et
`build26_3NeoForge`; elle ne crée pas de tâche Forge sans projet Forge configuré.

Chaque worktree est isolé. Les modifications non commitées dans `dev` ne sont
pas récupérées automatiquement par `Aube/1.21.1` ou `Aube/26.3`. Pour qu’une
branche de version reçoive le Core et les adaptations communs, il faut intégrer
les commits de `dev` dans cette branche.
