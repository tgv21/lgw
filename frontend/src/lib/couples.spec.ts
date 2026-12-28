import { describe, expect, it } from 'vitest'
import type { Game, GameLogEntry, Player, PlayerSecrets } from '../api/types'
import {
  awaitsBurial,
  canDevour,
  canGuess,
  canInfect,
  canMark,
  canPair,
  canShoot,
  canWriteToPartner,
  deathLabel,
  inPack,
  knownLovers,
  pendingShot,
  seesEverything,
  seesPlace,
} from './game'
import { describeLogEntry, popsUp } from './log'

// The roles added with the couples: hunter, bear tamer, cupid, Kira, infect father, white werewolf.

const player = (id: string, role: string | null, extra: Partial<Player> = {}): Player => ({
  id,
  name: id.charAt(0).toUpperCase() + id.slice(1),
  role,
  team: null,
  alive: true,
  position: null,
  ...extra,
})

const NOW = Date.parse('2026-12-24T12:00:00Z')

const game = (overrides: Partial<Game> = {}, secrets: Record<string, Partial<PlayerSecrets>> = {}): Game => ({
  id: 'g1',
  map: 'village',
  status: 'RUNNING',
  phase: 'NIGHT',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    player('hunter', 'hunter', { position: 'mill' }),
    player('cupid', 'cupid', { position: 'mill' }),
    player('kira', 'kira', { position: 'well' }),
    player('white', 'white_werewolf', { position: 'mill' }),
    player('father', 'infect_father', { position: 'church' }),
    player('vic', null, { position: 'mill' }),
  ],
  secrets: Object.fromEntries(
    Object.entries(secrets).map(([id, s]) => [id, { seenRoles: [], protections: [], loners: null, ...s }]),
  ),
  ...overrides,
})

const find = (g: Game, id: string) => g.players.find((p) => p.id === id)!

describe('hunter', () => {
  const dead = (until: string | null) =>
    game(
      { players: game().players.map((p) => (p.id === 'hunter' ? { ...p, alive: false, position: null } : p)) },
      { hunter: { deathAbility: { ability: 'SHOOT', until } } },
    )

  it('shoots a living player, anywhere, while the shot lasts', () => {
    const g = dead('2026-12-24T12:01:00Z')
    expect(pendingShot(g, 'hunter', NOW)).toEqual({ ability: 'SHOOT', until: '2026-12-24T12:01:00Z' })
    expect(canShoot(g, 'hunter', find(g, 'kira'), NOW)).toBe(true)
    expect(canShoot(g, 'hunter', find(g, 'hunter'), NOW)).toBe(false)
    expect(canShoot(g, 'kira', find(g, 'vic'), NOW)).toBe(false)
  })

  it('no longer shoots once too late, or alive', () => {
    expect(pendingShot(dead('2026-12-24T11:59:00Z'), 'hunter', NOW)).toBeNull()
    expect(pendingShot(game({}, { hunter: { deathAbility: { ability: 'SHOOT', until: null } } }), 'hunter', NOW)).toBeNull()
  })

  it('tells how the shot killed', () => {
    const g = game({ log: [{ at: '', type: 'PLAYER_DIED', phase: 'DAY', day: 2, playerId: 'vic', cause: 'HUNTER' }] })
    expect(deathLabel(g, { ...find(g, 'vic'), alive: false, deathCause: 'HUNTER' })).toBe('Jour 2, abattu par le chasseur')
  })
})

