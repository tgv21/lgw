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

  it('lets a werewolf devour at night a player on the same place, after a confirmation', async () => {
    const night: Game = { ...game, phase: 'NIGHT', players: [{ ...game.players[0]!, position: 'well' }, game.players[1]!, game.players[2]!] }
    const list = mount(PlayerList, { props: { game: night, meId: 'alice' } })
    expect(list.find('[data-player="alice"] button').exists()).toBe(false)
    expect(list.find('[data-player="carol"] button').exists()).toBe(false)

    const devour = list.find('[data-player="bob"] button')
    expect(devour.text()).toBe('Dévorer')
    await devour.trigger('click')
    expect(devour.text()).toBe('Confirmer ?')
    expect(list.emitted('devour')).toBeUndefined()

    await devour.trigger('click')
    expect(list.emitted('devour')).toEqual([['bob']])
  })

  it('offers no devouring by day, elsewhere, or once done tonight', () => {
    expect(mount(PlayerList, { props: { game, meId: 'alice' } }).find('button').exists()).toBe(false) // day, elsewhere
    const night: Game = { ...game, phase: 'NIGHT' }
    expect(mount(PlayerList, { props: { game: night, meId: 'alice' } }).find('button').exists()).toBe(false) // barn ≠ well
    const together: Game = { ...night, players: [{ ...game.players[0]!, position: 'well' }, game.players[1]!] }
    expect(mount(PlayerList, { props: { game: together, meId: 'alice', usedTonight: true } }).find('button').exists()).toBe(false)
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
})
