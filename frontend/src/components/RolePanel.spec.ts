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
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: 'square' },
    { id: 'dan', name: 'Dan', role: null, team: null, alive: false, position: null },
    { id: 'eve', name: 'Eve', role: null, team: null, alive: true, position: null },
  ],
}

describe('RolePanel', () => {
  it('tells the wait between two moves of the game, 20 s when unknown', () => {
    const moving: Game = { ...game, players: [{ ...game.players[0]!, speed: 2 }, ...game.players.slice(1)] }

    const text = (g: Game) => mount(RolePanel, { props: { game: g, meId: 'sam' } }).text()
    expect(text(moving)).toContain("avec 20 s d'attente entre deux déplacements")
    expect(text({ ...moving, moveCooldownSeconds: 5 })).toContain("avec 5 s d'attente entre deux déplacements")
  })

  it('lets the seer choose whom to see from the panel', async () => {
    const panel = mount(RolePanel, { props: { game, meId: 'sam' } })

    const options = panel.findAll('[data-test="see-form"] option').map((o) => o.text())
    expect(options).toEqual(['Choisir un joueur…', 'Bob']) // neither themselves, nor the dead, nor those who are elsewhere
    await panel.find('[data-test="see-form"] select').setValue('bob')
    await panel.find('[data-test="see-form"]').trigger('submit')
    expect(panel.emitted('see')).toEqual([['bob']])
  })

  it('tells the seer when nobody is on their place', () => {
    const alone: Game = { ...game, players: game.players.map((p) => (p.id === 'bob' ? { ...p, position: null } : p)) }
    const panel = mount(RolePanel, { props: { game: alone, meId: 'sam' } })

    expect(panel.find('[data-test="see-form"]').exists()).toBe(false)
    expect(panel.find('[data-test="see-nobody"]').text()).toBe('Personne à sonder sur ton lieu.')
  })

  it('lets the trickster werewolf empty a place once a night', async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'trickster_werewolf', team: 'WEREWOLF' }, ...game.players.slice(1)],
    }
    const panel = mount(RolePanel, { props: { game: night, meId: 'sam', places: ['square', 'mill'] } })
    expect(panel.findAll('[data-test="teleport-form"] option').map((o) => o.text())).toEqual(['Choisir un lieu…', 'mill', 'square'])
    await panel.find('[data-test="teleport-form"] select').setValue('mill')
    await panel.find('[data-test="teleport-form"]').trigger('submit')
    expect(panel.emitted('teleport')).toEqual([['mill']])

    const done: Game = { ...night, secrets: { sam: { seenRoles: [], protections: [], loners: null, teleports: [{ day: 1, place: 'mill' }] } } }
    await panel.setProps({ game: done })
    expect(panel.find('[data-test="teleport-form"]').exists()).toBe(false)
    expect(panel.find('[data-test="teleports"]').text()).toBe('Nuit 1 : mill')
    await panel.setProps({ game: { ...done, day: 2 } })
    expect(panel.find('[data-test="teleport-form"]').exists()).toBe(true)
  })

  it('shows the vision of the day instead, and every vision', () => {
    const seen: Game = { ...game, secrets: { sam: { seenRoles: [{ day: 1, playerId: 'bob', role: 'werewolf' }], protections: [], loners: null } } }
    const panel = mount(RolePanel, { props: { game: seen, meId: 'sam' } })

    expect(panel.find('[data-test="see-form"]').exists()).toBe(false)
    expect(panel.find('[data-test="sight-today"]').text()).toBe('Bob : Loup-Garou Simple')
  })

  it('lets the bodyguard protect from the panel, themselves included', async () => {
    const bodyguard: Game = { ...game, players: [{ ...game.players[0]!, role: 'bodyguard' }, ...game.players.slice(1)] }
    const panel = mount(RolePanel, { props: { game: bodyguard, meId: 'sam' } })

    expect(panel.findAll('[data-test="protect-form"] option').map((o) => o.text())).toEqual(['Choisir un joueur…', 'Sam (toi)', 'Bob'])
    // The placeholder is not among the choices of the list.
    expect(panel.find('[data-test="protect-form"] option[value=""]').attributes()).toHaveProperty('hidden')
    await panel.find('[data-test="protect-form"] select').setValue('sam')
    await panel.find('[data-test="protect-form"]').trigger('submit')
    expect(panel.emitted('protect')).toEqual([['sam']])
  })

  it('tells the little girl what she sees at night', () => {
    const girl: Game = { ...game, players: [{ ...game.players[0]!, role: 'little_girl', team: 'VILLAGER' }, ...game.players.slice(1)] }
    const panel = mount(RolePanel, { props: { game: girl, meId: 'sam', marks: {} } })
    expect(panel.find('[data-test="role-name"]').text()).toBe('Petite fille')
    expect(panel.find('[data-test="role-description"]').text()).toContain('combien de joueurs se trouvent dans chaque lieu')
  })

  it('shows the role, its side and what it does; for a werewolf, the whole pack in red', () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      day: 2,
      players: [
        { ...game.players[0]!, role: 'warwick', team: 'WEREWOLF' },
        { ...game.players[1]!, role: null, team: 'WEREWOLF' },
        game.players[2]!,
      ],
      secrets: { sam: { seenRoles: [], protections: [], loners: { at: '2026-12-22T22:00:00Z', day: 2, places: ['mill'] } } },
    }
    const panel = mount(RolePanel, { props: { game: night, meId: 'sam', marks: {} } })
    expect(panel.find('[data-test="role-name"]').text()).toBe('Warwick')
    expect(panel.find('[data-test="role-team"]').text()).toContain('Camp : Loup-Garou')
    expect(panel.find('[data-test="pack"]').text()).toBe('Camp des loups : Sam (toi), Bob')
    expect(panel.find('[data-test="pack"]').classes()).toContain('text-wolf')
    expect(panel.find('[data-test="role-description"]').text()).toContain('ton flair')
    // Neither the flair, nor the vote, nor the place of the player.
    expect(panel.find('[data-test="loners-panel"]').exists()).toBe(false)
    expect(panel.find('[data-test="vote-panel"]').exists()).toBe(false)
    expect(panel.text()).not.toContain('square')
    // The marks: a title and the marks only.
    expect(panel.find('[data-test="marks-panel"] h2').text()).toBe('Marquer, nuit 2')

    const villager: Game = { ...game, day: 2, players: [{ ...game.players[0]!, role: 'villager' }, ...game.players.slice(1)] }
    const other = mount(RolePanel, { props: { game: villager, meId: 'sam' } })
    expect(other.find('[data-test="role-name"]').text()).toBe('Simple Villageois')
    expect(other.find('[data-test="role-team"]').text()).toContain('Camp : Villageois')
    expect(other.find('[data-test="pack"]').exists()).toBe(false)
    expect(other.find('[data-test="vote-panel"]').exists()).toBe(false)
  })

  it('tells a solo player to stay the last alive, and lets the assassin kill from the panel at night', async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      day: 2,
      players: [
        { ...game.players[0]!, role: 'assassin', team: 'SOLO' },
        { ...game.players[1]!, position: 'square' },
        game.players[2]!,
      ],
    }
    const panel = mount(RolePanel, { props: { game: night, meId: 'sam' } })
    expect(panel.find('[data-test="my-role"]').text()).toContain('sois le dernier en vie')
    expect(panel.findAll('[data-test="assassinate-form"] option').map((o) => o.text())).toEqual(['Choisir un joueur…', 'Bob'])
    await panel.find('[data-test="assassinate-form"] select').setValue('bob')
    await panel.find('[data-test="assassinate-form"]').trigger('submit')
    expect(panel.emitted('assassinate')).toBeUndefined()
    await panel.find('[data-test="assassinate-form"]').trigger('submit')
    expect(panel.emitted('assassinate')).toEqual([['bob']])

    const rested: Game = { ...night, day: 3, secrets: { sam: { seenRoles: [], protections: [], loners: null, kills: [{ day: 2, playerId: 'dan' }] } } }
    const after = mount(RolePanel, { props: { game: rested, meId: 'sam' } })
    expect(after.find('[data-test="killed-last-night"]').exists()).toBe(true)
    expect(after.find('[data-test="kills"]').text()).toContain('Nuit 2 : Dan')
  })

  it('lists the corpses of the place: everybody may report them, the witch may bring one back once', async () => {
    const witch: Game = {
      ...game,
      players: [{ ...game.players[0]!, role: 'witch' }, ...game.players.slice(1)],
      corpses: [{ playerId: 'dan', place: 'square' }],
    }
    const panel = mount(RolePanel, { props: { game: witch, meId: 'sam' } })
    const corpse = panel.find('[data-test="corpses-panel"] [data-corpse="dan"]')
    expect(corpse.text()).toContain('Dan')
    await corpse.find('[data-test="corpse-resurrect"]').trigger('click')
    expect(panel.emitted('resurrect')).toBeUndefined()
    await corpse.find('[data-test="corpse-resurrect"]').trigger('click')
    expect(panel.emitted('resurrect')).toEqual([['dan']])
    await corpse.find('[data-test="corpse-report"]').trigger('click')
    await corpse.find('[data-test="corpse-report"]').trigger('click')
    expect(panel.emitted('report')).toEqual([['dan']])

    const used: Game = { ...witch, secrets: { sam: { seenRoles: [], protections: [], loners: null, revivals: [{ day: 1, playerId: 'bob' }] } } }
    const done = mount(RolePanel, { props: { game: used, meId: 'sam' } })
    expect(done.find('[data-test="corpse-resurrect"]').exists()).toBe(false)
    expect(done.find('[data-test="corpse-report"]').exists()).toBe(true)
    expect(done.find('[data-test="revival"]').text()).toContain('Utilisé : Bob, jour 1')
  })

  it('tells the assassin that nobody hears of the murder, and the salvateur does not stop it', () => {
    const assassin: Game = { ...game, players: [{ ...game.players[0]!, role: 'assassin', team: 'SOLO' }, ...game.players.slice(1)] }
    const text = mount(RolePanel, { props: { game: assassin, meId: 'sam' } }).find('[data-test="my-role"]').text()
    expect(text).toContain('personne n\'est prévenu')
    expect(text).toContain('salvateur')
    expect(text).not.toContain('garde du corps')
  })

  it('shows the card of the role in a large square frame', () => {
    const panel = mount(RolePanel, { props: { game, meId: 'sam' } })
    const frame = panel.find('[data-test="my-role"] [data-test="role-image"]')
    expect(frame.exists()).toBe(true)
    expect(frame.classes()).toContain('aspect-square')
    expect(frame.find('img').attributes('src')).toContain('Seer')
    expect(frame.attributes('aria-label')).toBe('Image du rôle Voyante')
  })

  it('shows the emblem of the side for a role without a card yet', () => {
    const bodyguard: Game = { ...game, players: [{ ...game.players[0]!, role: 'bodyguard' }, ...game.players.slice(1)] }
    const frame = mount(RolePanel, { props: { game: bodyguard, meId: 'sam' } }).find('[data-test="role-image"]')
    expect(frame.find('img').exists()).toBe(false)
    expect(frame.find('svg').exists()).toBe(true)
  })

})
