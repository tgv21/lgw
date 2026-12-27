import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import MayorChoice from './MayorChoice.vue'
import type { Game, Mayor } from '../api/types'

const game = (mayor: Mayor | null, aliceAlive = true): Game => ({
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 2,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', role: 'villager', team: 'VILLAGER', alive: aliceAlive, position: null },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: null },
    { id: 'carol', name: 'Carol', role: null, team: null, alive: true, position: null },
  ],
  phaseEndsAt: '2026-12-27T12:00:25Z',
  mayor,
})
const now = Date.parse('2026-12-27T12:00:00Z')
const candidates = (wrapper: ReturnType<typeof mount>) => wrapper.findAll('[data-candidate]').map((b) => b.attributes('data-candidate'))

describe('MayorChoice', () => {
  it('shows nothing without a choice to make', async () => {
    const choice = mount(MayorChoice, { props: { game: game(null), meId: 'alice', now } })
    expect(choice.find('[data-test="mayor-choice"]').exists()).toBe(false)
    await choice.setProps({ game: game({ playerId: 'alice', tied: [], successionEndsAt: null }) })
    expect(choice.find('[data-test="mayor-choice"]').exists()).toBe(false)
  })

  it('lets the mayor break a tie between the tied players, after a confirmation', async () => {
    const tie = game({ playerId: 'alice', tied: ['alice', 'bob'], successionEndsAt: null })
    const choice = mount(MayorChoice, { props: { game: tie, meId: 'alice', now } })

    expect(candidates(choice)).toEqual(['alice', 'bob'])
    expect(choice.text()).toContain('Encore 0:25.')
    const bob = choice.find('[data-candidate="bob"]')
    await bob.trigger('click')
    expect(bob.text()).toBe('Confirmer Bob ?')
    expect(choice.emitted('breakTie')).toBeUndefined()
    await bob.trigger('click')
    expect(choice.emitted('breakTie')).toEqual([['bob']])
  })

  it('tells the others that the mayor decides', () => {
    const tie = game({ playerId: 'alice', tied: ['bob', 'carol'], successionEndsAt: null })
    const choice = mount(MayorChoice, { props: { game: tie, meId: 'bob', now } })

    expect(choice.text()).toContain('Alice choisit qui est éliminé : toi, Carol.')
    expect(candidates(choice)).toEqual([])
  })

  it('lets the dead mayor name a living player', async () => {
    const dead = game({ playerId: 'alice', tied: [], successionEndsAt: '2026-12-27T12:00:12Z' }, false)
    const choice = mount(MayorChoice, { props: { game: dead, meId: 'alice', now } })

    expect(candidates(choice)).toEqual(['bob', 'carol'])
    expect(choice.text()).toContain('Encore 0:12.') // not the end of the phase
    await choice.find('[data-candidate="carol"]').trigger('click')
    await choice.find('[data-candidate="carol"]').trigger('click')
    expect(choice.emitted('successor')).toEqual([['carol']])
  })
})
