import { describe, expect, it } from 'vitest'
import type { Game, Player } from '../api/types'
import {
  canAssassinate,
  canProtect,
  canResurrect,
  canSee,
  canSpotLoners,
  corpseOf,
  corpsesOn,
  deathLabel,
  describeVoteResult,
  mySecrets,
  roleColor,
  teamLabel,
  todaysSight,
} from './game'
import { describeLogEntry, isAnnouncement } from './log'

const player = (id: string, role: string | null, extra: Partial<Player> = {}): Player => ({
  id,
  name: id.charAt(0).toUpperCase() + id.slice(1),
  role,
  team: null,
  alive: true,
  position: null,
  ...extra,
})

const game = (overrides: Partial<Game> = {}): Game => ({
  id: 'g1',
  map: 'village',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    player('sam', 'seer'),
    player('bea', 'bodyguard'),
    player('wolf', 'warwick', { team: 'WEREWOLF' }),
    player('vic', null),
    player('dan', null, { alive: false }),
  ],
  ...overrides,
})

const [sam, bea, wolf, vic, dan] = game().players

describe('seers', () => {
  it('see once per day, by day 1 included, another living player not seen yet', () => {
    expect(canSee(game(), 'sam', vic)).toBe(true)
    expect(canSee(game(), 'sam', sam)).toBe(false) // themselves
    expect(canSee(game(), 'sam', dan)).toBe(false) // dead
    expect(canSee(game({ phase: 'NIGHT' }), 'sam', vic)).toBe(false)
    expect(canSee(game(), 'bea', vic)).toBe(false) // not a seer

    const seen = game({ secrets: { sam: { seenRoles: [{ day: 1, playerId: 'wolf', role: 'warwick' }], protections: [], loners: null } } })
    expect(todaysSight(seen, 'sam')?.role).toBe('warwick')
    expect(canSee(seen, 'sam', vic)).toBe(false) // already used today
    const nextDay = { ...seen, day: 2 }
    expect(canSee(nextDay, 'sam', vic)).toBe(true)
    expect(canSee(nextDay, 'sam', wolf)).toBe(false) // already known
  })

  it('reads the secrets of the viewer only, empty when none', () => {
    expect(mySecrets(game(), 'sam')).toEqual({ seenRoles: [], protections: [], loners: null, kills: [], revivals: [] })
    expect(mySecrets(game(), null).seenRoles).toEqual([])
  })
})

describe('bodyguard', () => {
  const protecting = (day: number, playerId: string) =>
    game({ day, secrets: { bea: { seenRoles: [], protections: [{ day: 1, playerId }], loners: null } } })

  it('protects once per day anybody alive, themselves included, but not the same player two days in a row', () => {
    expect(canProtect(game(), 'bea', bea)).toBe(true)
    expect(canProtect(game(), 'bea', vic)).toBe(true)
    expect(canProtect(game(), 'bea', dan)).toBe(false)
    expect(canProtect(game({ phase: 'NIGHT' }), 'bea', vic)).toBe(false)
    expect(canProtect(game(), 'sam', vic)).toBe(false)
    expect(canProtect(protecting(1, 'vic'), 'bea', sam)).toBe(false) // already used today
    expect(canProtect(protecting(2, 'vic'), 'bea', vic)).toBe(false) // yesterday
    expect(canProtect(protecting(2, 'vic'), 'bea', sam)).toBe(true)
    expect(canProtect(protecting(3, 'vic'), 'bea', vic)).toBe(true) // a day without: allowed again
  })
})

describe('Warwick', () => {
  it('spots the loners at night only, alive', () => {
    expect(canSpotLoners(game({ phase: 'NIGHT' }), 'wolf')).toBe(true)
    expect(canSpotLoners(game(), 'wolf')).toBe(false)
    expect(canSpotLoners(game({ phase: 'NIGHT' }), 'sam')).toBe(false)
  })
})

describe('village idiot and chatty seer in the log', () => {
  const at = '2026-12-22T14:05:00Z'
  const revealed = game({
    day: 2,
    log: [{ at, type: 'IDIOT_REVEALED', phase: 'DAY', day: 2, playerId: 'vic', role: 'idiot', team: 'VILLAGER' }],
  })

  it('tells that the idiot was spared, to them and to the others', () => {
    const entry = revealed.log![0]!
    expect(describeLogEntry(revealed, entry, 'sam').text).toBe(
      "Vic est l'idiot du village. Le village l'épargne, mais il ne pourra plus voter.",
    )
    expect(describeLogEntry(revealed, entry, 'vic').title).toBe("Tu es l'idiot du village")
    expect(isAnnouncement(entry)).toBe(true)
    expect(describeVoteResult(revealed, { day: 2, votes: { vic: 3 }, eliminatedId: 'vic' })).toBe(
      "Vic a été désigné par le village (3 voix), mais c'est l'idiot du village : il est épargné.",
    )
  })

  it('announces the role seen by a chatty seer, without the player', () => {
    const line = describeLogEntry(game(), { at, type: 'ROLE_ANNOUNCED', phase: 'DAY', day: 1, role: 'werewolf' })
    expect(line.text).toBe("La voyante bavarde a vu un joueur : Loup-garou. Elle ne dit pas de qui il s'agit.")
    expect(isAnnouncement({ at, type: 'ROLE_ANNOUNCED', phase: 'DAY', day: 1, role: 'werewolf' })).toBe(true)
  })
})

