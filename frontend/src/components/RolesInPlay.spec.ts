import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import RolesInPlay from './RolesInPlay.vue'
import type { Game } from '../api/types'

const game = (overrides: Partial<Game> = {}): Game => ({
  id: 'g1',
  map: 'hamlet',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
  phaseDurationSeconds: 60,
  players: [],
  compositionVisible: true,
  rolesInPlay: { villager: 2, werewolf: 1, idiot: 0 },
  ...overrides,
})

describe('RolesInPlay', () => {
  it('counts the living players of each role, in French', () => {
    const view = mount(RolesInPlay, { props: { game: game() } })

    expect(view.find('[data-role="villager"]').text()).toBe('2 Simples Villageois')
    expect(view.find('[data-role="werewolf"]').text()).toBe('1 Loup-Garou Simple')
    expect(view.find('[data-role="idiot"]').exists()).toBe(false)
    expect(view.text()).toContain('Rôles encore en jeu')
  })

  it('says when the composition is hidden', () => {
    const view = mount(RolesInPlay, { props: { game: game({ compositionVisible: false, rolesInPlay: null }) } })

    expect(view.find('[data-test="composition-hidden"]').exists()).toBe(true)
    expect(view.find('[data-role]').exists()).toBe(false)
  })

  it('counts the players of each side when only the roles are hidden', () => {
    const view = mount(RolesInPlay, {
      props: { game: game({ compositionVisible: false, rolesInPlay: null, teamsVisible: true, teamsInPlay: { VILLAGER: 4, WEREWOLF: 2 } }) },
    })

    expect(view.findAll('[data-team]').map((li) => li.text())).toEqual(['4 Villageois', '2 Loups-Garous', '0 Solo'])
    expect(view.find('[data-role]').exists()).toBe(false)
    expect(view.find('[data-test="composition-hidden"]').exists()).toBe(false)
  })

  it('shows what is left once the game is over', () => {
    const view = mount(RolesInPlay, { props: { game: game({ status: 'ENDED', rolesInPlay: { villager: 1 } }) } })

    expect(view.text()).toContain('Rôles restants')
    expect(view.find('[data-role="villager"]').text()).toBe('1 Simple Villageois')
  })
})
