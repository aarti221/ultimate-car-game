# ASSET_INVENTORY.md

Every asset in the reference archive, with its format and the native-port
conversion plan. Source paths are relative to `strada-source/Strada-main/`.
Original assets are never deleted or overwritten.

## 1. Vehicles (`public/models/*.car`)

Custom `STR1` binary mesh format (int16 positions in 1/12000 m, int16 normals,
two finish bytes per vertex, uint32 indices; header holds wheelbase offsets,
wheel radii and axle positions). Reader: `src/motor.js :: vehicleData`.

| File | Bytes | Use | Native plan |
| --- | ---: | --- | --- |
| `0.car` | 3,005,596 | Player car 0 (Corsa 6S) | Load directly with a Java `CarModelLoader` (format already understood) |
| `1.car` | 3,291,092 | Player car 1 (Falco R) | Same |
| `2.car` | 2,977,324 | Player car 2 (Strale 82) | Same |
| `0-lite.car` | 189,356 | Low-detail car 0 (traffic/mirror/LOD) | Same, used for traffic and LOD |
| `1-lite.car` | 203,664 | Low-detail car 1 | Same |
| `2-lite.car` | 225,916 | Low-detail car 2 | Same |
| `3-lite.car` | 362,276 | Village traffic variant A | Same |
| `4-lite.car` | 382,508 | Village traffic variant B | Same |
| `5-lite.car` | 351,748 | Village traffic variant C | Same |

## 2. World models (`public/models/*.bin`)

Procedural geometry/data in per-feature formats (each loader defines its own
record layout; magics where present are noted). These are the identity of the
world: villages, tunnels, bridges, lighthouse, cable car, harbour, forest,
lake, cliffs, signage, cockpit, timing tower, etc.

| File | Bytes | Feature module |
| --- | ---: | --- |
| `ali.bin` | 49,532 | `src/ali.js` (wings/birds) |
| `argine.bin` | 31,648 | `src/argine.js` (embankment) |
| `bridges.bin` | 1,508,268 | `src/bridges.js` |
| `cascata.bin` | 703,680 | `src/cascata.js` (waterfall) |
| `cockpit.bin` | 3,598,816 | `src/cockpit.js` (three interiors) |
| `contact.bin` | 49,152 | `src/contact-trails.js` (tyre contact field) |
| `crinale.bin` | 130,512 | `src/crinale.js` (ridge) |
| `cronometro.bin` | 116,023 | `src/cronometro.js` (timing) |
| `falesia.bin` | 420,928 | `src/falesia.js` (cliffs) |
| `forte.bin` | 367,277 | `src/forte.js` (island fortress) |
| `funivia.bin` | 196,351 | `src/funivia.js` (cable car) |
| `ivy.bin` | 185,363 | `src/ivy.js` |
| `lago.bin` | 2,410,308 | `src/lago.js` / basin |
| `lampglass.bin` | 235,592 | `src/lamp-glass.js` |
| `osservatorio.bin` | 423,648 | `src/osservatorio.js` |
| `pace.bin` | 162,992 | `src/pace.js` (road furniture) |
| `pass.bin` | 1,466,536 | `src/pass.js` |
| `pietra.bin` | 91,560 | `src/pietra.js` (stone) |
| `porto.bin` | 536,538 | `src/porto.js` (harbour) |
| `promontorio.bin` | 711,917 | `src/promontorio.js` (headland) |
| `rami.bin` | 11,676 | `src/rami.js` (branches) |
| `riva.bin` | 1,289,248 | `src/riva-records.js` (`RSV1`, coastal scatter) |
| `sottobosco.bin` | 33,048 | `src/sottobosco.js` (understory) |
| `stella.bin` | 1,967,308 | `src/stella.js` (lighthouse) |
| `tunnels.bin` | 1,940,647 | `src/tunnels.js` |
| `villages.bin` | 3,539,752 | `src/villages.js` |

