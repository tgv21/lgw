import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import LobbyView from './LobbyView.vue'
import { api } from '../api/lgw'
import { ApiError } from '../api/client'
import { session } from '../auth/session'
import type { Lobby } from '../api/types'
import { openEventStream, type ServerEvent } from '../api/events'
import { toasts } from '../composables/useToast'
import { defineComponent, h } from 'vue'
import { RouterView } from 'vue-router'

vi.mock('../api/lgw', () => ({
  api: {
    lobby: vi.fn(),
    lobbyEvents: (id: string) => `/api/lobbies/${id}/events`,
    maps: vi.fn(),
    roles: vi.fn(),
    joinLobby: vi.fn(),
    leaveLobby: vi.fn(),
    transferHost: vi.fn(),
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
  moveCooldownSeconds: 20,
  compositionVisible: true,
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
      { name: 'werewolf', baseTeam: 'WEREWOLF', abilities: [{ name: 'MARK', description: 'mark', limit: 'unlimited' }] },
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

    expect(view.text()).toContain('Loups-Garous Simples')
    await view.find('button[aria-label="Un Simple Villageois de plus"]').trigger('click')
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', { map: 'hamlet', roles: { villager: 2, werewolf: 1 }, phaseDurationSeconds: 120, moveCooldownSeconds: 20, compositionVisible: true, teamsVisible: false, randomTeams: null, balancedRoles: false, randomCouple: false, chattySeer: false })
    expect(view.find('[data-role="villager"]').text()).toBe('2')
  })

  it('shows the choices at once, and saves one at a time, the last one at the end', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ customRoles: true }))
    const answers: ((value: Lobby) => void)[] = []
    vi.mocked(api.updateLobby).mockImplementation(() => new Promise((resolve) => answers.push(resolve)))
    const { view } = await mountAs('alice')
    const more = view.find('button[aria-label="Un Simple Villageois de plus"]')
    const count = () => view.find('[data-role="villager"]').text()

    await more.trigger('click')
    expect(count()).toBe('2') // before any answer
    expect(more.attributes('disabled')).toBeUndefined()
    await more.trigger('click')
    await more.trigger('click')
    expect(count()).toBe('4')
    expect(api.updateLobby).toHaveBeenCalledTimes(1)

    answers[0]!(lobby({ customRoles: true, roles: { villager: 2, werewolf: 1 } }))
    await flushPromises()
    expect(count()).toBe('4') // the older answer does not show
    expect(api.updateLobby).toHaveBeenCalledTimes(2)
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ roles: { villager: 4, werewolf: 1 } }))

    answers[1]!(lobby({ customRoles: true, roles: { villager: 4, werewolf: 1 } }))
    await flushPromises()
    expect(count()).toBe('4')
    expect(api.updateLobby).toHaveBeenCalledTimes(2)
  })

  it('goes back to the saved settings when the backend refuses, and does not start with others', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ customRoles: true }))
    let refuse: (error: Error) => void = () => {}
    vi.mocked(api.updateLobby).mockImplementation(() => new Promise((_, reject) => (refuse = reject)))
    const { view } = await mountAs('alice')

    await view.find('button[aria-label="Un Simple Villageois de plus"]').trigger('click')
    await view.findAll('button').find((b) => b.text() === 'Lancer la partie')!.trigger('click')
    refuse(new ApiError(409, 'Conflict', 'no'))
    await flushPromises()

    expect(view.find('[data-role="villager"]').text()).toBe('1')
    expect(api.startLobby).not.toHaveBeenCalled()
  })

  it('lets the host choose the length of a day and of a night', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ phaseDurationSeconds: 90 }))
    const { view } = await mountAs('alice')
    expect(view.find('[data-test="phase-duration"]').text()).toContain('2 min')

    await view.find('#lobby-phase').setValue('90')
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', { map: 'hamlet', roles: null, phaseDurationSeconds: 90, moveCooldownSeconds: 20, compositionVisible: true, teamsVisible: false, randomTeams: null, balancedRoles: false, randomCouple: false, chattySeer: false })
    expect(view.find('[data-test="phase-duration"]').text()).toContain('1 min 30 s')
  })

  it('refuses a day or a night shorter than a minute', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-phase')

    await input.setValue('30')
    await flushPromises()

    expect(api.updateLobby).not.toHaveBeenCalled()
    expect((input.element as HTMLInputElement).value).toBe('120')
    expect(input.attributes('min')).toBe('60')
    expect(view.find('[data-test="phase-notice"]').text()).toBe(
      "30 s, c'est trop court : un jour et une nuit durent au moins 1 min. La durée reste à 2 min.",
    )
  })

  it('puts the saved duration back when the server refuses the typed one', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockRejectedValue(
      new ApiError(400, 'Invalid request', 'phaseDurationSeconds must be at least 60 seconds', {
        phaseDurationSeconds: 'must be at least 60 seconds',
      }),
    )
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-phase')

    await input.setValue('90')
    await flushPromises()

    expect((input.element as HTMLInputElement).value).toBe('120')
    expect(view.find('[data-test="phase-notice"]').text()).toContain('La durée reste à 2 min.')
  })

  it('does not send back a saved duration shorter than a minute with other settings', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ phaseDurationSeconds: 30 }))
    vi.mocked(api.updateLobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')

    await view.find('#lobby-composition').setValue(true)
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', expect.objectContaining({ phaseDurationSeconds: null, moveCooldownSeconds: null }))
  })

  it('lets the host choose the wait between two moves, from a second to a phase', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockImplementation(async (_id, settings) => lobby({ moveCooldownSeconds: settings.moveCooldownSeconds! }))
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-cooldown')
    expect((input.element as HTMLInputElement).value).toBe('20')
    expect(input.attributes('min')).toBe('1')
    expect(input.attributes('max')).toBe('120')

    for (const [seconds, text] of [['1', '1 s'], ['120', '2 min']] as const) {
      await input.setValue(seconds)
      await flushPromises()
      expect(api.updateLobby).toHaveBeenLastCalledWith('l1', { map: 'hamlet', roles: null, phaseDurationSeconds: 120, moveCooldownSeconds: Number(seconds), compositionVisible: true, teamsVisible: false, randomTeams: null, balancedRoles: false, randomCouple: false, chattySeer: false })
      expect(view.find('[data-test="move-cooldown"]').text()).toContain(`attend ${text} avant`)
    }
  })

  it('refuses a wait out of bounds and says why', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-cooldown')

    for (const [typed, reason] of [['0', "0 s, c'est trop court"], ['121', "2 min 1 s, c'est trop long"], ['', 'Durée invalide']] as const) {
      await input.setValue(typed)
      await flushPromises()
      expect((input.element as HTMLInputElement).value).toBe('20')
      expect(view.find('[data-test="cooldown-notice"]').text()).toBe(
        `${reason} : l'attente va de 1 s à 2 min, la durée d'un jour ou d'une nuit. Elle reste à 20 s.`,
      )
    }
    expect(api.updateLobby).not.toHaveBeenCalled()
  })

  it('puts the saved wait back when the server refuses the typed one', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockRejectedValue(
      new ApiError(400, 'Invalid request', 'moveCooldownSeconds must be at most 60 seconds', { moveCooldownSeconds: 'must be at most 60 seconds' }),
    )
    const { view } = await mountAs('alice')
    const input = view.find('#lobby-cooldown')

    await input.setValue('90')
    await flushPromises()

    expect((input.element as HTMLInputElement).value).toBe('20')
    expect(view.find('[data-test="cooldown-notice"]').text()).toContain('Elle reste à 20 s.')
  })

  it('shortens the wait with the phase when it would become longer than it', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ moveCooldownSeconds: 100 }))
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ phaseDurationSeconds: 60, moveCooldownSeconds: 60 }))
    const { view } = await mountAs('alice')

    await view.find('#lobby-phase').setValue('60')
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', expect.objectContaining({ phaseDurationSeconds: 60, moveCooldownSeconds: 60 }))
    expect((view.find('#lobby-cooldown').element as HTMLInputElement).value).toBe('60')
    expect(view.find('[data-test="cooldown-notice"]').text()).toContain('ramenée à 1 min')
  })

  it('shows the wait to the other members without letting them change it', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ moveCooldownSeconds: 45 }))
    const { view } = await mountAs('bob')

    expect(view.find('[data-test="move-cooldown"]').text()).toContain('45 s')
    expect(view.find('#lobby-cooldown').exists()).toBe(false)
  })

  it('lets the host hide the composition', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ compositionVisible: false }))
    const { view } = await mountAs('alice')
    expect(view.find('[data-test="composition"]').text()).toContain('chacun voit')

    expect(view.text()).toContain('Cacher la composition')
    await view.find('#lobby-composition').setValue(true)
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', { map: 'hamlet', roles: null, phaseDurationSeconds: 120, moveCooldownSeconds: 20, compositionVisible: false, teamsVisible: false, randomTeams: null, balancedRoles: false, randomCouple: false, chattySeer: false })
    expect(view.find('[data-test="composition"]').text()).toContain('les autres joueurs ne la voient pas')
    expect(view.find('[data-role="werewolf"]').exists()).toBe(true) // the host still sees it
  })

  it('does not show a hidden composition to the other members', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ compositionVisible: false, roles: null }))
    const { view } = await mountAs('bob')

    expect(view.find('[data-test="composition-hidden"]').exists()).toBe(true)
    expect(view.find('[data-role]').exists()).toBe(false)
    expect(view.text()).not.toContain('Répartition automatique')
    expect(view.find('[data-test="composition"]').text()).toContain('resteront cachés')
  })

  it('lets the host show only the size of the teams of a hidden composition', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ compositionVisible: false }))
    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ compositionVisible: false, teamsVisible: true }))
    const { view } = await mountAs('alice')

    await view.find('#lobby-teams').setValue(true)
    await flushPromises()

    expect(api.updateLobby).toHaveBeenCalledWith('l1', expect.objectContaining({ compositionVisible: false, teamsVisible: true }))
    expect(view.find('[data-test="composition"]').text()).toContain('chaque camp')
  })

  it('offers the size of the teams only when the composition is hidden', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')
    expect(view.find('#lobby-teams').exists()).toBe(false)
  })

  it('shows the size of the teams to the others, without the roles', async () => {
    vi.mocked(api.lobby).mockResolvedValue(
      lobby({ compositionVisible: false, roles: null, teamsVisible: true, teams: { VILLAGER: 3, WEREWOLF: 1 } }),
    )
    const { view } = await mountAs('bob')

    expect(view.findAll('[data-test="teams"] li').map((li) => li.text())).toEqual(['3 Villageois', '1 Loups-Garous', '0 Solo'])
    expect(view.find('[data-role]').exists()).toBe(false)
  })

  it('lets the host leave the roles to chance, choosing only the size of each side', async () => {
    const drawn = { roles: null, compositionVisible: false, teamsVisible: true, randomRoles: true }
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockImplementation(async (_id, settings) => lobby({ ...drawn, teams: settings.randomTeams }))
    const { view } = await mountAs('alice')

    await view.find('#lobby-roles').setValue('random')
    await flushPromises()
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ roles: null, randomTeams: { VILLAGER: 1, WEREWOLF: 1, SOLO: 0 } }))
    // The host does not see the roles either, and has nothing to hide.
    expect(view.find('[data-role]').exists()).toBe(false)
    expect(view.find('#lobby-composition').exists()).toBe(false)
    expect(view.find('[data-test="teams-total"]').text()).toBe('Total : 2 pour 2 joueurs.')

    await view.find('[aria-label="Solo : un de plus"]').trigger('click')
    expect(view.find('[data-team-count="SOLO"]').text()).toBe('1')
    expect(view.find('[data-test="teams-total"]').text()).toBe('Total : 3 pour 2 joueurs.')
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ randomTeams: { VILLAGER: 1, WEREWOLF: 1, SOLO: 1 } }))
    await flushPromises()

    vi.mocked(api.updateLobby).mockResolvedValue(lobby({ customRoles: true }))
    await view.find('#lobby-roles').setValue('custom')
    await flushPromises()
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ roles: { villager: 1, werewolf: 1 }, randomTeams: null, compositionVisible: true }))
    expect(view.find('[data-role="villager"]').exists()).toBe(true)
  })

  it('lets the host have a balanced composition drawn, hidden from them too if they want', async () => {
    const drawn = { roles: null, teams: null, balancedRoles: true }
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.updateLobby).mockImplementation(async (_id, settings) => lobby({ ...drawn, compositionVisible: settings.compositionVisible! }))
    const { view } = await mountAs('alice')

    await view.find('#lobby-roles').setValue('balanced')
    await flushPromises()
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ roles: null, randomTeams: null, balancedRoles: true, compositionVisible: true }))
    expect(view.find('[data-test="balanced-roles"]').text()).toContain('Tout le monde la découvrira')
    expect(view.find('[data-role]').exists()).toBe(false)

    await view.find('#lobby-composition').setValue(true)
    await flushPromises()
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ balancedRoles: true, compositionVisible: false }))
    expect(view.find('[data-test="balanced-roles"]').text()).toContain("pas même l'hôte")
    expect(view.find('[data-test="composition"]').text()).toBe('Les rôles encore en jeu resteront cachés pendant la partie.')

    // Choosing the roles again starts from the automatic ones.
    await view.find('#lobby-roles').setValue('custom')
    await flushPromises()
    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ roles: { villager: 1, werewolf: 1 }, balancedRoles: false }))
  })

  it('lets the host have a random couple, which takes the cupid away', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby({ customRoles: true, roles: { villager: 1, werewolf: 1, cupid: 1 } }))
    vi.mocked(api.updateLobby).mockImplementation(async (_id, settings) => lobby({ customRoles: true, roles: settings.roles, randomCouple: true }))
    const { view } = await mountAs('alice')
    expect(view.find('[data-test="random-couple"]').exists()).toBe(false)

    await view.find('#lobby-couple').setValue(true)
    await flushPromises()

    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ randomCouple: true, roles: { villager: 1, werewolf: 1 } }))
    expect(view.find('[data-test="random-couple"]').text()).toContain('amoureux dès le début')
  })

  it('has a single seer, that the host may make chatty', async () => {
    vi.mocked(api.roles).mockResolvedValue(
      ['villager', 'seer', 'chatty_seer', 'werewolf'].map((name) => ({ name, baseTeam: name === 'werewolf' ? 'WEREWOLF' : 'VILLAGER', abilities: [] })),
    )
    vi.mocked(api.lobby).mockResolvedValue(lobby({ customRoles: true, roles: { seer: 1, werewolf: 1 } }))
    vi.mocked(api.updateLobby).mockImplementation(async (_id, settings) => lobby({ customRoles: true, roles: settings.roles, chattySeer: true }))
    const { view } = await mountAs('alice')
    expect(view.find('[data-role="seer"]').text()).toBe('1')
    expect(view.find('[data-role="chatty_seer"]').exists()).toBe(false)
    expect(view.find('[data-test="chatty-seer"]').exists()).toBe(false)

    await view.find('#lobby-chatty-seer').setValue(true)
    await flushPromises()

    expect(api.updateLobby).toHaveBeenLastCalledWith('l1', expect.objectContaining({ chattySeer: true, roles: { seer: 1, werewolf: 1 } }))
    expect(view.find('[data-test="chatty-seer"]').text()).toContain('elle sera bavarde')
  })

  it('shows the size of the sides of drawn roles to the others, without the buttons', async () => {
    vi.mocked(api.lobby).mockResolvedValue(
      lobby({ roles: null, compositionVisible: false, teamsVisible: true, randomRoles: true, teams: { VILLAGER: 1, WEREWOLF: 1, SOLO: 0 } }),
    )
    const { view } = await mountAs('bob')

    expect(view.find('[data-team-count="WEREWOLF"]').text()).toBe('1')
    expect(view.find('[data-test="random-roles"] button').exists()).toBe(false)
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

  it('lets the host hand the lobby over to another member, after a confirmation', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    vi.mocked(api.transferHost).mockResolvedValue(lobby({ hostId: 'bob' }))
    const { view } = await mountAs('alice')
    const handOver = view.findAll('[data-test="hand-over"]')
    expect(handOver).toHaveLength(1) // to bob, not to themselves

    await handOver[0]!.trigger('click')
    expect(handOver[0]!.text()).toBe('Confirmer ?')
    expect(api.transferHost).not.toHaveBeenCalled()
    await handOver[0]!.trigger('click')
    await flushPromises()

    expect(api.transferHost).toHaveBeenCalledWith('l1', 'bob')
    expect(view.findAll('[data-test="hand-over"]')).toHaveLength(0) // no longer the host
  })

  it('shows live who is in voice, once the backend knows', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('alice')
    expect(view.find('[data-test="voice"]').exists()).toBe(false)

    pushLobby(lobby({ inVoice: ['bob'] }))
    await flushPromises()
    expect(view.findAll('[data-test="voice"]').map((b) => b.attributes('aria-label'))).toEqual(['Pas en vocal', 'En vocal'])
  })

  it('offers no hand-over to the other members', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    const { view } = await mountAs('bob')

    expect(view.findAll('[data-test="hand-over"]')).toHaveLength(0)
  })

  it('tells a member they became the host', async () => {
    vi.mocked(api.lobby).mockResolvedValue(lobby())
    toasts.splice(0)
    await mountAs('bob')

    pushLobby(lobby({ hostId: 'bob', members: [lobby().members[1]!] }))
    await flushPromises()

    expect(toasts.map((t) => t.message)).toContainEqual(expect.stringContaining("Tu es maintenant l'hôte"))
  })

  describe('leaving the page', () => {
    // The lobby as the router shows it, so that its leave guard runs.
    async function openAs(userId: string) {
      session.user = { id: userId, username: userId, displayName: userId, avatarUrl: null }
      const router = createRouter({
        history: createMemoryHistory(),
        routes: [
          { path: '/', name: 'lobbies', component: { template: '<div>lobbies</div>' } },
          { path: '/lobbies/:id', name: 'lobby', component: LobbyView, props: true },
          { path: '/games/:id', name: 'game', component: { template: '<div>game</div>' } },
        ],
      })
      router.push('/lobbies/l1')
      await router.isReady()
      const app = mount(defineComponent({ render: () => h(RouterView) }), { global: { plugins: [router] } })
      await flushPromises()
      return { app, router }
    }

    it('leaves the lobby', async () => {
      vi.mocked(api.lobby).mockResolvedValue(lobby())
      vi.mocked(api.leaveLobby).mockResolvedValue(null)
      const { router } = await openAs('bob')

      await router.push('/')
      await flushPromises()

      expect(api.leaveLobby).toHaveBeenCalledTimes(1)
      expect(api.leaveLobby).toHaveBeenCalledWith('l1')
      expect(router.currentRoute.value.name).toBe('lobbies')
    })

    it('leaves once with the button', async () => {
      vi.mocked(api.lobby).mockResolvedValue(lobby())
      vi.mocked(api.leaveLobby).mockResolvedValue(lobby({ members: [lobby().members[0]!] }))
      const { app, router } = await openAs('bob')

      await app.findAll('button').find((b) => b.text() === 'Quitter')!.trigger('click')
      await flushPromises()

      expect(api.leaveLobby).toHaveBeenCalledTimes(1)
      expect(router.currentRoute.value.name).toBe('lobbies')
    })

    it('does not leave to go to the game, nor for a visitor', async () => {
      vi.mocked(api.lobby).mockResolvedValue(lobby({ status: 'STARTED', gameId: 'g1' }))
      const member = await openAs('bob')
      await flushPromises()
      expect(member.router.currentRoute.value.name).toBe('game') // taken to the game

      vi.mocked(api.lobby).mockResolvedValue(lobby())
      const visitor = await openAs('carol')
      await visitor.router.push('/')
      await flushPromises()

      expect(api.leaveLobby).not.toHaveBeenCalled()
    })

    it('still leaves the page when the backend refuses', async () => {
      vi.mocked(api.lobby).mockResolvedValue(lobby())
      vi.mocked(api.leaveLobby).mockRejectedValue(new Error('down'))
      const { router } = await openAs('bob')

      await router.push('/')
      await flushPromises()

      expect(router.currentRoute.value.name).toBe('lobbies')
    })
  })
})