describe('assassin', () => {
  const night = (overrides: Partial<Game> = {}) =>
    game({
      phase: 'NIGHT',
      day: 2,
      players: [
        player('ali', 'assassin', { team: 'SOLO', position: 'Place' }),
        player('vic', null, { position: 'Place' }),
        player('far', null, { position: 'Forêt' }),
        player('dan', null, { alive: false, position: null }),
      ],
      ...overrides,
    })
  const killed = (day: number) => ({ ali: { seenRoles: [], protections: [], loners: null, kills: [{ day, playerId: 'dan' }] } })
  const at = (g: Game, id: string) => g.players.find((p) => p.id === id)!

  it('kills at night a living player of their place, never themselves', () => {
    const g = night()
    expect(canAssassinate(g, 'ali', at(g, 'vic'))).toBe(true)
    expect(canAssassinate(g, 'ali', at(g, 'far'))).toBe(false) // elsewhere
    expect(canAssassinate(g, 'ali', at(g, 'dan'))).toBe(false) // dead
    expect(canAssassinate(g, 'ali', at(g, 'ali'))).toBe(false)
    expect(canAssassinate(night({ phase: 'DAY' }), 'ali', at(g, 'vic'))).toBe(false)
    expect(canAssassinate(g, 'vic', at(g, 'ali'))).toBe(false) // not an assassin
  })

  it('kills once per night, never two nights in a row', () => {
    const g = night()
    expect(canAssassinate(night({ secrets: killed(2) }), 'ali', at(g, 'vic'))).toBe(false) // tonight
    expect(canAssassinate(night({ secrets: killed(1) }), 'ali', at(g, 'vic'))).toBe(false) // last night
    expect(canAssassinate(night({ secrets: killed(0) }), 'ali', at(g, 'vic'))).toBe(true)
    expect(mySecrets(night({ secrets: killed(1) }), 'ali').kills).toEqual([{ day: 1, playerId: 'dan' }])
  })

  it('plays for the solo team, and the death says it', () => {
    expect(teamLabel('SOLO')).toBe('Solitaire')
    expect(roleColor('assassin')).toBe('text-violet-300')
    const g = night({ log: [{ at: '', type: 'PLAYER_DIED', phase: 'NIGHT', day: 2, playerId: 'dan', cause: 'ASSASSIN' }] })
    expect(deathLabel(g, { ...at(g, 'dan'), deathCause: 'ASSASSIN' })).toBe('Nuit 2, assassiné')
  })
})

describe('witch', () => {
  const withCorpse = (overrides: Partial<Game> = {}) =>
    game({
      players: [
        player('wit', 'witch', { team: 'VILLAGER', position: 'Place' }),
        player('dan', 'villager', { alive: false, position: null }),
        player('eve', 'villager', { alive: false, position: null }),
        player('vic', null, { position: 'Place' }),
      ],
      corpses: [
        { playerId: 'dan', place: 'Place' },
        { playerId: 'eve', place: 'Forêt' },
      ],
      ...overrides,
    })
  const at = (g: Game, id: string) => g.players.find((p) => p.id === id)!

  it('finds the corpses', () => {
    expect(corpseOf(withCorpse(), 'dan')).toEqual({ playerId: 'dan', place: 'Place' })
    expect(corpseOf(withCorpse(), 'vic')).toBeNull()
    expect(corpsesOn(withCorpse(), 'Forêt').map((c) => c.playerId)).toEqual(['eve'])
  })

  it('brings back, day or night, a dead player whose corpse lies on her place, once per game', () => {
    const g = withCorpse()
    expect(canResurrect(g, 'wit', at(g, 'dan'))).toBe(true)
    expect(canResurrect(withCorpse({ phase: 'NIGHT' }), 'wit', at(g, 'dan'))).toBe(true)
    expect(canResurrect(g, 'wit', at(g, 'eve'))).toBe(false) // corpse elsewhere
    expect(canResurrect(g, 'wit', at(g, 'vic'))).toBe(false) // alive
    expect(canResurrect(withCorpse({ corpses: [] }), 'wit', at(g, 'dan'))).toBe(false) // no corpse any more
    expect(canResurrect(g, 'vic', at(g, 'dan'))).toBe(false) // not a witch
    const used = withCorpse({ secrets: { wit: { seenRoles: [], protections: [], loners: null, revivals: [{ day: 1, playerId: 'eve' }] } } })
    expect(canResurrect(used, 'wit', at(g, 'dan'))).toBe(false)
  })
})

describe('corpses, resurrection and solo win in the log', () => {
  const g = game({ players: [player('ali', 'assassin', { team: 'SOLO' }), player('dan', 'villager')] })

  it('tells an assassination', () => {
    const line = describeLogEntry(g, { at: '', type: 'PLAYER_DIED', phase: 'NIGHT', day: 2, playerId: 'dan', cause: 'ASSASSIN', role: 'villager' })
    expect(line.title).toBe('Dan a été assassiné')
    expect(line.icon).toBe('🗡️')
  })

  it('tells a resurrection without naming the witch, and announces it', () => {
    const entry = { at: '', type: 'PLAYER_REVIVED' as const, phase: 'DAY' as const, day: 2, playerId: 'dan', role: 'villager', team: 'VILLAGER' }
    expect(describeLogEntry(g, entry).title).toBe('Dan revient à la vie')
    expect(describeLogEntry(g, entry, 'dan').title).toBe('Tu reviens à la vie')
    expect(isAnnouncement(entry)).toBe(true)
  })

  it('tells a solo win', () => {
    const entry = { at: '', type: 'GAME_ENDED' as const, phase: 'NIGHT' as const, day: 3, team: 'SOLO', players: ['ali'] }
    expect(describeLogEntry(g, entry).title).toBe('Ali a gagné seul !')
    expect(describeLogEntry(g, entry, 'ali').title).toBe('Tu as gagné seul !')
  })
})
