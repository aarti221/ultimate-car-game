// Minimal stand-in for the parts of Three.js used by Strada's pure-math modules.
export class Vector3 {
  constructor(x = 0, y = 0, z = 0) { this.x = x; this.y = y; this.z = z }
  set(x, y, z) { this.x = x; this.y = y; this.z = z; return this }
  normalize() {
    const l = Math.sqrt(this.x * this.x + this.y * this.y + this.z * this.z) || 1
    this.x /= l; this.y /= l; this.z /= l
    return this
  }
}
export const MathUtils = {
  clamp: (x, a, b) => Math.max(a, Math.min(b, x)),
  lerp: (a, b, t) => a + (b - a) * t,
}
