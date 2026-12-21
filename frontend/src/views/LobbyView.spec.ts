import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import LobbyView from './LobbyView.vue'
import { api } from '../api/lgw'
import { session } from '../auth/session'
import type { Lobby } from '../api/types'
import { openEventStream, type ServerEvent } from '../api/events'

vi.mock('../api/lgw', () => ({
  api: {
    lobby: vi.fn(),
    lobbyEvents: (id: string) => `/api/lobbies/${id}/events`,
    maps: vi.fn(),
    roles: vi.fn(),
    joinLobby: vi.fn(),
    leaveLobby: vi.fn(),
    startLobby: vi.fn(),
    updateLobby: vi.fn(),
  },
}))

// The lobby arrives through its stream: at once (what api.lobby answers), then with pushLobby.
vi.mock('../api/events', () => ({ openEventStream: vi.fn() }))
let pushToStream: ((event: ServerEvent) => void) | null = null
const pushLobby = (value: Lobby) => pushToStream!({ event: 'update', data: JSON.stringify(value) })

const lobby = (overrides: Partial<Lobby> = {}): Lobby => ({
  id: 'l1',
  status: 'WAITING',
  hostId: 'alice',
  map: 'hamlet',
  roles: { villager: 1, werewolf: 1 },
  customRoles: false,
  phaseDurationSeconds: 120,
  members: [
    { id: 'alice', name: 'Alice', avatarUrl: null },
    { id: 'bob', name: 'Bob', avatarUrl: null },
  ],
  problems: [],
  gameId: null,
  createdAt: '2026-12-20T12:00:00Z',
  ...overrides,
})

async function mountAs(userId: string) {
  session.user = { id: userId, username: userId, displayName: userId, avatarUrl: null }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'lobbies', component: { template: '<div />' } },
      { path: '/lobbies/:id', name: 'lobby', component: LobbyView, props: true },
      { path: '/games/:id', name: 'game', component: { template: '<div>game</div>' } },
    ],
  })
  router.push('/lobbies/l1')
  await router.isReady()
  const view = mount(LobbyView, { props: { id: 'l1' }, global: { plugins: [router] } })
  await flushPromises()
  return { view, router }
}

describe('LobbyView', () => {
  beforeEach(() => {
    vi.mocked(openEventStream).mockImplementation(async (_path, onEvent, signal) => {
      pushToStream = onEvent
      onEvent({ event: 'update', data: JSON.stringify(await api.lobby('l1')) })
      await new Promise<void>((resolve) => signal.addEventListener('abort', () => resolve()))
    })
    vi.mocked(api.maps).mockResolvedValue([{ name: 'hamlet', description: 'A few houses', playerCounts: [2, 3, 4] }])
    vi.mocked(api.roles).mockResolvedValue([
      { name: 'villager', baseTeam: 'VILLAGER', abilities: [] },
      { name: 'werewolf', baseTeam: 'WEREWOLF', abilities: [{ name: 'NIGHT_KILL', description: 'kill', limit: '1 per phase' }] },
    ])
  })

  afterEach(() => {
    vi.clearAllMocks()
    session.user = null
  })

  it('lets the host start a ready lobby, then goes to the game', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.startLobby).mockResolvedValue(lobby({ status: 'STARTED', gameId: 'g1' }))
    const { view, router } = await mountAs('alice')

    const start = view.findAll('button').find((b) => b.text() === 'Lancer la partie')!
    expect(start.attributes('disabled')).toBeUndefined()
    await start.trigger('click')
    await flushPromises()

    expect(api.startLobby).toHaveBeenCalledWith('l1')
    expect(router.currentRoute.value.fullPath).toBe('/games/g1')
  })

  it('shows the problems and keeps the start disabled', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ problems: ['the map hamlet is for 2 to 4 players, there is 1 player'] }))
    const { view } = await mountAs('alice')

    expect(view.text()).toContain('the map hamlet is for 2 to 4 players')
    const start = view.findAll('button').find((b) => b.text() === 'Lancer la partie')!
    expect(start.attributes('disabled')).toBeDefined()
  })

  it('offers to join to a player outside the lobby, and no start', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.joinLobby).mockResolvedValue(lobby({ members: [...lobby().members, { id: 'carol', name: 'Carol' }] }))
    const { view } = await mountAs('carol')

    expect(view.findAll('button').some((b) => b.text() === 'Lancer la partie')).toBe(false)
    await view.findAll('button').find((b) => b.text() === 'Rejoindre')!.trigger('click')
    await flushPromises()

    expect(api.joinLobby).toHaveBeenCalledWith('l1')
    expect(view.text()).toContain('Carol')
  })

  it('says a closed lobby is over, without join nor start', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ status: 'CLOSED', gameId: 'g1' }))
    const { view } = await mountAs('carol')

    expect(view.text()).toContain('La partie est terminée')
    expect(view.text()).toContain('Voir le résultat')
    expect(view.findAll('button').some((b) => ['Rejoindre', 'Lancer la partie'].includes(b.text()))).toBe(false)
  })

  it('lets the host choose the roles', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ customRoles: true }))
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ customRoles: true, roles: { villager: 2, werewolf: 1 } }))
    const { view } = await mountAs('alice')

    expect(view.text()).toContain('Loups-garous')
    await view.find('button[aria-label="Un Villageois de plus"]').trigger('click')
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', { map: 'hamlet', roles: { villager: 2, werewolf: 1 }, phaseDurationSeconds: 120 })
    expect(view.find('[data-role="villager"]').text()).toBe('2')
  })

  it('lets the host choose the length of a day and of a night', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ phaseDurationSeconds: 90 }))
    const { view } = await mountAs('alice')
    expect(view.find('[data-test="phase-duration"]').text()).toContain('2 min')

    await view.find('#lobby-phase').setValue('90')
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', { map: 'hamlet', roles: null, phaseDurationSeconds: 90 })
    expect(view.find('[data-test="phase-duration"]').text()).toContain('1 min 30 s')
  })

  it('follows the lobby as it is pushed', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')

    pushLobby(lobby({ members: [...lobby().members, { id: 'carol', name: 'Carol' }] }))
    await flushPromises()

    expect(view.text()).toContain('Carol')
    expect(openEventStream).toHaveBeenCalledWith('/api/lobbies/l1/events', expect.any(Function), expect.any(AbortSignal))
  })

  it('keeps the duration being typed while the lobby refreshes', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-phase')
    const field = input.element as HTMLInputElement

    await input.trigger('focus')
    field.value = '4'
    await input.trigger('input')
    pushLobby(lobby({ members: [...lobby().members, { id: 'carol', name: 'Carol' }] }))
    await flushPromises()

    expect(view.text()).toContain('Carol') // the view did refresh
    expect(field.value).toBe('4')
    expect(api.updateLobby).not.toHaveBeenCalled()
  })
})
