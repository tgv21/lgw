import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import LobbiesView from './LobbiesView.vue'
import { api } from '../api/lgw'
import { openEventStream, type ServerEvent } from '../api/events'
import { session } from '../auth/session'
import type { Lobby } from '../api/types'

vi.mock('../api/lgw', () => ({
  api: {
    lobbies: vi.fn(),
    lobbiesEvents: () => '/api/lobbies/events',
    maps: vi.fn(),
    createLobby: vi.fn(),
    joinLobby: vi.fn(),
    game: vi.fn(),
  },
}))

// The list arrives through its stream: pushList sends a new one.
vi.mock('../api/events', () => ({ openEventStream: vi.fn() }))
let pushToStream: ((event: ServerEvent) => void) | null = null
const pushList = (lobbies: Lobby[]) => pushToStream!({ event: 'update', data: JSON.stringify(lobbies) })

const lobby = (id: string, overrides: Partial<Lobby> = {}): Lobby => ({
  id,
  status: 'WAITING',
  hostId: 'alice',
  map: 'hamlet',
  roles: { villager: 1, werewolf: 1 },
  customRoles: false,
  compositionVisible: true,
  phaseDurationSeconds: 120,
  moveCooldownSeconds: 20,
  members: [{ id: 'alice', name: 'Alice', avatarUrl: null }],
  problems: [],
  gameId: null,
  createdAt: '2026-12-21T12:00:00Z',
  ...overrides,
})

async function mountView() {
  session.user = { id: 'carol', username: 'carol', displayName: 'Carol', avatarUrl: null }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'lobbies', component: LobbiesView },
      { path: '/lobbies/:id', name: 'lobby', component: { template: '<div />' } },
      { path: '/games/:id', name: 'game', component: { template: '<div />' } },
    ],
  })
  router.push('/')
  await router.isReady()
  const view = mount(LobbiesView, { global: { plugins: [router] } })
  await flushPromises()
  return view
}

describe('LobbiesView', () => {
  beforeEach(() => {
    vi.mocked(api.maps).mockResolvedValue([{ name: 'hamlet', description: 'A few houses', playerCounts: [2, 3, 4] }])
    vi.mocked(openEventStream).mockImplementation(async (_path, onEvent, signal) => {
      pushToStream = onEvent
      onEvent({ event: 'update', data: JSON.stringify([lobby('l1')]) })
      await new Promise<void>((resolve) => signal.addEventListener('abort', () => resolve()))
    })
  })

  afterEach(() => {
    vi.clearAllMocks()
    session.user = null
  })

  it('follows the open lobbies as they are pushed, without requests', async () => {
    const view = await mountView()
    expect(view.find('[data-lobby="l1"]').text()).toContain('Salon de Alice')
    expect(openEventStream).toHaveBeenCalledWith('/api/lobbies/events', expect.any(Function), expect.any(AbortSignal))

    pushList([lobby('l2', { hostId: 'bob', members: [{ id: 'bob', name: 'Bob' }] }), lobby('l1')])
    await flushPromises()
    expect(view.findAll('[data-lobby]').map((l) => l.attributes('data-lobby'))).toEqual(['l2', 'l1'])

    pushList([]) // both gone
    await flushPromises()
    expect(view.text()).toContain('Aucun salon ouvert')
    expect(api.lobbies).not.toHaveBeenCalled()
  })

  it('hides the games running without the player', async () => {
    const view = await mountView()

    pushList([lobby('l1', { status: 'STARTED', gameId: 'g1' })])
    await flushPromises()

    expect(view.find('[data-lobby="l1"]').exists()).toBe(false)
  })

  it('warns a player still alive in a game, and asks to confirm before joining another lobby', async () => {
    vi.mocked(api.game).mockResolvedValue({
      id: 'g1',
      status: 'RUNNING',
      map: 'hamlet',
      phase: 'DAY',
      day: 1,
      phaseDurationSeconds: 60,
      players: [{ id: 'carol', name: 'Carol', role: 'villager', team: 'VILLAGER', alive: true, position: 'well' }],
    })
    vi.mocked(api.joinLobby).mockResolvedValue(lobby('l2'))
    const view = await mountView()
    pushList([
      lobby('l1', { status: 'STARTED', gameId: 'g1', members: [{ id: 'carol', name: 'Carol' }] }),
      lobby('l2', { hostId: 'bob', members: [{ id: 'bob', name: 'Bob' }] }),
    ])
    await flushPromises()

    expect(view.find('[data-test="running-game"]').text()).toContain('Tu joues encore une partie')
    const join = view.find('[data-lobby="l2"] button')
    await join.trigger('click')
    expect(api.joinLobby).not.toHaveBeenCalled()
    expect(join.text()).toBe('Quitter ma partie et rejoindre')

    await join.trigger('click')
    await flushPromises()
    expect(api.joinLobby).toHaveBeenCalledWith('l2')
  })

  it('does not warn a player who is dead in their game', async () => {
    vi.mocked(api.game).mockResolvedValue({
      id: 'g1',
      status: 'RUNNING',
      map: 'hamlet',
      phase: 'DAY',
      day: 1,
      phaseDurationSeconds: 60,
      players: [{ id: 'carol', name: 'Carol', role: 'villager', team: 'VILLAGER', alive: false, position: null }],
    })
    const view = await mountView()
    pushList([lobby('l1', { status: 'STARTED', gameId: 'g1', members: [{ id: 'carol', name: 'Carol' }] })])
    await flushPromises()

    expect(view.find('[data-test="running-game"]').exists()).toBe(false)
  })
})
