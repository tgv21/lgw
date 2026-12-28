import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import CoupleChat from './CoupleChat.vue'
import PlayerList from './PlayerList.vue'
import RolePanel from './RolePanel.vue'
import type { Game, PlayerSecrets } from '../api/types'

// The roles added with the couples, in the role panel, the player list and the chat of the lovers.

const NOW = Date.parse('2026-12-24T12:00:00Z')

const game = (overrides: Partial<Game> = {}, secrets: Record<string, Partial<PlayerSecrets>> = {}): Game => ({
  id: 'g1',
  map: 'village',
  status: 'RUNNING',
  phase: 'NIGHT',
  day: 1,
  phaseDurationSeconds: 60,
  players: [
    { id: 'me', name: 'Moi', role: 'hunter', team: 'VILLAGER', alive: true, position: 'mill' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: null },
    { id: 'eve', name: 'Eve', role: null, team: null, alive: true, position: 'mill' },
  ],
  secrets: Object.fromEntries(
    Object.entries(secrets).map(([id, s]) => [id, { seenRoles: [], protections: [], loners: null, ...s }]),
  ),
  ...overrides,
})

const withMe = (role: string, extra: object = {}) => (g: Game): Game => ({
  ...g,
  players: g.players.map((p) => (p.id === 'me' ? { ...p, role, ...extra } : p)),
})

describe('the dead hunter', () => {
  const dead = withMe('hunter', { alive: false, position: null })(
    game({}, { me: { deathAbility: { ability: 'SHOOT', until: '2026-12-24T12:01:30Z' } } }),
  )

  it('sees the shot first, with the time left, and confirms it', async () => {
    const panel = mount(RolePanel, { props: { game: dead, meId: 'me', now: NOW } })

    const block = panel.find('[data-test="shoot-panel"]')
    expect(block.exists()).toBe(true)
    expect(panel.find('section').attributes('data-test')).toBe('shoot-panel') // before the role
    expect(panel.find('[data-test="shot-left"]').text()).toBe('Encore 1:30.')
    await panel.find('[data-test="shoot-form"] select').setValue('bob')
    await panel.find('[data-test="shoot-form"]').trigger('submit')
    expect(panel.emitted('shoot')).toBeUndefined()
    await panel.find('[data-test="shoot-form"]').trigger('submit')
    expect(panel.emitted('shoot')).toEqual([['bob']])
  })

  it('can also shoot from the player list', async () => {
    const list = mount(PlayerList, { props: { game: dead, meId: 'me', now: NOW } })

    const button = list.find('[data-player="bob"] [data-test="shoot"]')
    await button.trigger('click')
    await button.trigger('click')
    expect(list.emitted('shoot')).toEqual([['bob']])
  })

  it('no longer sees it once too late', () => {
    const panel = mount(RolePanel, { props: { game: dead, meId: 'me', now: NOW + 120000 } })
    expect(panel.find('[data-test="shoot-panel"]').exists()).toBe(false)
  })
})

describe('a dead player whose corpse lies on the map', () => {
  it('is told they see nothing until it is gone', () => {
    const g = withMe('villager', { alive: false, position: null })(game({ corpses: [{ playerId: 'me', place: 'mill' }] }))
    const panel = mount(RolePanel, { props: { game: g, meId: 'me' } })
    expect(panel.find('[data-test="dead"]').text()).toContain('Ton corps gît encore à mill')
  })
})

describe('the cupid', () => {
  it('pairs two players the first night, themselves allowed, after a confirmation', async () => {
    const panel = mount(RolePanel, { props: { game: withMe('cupid')(game()), meId: 'me' } })

    const selects = panel.findAll('[data-test="pair-form"] select')
    await selects[0]!.setValue('me')
    await selects[1]!.setValue('eve')
    await panel.find('[data-test="pair-form"]').trigger('submit')
    await panel.find('[data-test="pair-form"]').trigger('submit')
    expect(panel.emitted('pair')).toEqual([['me', 'eve']])
  })

  it('then knows the couple they formed', () => {
    const g = withMe('cupid', { team: 'COUPLE' })(
      game({ day: 2 }, {
        me: { pairing: { day: 1, lovers: ['bob', 'eve'] }, couple: { number: 1, lovers: ['bob', 'eve'], partnerId: null, broken: false, messages: [] } },
      }),
    )
    const panel = mount(RolePanel, { props: { game: g, meId: 'me' } })
    expect(panel.find('[data-test="pairing"]').text()).toBe('Tu as uni Bob et Eve.')
    expect(panel.find('[data-test="couple-member"]').text()).toContain('Couple de Bob et Eve')
    expect(panel.find('[data-test="role-team"]').text()).toContain('Couple')
  })
})

