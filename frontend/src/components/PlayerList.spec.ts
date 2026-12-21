import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PlayerList from './PlayerList.vue'
import type { Game } from '../api/types'

const game: Game = {
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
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

    expect(list.find('[data-player="alice"]').text()).toContain('Loup-garou')
    expect(list.find('[data-player="alice"]').text()).toContain('(toi)')
    expect(list.find('[data-player="bob"]').text()).toContain('Rôle inconnu')
    expect(list.find('[data-player="carol"]').text()).toContain('mort')
    expect(list.find('[data-player="alice"] img').attributes('src')).toBe('https://cdn/alice.png')
    expect(list.find('[data-player="bob"] img').exists()).toBe(false)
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

  it('shows the werewolves who marked each living player', () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [...game.players, { id: 'dave', name: 'Dave', role: 'werewolf', team: 'WEREWOLF', alive: true, position: 'barn' }],
    }
    const list = mount(PlayerList, { props: { game: night, meId: 'alice', marks: { bob: ['alice', 'dave'] } } })

    expect(list.find('[data-player="bob"] [data-test="marked"]').text()).toBe('🐺 marqué par toi, Dave')
    expect(list.find('[data-player="dave"] [data-test="marked"]').exists()).toBe(false)
  })

  it('names the killer when known', () => {
    const killed: Game = { ...game, players: [game.players[0]!, { ...game.players[2]!, killedBy: 'alice' }] }
    expect(mount(PlayerList, { props: { game: killed, meId: 'alice' } }).find('[data-player="carol"]').text()).toContain('tué par toi')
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

  it('shows who voted, and the viewer their own vote', () => {
    const voted: Game = {
      ...game,
      players: [{ ...game.players[0]!, voted: true, votedFor: 'bob' }, { ...game.players[1]!, voted: true }, game.players[2]!],
    }
    const list = mount(PlayerList, { props: { game: voted, meId: 'alice' } })

    expect(list.find('[data-player="alice"] [data-test="voted"]').exists()).toBe(true)
    expect(list.find('[data-player="bob"] [data-test="voted"]').exists()).toBe(true)
    expect(list.find('[data-player="bob"] [data-test="my-vote"]').exists()).toBe(true)
    expect(list.find('[data-player="bob"] [data-test="vote"]').exists()).toBe(false) // already their vote
  })

  it('offers no vote at night, to the dead, nor to a role without the vote', () => {
    const night: Game = { ...game, phase: 'NIGHT' }
    expect(mount(PlayerList, { props: { game: night, meId: 'alice' } }).find('[data-test="vote"]').exists()).toBe(false)
    expect(mount(PlayerList, { props: { game, meId: 'carol' } }).find('[data-test="vote"]').exists()).toBe(false)
    const idiot: Game = { ...game, players: [{ ...game.players[0]!, role: 'idiot', team: 'VILLAGER' }, game.players[1]!] }
    expect(mount(PlayerList, { props: { game: idiot, meId: 'alice' } }).find('[data-test="vote"]').exists()).toBe(false)
  })

  it('says a player was eliminated by the village', () => {
    const eliminated: Game = { ...game, players: [game.players[0]!, { ...game.players[2]!, deathCause: 'VOTE' }] }
    expect(mount(PlayerList, { props: { game: eliminated, meId: 'alice' } }).find('[data-player="carol"]').text())
      .toContain('éliminé par le village')
  })

  it('says a player was devoured by the werewolves', () => {
    const devoured: Game = { ...game, players: [game.players[0]!, { ...game.players[2]!, deathCause: 'WEREWOLVES' }] }
    expect(mount(PlayerList, { props: { game: devoured, meId: 'alice' } }).find('[data-player="carol"]').text())
      .toContain('dévoré pendant la nuit')
  })
})
