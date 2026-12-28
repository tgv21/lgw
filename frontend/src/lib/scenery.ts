// The scenery of a map: the firs around its places and paths. Only a drawing, it says nothing about the game.
// Deterministic, like the layout: the same map always has the same trees.

import type { Point } from './layout'

export interface Fir extends Point {
  /** Size, 1 for a usual fir. */
  scale: number
}

export interface SceneryPlace extends Point {
  name: string
  r: number
}

/** Outline of a fir, its foot at (0, 0), about 30 wide and 46 high, and the cuts that give it its branches. */
export const FIR_PATH = 'M-3 0V-6H-15L-7 -17H-12L-5 -28H-9L0 -46L9 -28H5L12 -17H7L15 -6H3V0Z'
export const FIR_CUT_PATH = 'M1 -40L6 -29H1ZM2 -26L8 -18H2ZM2 -15L11 -7H2Z'

/** Distance from `p` to the segment from `a` to `b`. */
function distanceToPath(p: Point, a: Point, b: Point): number {
  const length2 = (b.x - a.x) ** 2 + (b.y - a.y) ** 2 || 1
  const t = Math.max(0, Math.min(1, ((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / length2))
  return Math.hypot(p.x - a.x - t * (b.x - a.x), p.y - a.y - t * (b.y - a.y))
}

/** A small deterministic generator (mulberry32): numbers from 0 to 1. */
function random(seed: number): () => number {
  let state = seed
  return () => {
    state = (state + 0x6d2b79f5) | 0
    let t = Math.imul(state ^ (state >>> 15), 1 | state)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

/**
 * The firs of a map: dense around the forest, scattered elsewhere, never on a place, its name or a path. Sorted from
 * the top to the bottom, so that the nearest ones are drawn over the others.
 */
export function plantFirs(places: SceneryPlace[], paths: [Point, Point][], width: number, height: number): Fir[] {
  const next = random(places.length * 7919 + paths.length)
  const forests = places.filter((p) => p.name === 'forest')
  const firs: Fir[] = []
  const step = 44
  for (let row = 0; row * step < height + step; row++) {
    for (let column = 0; column * step < width + step; column++) {
      const x = (column + (row % 2) / 2 + (next() - 0.5) * 0.6) * step
      const y = (row + (next() - 0.5) * 0.5) * step
      const scale = 0.75 + next() * 0.4
      const luck = next()
      const nearForest = forests.some((p) => Math.hypot(p.x - x, p.y - y) < p.r + 150)
      if (luck > (nearForest ? 0.95 : 0.3)) continue
      const middle = { x, y: y - 20 }
      // Free room around each place, wider below, where its name is written.
      const covers = places.some((p) => Math.hypot(p.x - x, p.y - middle.y) < p.r + 32 || (Math.abs(p.x - x) < 75 && y > p.y && y < p.y + p.r + 82))
      if (covers || paths.some(([a, b]) => distanceToPath(middle, a, b) < 36)) continue
      firs.push({ x, y, scale })
    }
  }
  return firs.sort((a, b) => a.y - b.y)
}
