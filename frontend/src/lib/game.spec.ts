import { describe, expect, it } from 'vitest'
import type { Game, GameMap } from '../api/types'
import {
  canDevour,
  canMoveTo,
  describePlayerCounts,
  formatCountdown,
  initials,
  isHidden,
  neighbours,
  occupants,
  phaseLabel,
  phaseLeftMs,
  roleColor,
  roleLabel,
  seesPlace,
  teamColor,
  teamLabel,
} from './game'

const MAP: GameMap = {
  name: 'hamlet',
  description: '',
  playerCounts: [2, 3, 4],
  nodes: [
    { name: 'well', capacity: 4 },
    { name: 'barn', capacity: 2 },
    { name: 'orchard', capacity: 1 },
    { name: 'chapel', capacity: 2 },
  ],
  edges: [['well', 'barn'], ['well', 'orchard'], ['well', 'chapel'], ['barn', 'orchard']],
}

const game = (overrides: Partial<Game> = {}): Game => ({
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', role: 'villager', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: 'orchard' },
    { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null },
  ],
  ...overrides,
})

describe('neighbours and occupants', () => {
  it('lists the linked places both ways', () => {
    expect([...neighbours(MAP, 'barn')].sort()).toEqual(['orchard', 'well'])
    expect([...neighbours(MAP, 'chapel')]).toEqual(['well'])
  })

  it('groups the living players by place', () => {
    expect(Object.fromEntries(Object.entries(occupants(game())).map(([k, v]) => [k, v.map((p) => p.id)])))
      .toEqual({ barn: ['alice'], orchard: ['bob'] })
  })
})

describe('canMoveTo', () => {
  it('allows an adjacent place with room', () => {
    expect(canMoveTo(MAP, game(), 'alice', 'well')).toEqual({ ok: true })
  })

  it('refuses a place that is not linked, full, or the current one', () => {
    expect(canMoveTo(MAP, game(), 'alice', 'chapel').ok).toBe(false)
    expect(canMoveTo(MAP, game(), 'alice', 'orchard')).toEqual({ ok: false, reason: 'Ce lieu est plein.' })
    expect(canMoveTo(MAP, game(), 'alice', 'barn').ok).toBe(false)
  })

  it('refuses during the cooldown, for the dead, outsiders, and once the game is over', () => {
    expect(canMoveTo(MAP, game(), 'alice', 'well', 2100).reason).toBe('Encore 3 s avant de pouvoir bouger.')
    expect(canMoveTo(MAP, game(), 'carol', 'well').ok).toBe(false)
    expect(canMoveTo(MAP, game(), 'mallory', 'well').ok).toBe(false)
    expect(canMoveTo(MAP, game({ status: 'ENDED' }), 'alice', 'well').ok).toBe(false)
  })
})

describe('limited sight', () => {
  it('knows who is on the own place only while the game runs', () => {
    expect(seesPlace(game(), 'alice', 'barn')).toBe(true)
    expect(seesPlace(game(), 'alice', 'well')).toBe(false)
    expect(seesPlace(game(), 'carol', 'well')).toBe(true) // dead: sees everything
    expect(seesPlace(game(), 'mallory', 'well')).toBe(true) // spectator: sees everything
    expect(seesPlace(game({ status: 'ENDED' }), 'carol', 'well')).toBe(true)
  })

  it('tells a hidden player from a dead one', () => {
    const g = game({
      players: [
        { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: null },
        { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null },
      ],
    })
    expect(g.players.map(isHidden)).toEqual([true, false])
  })

  it('does not call a place full when its players are hidden', () => {
    const g = game({ players: [game().players[0]!] }) // bob, on the orchard, is not seen
    expect(canMoveTo(MAP, g, 'alice', 'orchard')).toEqual({ ok: true })
  })
})

describe('canDevour', () => {
  // A night at the barn: the werewolf dave with alice; bob is elsewhere.
  const night = (overrides: Partial<Game> = {}) =>
    game({
      phase: 'NIGHT',
      players: [
        ...game().players,
        { id: 'dave', name: 'Dave', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' },
      ],
      ...overrides,
    })

  it('lets a living werewolf devour, at night, a living player on the same place', () => {
    const g = night()
    expect(canDevour(g, 'dave', g.players[0])).toBe(true)
    expect(canDevour(g, 'dave', g.players[1])).toBe(false) // elsewhere
    expect(canDevour(g, 'dave', g.players[2])).toBe(false) // already dead
    expect(canDevour(g, 'dave', g.players[3])).toBe(false) // themselves
    expect(canDevour(g, 'alice', g.players[3])).toBe(false) // a villager
  })

  it('waits for the night, and for the next one once done', () => {
    const g = night()
    expect(canDevour(night({ phase: 'DAY' }), 'dave', g.players[0])).toBe(false)
    expect(canDevour(g, 'dave', g.players[0], true)).toBe(false)
    expect(canDevour(night({ status: 'ENDED' }), 'dave', g.players[0])).toBe(false)
  })
})

describe('phases', () => {
  it('names the phase and counts down to its end', () => {
    expect(phaseLabel('DAY', 1)).toBe('Jour 1')
    expect(phaseLabel('NIGHT', 2)).toBe('Nuit 2')
    const now = Date.parse('2026-12-21T12:00:00Z')
    expect(phaseLeftMs('2026-12-21T12:01:05Z', now)).toBe(65000)
    expect(phaseLeftMs('2026-12-21T11:59:00Z', now)).toBe(0)
    expect(phaseLeftMs(null, now)).toBe(0)
    expect(formatCountdown(65000)).toBe('1:05')
    expect(formatCountdown(8200)).toBe('0:09')
  })
})

describe('labels', () => {
  it('describes player counts', () => {
    expect(describePlayerCounts([2, 3, 4])).toBe('2 à 4 joueurs')
    expect(describePlayerCounts([2, 4, 6])).toBe('2, 4 ou 6 joueurs')
    expect(describePlayerCounts([1])).toBe('1 joueur')
  })

  it('names teams and initials', () => {
    expect(teamLabel('WEREWOLF')).toBe('Loup-garou')
    expect(teamLabel('WEREWOLF', true)).toBe('Loups-garous')
    expect(teamLabel('WITCH')).toBe('WITCH')
    expect(teamColor('WEREWOLF')).toBe('text-blood-400')
    expect(teamColor(null)).toBe('')
    expect(roleLabel('werewolf')).toBe('Loup-garou')
    expect(roleLabel('villager', true)).toBe('Villageois')
    expect(roleLabel('seer')).toBe('seer')
    expect(roleColor('werewolf')).toBe('text-blood-400')
    expect(roleColor('seer', 'WEREWOLF')).toBe('text-blood-400')
    expect(initials('Alice la Louve')).toBe('AL')
    expect(initials('bob')).toBe('BO')
  })
})
