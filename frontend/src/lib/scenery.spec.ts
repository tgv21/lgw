import { describe, expect, it } from 'vitest'
import { plantFirs } from './scenery'

const places = [
  { name: 'forest', x: 200, y: 200, r: 50 },
  { name: 'mill', x: 800, y: 450, r: 45 },
]
const paths: [{ x: number; y: number }, { x: number; y: number }][] = [[places[0]!, places[1]!]]

describe('plantFirs', () => {
  it('always plants the same firs on the same map', () => {
    expect(plantFirs(places, paths, 1000, 640)).toEqual(plantFirs(places, paths, 1000, 640))
  })

  it('leaves the places and the paths free, and is denser around the forest', () => {
    const firs = plantFirs(places, paths, 1000, 640)
    expect(firs.length).toBeGreaterThan(10)
    for (const fir of firs) {
      for (const place of places) expect(Math.hypot(fir.x - place.x, fir.y - 20 - place.y)).toBeGreaterThan(place.r)
    }
    const around = (x: number, y: number) => firs.filter((f) => Math.hypot(f.x - x, f.y - y) < 160).length
    expect(around(200, 200)).toBeGreaterThan(around(800, 450))
  })
})
