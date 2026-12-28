import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import RematchButton from './RematchButton.vue'
import { ApiError } from '../api/client'
import { api } from '../api/lgw'
import { toasts } from '../composables/useToast'
import type { Lobby } from '../api/types'

vi.mock('../api/lgw', () => ({ api: { rematch: vi.fn() } }))

async function click() {
  const page = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/lobbies/:id', name: 'lobby', component: page },
      { path: '/games/:id', name: 'game', component: page },
    ],
  })
  router.push('/games/g1')
  await router.isReady()
  const button = mount(RematchButton, { props: { gameId: 'g1' }, global: { plugins: [router] } })
  await button.find('[data-test="rematch"]').trigger('click')
  await flushPromises()
  return { router, button }
}

describe('RematchButton', () => {
  beforeEach(() => {
    vi.mocked(api.rematch).mockReset()
    toasts.splice(0)
  })

  it('takes the player to the new lobby', async () => {
    vi.mocked(api.rematch).mockResolvedValue({ id: 'l2', status: 'WAITING', gameId: null } as Lobby)
    const { router } = await click()
    expect(api.rematch).toHaveBeenCalledWith('g1')
    expect(router.currentRoute.value.fullPath).toBe('/lobbies/l2')
  })

  it('takes a player of the new game to it once it runs', async () => {
    vi.mocked(api.rematch).mockResolvedValue({ id: 'l2', status: 'STARTED', gameId: 'g2' } as Lobby)
    const { router } = await click()
    expect(router.currentRoute.value.fullPath).toBe('/games/g2')
  })

  it('tells a latecomer that the new game started, and may be clicked again', async () => {
    vi.mocked(api.rematch).mockRejectedValue(new ApiError(409, 'Lobby conflict', 'the game has already started'))
    const { router, button } = await click()
    expect(router.currentRoute.value.fullPath).toBe('/games/g1')
    expect(toasts.map((t) => t.message)).toEqual(['La nouvelle partie a déjà commencé sans toi.'])
    expect(button.find('button').attributes('disabled')).toBeUndefined()
  })
})
