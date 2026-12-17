# SolraCraft

**SolraCraft** is an Android 3D voxel sandbox project based on the community-shared original **Noxel3D** codebase. This continuation aims to strengthen the existing engine, improve mobile performance, and expand its tools without introducing unnecessary compatibility breaks.

**Primary language:** Spanish. **Secondary language:** English. The app starts in Spanish and lets users switch languages in Settings.

[Versión principal en español / Spanish primary version](README.md)

## Project status

The project is under active development. Recent work has focused on SolraCraft's identity, mod-system safety, voxel traversal, asynchronous chunk generation and meshing, and world-data synchronization.

> **Important:** a complete Android build and in-game tests have not yet been run for this branch. Changes described as reviewed have passed static code inspection, not runtime validation.

## Current engine foundation

- Android application requiring OpenGL ES 3.0.
- Chunk-based voxel worlds and procedural terrain generation.
- Block rendering and solid/water mesh generation.
- First-person movement, touch controls, and collision.
- Inventory, items, recipes, and crafting.
- Sound effects and ambient audio.
- LAN multiplayer components.
- Functional scripting language and `.noxelmod` mod archive format.
- Internal 3D item modelling tools.

## Improvements in this continuation

- SolraCraft app identity and Android namespace `com.solractabmx.craft`.
- Size and entry-count limits for mod archives.
- Concurrent LAN server connection cap and timeout for the initial handshake.
- DDA traversal for block targeting.
- Chunk generation through a bounded worker queue.
- Solid and water mesh construction on worker threads, with OpenGL resource creation kept on the GL thread.
- Synchronized world-region snapshots to avoid reading blocks while they are being modified.
- Non-generating block reads in critical physics and raycast paths.
- Bounded multiplayer message queue and per-frame processing budget.
- Spanish-default interface with selectable English resources.

## Languages

Language resources are organized as follows:

- `app/src/main/res/values/strings.xml`: Spanish, the primary and default language.
- `app/src/main/res/values-en/strings.xml`: English.
- `LocaleManager.java`: applies the selected language before screens are inflated.
- `GameSettings.java`: stores the device language preference.

Choose the language under **Settings → Language**. Changing it recreates the launcher screen to apply the resources. World names, mod names, and user-created content remain unchanged.

## Project identity and compatibility

- App name: **SolraCraft**
- Android namespace: `com.solractabmx.craft`
- Maintainer of this continuation: **SolracTabMX**
- Original project name: **Noxel3D**

The Android resource namespace is `com.solractabmx.craft`. Existing engine classes temporarily remain in the legacy Java package `com.noxel3d` to reduce migration risk. Activities and resource references are linked explicitly. A full package relocation is deferred until a reproducible build and test baseline exists.

## Structure and documentation

- [Mod API](docs/API.md)
- [Noxel scripting language](docs/LANGUAGE.md)
- [Internal 3D modelling](docs/MODELLING.md)
- [Credits and provenance](docs/ATTRIBUTION.en.md)
- [Example mods](examples/)

Spanish documentation is available in `docs/API.es.md`, `docs/LANGUAGE.es.md`, `docs/MODELLING.es.md`, and `docs/ATTRIBUTION.md`.

## Development environment and build

The repository currently uses the CodeAssist project format described in `app/module.toml`.

- Compile SDK: Android SDK 36.
- Minimum SDK: 29.
- Target SDK: 36.
- Current engine language level: Java 8.
- No Gradle Wrapper or standard root Gradle configuration is currently present.

For now, open the project with a CodeAssist version compatible with `module.toml`. Standardizing the build system and adding automated tests remain planned work.

## Roadmap

1. Establish a reproducible build and automated tests.
2. Test chunk streaming, collision, and block editing on real devices.
3. Measure FPS, memory, and generation times on devices with different capabilities.
4. Continue auditing physics, fluids, persistence, and LAN synchronization.
5. Improve touch controls, graphics settings, and gameplay experience.
6. Expand the mod API with safe validation.
7. Introduce Kotlin incrementally in new Android modules without abruptly rewriting the Java engine.

## Credits and provenance

SolraCraft is a continuation of the community-shared **Noxel3D** project. The original project name and implementation are acknowledged; this repository does not attribute the original implementation to SolracTabMX.

The project was obtained from a developer forum whose rules, according to the information provided for this continuation, allow original or open-source works to be shared for use, modification, or consumption. The imported repository did not include the original author's name or a standalone license. If the original publication, author, or exact redistribution terms are recovered, they will be added without inventing attribution.

**SolracTabMX** is responsible for the SolraCraft identity and the original changes made in this continuation.

## License

No standalone license file was found in the imported code. MIT, Apache-2.0, or another SPDX license is not declared until the original code and all bundled assets are confirmed to permit that redistribution and relicensing.
