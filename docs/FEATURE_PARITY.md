# FEATURE_PARITY.md

Every feature of the original game and the status of its native Android port.
Statuses: **NOT STARTED · IN PROGRESS · IMPLEMENTED · TESTED · BLOCKED**.
A feature is IMPLEMENTED only when it runs, and TESTED only when it has been
run and observed. Nothing is silently dropped: every removal or substitution
needs a note here explaining why.

Reference: `strada-source/Strada-main/`.

## World & route

| # | Feature | Original | Native | Status | Notes |
| --- | --- | --- | --- | --- | --- |
| W1 | 24 km continuous road | `route.js` | `world/Route.java` | TESTED | Arc-length tables ported; golden vectors pass (12,500 checks) |
| W2 | Six sectors + landmarks | `route.js :: sections` | same | IN PROGRESS | Data ported |
| W3 | Terrain height field both sides | `terrainHeight()` | `TerrainSystem.java` | NOT STARTED | Formula is pure math; port planned |
| W4 | Road mesh, verge, markings | `road.js`, `road-bands.js` | `RoadSystem.java` | NOT STARTED | |
| W5 | Tunnels (10 spans) | `tunnels.js` (GAL1) | `TunnelSystem.java` + `Gal1Data.java` | IN PROGRESS | GAL1 survey parsed and placed on the route frame (validated: 40 blocks, 581,404 verts); survey/rake/metres attributes now feed the ported enamel-atlas tunnel material (finish-coded layers, grime/runoff ageing, luminaire pools with lens traces, emergency washes, in-bore haze) at the survey LOD prefixes; traffic lamp pools player-only, crash light omitted. Device verification pending |
| W6 | Bridges/viaducts (11 spans) | `bridges.js` (PNT5) | `BridgeSystem.java` + `Pnt5Data.java` | IN PROGRESS | PNT5 survey (39 sections, 713,077 verts) drawn in local space with the ported dressed-masonry material (bridges.webp atlas, finish-coded planar projections, rust/ageing/runoff weathering, enamel inlays, stay-cable coverage, player lamp pools) at distance LOD; crash light omitted. Device verification pending |
| W7 | Towns/villages | `villages.js` (SER1) | `VillageSystem.java` | IN PROGRESS | SER1 kits parsed (validated: 74 kits, 125,994 verts); buildings placed along both street sides of all 10 towns with the original side-heading transform and atlas-tile shader, streamed one town at a time. Street furniture, paving, shelter AO and weathering not ported. Device verification pending |
| W8 | Lake basin & island fortress | `basin.js`, `forte.js` | `BasinSystem.java`, `ForteSystem.java` | IN PROGRESS | LAGO tiles + promontorio headland drawn near route start; Rocca dell’Airone (FOR1, 22k verts) now drawn in local space with the ported forte.js material: hand-drawn masonry/shutter/planting atlas (forte.webp) with metric course projection, clock hands (dial + hands uniforms), moored-boat heave, pennant billow, terrain staining, grass/fir clusters, emissive lanterns, three-tier distance coverage and open-shore extinction; lake reflection pass not ported. Device verification pending |
| W9 | Waterfall & creeks | `cascata.js`, `creek.js` | `CascataSystem.java` | IN PROGRESS | Cascata dei Faggi placed at roadPoint(FALL,IMPACT) with y=creekHead and the original yaw, visible \|d-4114\|&lt;187: rock face with flow-field triplanar strata/moss shader and the time-stretched curtain/basin veils (uClock flow), rock casts into the shadow map; spray droplets not ported; slate sheet stands in for schist/slate pair. Creek ribbons ported (`CreekData.java`/`CreekSystem.java`: analytic stream geometry around seeded stones with cascade plunge froth, BROOK ripple vertex + streamline/aeration fragment port; reflection probe replaced by a gradient, chip texture by fields.png, soil-tile depth by baked terrainHeight depth). Device verification pending |
| W10 | Cable car | `funivia.js` | `CableSystem.java` | IN PROGRESS | AQL1 survey parsed (26,610 verts) and drawn: rope/pylons/both stations in the original window with line-range and sphere LODs, full `sampleCarrier` port (terminal turnarounds, friction runout, saddle pendulum, wind sway) driving 34 cabins with the 8 survey liveries and finish-coded materials, camera-width haul rope with odometer/distance fades; sky-panorama glass and the odometer dither simplified (dusk approximated from sun elevation). Device verification pending |
| W11 | Observatory | `osservatorio.js` | `SiteSystem.java` (OBS1) | IN PROGRESS | Survey parsed (25,001 verts) in its [17720, 18720) window with full custom program: azimuth dome drive, paired shutters and lens tilt animated from the world clock (30 s/15 s cycles), bronze/zinc/glass/limestone fragment port with AO constraints; texture bias and exponential fog simplified. Device verification pending |
| W12 | Lighthouse (Punta Stella) | `stella.js` | `StellaSystem.java` (STL1) | IN PROGRESS | Four batches (81,489 verts) on the finish tangent with near/far switch at FINISH-248, drawn with the ported stella.js material: tile-indexed atlas (stella.webp), cypress/oleander bough vertex wind + alpha cut-out, schist/slate outcrops, 128×1024 RG contact-shade paving with lamp pools, pennant wave, window interiors, emissive lantern glass, plus additive twin Fresnel beams/halo on the rotor (rate -1.52 + (time%10.8)·2π/10.8). Device verification pending |
| W13 | Harbour | `porto.js` | `SiteSystem.java` (PRT1) | IN PROGRESS | Survey parsed (23,383 verts) in its [8380, 9320] window with full custom program: per-boat mooring heave/pitch/roll from the rig attribute (8 boats + pennant flutter), enamel/stone/varnish finish fragment port; texture bias and exponential fog simplified, surrounding lake water still BasinSystem gradient. Device verification pending |
| W14 | Cliffs/ridge/stone | `falesia.js`, `crinale.js`, `pietra.js` | `CrinaleSystem.java`, `StonesSystem.java`, `RockSystem.java` | IN PROGRESS | Crinale elevation grid ported faithfully (2719x24, windowed drawRange); pass.bin rock beds (Rock A–D + Scree A–B) now instanced with the ported cliff material (schist/slate/fields + bosco array, bury/basin/mask/strata fragment), scatter outcrop footprint/terrain settling, plaza/creek/cascade/sight-lane clearance, Medium ranges (stone 188 m, scree 41.76 m), shadow casting via own instanced depth program. Dedicated per-chunk seed (positions differ from the original shared stream); falesia escarpment inspection beds, pietra erosion shape-keys and soil-tile contact not ported. Device verification pending |
| W15 | Forests & vegetation | `vegetation.js`, `nature.js`, `bosco.js` | `TreeSystem.java` + `PassData.java` | IN PROGRESS | Textured instanced trees ported: pass.bin detailed specimens (Oak/Maple/Birch/Fir/Cypress, validated) with bark/spray fragment branches (bark.png/botany.webp), treeline poster cards to the forest horizon (treeline.webp), original scatter placement rules with a dedicated seed, wind sway and keep-dither LOD at fixed Medium ranges. No crownMesh middle tier, no tree shadow casting, soil contact dropped. Device verification pending |
| W16 | Ivy/understory/sprigs | `ivy.js`, `sottobosco.js`, `sprigs.js` | `UnderstorySystem.java` + `SottoboscoData.java` + `IvyData/System.java` + `SprigsData/System.java` | IN PROGRESS | Sottobosco ported: SOT1 specimens (Felce/Rovo/Epilobio, validated 1,685 verts) planted by a faithful `underplant()` port (original mulberry32 seeds/order, clearing/creek-strand/rosette rules, sign sight-lane pockets rebuilt for this port's signs) as GPU instances (max 116/species, original wind/range-fade/two-sided blade shaders); ground uses analytic `terrainHeight` instead of the survey triangle sampler and the soil-tile `groundContact` darkening is dropped (needs W23 streaming). Ivy ported: IVY1 archive validated (13,704 verts ×8 copies, 31,707 indices, 4 hosts × 11 support parts), fitted per live RockSystem host (season/wood, road clear-edge, terrain + verge-cut pocket burial, sun exposure, weighted lobe/grass mask), 32-slot rig uniform (4 hosts × 8 copies), dynamic uint index assembly capped at 17,000 triangles, original blade/vein/grass fragment, hidden 14960–19860 m. Sprigs ported: RAM1 validated (Acero 189 v/192 t, Abete 408 v/160 t), 275 terminal sockets extracted from pass.bin trees with the original hashed frame/priority (57/57/57/71/33), instanced on live TreeSystem detailed hosts with shared budget split, score-sorted gain shrink and wind/growth shader. Substitutions: hosts come from the dedicated rock/tree seeds (positions differ); terrainHeight + VergeGround cuts stand in for the survey triangle sampler in pocketHeight; linear aerial fog; no reflection pass; ivy/sprigs cast no shadows (original layer 7). Device verification pending |
| W17 | Signage | `signage.js` | `SignSystem.java` + `SignAtlas.java` | IN PROGRESS | Full survey signage ported: 447 stations from sign-sites.js erected from the Blender kit geometry (posts socket-stretched via verge triangles), reflective atlas faces baked on Canvas (destination/warning/speed/distance/tunnel/chevron sheets with road-type lettering) and the signFrag material. Canvas arc corners approximated with quadratics. Device verification pending |
| W18 | Lamps & lighting fixtures | `lamp-field.js`, `lamp-glass.js` | `LampSystem.java`, `LampGlassData.java`, `LampGlassSystem.java` | IN PROGRESS | Lamp-glass covers ported: VLG1 parser validated (3 covers, 2,713/3,241/2,630 verts, front splits) and drawn over the hero body with premultiplied ONE/ONE_MINUS_SRC_ALPHA, alpha ZERO/ONE, depth-write off, chase-view front-lamp cull, finish codes, lens moisture/beads, fluted/tail ripples, Fresnel, sun glint and tunnel ceiling-light pools; hidden for wrecked/damaged body and lite traffic. Substitutions: analytic sky/sun env gradient replaces the cube probe pass (R7 pending); tunnel hue matches the ported motor shader. Lamp-field.js detailed fixtures/light pooling still simplified merged lamp posts every 55 m outside tunnels. Device verification pending |
| W19 | Riverbanks/embankment | `argine.js` | `StonesSystem.java` (argine beds) | IN PROGRESS | Argine bank tufts scattered procedurally from the 3 ARG1 beds; soil-map grounding and wind shaders not ported |
| W20 | Distant mountains/coast | `riva.js`, `promontorio.js` | `CrinaleSystem.java` + promontorio in `BasinSystem` | IN PROGRESS | Distant ridge grid ported and promontorio headland tiles drawn; riva coast system not ported |
| W21 | Sky, fog, sun cycle | `light.js`, `renderer.js` | `LightingSystem.java` + `SkyShader.java` | IN PROGRESS | Exact LightRig cycle ported (style blend by route distance, fixed azimuth, elevation/key/bounce/mist mixes, cover greying, sea gate, range shift) and the panorama sky dome (luce/tramonto cloud volumes, aretes mountain skyline with snow/mist, sun disc/corona). Below-horizon lake reflection substituted with mist (R6 mirror pending); linear fog range derived from the exponential aerial thickness. Device verification pending |
| W22 | Weather (rain, cloud, wetness) | `climate.js`, `weather.js` | `WeatherSystem.java` + rain/light | IN PROGRESS | Climate curves drive grip, rain streaks, wet-road spec and light dimming; weather-mode selection UI not wired |
| W23 | 80 m streamed packets | `landscape.js` | `WorldManager.java` | NOT STARTED | |

## Vehicles

| # | Feature | Original | Native | Status | Notes |
| --- | --- | --- | --- | --- | --- |
| V1 | Corsa 6S (car 0) | `motor.js` lineup, `0.car` | `VehicleManager` | IN PROGRESS | Full model loads via STR1 loader and is selectable from the main-menu car picker (persisted); device verification pending after the Drive-crash fix |
| V2 | Falco R (car 1) | `1.car` | same | IN PROGRESS | Full model loads via STR1 loader and is selectable from the main-menu car picker (persisted); device verification pending after the Drive-crash fix | |
| V3 | Strale 82 (car 2) | `2.car` | same | IN PROGRESS | Full model loads via STR1 loader and is selectable from the main-menu car picker (persisted); device verification pending after the Drive-crash fix | |
| V4 | Distinct per-car physics | `chassis.js :: setup` | `VehiclePhysics` | TESTED | Setup table ported; per-car golden vectors pass |
| V5 | Wheel/suspension animation | `motor.js :: pose`, `rolling.js` | `MotorShader.java` rolling surface | IN PROGRESS | Wheels spin/steer on the CPU pose as before; rolling blur coverage, radial tyre machining, brake-steel/forged parts and rotor heat glow ported into the motor shader (vWheel from per-wheel uniforms). Suspension spring motion was already in the physics pose. Device verification pending |
| V6 | Paint, livery, rims, calipers | `livery.js`, `rim.js`, `calipers.js` | `MotorShader.java` + `ModelLoader.java` | IN PROGRESS | Racing livery (Twin/Targa/Tricolore + roundels), satin/pearl finishes and forged rim tones ported with persisted design choices (Settings → Car design; traffic uses grid designs); fixed calipers split from the body packet and drawn per-corner with steer/camber. Distress flex is approximated from body wear. Device verification pending |
| V7 | Cockpit interiors + hands | `cockpit.js` | `CockpitSystem.java` + `CockpitData.java` | IN PROGRESS | Driver view sits in the real compartment: all 3 interiors parsed (validated), seat eye/look Euler from cockpit.js, wheel counter-rotates with steering, gloves posed on the rim by the ported grip solver (palm/sleeve twists, finger flex, paddle contact), dials/pedals/lever/paddles posed in the vertex shader from ported readings, hide-grain relief texture generated, the weather pane ported (wiper sweep clock, droplet field, impact fissure canvas with mirror folds), and the live instrument canvas ported (backplates, digital readouts, lamps, navigation plot/profile/trip counter, engraving stamps; instrumentGlass reflection simplified). Mirror render target remains. Device verification pending |
| V8 | Traffic fleet variants | `fleet.js`, `0/1/2/3/4/5-lite.car` | `TrafficSystem.java` | IN PROGRESS | All six lite models bundled and used as traffic cars; fleet variants/liveries simplified |
| V9 | Damage (panels, glass, lamps) | `damage*.js`, `crash-*.js` | `VehicleDamage.java` + smoke/paint | IN PROGRESS | Physics damage state drives HUD warnings, paint dulling and hood smoke/steam; panel/glass/lamp geometry deformation not ported |
| V10 | Tyre casing (pressure, burst) | `casing.js` | `TireModel.java` | IN PROGRESS | Casing model ported; barely exercised by golden scenario |

## Driving & physics

| # | Feature | Original | Native | Status | Notes |
| --- | --- | --- | --- | --- | --- |
| P1 | Engine torque & power curve | `chassis.js :: powertrain` | `VehiclePhysics` | TESTED | Ported; covered by chassis golden vectors |
| P2 | 6/5-speed gearbox, auto | `setRatio` | same | TESTED | Ported; covered by chassis golden vectors |
| P3 | Manual paddles + rev match | `setRatio`, `paddle` | same | IN PROGRESS | Paddle logic ported; not exercised by golden scenario |
| P4 | Braking/ABS/TCS | `chassis.js`, `thermals.js` | `TireModel` | TESTED | ABS/TCS and rotor thermals covered by golden vectors |
| P5 | Suspension spring model | `suspension()` | `SuspensionSystem` | TESTED | Spring response covered by golden vectors |
| P6 | Tyre friction circle | `axle()/tire()` | `TireModel` | TESTED | Friction circle covered by golden vectors |
| P7 | Weight transfer & inertia | `stepChassis` | `VehiclePhysics` | TESTED | Covered by chassis golden vectors |
| P8 | Wet/paint/stud surface grip | `ride.js` | `SuspensionSystem` | IN PROGRESS | Wet path exercised; puddles/studs not yet |
| P9 | Brake thermals/fade/glow | `thermals.js` | `VehiclePhysics` | TESTED | Rotor/core model covered by golden vectors |
| P10 | Active aero wing | `stepAero` | same | TESTED | Wing model covered by golden vectors (car 0) |
| P11 | Vehicle–vehicle collision | `contact.js` | `CollisionSystem.java` | IN PROGRESS | Chamfered-hull SAT solver ported (positional separation, coupled normal/tangent impulse with Coulomb friction, restitution, scrape detection, mechanical tyre/engine damage, traffic delay/wreck reactions); covered by `CollisionTest`. Race-rival hulls reuse the same solver via traffic models. Device verification pending |
| P12 | Barrier/rail collision | `contact.js` | same | IN PROGRESS | Simplified corridor barrier limit, not the original SAT solver |
| P13 | Wreck & recovery | `drive.js`, `incident.js` | `CollisionSystem.java` + `GameEngine.java` | IN PROGRESS | Critical hits (deltaV >= 15) wreck the car with impact capture/slow-motion; traffic cars wreck permanently until recycled. Recovery ported: after the 4.8 s incident the car is repositioned to the nearest clear forward-lane station (backwards search clearing wrecks/traffic), chassis reset clears wreck/damage/wear, speed clamped; manual trial recover costs 3 s. Manual recover button not ported. Device verification pending |
| P14 | Damage penalties | `drive.js` | `CollisionSystem.java` + `GameEngine.java` | IN PROGRESS | Race/trial time penalties ported (8 s critical, 3 s traffic hit, 1 s barrier, drained into the clocks) via notifyPlayerContact. Device verification pending | |
| P15 | AI traffic drivers | `traffic.js` | `TrafficSystem.java` | IN PROGRESS | Simplified cruise traffic: same-direction gap keeping, oncoming cars, hurries away when approached, gentle contact drag; original negotiation/junction behaviour not ported |
| P16 | AI race rivals | `race.js`, `rival.js` | same | NOT STARTED | |
| P17 | Cruise autopilot | `traffic.js :: cruiseControls` | `CruiseControl.java` + `GameEngine.java` | IN PROGRESS | Planner ported (route-speed ceiling, follow, passing reservation with group/gap checks, lane correction); engage via the CRUISE touch button, any driving input takes over, critical hits disengage; refused in race/trial. Covered by `CruiseTest`. Device verification pending |
| P18 | Weather grip coupling | `chassis.js`, `ride.js` | same | IN PROGRESS | Weather grip coupling ported; weather selection not wired |

## Cameras

| # | Feature | Original | Native | Status |
| --- | --- | --- | --- | --- |
| C1 | Chase / wide / hood / bumper / driver views | `renderer.js` | `Camera.java` | IN PROGRESS | All five views implemented; cycle via Pause menu Camera button. Device verification pending |
| C2 | Look left/right/back | `glance.js` | `Camera.java` | IN PROGRESS | Glance orbit ported (eased look axis, momentary rear view with cut snap, barrier-aware radius/lift, fov scaling) for chase/wide/hood/bumper views; driven by new LOOK/REAR touch buttons via InputManager look/back channels. Device verification pending |
| C3 | Camera shake & speed effects | `chassis.js :: shake` | same | IN PROGRESS | Chase/wide views now use the renderer's speed/aspect pullback, curve lead, camYaw lag and grade pitch; chassis shake (damage/scrape/vibration) and camRoll+bank roll are applied to the camera. Device verification pending |
| C4 | Photo mode (7 cameras, orbit, zoom, aperture, focus, save PNG) | `photo-views.js`, `lens.js` | `Camera.java` orbit + `GlesRenderer` capture | IN PROGRESS | Simplified: orbit camera around the car with simulation frozen, tap to save a JPEG still to the gallery (DCIM/Strada). Seven lenses, aperture/focus and PNG export not ported |
| C5 | Crash slow-motion camera | `incident.js` | `Incident.java` + `Camera.java` | IN PROGRESS | Time dilation (0.302 easing to 1 over the 4.8 s repair, free drive only) and the eased orbit impact cutaway ported and JVM-tested; capture triggers on critical barrier hits (deltaV>=15) until the SAT solver lands. Device verification pending |

## Game modes & systems

| # | Feature | Original | Native | Status |
| --- | --- | --- | --- | --- |
| G1 | Free drive | `drive.js` | `GameEngine` | TESTED | Free drive runs in the engine code; golden vectors pass; not device-tested 
| G2 | Time trial + rival/ghost | `trial.js`, `sectors.js` | `GameEngine` trial mode | IN PROGRESS | Sector splits, finish time, persisted best time and a ghost replay of the best run (recorded samples drawn as a pale car) implemented; original rival/ghost presentation simplified |
| G3 | Road race (6 cars) | `race.js` | `GameEngine` race mode + `TrafficSystem` | IN PROGRESS | Simplified 6-car road race: staggered grid start, five AI rivals with cruise speeds and gap keeping, live position (P1-P6) flashes and finish position/time. Race lifecycle, grids presentation and rival behaviours from race.js/rival.js not ported |
| G4 | Private two-driver drive | `duo.js`, `private-link.js`, `server/` | same | NOT STARTED |
| G5 | Sectors and split notices | `sectors.js` | `GameEngine` + HUD | IN PROGRESS | Split flashes on the HUD warning line (sector name + time) and finish/best notices; full split board not ported |
| G6 | Journey bookmark/checkpoint | `journey.js` | `Journey.java` + `GameEngine.java` | IN PROGRESS | Bookmark checkpointing ported (180 m spacing, wear/yaw/hit guards, free-drive only, cleared on finishing the pass without erasing a separate long drive); MainMenu offers Continue journey at the bookmark with fresh traffic. Covered by `JourneyTest`. Device verification pending |
| G7 | Settings & garage persistence | `main.js`, `settings.js` | `SettingsManager` | TESTED | Persistence written; golden vectors verified; not device-tested 
| G8 | Photo plates loading gallery | `plates.js` | `MainMenu` loading | NOT STARTED |

## Audio

| # | Feature | Original | Native | Status |
| --- | --- | --- | --- | --- |
| A1 | Engine synthesis per car | `engine.js`, `sonic-power.js` | `VehicleAudio.java` | IN PROGRESS | Layered per-car synth from the sonic-power presets (cylinder count/scale/turbo spool/torque load, firing exhaust noise, decel pops); impulse-response banks simplified. Device audio verification pending |
| A2 | Road/tyre noise | `sonic-road.js` | same | IN PROGRESS | Rumble+hiss layers by speed/wetness with slip squeal, in the same synth thread |
| A3 | Traffic audio | `sonic-traffic.js` | same | IN PROGRESS | Nearest-traffic pass-by voice (doppler-ish saw, distance gain, lateral pan) |
| A4 | Weather audio | `sonic-weather.js` | same | IN PROGRESS | Cabin rain layer by rain intensity, muffled in tunnels |
| A5 | Ambience | `sonic-ambience.js` | same | IN PROGRESS | Waterfall roar by distance to FALL, wind-in-forest gain, slow-speed birdsong chirps |
| A6 | Cues & foley | `sonic-cues.js`, `sonic-foley.js` | same | IN PROGRESS | Sector beep, finish arpeggio, impact thud and photo shutter cues wired to engine/renderer events |
| A7 | Music (2 tracks) | `audio.js`, `public/sound/*.mp3` | `EnvironmentAudio.java` | IN PROGRESS | Both bundled tracks playable via Pause → Music toggle with volume from mix settings |
| A8 | Volume/mix settings | `audio.js` | `AudioEngine.java` + settings | IN PROGRESS | Engine/Road/Music/Master sliders persisted (SettingsManager + GameConfig) and applied live where the engine is running; mute toggle in Pause |
| A9 | Cabin acoustic model | `engine.js` | same | IN PROGRESS | Glazing low-pass with tunnel muffle, DC block and soft-knee master; early-reflection taps simplified out. Device verification pending |

## Interface

| # | Feature | Original | Native | Status |
| --- | --- | --- | --- | --- |
| U1 | Loading screen + plates | `index.html`, `plates.js` | `MainActivity` | NOT STARTED |
| U2 | Main menu | `menu.js` | `MainMenu.kt` | IN PROGRESS | Native menu written; not built 
| U3 | Pause menu | `menu.js` | `PauseMenu.kt` | IN PROGRESS | Pause overlay with resume, route map, repair, cruise toggle, restart, camera, photo mode, music/sound toggles, settings and quit. Mid-drive car change, controls page, race standings and duo entries from the original page are not ported. Device verification pending |
| U4 | Settings (video/driving/view/audio/touch) | `settings.js` | `SettingsScreen.kt` | IN PROGRESS | Settings dialog written; not built 
| U5 | Garage / car selection | `menu.js`, `menu` garage | `MainMenu.kt` | IN PROGRESS | Garage dialog with per-car stats (power/weight/top speed/grip/gears/redline), prev/next selection persisted, and livery/finish/rim design groups bound to the same persisted choices as Settings. Orbit 3D car preview not ported. Device verification pending |
| U6 | Route / location menu | `menu.js` | `RouteChartView.kt` | IN PROGRESS | Elevation chart port of drawRoute (altitude profile, bridge/tunnel station bars, km/mi markers, driven portion, bookmark diamond, player ring) shown from the pause menu Route map toggle. Lookouts/viewpoint pages not ported. Device verification pending |
| U7 | HUD: speed, tach, gear, assists | `hud.js`, `instruments.js` | `HUD.kt` | IN PROGRESS | HUD view written; not built 
| U8 | HUD: minimap & route progress | `chart.js`, `navigation.js` | `HUD.kt` | IN PROGRESS | Minimap route outline with player dot by progress plus top progress bar exist in the HUD; the detailed route chart (towns/sectors) and navigation guidance of the original are simplified. Device verification pending |
| U9 | HUD: tyre/brake warnings | `hud.js`, `casing.js` | `GlesRenderer.java` + `HUD.kt` | IN PROGRESS | Warning text/priority ported: recovering countdown > per-corner tyre burst/losing-pressure (casing.js tyreMessage) > brake temperature high (fade hysteresis) > engine damage > wheel damage. Axle diagram and tap-to-repair affordance not ported. Device verification pending |
| U10 | Touch controls (slider/buttons, pedal side, size, contrast) | `touch.js` | `TouchControls.kt` | IN PROGRESS | Touch controls written; not built 
| U11 | Haptic feedback | `feedback.js` | `Feedback.java` + `GlesRenderer.java` | IN PROGRESS | Level model ported (impact/blowout pulses, joint/edge/tyre/ABS/shift/flat running rumble with original decays and 46 ms flush cadence); single phone actuator plays the stronger channel as a 63 ms pulse, gated by Settings → Input → Haptic feedback. Covered by `FeedbackTest`. Device verification pending |
| U12 | Controller support | `input.js` | `GameActivity.kt` + `InputManager.java` | IN PROGRESS | Keyboard (WASD/arrows/d-pad, Space handbrake, Q/E look, B rear, Esc pause, C camera, V cruise, R recover, P photo) and standard gamepad (left stick steering with the original dead zone, LT/RT analog brake/throttle, A handbrake, right stick look, RY rear view, Y camera, X recover, Mode cruise, Start pause) merged over touch input. Manual-gearbox paddle keys await the gearbox UI. Device verification pending |
| U13 | Fullscreen/immersion | browser fullscreen | Android immersive | IN PROGRESS | `GameActivity` hides system bars with transient-swipe behaviour (API 30+) / immersive-sticky fallback, re-hidden on resume, plus FLAG_KEEP_SCREEN_ON. Device verification pending |

## Rendering

| # | Feature | Original | Native | Status |
| --- | --- | --- | --- | --- |
| R1 | Renderer backend | Three.js WebGL2 | `GlesRenderer` | IN PROGRESS | GLES 3.0 backend written; built by CI; first device run crashed in TerrainSystem pre-init (fixed 2026-12-17, pending re-test on device) |
| R2 | Vulkan backend | — | `VulkanRenderer` + NDK probe | EXPERIMENTAL | Device detection, optional manifest feature, native instance/device/graphics-queue probe (`libstrada_vulkan.so`) and a Settings toggle are implemented. Vulkan frame rendering (swapchain/pipelines/geometry) is NOT implemented; frames still render via GLES 3.0 on all devices |
| R3 | Car paint/glass shader | `motor.js` shaders | `MotorShader.java` | IN PROGRESS | Hero-car fragment core ported: finish-coded materials, clearcoat/metal specular with Fresnel coat, droplet beads + dirt/mud film (beads.png/fields.png), tunnel light streaks, emissive brake/head/reverse lamps, headlamp lens caustics. Substitutions: gradient env for the cube probe (R7 pending), no rolling-wheel rim shader/livery/arch-liner, window panes keep only their specular change. Device verification pending |
| R4 | Terrain/surface shader | `surface.js` | `HillShader.java` + `RoadShader.java` | IN PROGRESS | Both halves ported: hill groundFrag (schist/slate rock, fields mats, chip flint, strata, colonies, moss/shale, bosco duff grain from the 512x512x2 array texture, alpine snowline) and road roadFrag (worn asphalt, antialiased paint, wet/puddle + rain rings, tunnel lamp pools in vertex tone, timing stripes, finish chequer) on the original 7-wide strip with crown normals. Substitutions: soil-tile contact approximated by player-distance zone, planar mirror reflection replaced by a gradient env (R6 pending), traffic lamp pools player-only, bridge-seam plate tone dormant. Device verification pending |
| R5 | Shadows | `light.js` | `GlesRenderer` shadow mapping | IN PROGRESS | Player-following 2048px sun shadow map (single ortho frustum, texel-snapped target) received by world/terrain/car/village shaders; blob shadows retained under blurred/unshadowed areas. Quality/perf validation pending on device |
| R6 | Road reflection | `reflection-band.js` | `GlesRenderer` mirror pass + `RoadShader.java` | IN PROGRESS | Planar mirror capture (half-res FBO, reflected camera across the road plane, road excluded) sampled by the road shader's puddle/wet reflection term; reflection-band scissor optimization not ported. Device verification pending |
| R7 | Paint cube probe | `light.js` | `GlesRenderer` probe faces + `MotorShader.java` | IN PROGRESS | Cube probe at the car (one face per frame in the original sequence, full refresh on >10 m moves) sampled by the paint env with the parallax-corrected hero reflection; gradient fallback retained. Device verification pending |
| R8 | Rain rendering | `weather.js` | `RainSystem.java` | IN PROGRESS | Recycled streak-quad field around the player, intensity from climate rain; splash/puddle rendering not ported |
| R9 | Leaves & drift | `leaves.js`, `leaf-drift.js` | `LeavesSystem.java` + `LeafBladeData.java` | IN PROGRESS | Airborne canopy leaves, resting verge litter and wake flutter ported (procedural blade geometry + cuticle texture bake, seeded drift pools, station-timed lift); settled contact lamp pools use scalar lamp/brake uniforms. Device verification pending |
| R10 | Tyre contact trails | `contact-trails.js` | `ContactTrailsSystem.java` | IN PROGRESS | Rubber deposit ribbons (chip-grain shader, lock-up vs rolling lifetimes) and tyre mist pool (water spray, ballistic drops, slip smoke) ported for player + traffic with the original emission rates; whole-buffer uploads instead of partial ranges. Device verification pending |
| R11 | Crash effects/debris | `crash-fx.js`, `debris.js` | `DebrisSystem.java` | IN PROGRESS | Ballistic chip bursts on hard hits and wrecks (closed-form drag/gravity, tumble, terrain bounce/settle, paint/glass/trim chips) ported in simplified form; full crash-fx panel deformation pending with P13/V9. Device verification pending |
| R12 | Post-processing / reconstruction | `reconstruct.js` | `GlesRenderer` post pass | IN PROGRESS | MSAA scene target with ACES tone mapping, saturation lift and vignette. Reconstruction/motion blur from the original not ported |
| R13 | Motion blur | `lens.js`, `reconstruct.js` | `GlesRenderer` post pass | IN PROGRESS | Simplified radial speed blur in the post pass (8-tap centre-out streaks by speed, quality/thermal gated); the temporal history reconstruction (velocity-buffer reprojection) is not ported. Device verification pending |
| R14 | Six fidelity profiles + adaptive resolution | `fidelity.js`, `driving-resolution.js` | `GameConfig` | IN PROGRESS | Quality now drives surface scale (0.55/0.8/1.0), shadow map size (1024/2048) and MSAA samples (2/4) plus blur gating; full six-profile budgets (probe/air/shadow pixel scales) not ported |

## Performance & platform

| # | Feature | Native | Status |
| --- | --- | --- | --- |
| N1 | Fixed 120 Hz simulation, interpolated render | `GameLoop` | IN PROGRESS |
| N2 | Frustum culling | `WorldManager` | NOT STARTED |
| N3 | LOD & distance streaming | same | NOT STARTED |
| N4 | Instancing/batching | `GlesRenderer` | NOT STARTED |
| N5 | Texture compression | `TextureManager` | NOT STARTED |
| N6 | Dynamic resolution | `GameConfig` | IN PROGRESS | Quality setting now scales the GL surface (Low 0.55x / Medium 0.8x / High native); adaptive thermal scaling still not implemented |
| N7 | Thermal-aware scaling | same | `GlesRenderer` | IN PROGRESS | Polls PowerManager thermal status (reflective, API-safe) every 90 frames; scales the scene FBO (1.0/0.85/0.7/0.55) and halves speed blur under heat. Device verification pending |
| N8 | Lifecycle (pause/resume/context loss) | `GameActivity` | IN PROGRESS |
| N9 | Gyroscope steering (optional) | `SensorController` | `SensorController.java` | IN PROGRESS | Accelerometer tilt steering with neutral capture and smoothing, gated by Settings → Input → Tilt steering (experimental); merged under touch/keyboard/gamepad steering. Device verification pending |
| N10 | Save/load | `SaveManager` | IN PROGRESS |
