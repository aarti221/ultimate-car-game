# NATIVE_ARCHITECTURE.md

The architecture of the native Android port. It follows the project layout
requested in the brief, adapted where the source demanded it.

---

## 1. Principles

1. **Simulation is pure Java.** No Android types inside the simulation
   packages, so it runs on the JVM in unit tests and is deterministic.
2. **Rendering is behind an interface.** OpenGL ES 3.0 first; Vulkan can be
   added as a second implementation without touching gameplay.
3. **The original is the specification.** Ports keep the original constants,
   formulas and ordering, and are checked against golden vectors produced by
   running the original JavaScript in Node.
4. **Fixed timestep.** Physics at 120 Hz, rendering interpolated, exactly as
   the original `TICK = 1/120` loop.
5. **No WebView, no browser, no JS runtime.**
6. **Honest status.** `docs/FEATURE_PARITY.md` is the source of truth.

## 2. Modules

```
app/
  src/main/java/com/strada/game/
    GameApplication.kt        Application, global config, crash log
    MainActivity.kt           Launcher / loading / first-run
    GameActivity.kt           Activity hosting the game view

    engine/
      GameEngine.java         Owns the world, loop, systems; lifecycle
      GameLoop.java           Fixed-timestep accumulator + interpolation
      GameClock.java          Monotonic time, pause, time scale
      GameConfig.java         Quality profile, settings snapshot

    graphics/
      Renderer.java           Backend-neutral renderer interface
      GlesRenderer.java       OpenGL ES 3.0 implementation
      VulkanRenderer.java     Placeholder backend (reports unavailable)
      ShaderProgram.java      GLSL compile/link/error handling
      Mesh.java               VBO/EBO/VAO wrapper
      Material.java           Uniforms, textures, blend/depth state
      TextureManager.java     Decode/upload/cache textures
      ModelLoader.java        .car / world .bin readers
      Camera.java             Chase, wide, hood, bumper, driver, orbit
      LightingSystem.java     Sun, ambient, tunnels, headlights
      ShadowSystem.java       Cascaded shadow map (GLES3 fallback path)
      PostProcessing.java     FBOs, tone map, FXAA, motion blur

    physics/
      PhysicsWorld.java       Fixed-step driver over the vehicle/world systems
      VehiclePhysics.java     Port of chassis.js vehicle state and forces
      CollisionSystem.java    Hull contacts, barrier contacts
      SuspensionSystem.java   Port of ride.js suspension and tyres
      TireModel.java          Friction circle, combined slip, ABS/TCS

    vehicle/
      Vehicle.java            Data + state of one car
      VehicleController.java  Player/AI input to controls
      VehicleManager.java     Lineup, selection, liveries
      VehicleDamage.java      Port of damage state and thresholds

    world/
      WorldManager.java       Streaming, visibility, update
      TerrainSystem.java      terrainHeight() mesh generation + LOD
      RoadSystem.java         Road, markings, verge, barriers
      Environment.java        Sky, fog, villages, bridges, tunnels, props
      WeatherSystem.java      climate.js rain/cover/dampness

    audio/
      AudioEngine.java        AudioTrack mixer, lifecycle
      VehicleAudio.java       Engine synth port of MotorSynth
      EnvironmentAudio.java   Ambience, weather, music

    input/
      InputManager.java       Unified controls, gamepad, sensors
      TouchControls.kt        Compose overlay
      SensorController.java   Optional gyro steering

    ui/
      MainMenu.kt             Compose main menu
      PauseMenu.kt
      SettingsScreen.kt
      HUD.kt                  Speed, tach, gear, minimap, warnings

    save/
      SaveManager.java        Profile, paints, best times, bookmark
      SettingsManager.java    SharedPreferences-backed preferences
```

## 3. Engine loop

```
GameLoop (render thread)
  accumulate(now - last)
  while (accum >= TICK) { world.update(TICK); accum -= TICK }
  alpha = accum / TICK
  renderer.drawFrame(world.snapshot(alpha), camera)
```

- `TICK` is 1/120 s, matching the original.
- Maximum frame delta is clamped (0.1 s) as in `main.js`.
- The render thread owns all simulation state; the UI thread only sends
  commands through a `ConcurrentLinkedQueue`.
- Pause/resume stops accumulation; the loop never runs while the surface is
  lost.

## 4. Threading model

| Thread | Work |
| --- | --- |
| UI (main) | Activity lifecycle, Compose menus, settings, input events |
| GL render thread | Simulation + rendering (single-threaded for determinism) |
| Audio thread | `AudioTrack` mixing of engine/ambience |
| Loader | Asset decoding and uploading queued to the GL thread |

Commands (pause, camera change, restart, car select) are queued to the
simulation thread; snapshots for the HUD are published through immutable
objects.

## 5. Renderer abstraction

```java
interface Renderer {
    void init(SurfaceView surface);
    void resize(int width, int height);
    void drawFrame(RenderState state);
    void dispose();
    Capabilities capabilities();
}
```

- `GlesRenderer` implements it with OpenGL ES 3.0.
- `VulkanRenderer` is a declared backend that currently reports
  `available() == false`; selecting it falls back to GLES with a message.
- `RenderState` is a backend-neutral description (camera, instances,
  materials, lights, HUD draw list).

## 6. Asset pipeline

| Input | Native output |
| --- | --- |
| `.car` (`STR1`) | `CarModel { body Mesh, wheel Mesh, wheelbase, radii, axles }` |
| world `.bin` | per-feature Java parsers → static `Mesh` chunks |
| `.webp`/`.png` | decoded Bitmap → GL texture (KTX2/ASTC when packaged) |
| `.mp3` | streamed through `MediaPlayer`/ExoPlayer |
| GLSL from JS modules | rewritten as GLSL ES 3.0 shaders per material family |

Assets are copied from the reference archive into `app/src/main/assets/`
without modification where the native loader reads them directly. Converted
assets are written beside the original with a documented mapping.

## 7. Android specifics

- **Orientation**: sensor-landscape while driving, portrait allowed in menus.
- **Lifecycle**: `onPause` pauses the loop and audio and saves a checkpoint;
  `onResume` restores; `surfaceCreated`/`surfaceDestroyed` recreate GL
  resources; a lost GL context reloads all GPU resources from RAM-side data.
- **Memory**: textures and streamed chunks are pooled and released by distance
  and by `onTrimMemory`; no allocation inside the frame loop.
- **Thermal**: `PowerManager.getCurrentThermalStatus()` feeds the dynamic
  resolution controller alongside frame time (equivalent to the original's
  adaptive resolution).
- **Sensors**: optional gyroscope steering via the rotation vector sensor.
- **Persistence**: `SharedPreferences` for settings, a JSON profile file for
  garage/best times, and a road bookmark matching the original keys.

## 8. Fidelity profiles

Same six presets as the original (Auto, Low, Medium, High, X-High, Ultra),
mapped to native budgets: render scale, shadow resolution, reflection updates,
vegetation density, draw distance. Auto adapts from frame time and thermal
state.

## 9. Testing strategy

- **JVM unit tests** for the simulation: the Java core vs golden JSON vectors
  generated by running the original JS in Node (`tools/golden/generate.mjs`).
- **Instrumentation tests** (when a device with the Android SDK is available)
  for startup, menu, loading, touch controls and lifecycle.
- **Manual device runs** on the target Realme GT 6T; recorded in
  `docs/TESTING.md`.

The build environment used for this repository has the JDK, Gradle and Node,
but no Android SDK, so APKs are built in Android Studio / CI, not here.
