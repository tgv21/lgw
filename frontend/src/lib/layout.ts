// Places of a map set on screen. The core gives a graph without coordinates: a force-directed layout
// (Fruchterman-Reingold) spreads the places, linked places attract each other, all places repel each
// other. Deterministic (no randomness): the same map always looks the same.

export interface Point {
  x: number
  y: number
}

export interface LayoutOptions {
  width?: number
  height?: number
  padding?: number
  iterations?: number
}

/**
 * @param nodes names of the places
 * @param edges pairs of linked places
 * @returns position of each place, inside the padded box
 */
export function layoutGraph(nodes: string[], edges: string[][], options: LayoutOptions = {}): Record<string, Point> {
  const { width = 1000, height = 640, padding = 80, iterations = 500 } = options
  const count = nodes.length
  if (count === 0) {
    return {}
  }
  if (count === 1) {
    return { [nodes[0]!]: { x: width / 2, y: height / 2 } }
  }

  // Start on a circle, in the order of the map set.
  const radius = Math.min(width, height) / 3
  const pos: Point[] = nodes.map((_, i) => {
    const angle = (2 * Math.PI * i) / count - Math.PI / 2
    return { x: width / 2 + radius * Math.cos(angle), y: height / 2 + radius * Math.sin(angle) }
  })
  const index = new Map(nodes.map((name, i) => [name, i]))
  const links = edges
    .map(([a, b]) => [index.get(a ?? ''), index.get(b ?? '')] as const)
    .filter((link): link is readonly [number, number] => link[0] !== undefined && link[1] !== undefined && link[0] !== link[1])

  const k = Math.sqrt((width * height) / count) * 0.6
  let temperature = width / 8

  for (let step = 0; step < iterations; step++) {
    const disp = pos.map(() => ({ x: 0, y: 0 }))
    for (let i = 0; i < count; i++) {
      for (let j = i + 1; j < count; j++) {
        let dx = pos[i].x - pos[j].x
        let dy = pos[i].y - pos[j].y
        let distance = Math.hypot(dx, dy)
        if (distance < 0.01) {
          // Same spot: push apart along a fixed direction.
          dx = 0.01 * (i - j)
          dy = 0.01
          distance = Math.hypot(dx, dy)
        }
        const force = (k * k) / distance
        disp[i].x += (dx / distance) * force
        disp[i].y += (dy / distance) * force
        disp[j].x -= (dx / distance) * force
        disp[j].y -= (dy / distance) * force
      }
    }
    for (const [a, b] of links) {
      const dx = pos[a].x - pos[b].x
      const dy = pos[a].y - pos[b].y
      const distance = Math.max(Math.hypot(dx, dy), 0.01)
      const force = (distance * distance) / k
      disp[a].x -= (dx / distance) * force
      disp[a].y -= (dy / distance) * force
      disp[b].x += (dx / distance) * force
      disp[b].y += (dy / distance) * force
    }
    for (let i = 0; i < count; i++) {
      const length = Math.max(Math.hypot(disp[i].x, disp[i].y), 0.01)
      const moveBy = Math.min(length, temperature)
      pos[i].x += (disp[i].x / length) * moveBy
      pos[i].y += (disp[i].y / length) * moveBy
    }
    temperature = Math.max(temperature * 0.985, 0.5)
  }

  return fit(nodes, pos, width, height, padding)
}

/** Scales the positions to fill the box minus the padding. */
function fit(nodes: string[], pos: Point[], width: number, height: number, padding: number): Record<string, Point> {
  const xs = pos.map((p) => p.x)
  const ys = pos.map((p) => p.y)
  const minX = Math.min(...xs)
  const minY = Math.min(...ys)
  const spanX = Math.max(...xs) - minX || 1
  const spanY = Math.max(...ys) - minY || 1
  const innerW = width - 2 * padding
  const innerH = height - 2 * padding
  const result: Record<string, Point> = {}
  nodes.forEach((name, i) => {
    result[name] = {
      x: padding + ((pos[i].x - minX) / spanX) * innerW,
      y: padding + ((pos[i].y - minY) / spanY) * innerH,
    }
  })
  return result
}
