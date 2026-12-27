import { describe, expect, it } from 'vitest'
import type { Game, GameLogEntry } from '../api/types'
import { describeLogEntry, formatTime, logSections, popsUp } from './log'

const game: Game = {
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 2,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', role: 'villager', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: false, position: null, deathCause: 'VOTE' },
    { id: 'carol', name: 'Carol', role: 'werewolf', team: 'WEREWOLF', alive: false, position: null, deathCause: 'LEFT' },
  ],
}

const at = '2026-12-22T14:05:00Z'
const entry = (overrides: Partial<GameLogEntry>): GameLogEntry => ({ at, type: 'GAME_STARTED', phase: 'DAY', day: 1, ...overrides })
const text = (e: Partial<GameLogEntry>, viewer: string | null = 'alice') => describeLogEntry(game, entry(e), viewer).text

describe('describeLogEntry', () => {
  it('tells the phases', () => {
    expect(text({ type: 'GAME_STARTED' })).toBe(
      'La partie commence : jour 1. Votez avant la nuit pour élire le maire : il tranchera les égalités.',
    )
    expect(text({ type: 'PHASE_CHANGED', phase: 'NIGHT', day: 1 })).toBe("La nuit 1 tombe : le village s'endort.")
    expect(text({ type: 'PHASE_CHANGED', phase: 'DAY', day: 2 })).toBe('Jour 2 : le village se réveille.')
  })

  it('tells the deaths, the role of a player who left, and speaks to the viewer', () => {
    expect(text({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'VOTE' })).toBe('Bob a été éliminé par le village.')
    expect(text({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'VOTE', role: 'villager' })).toBe(
      'Bob a été éliminé par le village. Son rôle était : Simple Villageois.',
    )
    expect(text({ type: 'PLAYER_DIED', playerId: 'alice', cause: 'WEREWOLVES' })).toBe('Tu as été dévoré par les loups-garous.')
    expect(text({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'ADMIN' })).toBe('Bob a été tué par le meneur.')
    expect(text({ type: 'PLAYER_DIED', playerId: 'carol', cause: 'LEFT', role: 'werewolf', team: 'WEREWOLF' })).toBe(
      'Carol a quitté la partie et meurt. Son rôle était : Loup-Garou Simple.',
    )
    expect(text({ type: 'PLAYER_DIED', playerId: 'carol', cause: 'LEFT', role: 'werewolf' }, 'carol')).toBe(
      'Tu as quitté la partie et meurs. Ton rôle était : Loup-Garou Simple.',
    )
  })

  it('tells the outcome of the votes, not how many votes each player got', () => {
    expect(text({ type: 'VOTE_RESULT', votes: { alice: 1, bob: 3 }, playerId: 'bob' })).toBe(
      'Vote du jour 1 : Bob est désigné par le village.',
    )
    expect(text({ type: 'VOTE_RESULT', votes: { alice: 1, bob: 1 } })).toBe("Vote du jour 1 : égalité, personne n'est éliminé.")
    expect(text({ type: 'VOTE_RESULT', votes: {} })).toBe("Vote du jour 1 : personne n'a voté, personne n'est éliminé.")
  })

  it('tells the election, the ties and the succession of the mayor', () => {
    expect(text({ type: 'MAYOR_ELECTED', votes: { bob: 2 }, playerId: 'bob' })).toBe(
      "Bob est élu maire. En cas d'égalité, le maire choisit qui est éliminé.",
    )
    expect(text({ type: 'MAYOR_ELECTED', votes: { alice: 2 }, playerId: 'alice' })).toContain('Tu es élu maire.')
    expect(text({ type: 'MAYOR_ELECTED', votes: {} })).toBe("Pas de maire. Personne n'a voté : une égalité n'éliminera personne.")
    expect(text({ type: 'TIE_BREAK', day: 2, playerId: 'bob', players: ['alice', 'carol'] })).toBe(
      'Égalité au vote du jour 2. Le maire doit trancher entre : toi, Carol.',
    )
    expect(text({ type: 'MAYOR_NAMED', playerId: 'carol', players: ['bob'] })).toBe(
      "Carol devient maire. Bob, l'ancien maire, a fait son choix.",
    )
    expect(text({ type: 'MAYOR_NAMED', playerId: 'carol', players: ['bob'], reason: 'RANDOM' })).toBe(
      "Carol devient maire. Bob, l'ancien maire, n'a pas choisi à temps : le sort a décidé.",
    )
  })

  it('splits each announcement into a title and a detail, for the cards of the log', () => {
    const death = describeLogEntry(game, entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'WEREWOLVES', role: 'villager' }), 'alice')
    expect([death.title, death.detail, death.tone]).toEqual(['Bob a été dévoré par les loups-garous', 'Son rôle était : Simple Villageois.', 'death'])
    const vote = describeLogEntry(game, entry({ type: 'VOTE_RESULT', votes: { bob: 2 }, playerId: 'bob' }), 'alice')
    expect([vote.title, vote.detail, vote.tone]).toEqual(['Vote du jour 1', 'Bob est désigné par le village.', 'vote'])
    const tie = describeLogEntry(game, entry({ type: 'VOTE_RESULT', votes: { alice: 1, bob: 1 } }), 'alice')
    expect(tie.detail).toBe("Égalité, personne n'est éliminé.")
    expect(describeLogEntry(game, entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'VOTE' })).detail).toBeNull()
  })

  it('tells the end', () => {
    expect(text({ type: 'GAME_ENDED', team: 'VILLAGER', players: ['alice', 'bob'] })).toBe(
      'Les Villageois ont gagné ! Gagnants : Alice, Bob.',
    )
    expect(text({ type: 'GAME_INTERRUPTED', reason: 'core shut down' })).toBe('Partie interrompue : core shut down.')
  })
})

