import { describe, expect, it } from 'vitest'
import type { Game, GameMap } from '../api/types'
import {
  canMark,
  canVote,
  markCounts,
  describeMarks,
  groupRolesByTeam,
  deathLabel,
  describeVoteResult,
  lastVoteResult,
  roleHasAbility,
  canMoveTo,
  isElection,
  isVoteDay,
  voteLabel,
  describeDuration,
  moveCooldownLeftMs,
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
  knownRoleLabel,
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
  day: 2,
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

  it('refuses once the player has no move left this phase', () => {
    const g = game()
    const tired = game({ players: [{ ...g.players[0]!, speed: 2, movesLeft: 0 }, ...g.players.slice(1)] })
    expect(canMoveTo(MAP, tired, 'alice', 'well')).toEqual({ ok: false, reason: 'Plus de déplacement avant la nuit.' })
    expect(canMoveTo(MAP, { ...tired, phase: 'NIGHT' }, 'alice', 'well').reason).toBe("Plus de déplacement avant l'aube.")
    const rested = game({ players: [{ ...g.players[0]!, speed: 2, movesLeft: 1 }, ...g.players.slice(1)] })
    expect(canMoveTo(MAP, rested, 'alice', 'well')).toEqual({ ok: true })
  })
})

describe('moveCooldownLeftMs', () => {
  const now = Date.parse('2026-12-20T12:00:00Z')
  const alice = { id: 'alice', name: 'Alice', role: null, team: null, alive: true, position: 'barn' }

  it('waits until the end given by the backend, or 20 s (by default) after a move made on this page', () => {
    expect(moveCooldownLeftMs(alice, now)).toBe(0)
    expect(moveCooldownLeftMs({ ...alice, nextMoveAt: '2026-12-20T12:00:15Z' }, now)).toBe(15000)
    expect(moveCooldownLeftMs({ ...alice, nextMoveAt: '2026-12-20T11:59:00Z' }, now)).toBe(0) // past
    expect(moveCooldownLeftMs(alice, now, now - 5000)).toBe(15000)
    expect(moveCooldownLeftMs({ ...alice, nextMoveAt: '2026-12-20T12:00:05Z' }, now, now - 5000)).toBe(15000)
  })

  it('follows the wait of the game', () => {
    expect(moveCooldownLeftMs(alice, now, now - 5000, 6)).toBe(1000)
    expect(moveCooldownLeftMs(alice, now, now - 5000, 1)).toBe(0)
    expect(moveCooldownLeftMs(alice, now, now - 5000, 120)).toBe(115000)
  })
})

describe('describeDuration', () => {
  it('says the minutes and the seconds that count', () => {
    expect([1, 45, 60, 90, 120].map(describeDuration)).toEqual(['1 s', '45 s', '1 min', '1 min 30 s', '2 min'])
  })
})

