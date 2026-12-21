import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import MapBoard from './MapBoard.vue'
import type { Game, GameMap } from '../api/types'

const map: GameMap = {
  name: 'hamlet',
  description: '',
  playerCounts: [2, 3],
  nodes: [
    { name: 'well', capacity: 4 },
    { name: 'barn', capacity: 2 },
    { name: 'chapel', capacity: 2 },
  ],
  edges: [['well', 'barn'], ['well', 'chapel']],
}
const game: Game = {
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', role: 'villager', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: 'chapel' },
  ],
}

const mountBoard = (props: Partial<{ game: Game; cooldownLeft: number }> = {}) => mount(MapBoard, { props: { map, game, meId: 'alice', ...props } })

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

  it("shows a player's name when the mouse is on their token", async () => {
    const board = mountBoard()
    expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)

    await board.find('[data-token="bob"]').trigger('mouseenter')
    expect(board.find('[data-test="token-tooltip"]').text()).toBe('Bob')

    await board.find('[data-token="bob"]').trigger('mouseleave')
    expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)

    await board.find('[data-token="alice"]').trigger('mouseenter')
    expect(board.find('[data-test="token-tooltip"]').text()).toBe('Alice (toi)')
  })

  it('only counts the players of the own place while the game runs', () => {
    // As the backend sends it to alice: bob is not on her place, his position is hidden.
    const seenByAlice: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: null }] }
    const board = mountBoard({ game: seenByAlice })

    expect(board.find('[data-token="bob"]').exists()).toBe(false)
    expect(board.find('[data-place="barn"]').text()).toContain('1/2')
    expect(board.find('[data-place="chapel"]').text()).toContain('?/2')
  })
})
