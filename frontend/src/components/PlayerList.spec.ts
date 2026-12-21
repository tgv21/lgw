import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PlayerList from './PlayerList.vue'
import type { Game } from '../api/types'

const game: Game = {
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  players: [
    { id: 'alice', name: 'Alice', avatarUrl: 'https://cdn/alice.png', team: 'WEREWOLF', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', team: null, alive: true, position: 'well' },
    { id: 'carol', name: 'Carol', team: null, alive: false, position: null },
  ],
}

describe('PlayerList', () => {
  it('shows the known teams and the dead', () => {
    const list = mount(PlayerList, { props: { game, meId: 'alice' } })

    expect(list.find('[data-player="alice"]').text()).toContain('Loup-garou')
    expect(list.find('[data-player="alice"]').text()).toContain('(toi)')
    expect(list.find('[data-player="bob"]').text()).toContain('Rôle inconnu')
    expect(list.find('[data-player="carol"]').text()).toContain('mort')
    expect(list.find('[data-player="alice"] img').attributes('src')).toBe('https://cdn/alice.png')
    expect(list.find('[data-player="bob"] img').exists()).toBe(false)
  })

  it('kills after a confirmation, only living others', async () => {
    const list = mount(PlayerList, { props: { game, meId: 'alice' } })
    expect(list.find('[data-player="alice"] button').exists()).toBe(false)
    expect(list.find('[data-player="carol"] button').exists()).toBe(false)

    const kill = list.find('[data-player="bob"] button')
    await kill.trigger('click')
    expect(kill.text()).toBe('Confirmer ?')
    expect(list.emitted('kill')).toBeUndefined()

    await kill.trigger('click')
    expect(list.emitted('kill')).toEqual([['bob']])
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
