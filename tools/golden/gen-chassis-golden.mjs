// Generates golden vectors for the Java VehiclePhysics/SuspensionSystem port
// by running the ORIGINAL chassis.js, ride.js, thermals.js etc. in Node.
//
// Only import wiring is changed in the copies: Three.js is replaced by a
// math shim, and motor.js (which builds WebGL car meshes) by a data-only
// module exporting the same `lineup`. No simulation code is altered.
//
//   node tools/golden/gen-chassis-golden.mjs
import {readFileSync, writeFileSync, mkdirSync, rmSync} from 'node:fs'
import {dirname, join} from 'node:path'
import {fileURLToPath} from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const repo = join(here, '..', '..')
const srcDir = join(repo, 'strada-source', 'Strada-main', 'src')
const refDir = join(here, 'ref')
rmSync(refDir, {recursive: true, force: true})
mkdirSync(refDir, {recursive: true})

const modules = ['chassis.js', 'ride.js', 'thermals.js', 'route.js', 'bays.js', 'casing.js', 'road-detail.js']
for (const name of modules) {
  let text = readFileSync(join(srcDir, name), 'utf8')
  text = text.replace(/from 'three'/g, "from '../three-shim.mjs'")
  if (name === 'chassis.js') text = text.replace(/from '\.\/motor\.js'/g, "from './motor-data.mjs'")
  writeFileSync(join(refDir, name), text)
}
// Data-only stand-in for motor.js: the same lineup values chassis.js reads.
writeFileSync(join(refDir, 'motor-data.mjs'), `
export const lineup = [
  {name:'Corsa 6S', power:518, weight:1510, speed:305, grip:1.08, edge:.994, tint:0},
  {name:'Falco R', power:702, weight:1430, speed:335, grip:1.16, edge:1.04, tint:1},
  {name:'Strale 82', power:362, weight:1150, speed:278, grip:.98, edge:.955, tint:3},
]
`)

const {setup, resetChassis, stepChassis, suspension, setRatio} = await import('./ref/chassis.js?t=' + Date.now())
const {lineup} = await import('./ref/motor-data.mjs?t=' + Date.now())

const TICK = 1 / 120
const rows = []
const fmt = v => typeof v === 'number' ? (Object.is(v, -0) ? '0' : v.toString()) : String(v)

function run(carId, seconds, schedule) {
  const s = {
    carId, d: 500, l: 1.38, wetness: 1, rain: 0, cover: 0, lamps: 0,
    assist: 'tour', manual: false, autopilot: false, racing: false,
    tyreDamage: [0, 0, 0, 0], car: lineup[carId], sampleWater: null,
    time: 0, event: () => {},
    setRatio(snap) { return setRatio(this, snap) },
    get kmh() { return Math.abs(this.vel) * 3.6 },
  }
  resetChassis(s)
  const steps = Math.round(seconds / TICK)
  for (let i = 0; i < steps; i++) {
    const control = schedule(i * TICK)
    s.time += TICK
    stepChassis(s, control, TICK)
    suspension(s, TICK)
    if (i % 10 === 0) {
      const w = s.ride.wheels
      rows.push([
        'state', carId, i, s.time, s.d, s.l, s.vel, s.sideVel, s.rot, s.yaw,
        s.gear, s.rpm, s.steer, s.throttle, s.brake, s.hand, s.pitch, s.roll, s.heave,
        s.abs, s.tcs, s.slip, s.frontSlip, s.rearSlip, s.frontWheel, s.rearWheel,
        s.ride.front, s.ride.rear, s.ride.water, s.ride.drag, s.ride.pull,
        s.ride.frontFade, s.ride.rearFade, s.ride.ambientC, s.ride.wingDownN, s.ride.wingDragN,
        ...w.flatMap(q => [q.load, q.grip, q.travel, q.pressure, q.film, q.capacity, q.fx, q.fy]),
      ].map(fmt).join(','))
    }
  }
}

const schedule = t =>
  t < 2 ? {throttle: .8, brake: 0, turn: 0, hand: 0}
  : t < 4 ? {throttle: 1, brake: 0, turn: .4, hand: 0}
  : t < 5 ? {throttle: 0, brake: 1, turn: .15, hand: 0}
  : t < 6 ? {throttle: .2, brake: 0, turn: -.5, hand: 1}
  : {throttle: .55, brake: 0, turn: .2, hand: 0}

run(0, 10, schedule)
run(1, 10, schedule)
run(2, 10, schedule)

const out = join(repo, 'app', 'src', 'test', 'resources', 'golden', 'chassis.csv')
writeFileSync(out, rows.join('\n') + '\n')
console.log('wrote', out, rows.length, 'rows')