describe('logSections', () => {
  it('groups the entries by phase, the phase changes opening the sections', () => {
    const log: GameLogEntry[] = [
      entry({ type: 'GAME_STARTED' }),
      entry({ type: 'VOTE_RESULT', votes: { bob: 2 }, playerId: 'bob' }),
      entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'VOTE' }),
      entry({ type: 'PHASE_CHANGED', phase: 'NIGHT', day: 1 }),
      entry({ type: 'PHASE_CHANGED', phase: 'DAY', day: 2 }),
    ]

    const sections = logSections(log)

    expect(sections.map((s) => [s.phase, s.day, s.entries.map((e) => e.type)])).toEqual([
      ['DAY', 1, ['VOTE_RESULT', 'PLAYER_DIED']],
      ['NIGHT', 1, []],
      ['DAY', 2, []],
    ])
    expect(sections[0]!.at).toBe(at)
    expect(logSections(undefined)).toEqual([])
  })
})

describe('popsUp', () => {
  it('pops up the start of a day or a night only', () => {
    expect(popsUp(entry({ type: 'PHASE_CHANGED' }))).toBe(true)
    expect(popsUp(entry({ type: 'PLAYER_DIED' }))).toBe(false)
    expect(popsUp(entry({ type: 'VOTE_STARTED' }))).toBe(false)
    expect(popsUp(entry({ type: 'VOTE_RESULT', votes: {} }))).toBe(false)
    expect(popsUp(entry({ type: 'GAME_ENDED' }))).toBe(false)
  })

  it('pops up the teleportation of the viewer, who is not told by whom', () => {
    const teleported = entry({ type: 'TELEPORTED', playerId: 'alice', place: 'barn', secret: true })
    expect(popsUp(teleported)).toBe(true)
    expect(describeLogEntry(game, teleported, 'alice').title).toBe('Tu as été téléporté : barn')
  })

  it('tells that every place grew', () => {
    expect(describeLogEntry(game, entry({ type: 'PLACES_ENLARGED', count: 1 })).text)
      .toBe("Le village s'agrandit. Chaque lieu accueille un joueur de plus.")
  })
})

describe('announcements of a death', () => {
  it('say how the player died, then their role on another line', () => {
    const kira = describeLogEntry(game, entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'KIRA', role: 'villager' }))
    expect([kira.title, kira.detail]).toEqual(["Bob est mort d'une crise cardiaque", 'Son rôle était : Simple Villageois.'])
    const infected = describeLogEntry(game, entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'VOTE', role: 'villager', infected: true }))
    expect(infected.detail).toBe('Son rôle était : Simple Villageois.\nIl avait été infecté par les loups-garous.')
    expect(describeLogEntry(game, entry({ type: 'PLAYER_DIED', playerId: 'bob', cause: 'KIRA', role: 'villager' }), 'bob').title)
      .toBe("Tu meurs d'une crise cardiaque")
  })
})

describe('formatTime', () => {
  it('shows hours and minutes, nothing for an unknown date', () => {
    expect(formatTime(at)).toMatch(/^\d\d:05$/)
    expect(formatTime(null)).toBe('')
    expect(formatTime('later')).toBe('')
  })
})
