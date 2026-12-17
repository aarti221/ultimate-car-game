# SOURCE_ANALYSIS.md

Analysis of the supplied reference project: `Strada-main.zip`
(139,666,154 bytes), extracted unmodified to `strada-source/Strada-main/`.

- Game: **STRADA · Passo Sera** by Leonxlnx and Strada contributors, MIT licence.
- One continuous 24 km mountain road from *Lago di Sera* to *Punta Stella*,
  with free drive, time trial (with ghost/rival) and a six-car road race,
  plus an optional two-driver private drive.

---

## 1. Project shape

| Property | Value |
| --- | --- |
| Type | Browser game (ES modules, no UI framework) |
| Entry | `index.html` → `src/boot.js` → `src/main.js` |
| Build | Vite 7.3.8 (`npm run dev`, `npm run build`, `npm run portable`) |
| Runtime deps | `three` 0.180.0, `qrcode-generator` 2.0.4 |
| Dev deps | `vite`, `linkedom`, `playwright` |
| Tests | `node --test`, 64 test files, ~12,100 lines |
| Source | 173 JS modules in `src/`, ~32,470 lines |
| Node version | 22.22+ recommended |

There is no engine framework: everything is hand-written on top of Three.js
and the DOM. The game loop, physics, streaming, audio synthesis and UI are all
first-party code.

## 2. Runtime architecture

```
index.html
└── src/boot.js
    └── main.js :: launch() → Strada.prepare()
        ├── Renderer        (graphics + world streaming)
        ├── Drive           (simulation state)
        ├── Trial, SectorBook, Journey
        ├── AudioDirector   (music + AudioWorklet engine)
        ├── Input           (keyboard, gamepad, touch deck)
        ├── Menu / HUD      (DOM UI)
        └── Duo             (optional two-driver mode)
        └── requestAnimationFrame loop :: Strada.frame(now)
```

### Frame loop (`src/main.js`)

- One `requestAnimationFrame` loop.
- The frame time is accumulated into `this.step`; the simulation advances in
  **fixed steps of `TICK = 1/120 s`** (`src/drive.js`) with a collision-aware
  sub-stepping budget (`impactRate`).
- Rendering is decoupled: when the car is parked and nothing is dirty the
  renderer refines a still image over several frames instead of redrawing.
- `FramePacer` (`src/pacing.js`) enforces the frame limit.
- Dynamic resolution: `driving-resolution.js` + `fidelity.js` adjust internal
  shading resolution, shadow and reflection budgets from measured frame time.

### Simulation (`src/drive.js`, 277 lines)

`Drive` owns the player's car state and the world around it:

- `tick(control, dt)` runs at 1/120 s: powertrain, chassis, traffic, contacts,
  barriers, suspension, race scoring, weather.
- Sub-steps (`subdivisions`) are added when fast hulls could touch, so a
  contact is advanced at most ~20 cm per solver test.
- Modes: `drive` (free), `trial` (time trial), `race` (six cars), `pair`
  (private drive).
- Tracks damage, penalties, sectors, cruise/autopilot, recovery, wreck state.

### Vehicle physics (`src/chassis.js`, `src/ride.js`, `src/thermals.js`)

A full custom vehicle model, not scripted movement:

- **Powertrain**: torque curve, 6- and 5-speed gear sets per car, automatic or
  paddle shifting, clutch/rev matching, boost lag, engine braking, drag.
- **Tyres**: per-wheel friction circle, combined slip, load transfer,
  ABS/TCS modulation, wet/paint/stud grip modifiers.
- **Suspension**: exact underdamped spring response for pitch/roll/heave,
  impact impulse response, rack kick.
- **Brakes**: two-mass rotor/core thermal model, fade, wet spray, glow.
- **Aero**: active rear wing (car 0), downforce and drag.
- **Surface**: puddles, shoulder studs/drains, bridges, tyre pressure, casing
  fatigue, bursts, tread heat, leaks.
- Three cars with distinct data (`src/motor.js` lineup + `chassis.js` setup).

### World (`src/route.js`, `src/landscape.js`, `src/road.js`, …)

- `route.js` builds the whole road analytically: a seeded heading spline and
  elevation spline sampled into 24,000 m of arc-length tables (X, Z, Y,
  heading A, grade S, curve K, bank B), plus `terrainHeight(d,l)` for the
  landscape on both sides, tunnels, bridges, towns, forests and creeks.
- 80 m packets are streamed around the player (`landscape.js`, `scatter.js`,
  `scatter-worker.js`).