describe('Kira', () => {
  it('names a player and a role', async () => {
    const roles = [
      { name: 'seer', baseTeam: 'VILLAGER', abilities: [] },
      { name: 'kira', baseTeam: 'SOLO', abilities: [{ name: 'GUESS', description: '', limit: '1 per phase' }] },
    ]
    const panel = mount(RolePanel, { props: { game: withMe('kira')(game()), meId: 'me', roles } })

    await panel.find('[data-test="guess-form"] select').setValue('bob')
    const input = panel.find('[data-test="role-input"]')
    await input.trigger('focus')
    await input.setValue('voy')
    // The roles are suggested as Kira types, accents and case ignored.
    const suggested = panel.findAll('[data-test="role-suggestions"] li').map((li) => li.attributes('data-role'))
    expect(suggested).toEqual(['seer'])
    await panel.find('[data-test="guess-form"]').trigger('submit')
    expect(panel.emitted('guess')).toBeUndefined() // not a role yet
    await panel.find('[data-role="seer"]').trigger('mousedown')
    expect((input.element as HTMLInputElement).value).toBe('Voyante')
    await panel.find('[data-test="guess-form"]').trigger('submit')
    expect(panel.emitted('guess')).toEqual([['bob', 'seer']])
  })

  it('takes a role typed in full, and picks a suggestion with the keyboard', async () => {
    const roles = [
      { name: 'werewolf', baseTeam: 'WEREWOLF', abilities: [] },
      { name: 'white_werewolf', baseTeam: 'SOLO', abilities: [] },
      { name: 'kira', baseTeam: 'SOLO', abilities: [{ name: 'GUESS', description: '', limit: '1 per phase' }] },
    ]
    const panel = mount(RolePanel, { props: { game: withMe('kira')(game()), meId: 'me', roles } })
    await panel.find('[data-test="guess-form"] select').setValue('bob')
    const input = panel.find('[data-test="role-input"]')

    await input.setValue('kira')
    await panel.find('[data-test="guess-form"]').trigger('submit')
    expect(panel.emitted('guess')).toEqual([['bob', 'kira']])

    await input.trigger('focus')
    await input.setValue('loup blanc')
    expect(panel.findAll('[data-test="role-suggestions"] li').map((li) => li.attributes('data-role'))).toEqual(['white_werewolf'])
    await input.trigger('keydown', { key: 'Enter' })
    expect((input.element as HTMLInputElement).value).toBe('Loup-Garou Blanc')
    await panel.find('[data-test="guess-form"]').trigger('submit')
    expect(panel.emitted('guess')![1]).toEqual(['bob', 'white_werewolf'])
  })
})

describe('the chat of the lovers', () => {
  const couple = (broken = false) =>
    game({}, {
      me: {
        couple: {
          number: 1,
          lovers: ['me', 'eve'],
          partnerId: 'eve',
          broken,
          messages: [{ at: '2026-12-24T11:00:00Z', playerId: 'eve', text: 'au moulin ?' }],
        },
      },
    })

  it('shows the messages and sends a new one', async () => {
    const chat = mount(CoupleChat, { props: { game: couple(), meId: 'me' } })

    expect(chat.findAll('[data-test="couple-message"]').map((m) => m.text())).toEqual([expect.stringContaining('au moulin ?')])
    await chat.find('textarea').setValue('  oui  ')
    await chat.find('[data-test="couple-form"]').trigger('submit')
    expect(chat.emitted('send')).toEqual([['oui']])
  })

  it('opens on the latest messages', () => {
    const scrollTo = vi.fn()
    const height = vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockReturnValue(900)
    const original = HTMLElement.prototype.scrollTo
    HTMLElement.prototype.scrollTo = scrollTo
    try {
      mount(CoupleChat, { props: { game: couple(), meId: 'me' } })
      expect(scrollTo).toHaveBeenCalledWith({ top: 900 })
    } finally {
      HTMLElement.prototype.scrollTo = original
      height.mockRestore()
    }
  })

  it('no longer writes once the couple is broken', () => {
    const chat = mount(CoupleChat, { props: { game: couple(true), meId: 'me' } })
    expect(chat.find('[data-test="couple-form"]').exists()).toBe(false)
  })
})
