import { describe, expect, it } from 'vitest'
import type { Game, Player } from '../api/types'
import { canProtect, canSee, canSpotLoners, describeVoteResult, mySecrets, todaysSight } from './game'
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
    expect(mySecrets(game(), 'sam')).toEqual({ seenRoles: [], protections: [], loners: null })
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
