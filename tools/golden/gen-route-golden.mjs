// Generates golden vectors for the Java Route port by importing the ORIGINAL
// route.js (with a tiny Three.js shim) and sampling it deterministically.
//
//   node tools/golden/gen-route-golden.mjs
//
// Writes app/src/test/resources/golden/route.csv. Never modifies the original.
import {readFileSync, writeFileSync, mkdirSync} from 'node:fs'
import {dirname, join} from 'node:path'
import {fileURLToPath} from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const repo = join(here, '..', '..')
const original = join(repo, 'strada-source', 'Strada-main', 'src', 'route.js')
const out = join(repo, 'app', 'src', 'test', 'resources', 'golden', 'route.csv')

const source = readFileSync(original, 'utf8').replace(/from 'three'/, "from './three-shim.mjs'")
const refPath = join(here, '.route-ref.mjs')
writeFileSync(refPath, source)
const R = await import('./.route-ref.mjs?t=' + Date.now())

const lines = []
const row = (...v) => lines.push(v.map(x => typeof x === 'number' ? x.toString() : x).join(','))

// Heaters: scalar road tables over the whole route, including the padded ends.
for (let d = -200; d <= 24200; d += 37.3) {
  row('road', d, R.heading(d), R.grade(d), R.altitude(d), R.curve(d), R.bank(d), R.tunnelShade(d))
}
// 3D road points across lateral offsets and heights.
for (const d of [0, 1.5, 83.7, 512, 1472, 4690, 8000, 11999.5, 16000, 20000, 23999]) {
  for (const l of [-40, -20, -8, -4.25, -1, 0, 1.38, 2, 5, 9, 16, 33, 60]) {
    for (const h of [0, .465]) {
      const p = R.roadPoint(d, l, h)
      row('point', d, l, h, p.x, p.y, p.z)
    }
  }
}
// Terrain height on both sides, the expensive pure function.
for (let d = -50; d <= 24100; d += 53.9) {
  for (const l of [-170, -80, -40, -20, -8, -4, 0, 4, 8, 20, 40, 80, 170]) {
    row('terrain', d, l, R.terrainHeight(d, l))
  }
}
// Creek helpers and drift.
for (let d = 3400; d <= 19000; d += 41.7) {
  row('creek', d, R.creekExtent(d), R.creekWidth(d), R.creekHead(d), R.drift(d, -7.2), R.drift(d, 6.1))
}

mkdirSync(dirname(out), {recursive: true})
writeFileSync(out, lines.join('\n') + '\n')
console.log('wrote', out, lines.length, 'rows')
