import { describe, expect, it } from 'vitest'
import type { Game, GameMap } from '../api/types'
import { canKill, canMoveTo, describePlayerCounts, initials, isHidden, neighbours, occupants, seesPlace, teamColor, teamLabel } from './game'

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
  players: [
    { id: 'alice', name: 'Alice', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', team: null, alive: true, position: 'orchard' },
    { id: 'carol', name: 'Carol', team: null, alive: false, position: null },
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
        { id: 'bob', name: 'Bob', team: null, alive: true, position: null },
        { id: 'carol', name: 'Carol', team: null, alive: false, position: null },
      ],
    })
    expect(g.players.map(isHidden)).toEqual([true, false])
  })

  it('does not call a place full when its players are hidden', () => {
    const g = game({ players: [game().players[0]!] }) // bob, on the orchard, is not seen
    expect(canMoveTo(MAP, g, 'alice', 'orchard')).toEqual({ ok: true })
  })
})

describe('canKill', () => {
  it('lets a living player kill another living player', () => {
    const g = game()
    expect(canKill(g, 'alice', g.players[1])).toBe(true)
    expect(canKill(g, 'alice', g.players[0])).toBe(false) // themselves
    expect(canKill(g, 'alice', g.players[2])).toBe(false) // already dead
    expect(canKill(g, 'carol', g.players[1])).toBe(false) // dead killer
    expect(canKill(game({ status: 'ENDED' }), 'alice', g.players[1])).toBe(false)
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
    expect(initials('Alice la Louve')).toBe('AL')
    expect(initials('bob')).toBe('BO')
  })
})
