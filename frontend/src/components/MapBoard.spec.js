import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import MapBoard from './MapBoard.vue'

const map = {
  name: 'hamlet',
  nodes: [
    { name: 'well', capacity: 4 },
    { name: 'barn', capacity: 2 },
    { name: 'chapel', capacity: 2 },
  ],
  edges: [['well', 'barn'], ['well', 'chapel']],
}
const game = {
  status: 'RUNNING',
  players: [
    { id: 'alice', name: 'Alice', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', team: null, alive: true, position: 'chapel' },
  ],
}

const mountBoard = (props = {}) => mount(MapBoard, { props: { map, game, meId: 'alice', ...props } })

describe('MapBoard', () => {
  it('draws every place, path and living player', () => {
    const board = mountBoard()

    expect(board.findAll('[data-place]').map((g) => g.attributes('data-place'))).toEqual(['well', 'barn', 'chapel'])
    expect(board.findAll('line')).toHaveLength(2)
    expect(board.text()).toContain('AL')
    expect(board.text()).toContain('BO')
    expect(board.find('[data-place="barn"]').text()).toContain('1/2')
  })

  it('asks to move to a linked place', async () => {
    const board = mountBoard()

    await board.find('[data-place="well"]').trigger('click')

    expect(board.emitted('move')).toEqual([['well']])
  })

  it('does not move to a place that is not linked, nor during the cooldown', async () => {
    const board = mountBoard()
    await board.find('[data-place="chapel"]').trigger('click')
    expect(board.emitted('move')).toBeUndefined()

    const waiting = mountBoard({ cooldownLeft: 3000 })
    await waiting.find('[data-place="well"]').trigger('click')
    expect(waiting.emitted('move')).toBeUndefined()
  })

  it('shows the Discord avatar of a player, and the initials when there is none or it fails to load', async () => {
    const withAvatar = {
      ...game,
      players: [{ ...game.players[0], avatarUrl: 'https://cdn.discordapp.com/avatars/alice/a.png' }, game.players[1]],
    }
    const board = mountBoard({ game: withAvatar })

    const image = board.find('[data-token="alice"] image')
    expect(image.attributes('href')).toBe('https://cdn.discordapp.com/avatars/alice/a.png')
    expect(board.find('[data-token="alice"]').text()).not.toContain('AL')
    expect(board.find('[data-token="bob"] image').exists()).toBe(false)
    expect(board.find('[data-token="bob"]').text()).toContain('BO')

    await image.trigger('error')
    expect(board.find('[data-token="alice"] image').exists()).toBe(false)
    expect(board.find('[data-token="alice"]').text()).toContain('AL')
  })
})
