# TESTING.md

Honest record of what has been tested and what has not.

## Automated tests run in this environment

Environment: Android phone through AntiGem's Linux environment; Node 26.14,
OpenJDK 21, no Android SDK.

| Test | Command | Result |
| --- | --- | --- |
| Route math port vs original JS (7,153 golden rows / 12,500 checks) | `tools/run-tests.sh` | **PASS** (0 failures) |
| Vehicle chassis/suspension/powertrain/brakes port vs original JS (3 cars × 10 s, 360 rows / 23,400 checks) | `tools/run-tests.sh` | **PASS** (0 failures) |
| Vehicle mesh parser on the real `0.car`, `2.car`, `0-lite.car` files (40 checks) | `tools/run-tests.sh` | **PASS** (0 failures) |

The golden data is produced by executing the original JavaScript modules in
Node (`tools/golden/gen-route-golden.mjs`, `gen-chassis-golden.mjs`) with only
import wiring changed (a Three.js math shim and a data-only `lineup`), never
the simulation code itself.

## Not tested (blocked by the environment)

- Gradle/Android build: no Android SDK is installed here. The project has not
  been compiled as an Android app yet.
- Installation and launch on a device.
- OpenGL rendering, touch controls, HUD, menus, audio, sensors.
- Frame rate and memory on the target device (Realme GT 6T).

These must be run in Android Studio on an SDK-equipped machine and recorded
here before any corresponding feature is marked TESTED.

## Manual test checklist for the first device build

Startup and lifecycle:
- [ ] App launches to the main menu without crashing
- [ ] Drive opens the 3D scene; car and road are visible
- [ ] Home/pause and return: the game pauses and resumes
- [ ] Screen rotation and surface recreation do not crash

Driving:
- [ ] Accelerator, brake, steering and handbrake respond
- [ ] Multi-touch: steering while holding the accelerator
- [ ] Car stays between the barriers
- [ ] Gear changes and engine sound respond to rpm
- [ ] Camera cycles through all views

Interface:
- [ ] HUD shows speed, gear, rpm and progress
- [ ] Pause menu: resume, restart, quit
- [ ] Settings persist across launches

Long session:
- [ ] 15 minutes of driving without a crash or a memory warning
