import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PlayerList from './PlayerList.vue'
import type { Game } from '../api/types'

const game: Game = {
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 2,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', avatarUrl: 'https://cdn/alice.png', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: 'well' },
    { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null },
  ],
}

describe('PlayerList', () => {
  it('shows the known roles and the dead', () => {
    const list = mount(PlayerList, { props: { game, meId: 'alice' } })

    expect(list.find('[data-player="alice"]').text()).toContain('Loup-Garou Simple')
    expect(list.find('[data-player="alice"]').text()).toContain('(toi)')
    expect(list.find('[data-player="bob"]').text()).toContain('Rôle inconnu')
    expect(list.find('[data-player="carol"]').text()).toContain('mort')
    expect(list.find('[data-player="alice"] img').attributes('src')).toBe('https://cdn/alice.png')
    expect(list.find('[data-player="bob"] img').exists()).toBe(false)
  })

  it('shows who is in voice, dead or alive, and nothing when it is unknown', () => {
    const list = mount(PlayerList, { props: { game: { ...game, inVoice: ['alice', 'carol'] } } })
    const badge = (id: string) => list.find(`[data-player="${id}"] [data-test="voice"]`)
    expect(badge('alice').attributes('aria-label')).toBe('En vocal')
    expect(badge('bob').attributes('aria-label')).toBe('Pas en vocal')
    expect(badge('carol').attributes('aria-label')).toBe('En vocal')

    expect(mount(PlayerList, { props: { game } }).find('[data-test="voice"]').exists()).toBe(false)
    expect(mount(PlayerList, { props: { game: { ...game, inVoice: null } } }).find('[data-test="voice"]').exists()).toBe(false)
  })

  it('lets a werewolf mark at night a player on the same place, after a confirmation', async () => {
    const night: Game = { ...game, phase: 'NIGHT', players: [{ ...game.players[0]!, position: 'well' }, game.players[1]!, game.players[2]!] }
    const list = mount(PlayerList, { props: { game: night, meId: 'alice' } })
    expect(list.find('[data-player="alice"] button').exists()).toBe(false)
    expect(list.find('[data-player="carol"] button').exists()).toBe(false)

    const mark = list.find('[data-player="bob"] button')
    expect(mark.text()).toBe('Marquer')
    await mark.trigger('click')
    expect(mark.text()).toBe('Confirmer ?')
    expect(list.emitted('mark')).toBeUndefined()

    await mark.trigger('click')
    expect(list.emitted('mark')).toEqual([['bob']])
  })

  it('offers no mark by day, elsewhere, or on a player already marked by the viewer', () => {
    expect(mount(PlayerList, { props: { game, meId: 'alice' } }).find('[data-test="mark"]').exists()).toBe(false) // day, elsewhere
    const night: Game = { ...game, phase: 'NIGHT' }
    expect(mount(PlayerList, { props: { game: night, meId: 'alice' } }).find('[data-test="mark"]').exists()).toBe(false) // barn ≠ well
    const together: Game = { ...night, players: [{ ...game.players[0]!, position: 'well' }, game.players[1]!] }
    expect(mount(PlayerList, { props: { game: together, meId: 'alice', marks: { bob: ['alice'] } } }).find('[data-test="mark"]').exists()).toBe(false)
    expect(mount(PlayerList, { props: { game: together, meId: 'alice', marks: { bob: ['dave'] } } }).find('[data-test="mark"]').exists()).toBe(true)
  })

  it('shows how many marks each living player has, not who marked them', () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [...game.players, { id: 'dave', name: 'Dave', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' }],
    }
    const list = mount(PlayerList, { props: { game: night, meId: 'alice', marks: { bob: ['alice', 'dave'] } } })

    expect(list.find('[data-player="bob"] [data-test="marked"]').text()).toBe('2 marques (dont la tienne)')
    expect(list.find('[data-player="dave"] [data-test="marked"]').exists()).toBe(false)
  })

  it('does not name the killer, even to them', () => {
    const killed: Game = { ...game, players: [game.players[0]!, { ...game.players[2]!, killedBy: 'alice' }] }
    expect(mount(PlayerList, { props: { game: killed, meId: 'alice' } }).find('[data-player="carol"]').text()).not.toContain('tué')
  })

  it('says where a hidden player is not known', () => {
    const hidden: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: null }, game.players[2]!] }
    const list = mount(PlayerList, { props: { game: hidden, meId: 'alice' } })

    expect(list.find('[data-player="alice"]').text()).toContain('barn')
    expect(list.find('[data-player="bob"]').text()).toContain('lieu inconnu')
    expect(list.find('[data-player="carol"]').text()).toContain('mort')
    expect(list.find('[data-player="carol"]').text()).not.toContain('lieu inconnu')
  })

  it('lets a living player vote by day against any other living player, wherever they are', async () => {
    const hidden: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: null }, game.players[2]!] }
    const list = mount(PlayerList, { props: { game: hidden, meId: 'alice' } })
    expect(list.find('[data-player="alice"] [data-test="vote"]').exists()).toBe(false) // themselves
    expect(list.find('[data-player="carol"] [data-test="vote"]').exists()).toBe(false) // dead

    await list.find('[data-player="bob"] [data-test="vote"]').trigger('click')
    expect(list.emitted('vote')).toEqual([['bob']])
  })

  it('does not show who voted, only the viewer their own vote', () => {
    const voted: Game = {
      ...game,
      players: [{ ...game.players[0]!, voted: true, votedFor: 'bob' }, { ...game.players[1]!, voted: true }, game.players[2]!],
    }
    const list = mount(PlayerList, { props: { game: voted, meId: 'alice' } })

    expect(list.text()).not.toContain('a voté')
    expect(list.find('[data-player="bob"] [data-test="my-vote"]').exists()).toBe(true)
    expect(list.find('[data-player="bob"] [data-test="vote"]').exists()).toBe(false) // already their vote
  })

  it('shows the mayor, and elects them on the first day', () => {
    const list = mount(PlayerList, { props: { game: { ...game, mayor: { playerId: 'bob', tied: [], successionEndsAt: null } }, meId: 'alice' } })
    expect(list.findAll('[data-test="mayor"]')).toHaveLength(1)
    expect(list.find('[data-player="bob"] [data-test="mayor"]').attributes('title')).toBe('Maire')

    const election = mount(PlayerList, { props: { game: { ...game, day: 1 }, meId: 'alice' } })
    expect(election.find('[data-test="mayor"]').exists()).toBe(false)
    expect(election.find('[data-player="bob"] [data-test="vote"]').text()).toBe('Élire maire')
  })

  it('lets a seer see and a bodyguard protect, by day, from the list', async () => {
    const roles: Game = {
      ...game,
      players: [
        { ...game.players[0]!, role: 'seer', team: 'VILLAGER' },
        { ...game.players[1]!, role: 'bodyguard', team: 'VILLAGER', position: 'barn' },
        game.players[2]!,
      ],
    }
    const bySeer = mount(PlayerList, { props: { game: roles, meId: 'alice' } })
    expect(bySeer.find('[data-player="alice"] [data-test="see"]').exists()).toBe(false)
    await bySeer.find('[data-player="bob"] [data-test="see"]').trigger('click')
    expect(bySeer.emitted('see')).toEqual([['bob']])
    expect(bySeer.find('[data-test="protect"]').exists()).toBe(false)
    // Not a player who is elsewhere.
    const apart: Game = { ...roles, players: roles.players.map((p) => (p.id === 'bob' ? { ...p, position: null } : p)) }
    expect(mount(PlayerList, { props: { game: apart, meId: 'alice' } }).find('[data-test="see"]').exists()).toBe(false)

    const guarded: Game = { ...roles, secrets: { bob: { seenRoles: [], protections: [{ day: 2, playerId: 'alice' }], loners: null } } }
    const byBodyguard = mount(PlayerList, { props: { game: roles, meId: 'bob' } })
    await byBodyguard.find('[data-player="bob"] [data-test="protect"]').trigger('click')
    expect(byBodyguard.emitted('protect')).toEqual([['bob']])
    const after = mount(PlayerList, { props: { game: guarded, meId: 'bob' } })
    expect(after.find('[data-test="protect"]').exists()).toBe(false) // once per day
    expect(after.find('[data-player="alice"] [data-test="protected"]').text()).toContain('la nuit prochaine')
  })

  it('offers no vote at night, to the dead, nor to a player who lost the vote', () => {
    const night: Game = { ...game, phase: 'NIGHT' }
    expect(mount(PlayerList, { props: { game: night, meId: 'alice' } }).find('[data-test="vote"]').exists()).toBe(false)
    expect(mount(PlayerList, { props: { game, meId: 'carol' } }).find('[data-test="vote"]').exists()).toBe(false)
    const idiot: Game = { ...game, players: [{ ...game.players[0]!, role: 'idiot', team: 'VILLAGER' }, game.players[1]!] }
    expect(mount(PlayerList, { props: { game: idiot, meId: 'alice' } }).find('[data-test="vote"]').exists()).toBe(true)
    const revealed: Game = {
      ...game,
      players: [{ ...game.players[0]!, role: 'idiot', team: 'VILLAGER', roleRevealed: true, lostAbilities: ['VOTE'] }, game.players[1]!],
    }
    const list = mount(PlayerList, { props: { game: revealed, meId: 'alice' } })
    expect(list.find('[data-test="vote"]').exists()).toBe(false)
    expect(list.find('[data-player="alice"] [data-test="revealed"]').text()).toBe('révélé, ne vote plus')
  })

  it('says when a player died, and that the village eliminated them', () => {
    const at = '2026-12-22T14:05:00Z'
    const eliminated: Game = {
      ...game,
      players: [game.players[0]!, { ...game.players[2]!, deathCause: 'VOTE' }],
      log: [{ at, type: 'PLAYER_DIED', phase: 'DAY', day: 1, playerId: 'carol', cause: 'VOTE' }],
    }
    expect(mount(PlayerList, { props: { game: eliminated, meId: 'alice' } }).find('[data-player="carol"]').text())
      .toContain('mort (Jour 1, éliminé par le village)')
  })

  it('does not say how a player died other than by the vote', () => {
    const at = '2026-12-22T14:05:00Z'
    const devoured: Game = {
      ...game,
      players: [game.players[0]!, { ...game.players[2]!, deathCause: 'WEREWOLVES', role: 'villager', team: 'VILLAGER' }],
      log: [{ at, type: 'PLAYER_DIED', phase: 'NIGHT', day: 1, playerId: 'carol', cause: 'WEREWOLVES', role: 'villager' }],
    }
    const carol = mount(PlayerList, { props: { game: devoured, meId: 'alice' } }).find('[data-player="carol"]').text()
    expect(carol).toContain('mort (Nuit 1)')
    expect(carol).not.toContain('dévoré')
    expect(carol).toContain('Villageois') // the role of the dead is announced
  })

  it('lists the living first, then the dead in the order they died', () => {
    const at = '2026-12-22T14:05:00Z'
    const g: Game = {
      ...game,
      players: [
        { ...game.players[0]!, alive: false, position: null },
        game.players[2]!,
        game.players[1]!,
        { id: 'dave', name: 'Dave', role: null, team: null, alive: true, position: null },
      ],
      log: [
        { at, type: 'PLAYER_DIED', phase: 'DAY', day: 1, playerId: 'carol', cause: 'VOTE' },
        { at, type: 'PLAYER_DIED', phase: 'NIGHT', day: 1, playerId: 'alice', cause: 'WEREWOLVES' },
      ],
    }
    const order = mount(PlayerList, { props: { game: g, meId: 'bob' } }).findAll('[data-player]').map((li) => li.attributes('data-player'))
    expect(order).toEqual(['bob', 'dave', 'carol', 'alice'])
  })

  it('lets the assassin kill at night a player of their place, after a confirmation', async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [
        { ...game.players[0]!, role: 'assassin', team: 'SOLO', position: 'well' },
        game.players[1]!,
        game.players[2]!,
      ],
    }
    const list = mount(PlayerList, { props: { game: night, meId: 'alice' } })
    const kill = list.find('[data-player="bob"] [data-test="assassinate"]')
    expect(kill.text()).toBe('Assassiner')
    await kill.trigger('click')
    expect(kill.text()).toBe('Confirmer ?')
    expect(list.emitted('assassinate')).toBeUndefined()
    await kill.trigger('click')
    expect(list.emitted('assassinate')).toEqual([['bob']])

    const lastNight: Game = { ...night, day: 3, secrets: { alice: { seenRoles: [], protections: [], loners: null, kills: [{ day: 2, playerId: 'carol' }] } } }
    expect(mount(PlayerList, { props: { game: lastNight, meId: 'alice' } }).find('[data-test="assassinate"]').exists()).toBe(false)
  })

  it('shows a corpse of the place, to report, and lets the witch bring the player back instead', async () => {
    const withCorpse: Game = {
      ...game,
      players: [{ ...game.players[0]!, role: 'witch', team: 'VILLAGER', position: 'well' }, game.players[1]!, game.players[2]!],
      corpses: [{ playerId: 'carol', place: 'well' }],
    }
    const list = mount(PlayerList, { props: { game: withCorpse, meId: 'alice' } })
    expect(list.find('[data-player="carol"] [data-test="corpse"]').text()).toBe('corps à well, pas encore signalé')

    const report = list.find('[data-player="carol"] [data-test="report"]')
    await report.trigger('click')
    expect(list.emitted('report')).toBeUndefined()
    await report.trigger('click')
    expect(list.emitted('report')).toEqual([['carol']])

    const revive = list.find('[data-player="carol"] [data-test="resurrect"]')
    await revive.trigger('click')
    expect(list.emitted('resurrect')).toBeUndefined()
    await revive.trigger('click')
    expect(list.emitted('resurrect')).toEqual([['carol']])

    // Not a witch: report only.
    const villager: Game = { ...withCorpse, players: [{ ...withCorpse.players[0]!, role: 'villager' }, ...withCorpse.players.slice(1)] }
    const other = mount(PlayerList, { props: { game: villager, meId: 'alice' } })
    expect(other.find('[data-test="report"]').exists()).toBe(true)
    expect(other.find('[data-test="resurrect"]').exists()).toBe(false)
  })

  it('lets the dead mayor name a living player their successor, after a confirmation', async () => {
    const succession: Game = { ...game, mayor: { playerId: 'carol', tied: [], successionEndsAt: '2026-12-27T12:00:30Z' } }
    const list = mount(PlayerList, { props: { game: succession, meId: 'carol' } })
    expect(list.findAll('[data-test="successor"]')).toHaveLength(2)
    expect(list.find('[data-player="carol"] [data-test="successor"]').exists()).toBe(false)

    const name = list.find('[data-player="bob"] [data-test="successor"]')
    expect(name.text()).toBe('Nommer maire')
    await name.trigger('click')
    expect(list.emitted('successor')).toBeUndefined()
    expect(name.text()).toBe('Confirmer ?')
    await name.trigger('click')
    expect(list.emitted('successor')).toEqual([['bob']])

    // Nobody else, nor the mayor once the succession is over.
    expect(mount(PlayerList, { props: { game: succession, meId: 'alice' } }).find('[data-test="successor"]').exists()).toBe(false)
    const over: Game = { ...game, mayor: { playerId: 'carol', tied: [], successionEndsAt: null } }
    expect(mount(PlayerList, { props: { game: over, meId: 'carol' } }).find('[data-test="successor"]').exists()).toBe(false)
  })
})