describe('limited sight', () => {
  it('knows who is on the own place only while the game runs', () => {
    expect(seesPlace(game(), 'alice', 'barn')).toBe(true)
    expect(seesPlace(game(), 'alice', 'well')).toBe(false)
    expect(seesPlace(game(), 'carol', 'well')).toBe(true) // dead: sees everything
    expect(seesPlace(game(), 'mallory', 'well')).toBe(false) // spectator: only what is public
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

describe('canMark', () => {
  // A night at the barn: the werewolves dave and erin with alice; bob is elsewhere.
  const night = (overrides: Partial<Game> = {}) =>
    game({
      phase: 'NIGHT',
      players: [
        ...game().players,
        { id: 'dave', name: 'Dave', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' },
        { id: 'erin', name: 'Erin', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' },
      ],
      ...overrides,
    })

  it('lets a living werewolf mark, at night, a living player on the same place', () => {
    const g = night()
    expect(canMark(g, 'dave', g.players[0])).toBe(true)
    expect(canMark(g, 'dave', g.players[4])).toBe(true) // another werewolf
    expect(canMark(g, 'dave', g.players[1])).toBe(false) // elsewhere
    expect(canMark(g, 'dave', g.players[2])).toBe(false) // already dead
    expect(canMark(g, 'dave', g.players[3])).toBe(false) // themselves
    expect(canMark(g, 'alice', g.players[3])).toBe(false) // a villager
  })

  it('marks each player once, and only at night', () => {
    const g = night()
    expect(canMark(g, 'dave', g.players[0], { alice: ['dave'] })).toBe(false)
    expect(canMark(g, 'dave', g.players[0], { alice: ['erin'] })).toBe(true) // marked by another werewolf
    expect(canMark(night({ phase: 'DAY' }), 'dave', g.players[0])).toBe(false)
    expect(canMark(night({ status: 'ENDED' }), 'dave', g.players[0])).toBe(false)
  })

  it('lists the marked players, most marked first', () => {
    const g = night()
    expect(markCounts(g, { bob: ['erin'], alice: ['dave', 'erin'], carol: [] }, 'dave')).toEqual([
      { id: 'alice', name: 'Alice', count: 2, mine: true },
      { id: 'bob', name: 'Bob', count: 1, mine: false },
    ])
    expect(markCounts(g, null)).toEqual([])
  })

  it('groups the roles by team: villagers, werewolves, then solo', () => {
    const fromCore = (role: string) => ({ seer: 'VILLAGER', kira: 'SOLO', werewolf: 'WEREWOLF', villager: 'VILLAGER' })[role]
    expect(groupRolesByTeam(['kira', 'werewolf', 'seer', 'villager', 'mystery'], fromCore)).toEqual([
      { team: 'VILLAGER', label: 'Villageois', roles: ['seer', 'villager'] },
      { team: 'WEREWOLF', label: 'Loups-Garous', roles: ['werewolf'] },
      { team: 'SOLO', label: 'Solo', roles: ['kira'] },
      { team: 'OTHER', label: 'Autres', roles: ['mystery'] },
    ])
    // Without the core, the known team of the role.
    expect(groupRolesByTeam(['white_werewolf', 'hunter']).map((group) => group.team)).toEqual(['VILLAGER', 'SOLO'])
  })

  it('tells how many marks a player has, not who marked them', () => {
    expect(describeMarks({ bob: ['dave', 'erin'] }, 'bob', 'dave')).toBe('2 marques (dont la tienne)')
    expect(describeMarks({ bob: ['dave'] }, 'bob', 'dave')).toBe('1 marque (la tienne)')
    expect(describeMarks({ bob: ['erin'] }, 'bob', 'dave')).toBe('1 marque')
    expect(describeMarks({ bob: [] }, 'bob', 'dave')).toBeNull()
  })
})

describe('vote', () => {
  const roles = [
    { name: 'villager', baseTeam: 'VILLAGER', abilities: [{ name: 'VOTE', description: '', limit: 'unlimited' }] },
    { name: 'mute', baseTeam: 'VILLAGER', abilities: [] },
  ]

  it('knows which roles vote, from the core or by default', () => {
    expect(roleHasAbility(roles, 'villager', 'VOTE')).toBe(true)
    expect(roleHasAbility(roles, 'mute', 'VOTE')).toBe(false)
    expect(roleHasAbility(null, 'werewolf', 'VOTE')).toBe(true)
    // Every known role votes; the idiot until revealed.
    expect(roleHasAbility(null, 'idiot', 'VOTE')).toBe(true)
    expect(roleHasAbility(null, 'warwick', 'SPOT_LONERS')).toBe(true)
    expect(roleHasAbility(null, 'seer', 'PROTECT')).toBe(false)
    expect(roleHasAbility(null, null, 'VOTE')).toBe(false)
  })

  it('lets a living voter vote by day against another living player, wherever they are', () => {
    const g = game()
    expect(canVote(g, 'alice', g.players[1], roles)).toBe(true) // bob is elsewhere: still fine
    expect(canVote(g, 'alice', g.players[0], roles)).toBe(false) // themselves
    expect(canVote(g, 'alice', g.players[2], roles)).toBe(false) // dead
    expect(canVote(g, 'carol', g.players[1], roles)).toBe(false) // dead voter
    expect(canVote(game({ phase: 'NIGHT' }), 'alice', g.players[1], roles)).toBe(false)
    const mute = game({ players: [{ ...g.players[0]!, role: 'mute' }, g.players[1]!] })
    expect(canVote(mute, 'alice', mute.players[1], roles)).toBe(false)
    const revealed = game({ players: [{ ...g.players[0]!, lostAbilities: ['VOTE'] }, g.players[1]!] })
    expect(canVote(revealed, 'alice', revealed.players[1], roles)).toBe(false)
    const voted = game({ players: [{ ...g.players[0]!, voted: true, votedFor: 'bob' }, g.players[1]!] })
    expect(canVote(voted, 'alice', voted.players[1], roles)).toBe(false) // already their vote
  })

  it('elects the mayor on the first day, and eliminates from the second', () => {
    const g = game({ day: 1 })
    expect(isElection(g)).toBe(true)
    expect(canVote(g, 'alice', g.players[1], roles)).toBe(true)
    expect(voteLabel(g, 'alice')).toBe('Élire maire')
    expect(isElection(game({ day: 1, phase: 'NIGHT' }))).toBe(false)
    expect(isElection(game({ day: 2 }))).toBe(false)
    expect(voteLabel(game({ day: 2 }), 'alice')).toBe('Voter')
    expect(isVoteDay(game({ day: 2 }))).toBe(true)
    // The votes are closed while the mayor breaks a tie.
    expect(isVoteDay(game({ day: 2, mayor: { playerId: 'alice', tied: ['alice', 'bob'], successionEndsAt: null } }))).toBe(false)
    expect(isVoteDay(game({ day: 2, phase: 'NIGHT' }))).toBe(false)
  })

  it('knows the werewolf is faster at night, from the core or by default', () => {
    const werewolf = {
      name: 'werewolf',
      baseTeam: 'WEREWOLF',
      defaultSpeed: 2,
      abilities: [{ name: 'NIGHT_SPEED', description: '', limit: 'passive', passive: true }],
    }
    expect(roleHasAbility([werewolf], 'werewolf', 'NIGHT_SPEED')).toBe(true)
    expect(roleHasAbility(null, 'werewolf', 'NIGHT_SPEED')).toBe(true)
    expect(roleHasAbility(null, 'villager', 'NIGHT_SPEED')).toBe(false)
  })

  it('describes the result of a vote and the death it caused', () => {
    const eliminated = { day: 1, votes: { bob: 2, alice: 1 }, eliminatedId: 'bob' }
    const g = game({ voteResults: [{ day: 1, votes: {}, eliminatedId: null }, eliminated] })
    expect(lastVoteResult(g)).toEqual(eliminated)
    expect(lastVoteResult(game())).toBeNull()
    expect(describeVoteResult(g, eliminated)).toBe('Bob a été éliminé par le village (2 voix).')
    expect(describeVoteResult(g, { day: 2, votes: { bob: 1, alice: 1 }, eliminatedId: null })).toContain('Égalité')
    expect(describeVoteResult(g, { day: 2, votes: {}, eliminatedId: null })).toContain("Personne n'a voté")
  })

  it('tells when a player died, and how only for the vote', () => {
    const at = '2026-12-22T14:05:00Z'
    const g = game({
      log: [
        { at, type: 'PLAYER_DIED', phase: 'DAY', day: 1, playerId: 'bob', cause: 'VOTE' },
        { at, type: 'PLAYER_DIED', phase: 'NIGHT', day: 1, playerId: 'alice', cause: 'WEREWOLVES' },
      ],
    })
    expect(deathLabel(g, { ...g.players[1]!, alive: false, deathCause: 'VOTE' })).toBe('Jour 1, éliminé par le village')
    expect(deathLabel(g, { ...g.players[0]!, alive: false, deathCause: 'WEREWOLVES' })).toBe('Nuit 1')
    expect(deathLabel(game(), { ...g.players[1]!, alive: false, deathCause: 'VOTE' })).toBe('éliminé par le village')
    expect(deathLabel(game(), { ...g.players[0]!, alive: false, deathCause: 'LEFT' })).toBeNull()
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
    expect(teamLabel('WEREWOLF')).toBe('Loup-Garou')
    expect(teamLabel('WEREWOLF', true)).toBe('Loups-Garous')
    expect(teamLabel('WITCH')).toBe('WITCH')
    expect(teamColor('WEREWOLF')).toBe('text-wolf')
    expect(teamColor(null)).toBe('')
    expect(roleLabel('werewolf')).toBe('Loup-Garou Simple')
    expect(roleLabel('villager', true)).toBe('Simples Villageois')
    expect(roleLabel('villager')).toBe('Simple Villageois')
    // The side only, when the role is hidden.
    expect(knownRoleLabel({ role: null, team: 'WEREWOLF' })).toBe('Loup-Garou')
    expect(knownRoleLabel({ role: 'warwick', team: 'WEREWOLF' })).toBe('Warwick')
    expect(knownRoleLabel({ role: null, team: null })).toBeNull()
    expect(roleLabel('necromancer')).toBe('necromancer')
    expect(roleLabel('hunter')).toBe('Chasseur')
    expect(teamLabel('COUPLE')).toBe('Couple')
    expect(teamLabel('COUPLE', true)).toBe('Amoureux')
    expect(roleLabel('witch')).toBe('Sorcière')
    expect(roleLabel('chatty_seer')).toBe('Voyante bavarde')
    expect(roleColor('werewolf')).toBe('text-wolf')
    expect(roleColor('warwick')).toBe('text-wolf')
    expect(roleColor('witch', 'WEREWOLF')).toBe('text-wolf')
    expect(initials('Alice la Louve')).toBe('AL')
    expect(initials('bob')).toBe('BO')
  })
})