describe('cupid and couples', () => {
  it('pairs once, during the first night only', () => {
    expect(canPair(game(), 'cupid')).toBe(true)
    expect(canPair(game({ day: 2 }), 'cupid')).toBe(false)
    expect(canPair(game({ phase: 'DAY' }), 'cupid')).toBe(false)
    expect(canPair(game({}, { cupid: { pairing: { day: 1, lovers: ['vic', 'kira'] } } }), 'cupid')).toBe(false)
    expect(canPair(game(), 'kira')).toBe(false)
  })

  it('knows the lovers, and the lovers write to each other while the couple stands', () => {
    const couple = { number: 1, lovers: ['vic', 'kira'], partnerId: 'kira', broken: false, messages: [] }
    const g = game({}, { vic: { couple }, cupid: { pairing: { day: 1, lovers: ['vic', 'kira'] } } })
    expect(knownLovers(g, 'vic')).toEqual(['vic', 'kira'])
    expect(knownLovers(g, 'cupid')).toEqual(['vic', 'kira'])
    expect(knownLovers(g, 'white')).toEqual([])
    expect(canWriteToPartner(g, 'vic')).toBe(true)
    expect(canWriteToPartner(game({}, { vic: { couple: { ...couple, broken: true } } }), 'vic')).toBe(false)
    expect(canWriteToPartner(game({}, { cupid: { couple: { ...couple, partnerId: null } } }), 'cupid')).toBe(false)
  })
})

describe('Kira', () => {
  it('names a role once a night, on anybody alive', () => {
    const g = game()
    expect(canGuess(g, 'kira', find(g, 'father'))).toBe(true) // elsewhere
    expect(canGuess(g, 'kira', find(g, 'kira'))).toBe(false)
    expect(canGuess(game({ phase: 'DAY' }), 'kira', find(g, 'father'))).toBe(false)
    const guessed = game({}, { kira: { guesses: [{ day: 1, playerId: 'vic', role: 'seer' }] } })
    expect(canGuess(guessed, 'kira', find(g, 'father'))).toBe(false)
  })
})

describe('white werewolf and infect father', () => {
  it('the white werewolf devours a player of their place, a night out of two', () => {
    const g = game()
    expect(canDevour(g, 'white', find(g, 'vic'))).toBe(true)
    expect(canDevour(g, 'white', find(g, 'kira'))).toBe(false) // elsewhere
    expect(canDevour(game({ day: 2 }, { white: { preys: [{ day: 1, playerId: 'x' }] } }), 'white', find(g, 'vic'))).toBe(false)
    expect(canDevour(game({ day: 3 }, { white: { preys: [{ day: 1, playerId: 'x' }] } }), 'white', find(g, 'vic'))).toBe(true)
  })

  it('both mark with the pack, and so does an infected player', () => {
    const g = game()
    expect(inPack(find(g, 'white'))).toBe(true)
    expect(inPack(find(g, 'father'))).toBe(true)
    expect(inPack(find(g, 'vic'))).toBe(false)
    const infected = { ...find(g, 'cupid'), gainedAbilities: ['MARK', 'NIGHT_SPEED'] }
    expect(inPack(infected)).toBe(true)
    const withInfected = game({ players: g.players.map((p) => (p.id === 'cupid' ? infected : p)) })
    expect(canMark(withInfected, 'cupid', find(withInfected, 'vic'))).toBe(true)
  })

  it('the infect father infects once a game, at night', () => {
    expect(canInfect(game(), 'father')).toBe(true)
    expect(canInfect(game({ phase: 'DAY' }), 'father')).toBe(false)
    expect(canInfect(game({}, { father: { infection: 1 } }), 'father')).toBe(false)
  })
})

describe('a dead player and their corpse', () => {
  const deadVic = (corpse: boolean) =>
    game({
      players: game().players.map((p) => (p.id === 'vic' ? { ...p, alive: false, position: null } : p)),
      corpses: corpse ? [{ playerId: 'vic', place: 'mill' }] : [],
    })

  it('sees nothing while their corpse lies on the map', () => {
    expect(awaitsBurial(deadVic(true), 'vic')).toBe(true)
    expect(seesEverything(deadVic(true), 'vic')).toBe(false)
    expect(seesPlace(deadVic(true), 'vic', 'mill')).toBe(false)
  })

  it('watches the whole map once it is gone', () => {
    expect(awaitsBurial(deadVic(false), 'vic')).toBe(false)
    expect(seesEverything(deadVic(false), 'vic')).toBe(true)
    expect(seesPlace(deadVic(false), 'vic', 'church')).toBe(true)
  })
})

