# SolraCraft

SolraCraft is an Android voxel sandbox project derived from the community-shared **Noxel3D** codebase.

The project is being continued and expanded by **SolracTabMX**. The goal is to evolve the existing Android voxel engine while preserving its useful systems and documenting every substantial change.

## Current foundation

- Android application with an OpenGL ES 3.0 rendering requirement.
- Procedural voxel worlds, chunks, block meshing and terrain generation.
- Block and item content definitions, inventory and crafting.
- First-person movement, touch controls and world interaction.
- Audio effects and ambient sound assets.
- LAN/multiplayer networking components.
- A small functional scripting language and `.noxelmod` mod archive format.
- Internal 3D item modelling tools.

## Project identity

- App name: **SolraCraft**
- Android namespace: `com.solractabmx.craft`
- Maintainer of this continuation: **SolracTabMX**
- Original project name: **Noxel3D**

 > The Android resource namespace is `com.solractabmx.craft`. The existing engine classes intentionally remain in the legacy `com.noxel3d` Java package for this compatibility pass; the launcher and game activities explicitly import SolraCraft's generated `R` class, and the manifest names those legacy activity classes directly. A full source-package relocation is deferred until the engine has a reliable build/test baseline.

## Build environment

The repository currently uses the CodeAssist `module.toml` project format. The app module targets Android SDK 36, with minimum SDK 29 and target SDK 36. The source language level is Java 8.

A complete Gradle wrapper/build setup is not currently present in the repository root, so the project should be opened with a compatible CodeAssist environment until the build system is standardized.

## Modding

The existing mod format and Noxel scripting language are retained for compatibility. See:

- [Mod API](docs/API.md)
- [Noxel scripting language](docs/LANGUAGE.md)
- [Internal 3D modelling](docs/MODELLING.md)
- [Example mods](examples/)

## Roadmap

1. Establish a reproducible build/test baseline, then decide whether relocating the legacy engine package is worth the compatibility risk.
2. Audit and stabilize world generation, chunk meshing, rendering and persistence.
3. Improve mobile performance, touch controls and graphics settings.
4. Expand the mod API and add safer mod validation.
5. Introduce Kotlin incrementally for new Android-facing modules without destabilizing the existing Java engine.
6. Add automated checks and reproducible build instructions.

## Credits and provenance

SolraCraft is a continuation/derivative of the community-shared Noxel3D project. The upstream project name and its existing implementation are acknowledged; this repository does not claim that the original Noxel3D implementation was authored by SolracTabMX.

The upstream source repository URL and original author's public attribution were not included in the files available during this migration. If those details are recovered, they should be added here.

SolracTabMX is responsible for the SolraCraft continuation, its new identity, and future changes made in this repository.

## License

No standalone license file was present in the imported repository at the time this README was prepared. The community's publication rules are the stated basis for this continuation; a standard SPDX license should only be added once the exact redistribution and relicensing terms for the upstream code and bundled assets have been confirmed.