- Dozens of feature modules build the environment: villages, tunnels,
  bridges, waterfalls, cable car, observatory, lighthouse, forest, ivy,
  understory, cliffs, lake basin, harbour, signs, lamps, etc.

### Rendering (`src/renderer.js` + `src/light.js`, `src/surface.js`, …)

- Three.js `WebGLRenderer` (WebGL 2), custom `ShaderMaterial`s everywhere.
- Multiple render targets: main colour with velocity/material tags, depth,
  shadow maps, planar road reflection, cube probe for paint reflections,
  mirror pass, post-processing/reconstruction.
- Custom shaders for car paint, glass, terrain, water, rain, leaves, trails.
- Six fidelity presets (Auto, Low, Medium, High, X-High, Ultra).

### Audio (`src/audio.js`, `src/engine.js`, `src/sonic-*.js`)

- Music: two bundled MP3 tracks.
- Engine/road/weather/ambience: real-time synthesis in an `AudioWorklet`
  (`engine.js` embeds `MotorSynth`), with procedural impulse responses.
- Many `sonic-*.js` modules for power unit, traffic, road noise, weather,
  ambience, cues and foley.

### Input (`src/input.js`, `src/touch.js`)

- Keyboard, standard gamepad, and a multi-touch deck (steering slider or
  buttons, pedals, handbrake, look, rear view), with haptic feedback.

### UI (`src/menu.js`, `src/hud.js`, `src/instruments.js`, `src/chart.js`)

- DOM-based menu system and HUD: speedometer/needle, tachometer, gear, minimap,
  sector progress, timing, tyre warning diagram, pause/settings/garage/route/
  photo/race/trial/finish pages.

### Persistence (`src/main.js` settings(), `src/journey.js`)

- `localStorage` keys: `strada-passo-sera-1` (preferences, paints, designs,
  best time) and `strada-passo-sera-road-bookmark` (free-drive position).

### Multiplayer (`src/duo.js`, `src/private-link.js`, `server/`)

- Invitation-based two-driver private drive over WebRTC (Cloudflare STUN),
  with a same-origin relay fallback; the server is a Cloudflare Worker
  (`server/index.js`) with a D1 SQLite schema (`server/drizzle/0000_private_drive.sql`).
- Not required for solo play.

### Damage (`src/damage.js`, `src/damage-*.js`, `src/crash-*.js`)

- Panel deformation, glass, lamps, trim, wear, debris and crash effects,
  computed in `damage-core.js` (optionally in a worker).

## 3. Data / asset formats

The project ships its own compact binary formats, each parsed by a feature
module:

| Format | Magic | Used for |
| --- | --- | --- |
| `.car` | `STR1` (0x31525453) | Vehicle body + wheel meshes: int16 positions (/12000 m), int16 normals, per-vertex finish bytes, uint32 indices |
| `.bin` (bosco) | `BOS1` | 512×512×2-layer floor texture |
| `.bin` (onda) | `OND1` | 512×512 wind spectrum |
| `.bin` (riva) | `RSV1` | Coastal scatter records (float32, fixed record size) |
| other `.bin` | per-feature | Villages, tunnels, bridges, cockpit, flora, signage, etc. |
| `.webp` / `.png` | — | Surface, sky, plate textures |

All world `.bin` files are *procedurally generated geometry/data*, not glTF:
each loader knows its record layout. `.blend` files in `art/` are the editable
sources, with Python generators beside them.

## 4. Third-party licences

| Component | Licence | Notice location |
| --- | --- | --- |
| Three.js 0.180.0 | MIT | `THREE-LICENSE.txt` |
| qrcode-generator 2.0.4 | MIT | `QR-LICENSE.txt` |
| Game code/assets | MIT (© 2026 Leonxlnx and Strada contributors) | `LICENSE` |
| Film soundtracks | CC BY 4.0, not bundled | `FILMS.md` |

## 5. What matters most for the native port

1. The **simulation is deterministic and self-contained** (`route.js`,
   `chassis.js`, `ride.js`, `drive.js` and their small dependency closure):
   it can be ported to Java and verified numerically against the original.
2. The **world is analytic** (`route.js`) plus streamed procedural models:
   road and terrain can be generated natively from the same formulas.
3. The **vehicle meshes are a simple custom binary format** that is easy to
   load from Java/Kotlin.
4. The **visual richness is in shaders and many bespoke world modules**; the
   native port must prioritise the road, terrain, cars, lighting and materials
   of the identity, and track the rest honestly.
5. The **UI/audio/multiplayer** must be rebuilt on Android-native facilities;
   the DOM and AudioWorklet code cannot run natively.