describe('log of the new roles', () => {
  const entry = (e: Partial<GameLogEntry>): GameLogEntry => ({ at: '', type: 'GAME_STARTED', phase: 'DAY', day: 2, ...e })

  it('tells the growl of the bear to everybody, without its tamer', () => {
    expect(describeLogEntry(game(), entry({ type: 'BEAR_GROWLED', count: 2 }), 'vic').text)
      .toBe("L'ours grogne 2 fois. Il sent 2 loups-garous sur son lieu.")
    expect(describeLogEntry(game(), entry({ type: 'BEAR_GROWLED', playerId: 'hunter', place: 'mill', count: 2 }), 'vic').text)
      .toBe("L'ours grogne 2 fois. Il sent 2 loups-garous sur son lieu.")
    expect(describeLogEntry(game(), entry({ type: 'BEAR_GROWLED', playerId: 'hunter', place: 'mill', count: 1 }), 'hunter').text)
      .toBe('Ton ours grogne 1 fois. Il sent un loup-garou sur son lieu.')
    expect(describeLogEntry(game(), entry({ type: 'BEAR_GROWLED', playerId: 'hunter', place: 'mill', count: 0 }), 'hunter').title)
      .toBe('Ton ours reste calme')
    expect(popsUp(entry({ type: 'BEAR_GROWLED' }))).toBe(false)
  })

  it('tells the hunter they may still shoot, and how many marked them', () => {
    expect(describeLogEntry(game(), entry({ type: 'DEATH_ABILITY', playerId: 'hunter', ability: 'SHOOT' }), 'hunter').title)
      .toBe('Il te reste une balle !')
    expect(describeLogEntry(game(), entry({ type: 'MARKS_SENSED', playerId: 'hunter', count: 1 }), 'hunter').title)
      .toBe("Un loup-garou t'a marqué cette nuit")
  })

  it('tells the lovers and the cupid', () => {
    expect(describeLogEntry(game(), entry({ type: 'COUPLE_FORMED', players: ['vic', 'kira'] }), 'vic').title)
      .toBe('Tu es amoureux de Kira')
    expect(describeLogEntry(game(), entry({ type: 'COUPLE_JOINED', playerId: 'cupid', players: ['vic', 'kira'] }), 'cupid').title)
      .toBe('Tu as uni Vic et Kira')
    expect(describeLogEntry(game(), entry({ type: 'COUPLE_LEFT', playerId: 'cupid', team: 'VILLAGER' }), 'cupid').detail)
      .toBe('Tu retournes dans ton camp : Villageois.')
  })

  it('tells the infection, the new deaths, and the end of a couple or a draw', () => {
    expect(describeLogEntry(game(), entry({ type: 'INFECTION_ANNOUNCED' })).title).toBe("Quelqu'un a été infecté cette nuit")
    expect(describeLogEntry(game(), entry({ type: 'PLAYER_INFECTED', playerId: 'vic' }), 'vic').title).toBe('Tu as été infecté')
    expect(describeLogEntry(game(), entry({ type: 'PLAYER_DIED', playerId: 'vic', cause: 'HUNTER', role: 'seer' })).text)
      .toBe('Vic a été abattu par le chasseur. Son rôle était : Voyante.')
    expect(describeLogEntry(game(), entry({ type: 'PLAYER_DIED', playerId: 'vic', cause: 'LOVE', secret: true })).title)
      .toBe('Vic est mort de chagrin')
    expect(describeLogEntry(game(), entry({ type: 'GAME_ENDED', team: 'COUPLE', players: ['vic', 'kira'] })).text)
      .toBe('Le couple a gagné ! Gagnants : Vic, Kira.')
    expect(describeLogEntry(game(), entry({ type: 'GAME_ENDED', players: [] })).title).toBe('Égalité : personne ne gagne')
  })
})
