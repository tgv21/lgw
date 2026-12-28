import { describe, expect, it } from 'vitest'
import { layoutGraph, type Point } from './layout'

const HAMLET = {
  nodes: ['well', 'barn', 'orchard', 'chapel'],
  edges: [['well', 'barn'], ['well', 'orchard'], ['well', 'chapel'], ['barn', 'orchard']],
}

const distance = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y)

describe('layoutGraph', () => {
  it('places every node inside the padded box', () => {
    const pos = layoutGraph(HAMLET.nodes, HAMLET.edges, { width: 1000, height: 640, padding: 80 })

    expect(Object.keys(pos)).toEqual(HAMLET.nodes)
    for (const { x, y } of Object.values(pos)) {
      expect(x).toBeGreaterThanOrEqual(80 - 1e-9)
      expect(x).toBeLessThanOrEqual(920 + 1e-9)
      expect(y).toBeGreaterThanOrEqual(80 - 1e-9)
      expect(y).toBeLessThanOrEqual(560 + 1e-9)
    }
  })

  it('is deterministic', () => {
    expect(layoutGraph(HAMLET.nodes, HAMLET.edges)).toEqual(layoutGraph(HAMLET.nodes, HAMLET.edges))
  })

  it('keeps places apart', () => {
    const nodes = Array.from({ length: 8 }, (_, i) => `p${i}`)
    const edges = nodes.slice(1).map((n, i) => [nodes[i], n])
    const pos = layoutGraph(nodes, edges)

    for (let i = 0; i < nodes.length; i++) {
      for (let j = i + 1; j < nodes.length; j++) {
        expect(distance(pos[nodes[i]], pos[nodes[j]])).toBeGreaterThan(60)
      }
    }
  })

  it('puts the hub of a star in the middle', () => {
    const pos = layoutGraph(['hub', 'a', 'b', 'c', 'd'], [['hub', 'a'], ['hub', 'b'], ['hub', 'c'], ['hub', 'd']])

    expect(pos.hub.x).toBeCloseTo(500, -1)
    expect(pos.hub.y).toBeCloseTo(320, -1)
  })

  it('handles empty and single maps', () => {
    expect(layoutGraph([], [])).toEqual({})
    expect(layoutGraph(['solo'], [], { width: 100, height: 50 })).toEqual({ solo: { x: 50, y: 25 } })
  })
})
