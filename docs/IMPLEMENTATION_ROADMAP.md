# IMPLEMENTATION_ROADMAP.md

The eight development phases from the brief, with concrete tasks and their
real state. Updated at the end of every phase.

Legend: ☐ not started · ◐ in progress · ☑ done (verified)

---

## Phase 1 — Source inspection

- ☑ Extract and inspect `Strada-main.zip` (490 entries, 149 MB)
- ☑ Map every `src/` module to a subsystem
- ☑ Identify the rendering pipeline, simulation loop, physics, world, audio, UI, persistence, multiplayer
- ☑ Identify asset formats and sizes
- ☑ Identify third-party licences (Three.js MIT, qrcode-generator MIT, game MIT, film music CC BY not bundled)
- ☑ Write `docs/SOURCE_ANALYSIS.md`
- ☑ Write `docs/ASSET_INVENTORY.md`
- ☑ Write `docs/FEATURE_PARITY.md`
- ☑ Write `docs/NATIVE_ARCHITECTURE.md`
- ☑ Write this roadmap

## Phase 2 — Native foundation

- ◐ Android Studio project (Gradle, app module, manifest, resources)
- ◐ Engine loop (fixed 120 Hz simulation, interpolated rendering)
- ◐ Renderer interface + OpenGL ES 3.0 backend
- ◐ Asset loading (`.car` vehicle format, textures, music)
- ◐ Touch input + Compose HUD shell
- ☐ Build a basic native scene (road + car) and run it on a device

## Phase 3 — Original world and graphics

- ☑ Port `route.js` road/terrain mathematics to Java (golden vectors pass)
- ◐ Road mesh, markings, verge and barriers (RoadSystem written, unverified)
- ◐ Terrain mesh with LOD and streaming (streamed TerrainSystem written, unverified)
- ☐ Environment features (villages, bridges, tunnels, waterfall, lighthouse, cable car…)
- ◐ Materials and lighting (sun, ambient, fog, sky written; shadows not started)
- ☐ Vehicle materials/paint

## Phase 4 — Gameplay

- ☑ Vehicle physics port (`chassis.js`, `ride.js`, `thermals.js`) — golden vectors pass
- ☐ Collision (hulls, barriers, traffic)
- ◐ Cameras (chase/wide/hood/bumper/driver written; photo orbit not started)
- ◐ Vehicle selection and switching (code written, unverified)
- ☐ Traffic and AI drivers
- ☐ Damage system

## Phase 5 — Original game features

- ☐ Weather (`climate.js`) visual + grip effects
- ☐ Audio (engine synth, road, weather, impacts, music)
- ☐ Time trial with rival/ghost
- ☐ Road race
- ☐ Sectors, journey bookmark, photo mode
- ☐ Private drive (multiplayer) or documented native alternative

## Phase 6 — Android interface

- ◐ Native menus (main, pause, settings, garage)
- ◐ HUD (speed, tach, gear, minimap, warnings)
- ◐ Touch controls (slider/buttons, pedals, handbrake, camera, pause)
- ☐ Settings persistence
- ☐ Controller support

## Phase 7 — Optimization

- ☐ Quality profiles and dynamic resolution
- ☐ Frustum culling, LOD, instancing, batching
- ☐ Texture compression and streaming
- ☐ Allocation-free frame loop
- ☐ Thermal-aware scaling
- ☐ Profiling on the target device

## Phase 8 — Final testing

- ☐ Build debug APK
- ☐ Install and test on a device
- ☐ Fix crashes
- ☐ Verify feature parity
- ☐ Build release APK

---

## Environment constraints (recorded 2026-12-17)

The development machine is the user's Android phone through AntiGem's Linux
environment: Node 26, JDK 21, Gradle 9.9.4, **no Android SDK**. Therefore:

- The Android project is written and documented here, and the pure-Java
  simulation core is compiled and unit-tested here.
- Building the APK and installing it requires Android Studio / an SDK-equipped
  machine or CI; those tasks stay open until that is available.