**Native plan:** the road and terrain are regenerated analytically from the
ported `route.js` formulas in `world/`. The bespoke `.bin` feature models are
loaded by per-feature Java parsers, one at a time, in priority order (bridges,
tunnels, villages, lighthouse first) because each has its own format.

## 3. Surface textures (`public/surface/`)

| File | Bytes | Role |
| --- | ---: | --- |
| `aretes.webp` | 1,080,950 | ridge stone |
| `bark.png` | 2,913,339 | tree bark |
| `beads.png` | 2,864,589 | water beads on paint/glass |
| `bosco.bin` | 2,097,164 | `BOS1` 512×512×2 floor strata |
| `botany.webp` | 4,133,100 | vegetation atlas |
| `bridges.webp` | 816,008 | bridge surfaces |
| `chip.png` | 3,736,130 | gravel chips |
| `fields.png` | 2,207,559 | paint micro-texture |
| `forte.webp` | 1,232,304 | fortress |
| `groves.png` | 3,192,830 | grove canopy |
| `luce.webp` | 882,834 | light palette |
| `onda.bin` | 1,048,584 | `OND1` 512×512 wind spectrum |
| `relief.webp` | 476,714 | terrain relief |
| `schist.png` | 3,072,313 | schist rock |
| `slate.png` | 7,292,413 | slate |
| `stella.webp` | 1,502,706 | lighthouse |
| `tramonto.webp` | 1,768,270 | sunset sky |
| `treeline.webp` | 2,222,506 | tree line |
| `tunnels.webp` | 1,081,164 | tunnel interiors |
| `villages.webp` | 3,985,252 | village surfaces |
| `weather.png` | 2,615,114 | weather map |

**Native plan:** PNG/WebP are decoded at import time into Android-friendly
formats (KTX2/ASTC or ETC2 when available, otherwise RGBA8888). The two `.bin`
data textures are uploaded as `GL_TEXTURE_2D_ARRAY` / `GL_TEXTURE_2D`.

## 4. Photographs and audio

| File | Bytes | Role |
| --- | ---: | --- |
| `public/plates/1..9.webp` | 0.33–0.6 MB each | Owner's nine loading-gallery photographs |
| `public/sound/Afterglow.mp3` | 3,429,960 | Music track 1 |
| `public/sound/Highline.mp3` | 3,447,722 | Music track 2 |

**Native plan:** plates shown on the loading screen from bundled resources;
music through Android `MediaPlayer`/`ExoPlayer` or the native audio engine.

## 5. Editable art (`art/`, 54 MB)

31 Blender scenes (`.blend`: Verona cars, Cockpits, Villages, Viaducts,
Tunnels, Cascata, Funivia, Stella, Porto, Lago, Passo, Forte, Osservatorio,
Promontorio, Falesia, Pietra, Segnali, Stradali, Ivy, Sottobosco, Rami,
Argine, Ali, Cronometro, Lampglass, Viaggio, Stella …) plus Python mesh and
texture generators (`coachwork.py`, `bridges.py`, `villages.py`, `route.py`-like
terrain helpers, `range.py`, `surfaces.py`, `treeline.py`, …).

These are the editable sources; they are archived untouched and are not needed
at runtime. Regeneration requires Blender 5.2 and a Python environment with
NumPy/Pillow/SciPy/Numba/ModernGL (documented in the original README).

## 6. Branding (`brand/`, `media/`)

`favicon.svg`, `mark.svg`, `wordmark.svg`, `index.html` and
`media/Strada.png` (1.9 MB hero image). Used for the app icon, splash and
about screen in the native port.

## 7. Summary

| Category | Count | Total size |
| --- | ---: | ---: |
| Vehicle meshes | 9 | ~11.0 MB |
| World `.bin` models | 26 | ~24.6 MB |
| Surface textures | 21 | ~42.5 MB |
| Photographs | 9 | ~3.7 MB |
| Music | 2 | ~6.9 MB |
| Blender/Python art | 69 files | ~54 MB |

Total reference archive: ~149 MB extracted.
