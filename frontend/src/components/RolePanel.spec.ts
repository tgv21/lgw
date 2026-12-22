import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import RolePanel from './RolePanel.vue'
import type { Game } from '../api/types'

const game: Game = {
  id: 'g1',
  map: 'village',
  status: 'RUNNING',
  phase: 'DAY',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    { id: 'sam', name: 'Sam', role: 'seer', team: 'VILLAGER', alive: true, position: 'square' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: null },
    { id: 'dan', name: 'Dan', role: null, team: null, alive: false, position: null },
  ],
}

describe('RolePanel', () => {
  it('lets the seer choose whom to see from the panel', async () => {
    const panel = mount(RolePanel, { props: { game, meId: 'sam' } })

    const options = panel.findAll('[data-test="see-form"] option').map((o) => o.text())
    expect(options).toEqual(['Choisir un joueur…', 'Bob']) // neither themselves nor the dead
    await panel.find('[data-test="see-form"] select').setValue('bob')
    await panel.find('[data-test="see-form"]').trigger('submit')
    expect(panel.emitted('see')).toEqual([['bob']])
  })

  it('shows the vision of the day instead, and every vision', () => {
    const seen: Game = { ...game, secrets: { sam: { seenRoles: [{ day: 1, playerId: 'bob', role: 'werewolf' }], protections: [], loners: null } } }
    const panel = mount(RolePanel, { props: { game: seen, meId: 'sam' } })

    expect(panel.find('[data-test="see-form"]').exists()).toBe(false)
    expect(panel.find('[data-test="sight-today"]').text()).toContain('Tu as sondé Bob : Loup-garou')
  })

  it('lets the bodyguard protect from the panel, themselves included', async () => {
    const bodyguard: Game = { ...game, players: [{ ...game.players[0]!, role: 'bodyguard' }, ...game.players.slice(1)] }
    const panel = mount(RolePanel, { props: { game: bodyguard, meId: 'sam' } })

    expect(panel.findAll('[data-test="protect-form"] option').map((o) => o.text())).toEqual(['Choisir un joueur…', 'Sam (toi)', 'Bob'])
    await panel.find('[data-test="protect-form"] select').setValue('sam')
    await panel.find('[data-test="protect-form"]').trigger('submit')
    expect(panel.emitted('protect')).toEqual([['sam']])
  })

  it("shows Warwick's flair at night, kept up to date without a button", () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'warwick', team: 'WEREWOLF' }, ...game.players.slice(1)],
    }
    const waiting = mount(RolePanel, { props: { game: night, meId: 'sam' } })
    expect(waiting.find('[data-test="loners-panel"]').text()).toContain("Ton flair s'éveille")
    expect(waiting.find('[data-test="loners-panel"] button').exists()).toBe(false)

    const spotted: Game = { ...night, secrets: { sam: { seenRoles: [], protections: [], loners: { at: '2026-12-22T22:00:00Z', day: 1, places: ['mill'] } } } }
    expect(mount(RolePanel, { props: { game: spotted, meId: 'sam' } }).find('[data-test="loners"]').text()).toContain('Seul sur : mill')
    // Warwick alone on his own place: not listed.
    const alone: Game = { ...spotted, players: [{ ...spotted.players[0]!, position: 'mill' }, ...spotted.players.slice(1)] }
    expect(mount(RolePanel, { props: { game: alone, meId: 'sam' } }).find('[data-test="loners"]').text()).toContain("Personne n'est seul")
  })
})
