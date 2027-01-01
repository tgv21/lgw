import { describe, expect, it, vi } from 'vitest'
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
  day: 2,
  phaseDurationSeconds: 60,
  players: [
    { id: 'alice', name: 'Alice', role: 'villager', team: 'VILLAGER', alive: true, position: 'barn' },
    { id: 'bob', name: 'Bob', role: null, team: null, alive: true, position: 'chapel' },
  ],
}

const mountBoard = (props: Partial<{ game: Game; cooldownLeft: number; movesLeft: number | null; now: number }> = {}) => mount(MapBoard, { props: { map, game, meId: 'alice', ...props } })

describe('MapBoard', () => {
  it('draws every place, path and living player', () => {
    const board = mountBoard()

    expect(board.findAll('[data-place]').map((g) => g.attributes('data-place'))).toEqual(['well', 'barn', 'chapel'])
    expect(board.findAll('line')).toHaveLength(2)
    expect(board.text()).toContain('AL')
    expect(board.text()).toContain('BO')
    expect(board.find('[data-place="barn"]').text()).toContain('1/2')
  })

  it('counts the seats every place gained', () => {
    const board = mountBoard({ game: { ...game, extraCapacity: 2 } })
    expect(board.find('[data-place="barn"]').text()).toContain('1/4')
  })

  it('shows on each token whether the player is in voice, and nothing when it is unknown', () => {
    const board = mountBoard({ game: { ...game, inVoice: ['bob'] } })
    expect(board.find('[data-token="bob"] [data-test="token-voice"]').attributes('data-connected')).toBe('true')
    expect(board.find('[data-token="bob"]').attributes('aria-label')).toBe('Bob, en vocal')
    expect(board.find('[data-token="alice"] [data-test="token-voice"]').attributes('data-connected')).toBe('false')
    expect(board.find('[data-token="alice"]').attributes('aria-label')).toBe('Alice, pas en vocal')

    expect(mountBoard().find('[data-test="token-voice"]').exists()).toBe(false)
  })

  it('leaves the bottom right corner to the shield of the bodyguard', () => {
    const place = (g: Game) => mountBoard({ game: g }).find('[data-token="alice"] [data-test="token-voice"]').attributes('transform')
    const voice: Game = { ...game, inVoice: ['alice'] }
    const guarded: Game = { ...voice, secrets: { alice: { seenRoles: [], protections: [{ day: 2, playerId: 'alice' }], loners: null } } }

    expect(mountBoard({ game: guarded }).find('[data-token="alice"] [data-test="token-guarded"]').exists()).toBe(true)
    expect(place(guarded)).not.toBe(place(voice))
  })

  it('lets the trickster werewolf empty any place at night, once confirmed, without moving there', async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'trickster_werewolf', team: 'WEREWOLF' }, game.players[1]!],
    }
    const board = mountBoard({ game: night })
    const button = (place: string) => board.find(`[data-teleport="${place}"]`)
    expect(board.findAll('[data-teleport]')).toHaveLength(3)

    await button('well').trigger('click')
    expect(board.emitted('teleport')).toBeUndefined()
    expect(button('well').text()).toContain('Confirmer ?')

    // Another place, or a click elsewhere, takes the confirmation back.
    await button('chapel').trigger('click')
    expect(button('well').attributes('data-armed')).toBe('false')
    document.dispatchEvent(new Event('pointerdown'))
    await board.vm.$nextTick()
    expect(button('chapel').attributes('data-armed')).toBe('false')

    await button('well').trigger('click')
    await button('well').trigger('click')
    expect(board.emitted('teleport')).toEqual([['well']])
    expect(board.emitted('move')).toBeUndefined()

    const done: Game = { ...night, secrets: { alice: { seenRoles: [], protections: [], loners: null, teleports: [{ day: 2, place: 'well' }] } } }
    await board.setProps({ game: done })
    expect(board.find('[data-teleport]').exists()).toBe(false)
    expect(mountBoard().find('[data-teleport]').exists()).toBe(false)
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

  it('highlights nothing while the player waits, and says why on their place', () => {
    const free = mountBoard({ movesLeft: 2 })
    expect(free.find('[data-place="well"] circle').attributes('stroke-dasharray')).toBe('6 6')
    expect(free.findAll('line').some((l) => l.attributes('stroke-dasharray'))).toBe(true)
    expect(free.find('[data-test="move-badge"]').text()).toBe('2')
    expect(free.find('[data-test="move-badge"]').attributes('data-waiting')).toBe('false')

    const waiting = mountBoard({ cooldownLeft: 12500, movesLeft: 1 })
    expect(waiting.find('[data-place="well"] circle').attributes('stroke-dasharray')).toBeUndefined()
    expect(waiting.findAll('line').every((l) => !l.attributes('stroke-dasharray'))).toBe(true)
    expect(waiting.find('[data-test="move-badge"]').text()).toBe('13s')
    expect(waiting.find('[data-place="barn"] title').text()).toContain('Déplacement possible dans 13 s')
  })

  it('does not move once the player has no move left this phase, whatever their role', async () => {
    for (const role of ['villager', 'werewolf']) {
      const tired: Game = { ...game, players: [{ ...game.players[0]!, role, movesLeft: 0 }, game.players[1]!] }
      const board = mountBoard({ game: tired, movesLeft: 0 })
      expect(board.find('[data-place="well"] circle').attributes('stroke-dasharray')).toBeUndefined()
      await board.find('[data-place="well"]').trigger('click')
      expect(board.emitted('move')).toBeUndefined()
      expect(board.find('[data-test="move-badge"]').text()).toBe('0')
    }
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

  it("shows a player's card when the mouse is on their token, and keeps it while the mouse goes onto it", async () => {
    vi.useFakeTimers()
    try {
      const board = mountBoard()
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)

      await board.find('[data-token="bob"]').trigger('mouseenter')
      expect(board.find('[data-test="token-name"]').text()).toBe('Bob')

      // From the token onto the card: it stays.
      await board.find('[data-token="bob"]').trigger('mouseleave')
      await board.find('[data-test="token-tooltip"]').trigger('mouseenter')
      await vi.runAllTimersAsync()
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(true)

      await board.find('[data-test="token-tooltip"]').trigger('mouseleave')
      await vi.runAllTimersAsync()
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)

      await board.find('[data-token="alice"]').trigger('mouseenter')
      expect(board.find('[data-test="token-name"]').text()).toBe('Alice (toi)')
    } finally {
      vi.useRealTimers()
    }
  })

  it('votes against a player from their card, by day', async () => {
    const together: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: 'barn' }] }
    const board = mountBoard({ game: together })

    await board.find('[data-token="alice"]').trigger('mouseenter')
    expect(board.find('[data-test="token-vote"]').exists()).toBe(false) // not against oneself

    await board.find('[data-token="bob"]').trigger('mouseenter')
    await board.find('[data-test="token-vote"]').trigger('click')
    expect(board.emitted('vote')).toEqual([['bob']])
    expect(board.find('[data-test="token-mark"]').exists()).toBe(false) // by day
  })

  it('lets a seer see and a bodyguard protect a player of their place from their card, by day', async () => {
    const asSeer: Game = {
      ...game,
      players: [{ ...game.players[0]!, role: 'seer' }, { ...game.players[1]!, position: 'barn' }],
    }
    const seer = mountBoard({ game: asSeer })
    await seer.find('[data-token="bob"]').trigger('mouseenter')
    await seer.find('[data-test="token-see"]').trigger('click')
    expect(seer.emitted('see')).toEqual([['bob']])
    expect(seer.find('[data-test="token-protect"]').exists()).toBe(false)

    const asBodyguard: Game = { ...asSeer, players: [{ ...asSeer.players[0]!, role: 'bodyguard' }, asSeer.players[1]!] }
    const bodyguard = mountBoard({ game: asBodyguard })
    await bodyguard.find('[data-token="alice"]').trigger('mouseenter')
    await bodyguard.find('[data-test="token-protect"]').trigger('click') // themselves included
    expect(bodyguard.emitted('protect')).toEqual([['alice']])

    const guarded: Game = { ...asBodyguard, secrets: { alice: { seenRoles: [], protections: [{ day: 2, playerId: 'bob' }], loners: null } } }
    const after = mountBoard({ game: guarded })
    expect(after.find('[data-token="bob"] [data-test="token-guarded"]').exists()).toBe(true)
    await after.find('[data-token="alice"]').trigger('mouseenter')
    expect(after.find('[data-test="token-protect"]').exists()).toBe(false) // once per day
  })

  it("rings Warwick's lonely places at night, even where he does not see who it is", () => {
    const warwick: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'warwick', team: 'WEREWOLF' }, { ...game.players[1]!, position: null }],
      secrets: { alice: { seenRoles: [], protections: [], loners: { at: '2026-12-22T22:00:00Z', day: 2, places: ['well', 'chapel'] } } },
    }
    const board = mountBoard({ game: warwick })
    expect(board.findAll('[data-test="lonely"]')).toHaveLength(2)
    expect(board.find('[data-place="chapel"] [data-test="lonely"]').exists()).toBe(true)
    expect(board.find('[data-place="barn"] [data-test="lonely"]').exists()).toBe(false)
    expect(board.find('[data-place="chapel"] title').text()).toContain('un joueur seul')
    // Only at night.
    expect(mountBoard({ game: { ...warwick, phase: 'DAY' } }).find('[data-test="lonely"]').exists()).toBe(false)
    // Never his own place, where the core counts him when he is alone.
    const alone: Game = {
      ...warwick,
      secrets: { alice: { seenRoles: [], protections: [], loners: { at: '2026-12-22T22:00:00Z', day: 2, places: ['barn', 'chapel'] } } },
    }
    const own = mountBoard({ game: alone })
    expect(own.find('[data-place="barn"] [data-test="lonely"]').exists()).toBe(false)
    expect(own.find('[data-place="chapel"] [data-test="lonely"]').exists()).toBe(true)
  })

  it('tells the little girl how many players stand on every place at night, not who', () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'little_girl' }, { ...game.players[1]!, position: null }],
      secrets: {
        alice: { seenRoles: [], protections: [], loners: null, headcount: { at: '2026-12-22T22:00:00Z', day: 2, counts: { well: 0, barn: 1, chapel: 2 } } },
      },
    }
    const board = mountBoard({ game: night })
    expect(board.find('[data-place="well"]').text()).toContain('0/4')
    expect(board.find('[data-place="barn"]').text()).toContain('1/2')
    expect(board.find('[data-place="chapel"]').text()).toContain('2/2')
    expect(board.find('[data-place="chapel"] title').text()).toContain('2/2 · plein')
    expect(board.find('[data-token="bob"]').exists()).toBe(false)
    // A silhouette per player she does not see; none on her own place, where she sees them.
    expect(board.findAll('[data-silhouette]').map((s) => s.attributes('data-silhouette'))).toEqual(['chapel', 'chapel'])
    // Bob, whom she saw go to the chapel, is one of the two.
    const left = { playerId: 'bob', from: 'barn', to: 'chapel', until: '2026-12-22T22:00:20Z' }
    const after = mountBoard({ game: { ...night, departures: [left] }, now: Date.parse('2026-12-22T22:00:00Z') })
    expect(after.findAll('[data-departure]')).toHaveLength(1)
    expect(after.findAll('[data-silhouette]')).toHaveLength(1)
    // Only at night, and only for her.
    expect(mountBoard({ game: { ...night, phase: 'DAY' } }).find('[data-silhouette]').exists()).toBe(false)
    expect(mountBoard({ game: { ...night, phase: 'DAY' } }).find('[data-place="well"]').text()).toContain('?/4')
    expect(mountBoard({ game: { ...night, secrets: {} } }).find('[data-place="well"]').text()).toContain('?/4')
  })

  it('lets a werewolf mark a player of their place from their card at night, after a confirmation', async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [{ ...game.players[0]!, role: 'werewolf', team: 'WEREWOLF' }, { ...game.players[1]!, position: 'barn' }],
    }
    const board = mountBoard({ game: night })

    await board.find('[data-token="bob"]').trigger('mouseenter')
    expect(board.find('[data-test="token-vote"]').exists()).toBe(false) // at night
    const mark = board.find('[data-test="token-mark"]')
    expect(mark.text()).toBe('Marquer')
    await mark.trigger('click')
    expect(board.find('[data-test="token-mark"]').text()).toBe('Confirmer ?')
    expect(board.emitted('mark')).toBeUndefined()

    await board.find('[data-test="token-mark"]').trigger('click')
    expect(board.emitted('mark')).toEqual([['bob']])
  })

  it('opens the card of a player hidden by an unlocked card when the mouse passes over them through it', async () => {
    const together: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: 'barn' }] }
    const board = mount(MapBoard, { props: { map, game: together, meId: 'alice' }, attachTo: document.body })
    const original = document.elementsFromPoint
    try {
      await board.find('[data-token="alice"]').trigger('mouseenter')
      const bobToken = board.find('[data-token="bob"] circle').element
      document.elementsFromPoint = () => [board.find('[data-test="token-tooltip"]').element, bobToken]

      await board.find('[data-test="token-tooltip"]').trigger('mousemove')
      expect(board.find('[data-test="token-name"]').text()).toBe('Bob')

      // Over a button of the card: the card stays.
      document.elementsFromPoint = () => [board.find('[data-test="token-vote"]').element, board.find('[data-token="alice"] circle').element]
      await board.find('[data-test="token-tooltip"]').trigger('mousemove')
      expect(board.find('[data-test="token-name"]').text()).toBe('Bob')

      // Locked: the mouse no longer goes through.
      await board.find('[data-test="token-tooltip"]').trigger('click')
      expect(board.find('[data-test="token-tooltip"]').attributes('data-pinned')).toBe('true')
      document.elementsFromPoint = () => [board.find('[data-test="token-tooltip"]').element, board.find('[data-token="alice"] circle').element]
      await board.find('[data-test="token-tooltip"]').trigger('mousemove')
      expect(board.find('[data-test="token-name"]').text()).toBe('Bob')

      // A click on the map, elsewhere: unlocked and closed.
      board.find('[data-place="well"] circle').element.dispatchEvent(new Event('pointerdown', { bubbles: true }))
      await board.vm.$nextTick()
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)
    } finally {
      document.elementsFromPoint = original
      board.unmount()
    }
  })

  it('pins the card of a player on a click, until a click elsewhere', async () => {
    const board = mount(MapBoard, { props: { map, game, meId: 'alice' }, attachTo: document.body })
    try {
      await board.find('[data-token="bob"]').trigger('click')
      await board.find('[data-token="bob"]').trigger('mouseleave')
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(true)

      document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }))
      await board.vm.$nextTick()
      expect(board.find('[data-test="token-tooltip"]').exists()).toBe(false)
    } finally {
      board.unmount()
    }
  })

  it('marks on the tokens the vote of the viewer and the marks of the pack', () => {
    const together: Game = {
      ...game,
      players: [{ ...game.players[0]!, votedFor: 'bob' }, { ...game.players[1]!, position: 'barn' }],
    }
    const board = mount(MapBoard, { props: { map, game: together, meId: 'alice', marks: { alice: ['carol'] } } })

    expect(board.find('[data-token="bob"] [data-test="token-my-vote"]').exists()).toBe(true)
    expect(board.find('[data-token="alice"] [data-test="token-my-vote"]').exists()).toBe(false)
    expect(board.find('[data-token="alice"] [data-test="token-marked"]').exists()).toBe(true)
  })

  it('marks the mayor with a medal', () => {
    const board = mountBoard({ game: { ...game, mayor: { playerId: 'alice', tied: [], successionEndsAt: null } } })
    expect(board.find('[data-token="alice"] [data-test="token-mayor"]').exists()).toBe(true)
    expect(board.findAll('[data-test="token-mayor"]')).toHaveLength(1)
  })

  it('only counts the players of the own place while the game runs', () => {
    // As the backend sends it to alice: bob is not on her place, his position is hidden.
    const seenByAlice: Game = { ...game, players: [game.players[0]!, { ...game.players[1]!, position: null }] }
    const board = mountBoard({ game: seenByAlice })

    expect(board.find('[data-token="bob"]').exists()).toBe(false)
    expect(board.find('[data-place="barn"]').text()).toContain('1/2')
    expect(board.find('[data-place="chapel"]').text()).toContain('?/2')
  })

  it('opens the menu of a corpse of the place: report it, or bring the player back for the witch', async () => {
    const withCorpse: Game = {
      ...game,
      players: [
        { ...game.players[0]!, role: 'witch', team: 'VILLAGER' },
        game.players[1]!,
        { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null },
      ],
      corpses: [{ playerId: 'carol', place: 'barn' }],
    }
    const board = mountBoard({ game: withCorpse })
    expect(board.find('[data-test="corpse-menu"]').exists()).toBe(false)
    await board.find('[data-corpse="carol"]').trigger('click')
    const menu = board.find('[data-test="corpse-menu"]')
    expect(menu.text()).toContain('Corps de Carol')

    await menu.find('[data-test="corpse-resurrect"]').trigger('click')
    expect(board.emitted('resurrect')).toEqual([['carol']])
    expect(board.find('[data-test="corpse-menu"]').exists()).toBe(false)

    await board.find('[data-corpse="carol"]').trigger('click')
    await board.find('[data-test="corpse-report"]').trigger('click')
    expect(board.emitted('report')).toEqual([['carol']])

    // A villager can only report it.
    const villager: Game = { ...withCorpse, players: [{ ...withCorpse.players[0]!, role: 'villager' }, ...withCorpse.players.slice(1)] }
    const other = mountBoard({ game: villager })
    await other.find('[data-corpse="carol"]').trigger('click')
    expect(other.find('[data-test="corpse-report"]').exists()).toBe(true)
    expect(other.find('[data-test="corpse-resurrect"]').exists()).toBe(false)
  })

  it('shows where a player who left went, until they may move again', async () => {
    const until = Date.parse('2026-12-22T22:00:20Z')
    const left: Game = {
      ...game,
      players: [game.players[0]!, { ...game.players[1]!, position: null }],
      departures: [{ playerId: 'bob', from: 'barn', to: 'well', until: '2026-12-22T22:00:20Z' }],
    }
    const board = mount(MapBoard, { props: { map, game: left, meId: 'alice', now: until - 20000 } })
    const ghost = board.find('[data-departure="bob"]')
    expect(ghost.attributes('data-to')).toBe('well')
    expect(ghost.find('title').text()).toBe('Bob est parti vers well')
    // The viewer can still follow them.
    await ghost.trigger('click')
    expect(board.emitted('move')).toEqual([['well']])

    await board.setProps({ now: until })
    expect(board.find('[data-departure]').exists()).toBe(false)

    // Not twice on the map, once the viewer sees them.
    const seen: Game = { ...left, players: [{ ...game.players[0]!, position: 'well' }, { ...game.players[1]!, position: 'well' }] }
    await board.setProps({ game: seen, now: until - 10000 })
    expect(board.find('[data-departure]').exists()).toBe(false)
    expect(board.find('[data-token="bob"]').exists()).toBe(true)
  })

  it('shows a full place next to the player, without saying who is there, and does not go there', async () => {
    const full: Game = { ...game, fullPlaces: ['well'] }
    const board = mountBoard({ game: full, movesLeft: 2 })
    const well = board.find('[data-place="well"]')
    expect(well.text()).toContain('plein')
    expect(well.find('title').text()).toContain('plein')
    expect(well.find('circle').attributes('stroke')).toBe('#b32626')
    await well.trigger('click')
    expect(board.emitted('move')).toBeUndefined()
  })

  it("offers the assassin's murder on the card at night, after a confirmation", async () => {
    const night: Game = {
      ...game,
      phase: 'NIGHT',
      players: [
        { ...game.players[0]!, role: 'assassin', team: 'SOLO', position: 'chapel' },
        game.players[1]!,
      ],
    }
    const board = mountBoard({ game: night, movesLeft: 0 })
    await board.find('[data-token="bob"]').trigger('mouseenter')
    const kill = board.find('[data-test="token-assassinate"]')
    expect(kill.text()).toBe('Assassiner')
    await kill.trigger('click')
    expect(board.find('[data-test="token-assassinate"]').text()).toBe('Confirmer ?')
    await board.find('[data-test="token-assassinate"]').trigger('click')
    expect(board.emitted('assassinate')).toEqual([['bob']])
  })
  it('counts down on hover before a corpse may be reported, while the witch may already bring the player back', async () => {
    const reportableAt = '2026-12-22T22:00:10Z'
    const fresh: Game = {
      ...game,
      players: [
        { ...game.players[0]!, role: 'witch', team: 'VILLAGER' },
        game.players[1]!,
        { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null },
      ],
      corpses: [{ playerId: 'carol', place: 'barn', reportableAt }],
    }
    const board = mountBoard({ game: fresh, now: Date.parse(reportableAt) - 6500 })
    await board.find('[data-corpse="carol"]').trigger('mouseenter')
    const report = board.find('[data-test="corpse-report"]')
    expect(report.text()).toBe('Signaler dans 0:07')
    expect(report.attributes('disabled')).toBeDefined()
    expect(board.find('[data-test="corpse-resurrect"]').attributes('disabled')).toBeUndefined()

    await board.setProps({ now: Date.parse(reportableAt) })
    expect(report.text()).toBe('Signaler')
    await report.trigger('click')
    expect(board.emitted('report')).toEqual([['carol']])
  })

  it('opens the menu of a corpse on hover, closes it when the mouse leaves, and keeps it once clicked', async () => {
    vi.useFakeTimers()
    try {
      const withCorpse: Game = {
        ...game,
        players: [...game.players, { id: 'carol', name: 'Carol', role: null, team: null, alive: false, position: null }],
        corpses: [{ playerId: 'carol', place: 'barn' }],
      }
      const board = mountBoard({ game: withCorpse })
      const corpse = board.find('[data-corpse="carol"]')

      await corpse.trigger('mouseenter')
      expect(board.find('[data-test="corpse-menu"]').text()).toContain('Corps de Carol')
      expect(board.find('[data-test="corpse-report"]').exists()).toBe(true)
      await corpse.trigger('mouseleave')
      await vi.advanceTimersByTimeAsync(500)
      expect(board.find('[data-test="corpse-menu"]').exists()).toBe(false)

      await corpse.trigger('mouseenter')
      await corpse.trigger('click')
      expect(board.find('[data-test="corpse-menu"]').attributes('data-pinned')).toBe('true')
      await corpse.trigger('mouseleave')
      await vi.advanceTimersByTimeAsync(500)
      expect(board.find('[data-test="corpse-menu"]').exists()).toBe(true)
    } finally {
      vi.useRealTimers()
    }
  })

})
