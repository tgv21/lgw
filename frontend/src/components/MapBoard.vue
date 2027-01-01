<script setup lang="ts">
// The map of a game: places (circles sized by capacity), paths, and the living players the viewer can see
// (while the game runs, only those on the viewer's place). The places where the player can go are
// highlighted; clicking one asks to move there. While the player cannot move (the wait between two moves, or no move left this
// phase), nothing is highlighted and a badge on their place says why: the same for every role.
//
// Hovering a player's token opens their card: name, role when known, vote and marks, and the actions the viewer
// can take on them now ("Voter" by day, "Marquer" at night for a werewolf, confirmed since a mark is final, "Sonder"
// for a seer and "Protéger" for the bodyguard by day, "Assassiner" at night for the assassin, confirmed too). The
// card stays open while the mouse goes onto it. Until it is locked, the mouse goes through it: passing over a
// token hidden by the card opens that player's card. Clicking the card or the token locks it (gold border, also
// for touch screens); clicking anywhere else unlocks and closes it.
//
// At night, while the trickster werewolf may still teleport, every place has a button on its rim, top right: a first
// click asks for a confirmation, a second one sends everybody who stands there to random places.
//
// At night, Warwick sees the places where a single player stands (his flair, kept up to date by the backend): a red
// pulsing ring and a "seul" badge, even on the places where he does not see who it is.
//
// At night, the little girl sees how many players stand on every place ("3/4" instead of "?/4"), but not who:
// a grey, see-through silhouette stands for each of them.
//
// The corpses the viewer found (those of their place, not reported yet) lie on the rim of the place, bottom left: a
// skull per dead player. Hovering one opens its menu, like the card of a player (clicking locks it): "Signaler"
// announces the death to everybody, and the witch may "Ressusciter" the player instead.
//
// A place next to the viewer's that is full (the backend says it, without saying who is there) has a red border and
// "plein": nobody can go there.
//
// A player who leaves the viewer's place is shown, faded, on the place where they went, with an arrow, until they may
// move again (the backend only tells those who were there).
//
// Each place has its drawing (PlaceGlyph), faded while somebody stands on it, among firs (lib/scenery). On a narrow
// screen the map is laid out upright, so that the players stay large enough to be touched. The places where the player
// can go and the players are reached with the keyboard too (Tab, then Enter).
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import type { Game, GameMap, GameRole, MapNode, Player } from '../api/types'
import { layoutGraph, type Point } from '../lib/layout'
import { FIR_CUT_PATH, FIR_PATH, plantFirs } from '../lib/scenery'
import Icon from './Icon.vue'
import PlaceGlyph from './PlaceGlyph.vue'
import {
  describeMarks,
  awaitsBurial,
  canAssassinate,
  canDevour,
  canShoot,
  corpseOf,
  knownLovers,
  canMark,
  canMoveTo,
  canProtect,
  canReport,
  canResurrect,
  canSee,
  canTeleport,
  capacityOf,
  corpsesOn,
  canVote,
  isMayor,
  voteLabel,
  initials,
  knownRoleLabel,
  type MarksByTarget,
  neighbours,
  occupants,
  playerHue,
  roleColor,
  headcounts,
  lonelyPlaces,
  protectionOf,
  recentDepartures,
  reportCountdown,
  seesPlace,
  type MoveCheck,
} from '../lib/game'

const props = withDefaults(
  defineProps<{
    map: GameMap
    game: Game
    meId?: string | null
    cooldownLeft?: number
    /** Moves the player has left this phase; `null` when unknown. */
    movesLeft?: number | null
    busy?: boolean
    marks?: MarksByTarget | null
    roles?: GameRole[] | null
    /** Current time (epoch ms), for the hunter's shot and the departures. */
    now?: number
  }>(),
  { meId: null, cooldownLeft: 0, movesLeft: null, busy: false, marks: null, roles: null, now: () => Date.now() },
)
const emit = defineEmits<{
  move: [place: string]
  shoot: [playerId: string]
  devour: [playerId: string]
  vote: [playerId: string]
  mark: [playerId: string]
  see: [playerId: string]
  protect: [playerId: string]
  teleport: [place: string]
  assassinate: [playerId: string]
  resurrect: [playerId: string]
  report: [playerId: string]
}>()

/** Size of the drawing: wide, or upright on a narrow screen. */
const narrowScreen = typeof window.matchMedia === 'function' ? window.matchMedia('(max-width: 639px)') : null
const narrow = ref(narrowScreen?.matches ?? false)
const onScreenChange = (event: MediaQueryListEvent) => (narrow.value = event.matches)
const size = computed(() => (narrow.value ? { width: 620, height: 740 } : { width: 1000, height: 640 }))
/** Room above and below the places, for their rim and their names. */
const TOP = 16
const BOTTOM = 40
const viewHeight = computed(() => size.value.height + TOP + BOTTOM)

/** Where a point of the drawing is on the page, for what is laid over it. */
function onPage(x: number, y: number) {
  return { left: `${(x / size.value.width) * 100}%`, top: `${((y + TOP) / viewHeight.value) * 100}%` }
}

/** Keeps a card within the map: centered on its point, or to one side of it near an edge. */
function shift(x: number): string {
  const ratio = x / size.value.width
  return ratio < 0.25 ? '-translate-x-6' : ratio > 0.75 ? '-translate-x-[calc(100%-1.5rem)]' : '-translate-x-1/2'
}

interface Place extends MapNode {
  x: number
  y: number
  r: number
  /** Living players on the place, among those the viewer sees. */
  here: Player[]
  /** Whether the viewer knows who is on the place (otherwise `here` may miss players). */
  known: boolean
  /** How many players stand there, as far as the viewer knows (they see them, or the little girl counts them). */
  count: number | null
  full: boolean
  mine: boolean
  reachable: boolean
  move: MoveCheck
  /** Warwick's flair, at night: exactly one living player stands there. */
  lonely: boolean
}

/** A corpse drawn on the rim of its place. */
interface CorpseMark {
  playerId: string
  name: string
  place: string
  x: number
  y: number
  /** Whether the viewer (the witch) can bring the player back to life now. */
  resurrectable: boolean
  /** Whether the viewer can report it (alive, on its place), once `reportIn` is over. */
  reportable: boolean
  /** The time left before it may be reported, `null` once it may. */
  reportIn: string | null
}

/** A player who left the viewer's place, drawn where they went. */
interface Ghost {
  playerId: string
  name: string
  to: Place
  x: number
  y: number
  hue: number
  label: string
  avatar: string | null
  /** The arrow, from the rim of the place left to the rim of the other one. */
  arrow: { x1: number; y1: number; x2: number; y2: number }
}

interface Token {
  player: Player
  place: Place
  x: number
  y: number
  hue: number
  label: string
  avatar: string | null
  isMe: boolean
  /** Whether they are in voice on Discord; `null`: unknown, not shown. */
  inVoice: boolean | null
  isMayor: boolean
  /** Whether the viewer voted for them today. */
  myVote: boolean
  /** Whether the pack marked them tonight (only the werewolves know the marks). */
  marked: boolean
  /** Whether the viewer can vote against them, or mark them, now. */
  votable: boolean
  markable: boolean
  /** Whether the viewer (a seer) can see their role, or (the bodyguard) protect them, now. */
  seeable: boolean
  protectable: boolean
  /** Whether the viewer (the assassin) can kill them now. */
  assassinable: boolean
  /** Whether the viewer (the white werewolf) can devour them, or (a dead hunter) shoot them, now. */
  devourable: boolean
  shootable: boolean
  /** Whether the viewer knows them as a lover (their partner, or one the cupid paired). */
  lover: boolean
  /** Whether the viewer (the bodyguard) protects them for this night, or the coming one. */
  guarded: boolean
}

const positions = computed(() =>
  layoutGraph(props.map.nodes.map((n) => n.name), props.map.edges, size.value),
)
const people = computed(() => occupants(props.game))
const me = computed(() => props.game.players.find((p) => p.id === props.meId) ?? null)
const myNeighbours = computed(() => (me.value?.alive ? neighbours(props.map, me.value.position) : new Set<string>()))
/** Whether the player may move now, wherever to: alive in a running game, not waiting, with a move left. */
const canMoveNow = computed(
  () => props.game.status === 'RUNNING' && Boolean(me.value?.alive) && props.cooldownLeft <= 0 && props.movesLeft !== 0,
)
/**
 * Badge on the player's place: the wait before the next move, or the moves left this phase (`null`: no badge).
 */
const moveBadge = computed<{ text: string; waiting: boolean; title: string } | null>(() => {
  if (props.game.status !== 'RUNNING' || !me.value?.alive || !me.value.position) return null
  const night = props.game.phase === 'NIGHT'
  if (props.movesLeft === 0) {
    return { text: '0', waiting: true, title: `Plus de déplacement avant ${night ? "l'aube" : 'la nuit'}` }
  }
  if (props.cooldownLeft > 0) {
    const seconds = Math.ceil(props.cooldownLeft / 1000)
    return { text: `${seconds}s`, waiting: true, title: `Déplacement possible dans ${seconds} s` }
  }
  if (props.movesLeft == null) return null
  const plural = props.movesLeft > 1 ? 's' : ''
  return { text: String(props.movesLeft), waiting: false, title: `${props.movesLeft} déplacement${plural} possible${plural} cette ${night ? 'nuit' : 'journée'}` }
})

/** Warwick's flair: the places where a single player stood at the last check of the night. */
const lonely = computed(() => {
  if (props.game.status !== 'RUNNING' || props.game.phase !== 'NIGHT') return new Set<string>()
  return new Set(lonelyPlaces(props.game, props.meId))
})
/** The players the little girl counts at night, by place. */
const counted = computed(() => headcounts(props.game, props.meId))
/** The lovers the viewer knows. */
const lovers = computed(() => new Set(knownLovers(props.game, props.meId)))
/** The viewer is dead and their corpse still lies there: they see nothing until it is gone. */
const buried = computed(() => (awaitsBurial(props.game, props.meId) ? corpseOf(props.game, props.meId) : null))
/** The player the viewer (a bodyguard) protects for the night of the current day. */
const guardedId = computed(() => protectionOf(props.game, props.meId, props.game.day)?.playerId ?? null)

function radius(node: MapNode): number {
  return 34 + Math.min(node.capacity, 8) * 5
}

const places = computed<Place[]>(() =>
  props.map.nodes.map((node) => {
    const here = people.value[node.name] ?? []
    const known = seesPlace(props.game, props.meId, node.name)
    const count = known ? here.length : (counted.value[node.name] ?? null)
    return {
      ...node,
      // The size of the circle stays the one of the map; the seats gained during the game only count.
      capacity: capacityOf(props.game, node),
      x: positions.value[node.name]?.x ?? 0,
      y: positions.value[node.name]?.y ?? 0,
      r: radius(node),
      here,
      known,
      count,
      // Around the viewer, the backend says which places are full, without saying who is there.
      full: (count !== null && count >= capacityOf(props.game, node)) || Boolean(props.game.fullPlaces?.includes(node.name)),
      mine: Boolean(me.value?.alive && me.value.position === node.name),
      reachable: myNeighbours.value.has(node.name),
      move: canMoveTo(props.map, props.game, props.meId, node.name, props.cooldownLeft),
      lonely: lonely.value.has(node.name),
    }
  }),
)

/** The firs, planted once per map (they do not depend on the game). */
const firs = computed(() => {
  const at = positions.value
  return plantFirs(
    props.map.nodes.map((node) => ({ name: node.name, r: radius(node), ...at[node.name]! })),
    props.map.edges.flatMap(([a, b]) => (at[a] && at[b] ? [[at[a], at[b]] as [Point, Point]] : [])),
    size.value.width,
    size.value.height + BOTTOM,
  )
})

const paths = computed(() =>
  props.map.edges.map(([a, b]) => {
    const from = positions.value[a]
    const to = positions.value[b]
    // The paths of the player's place are highlighted only while they may take one.
    const fromMe = canMoveNow.value && Boolean(me.value?.alive && (me.value.position === a || me.value.position === b))
    return { key: `${a}|${b}`, x1: from?.x, y1: from?.y, x2: to?.x, y2: to?.y, fromMe }
  }),
)

/** Radius of a player's token on the map. */
const TOKEN_R = 18

/** Players whose avatar could not be loaded: their initials are shown instead. */
const brokenAvatars = reactive(new Set<string>())

/** Tokens of the players on each place, on a small circle inside it. */
const tokens = computed<Token[]>(() =>
  places.value.flatMap((place) => {
    const count = place.here.length
    const ring = count <= 1 ? 0 : Math.min(place.r - TOKEN_R - 2, 12 + count * 5)
    return place.here.map((player, i) => {
      const angle = (2 * Math.PI * i) / Math.max(count, 1) - Math.PI / 2
      return {
        player,
        place,
        x: place.x + ring * Math.cos(angle),
        y: place.y + ring * Math.sin(angle),
        hue: playerHue(player.id),
        label: initials(player.name || player.id),
        avatar: player.avatarUrl && !brokenAvatars.has(player.id) ? player.avatarUrl : null,
        isMe: player.id === props.meId,
        inVoice: props.game.inVoice?.includes(player.id) ?? null,
        isMayor: isMayor(props.game, player.id),
        myVote: props.game.status === 'RUNNING' && Boolean(me.value?.votedFor) && me.value?.votedFor === player.id,
        marked: props.game.status === 'RUNNING' && (props.marks?.[player.id]?.length ?? 0) > 0,
        votable: canVote(props.game, props.meId, player, props.roles),
        markable: canMark(props.game, props.meId, player, props.marks, props.roles),
        seeable: canSee(props.game, props.meId, player, props.roles),
        protectable: canProtect(props.game, props.meId, player, props.roles),
        assassinable: canAssassinate(props.game, props.meId, player, props.roles),
        devourable: canDevour(props.game, props.meId, player, props.roles),
        shootable: canShoot(props.game, props.meId, player, props.now),
        lover: lovers.value.has(player.id),
        guarded: props.game.status === 'RUNNING' && guardedId.value === player.id,
      }
    })
  }),
)

/** The players who just left the viewer's place, on a small circle inside the place where they went. */
const ghosts = computed<Ghost[]>(() => {
  const departures = recentDepartures(props.game, props.now)
  return departures.flatMap((departure) => {
    const from = places.value.find((p) => p.name === departure.from)
    const to = places.value.find((p) => p.name === departure.to)
    const player = props.game.players.find((p) => p.id === departure.playerId)
    if (!from || !to || !player) return []
    // Beside the players the viewer sees there, or the silhouettes of those they count, if any.
    const group = departures.filter((d) => d.to === departure.to)
    const count = Math.max(to.here.length + group.length, to.count ?? 0)
    const ring = count <= 1 ? 0 : Math.min(to.r - TOKEN_R - 2, 12 + count * 5)
    const angle = (2 * Math.PI * (to.here.length + group.indexOf(departure))) / count - Math.PI / 2
    const length = Math.hypot(to.x - from.x, to.y - from.y) || 1
    const ux = (to.x - from.x) / length
    const uy = (to.y - from.y) / length
    return [
      {
        playerId: player.id,
        name: player.name || player.id,
        to,
        x: to.x + ring * Math.cos(angle),
        y: to.y + ring * Math.sin(angle),
        hue: playerHue(player.id),
        label: initials(player.name || player.id),
        avatar: player.avatarUrl && !brokenAvatars.has(player.id) ? player.avatarUrl : null,
        arrow: {
          x1: from.x + ux * (from.r + 6),
          y1: from.y + uy * (from.r + 6),
          x2: to.x - ux * (to.r + 8),
          y2: to.y - uy * (to.r + 8),
        },
      },
    ]
  })
})

/** The players the little girl counts without seeing them: a silhouette each, but for those she saw go there. */
const silhouettes = computed(() =>
  places.value.flatMap((place) => {
    const count = place.count ?? 0
    const shown = place.here.length + ghosts.value.filter((ghost) => ghost.to.name === place.name).length
    const ring = count <= 1 ? 0 : Math.min(place.r - TOKEN_R - 2, 12 + count * 5)
    return Array.from({ length: Math.max(count - shown, 0) }, (_, i) => {
      const angle = (2 * Math.PI * (shown + i)) / count - Math.PI / 2
      return { key: `${place.name}-${i}`, place: place.name, x: place.x + ring * Math.cos(angle), y: place.y + ring * Math.sin(angle) }
    })
  }),
)

/** The places where a departure or a silhouette is drawn: their drawing fades, like under the players. */
const visited = computed(() => new Set([...ghosts.value.map((ghost) => ghost.to.name), ...silhouettes.value.map((s) => s.place)]))

/** Radius of a corpse's mark. */
const CORPSE_R = 11

/** The corpses, on the bottom-left rim of their place, one after the other along the circle. */
const corpseMarks = computed<CorpseMark[]>(() =>
  places.value.flatMap((place) =>
    corpsesOn(props.game, place.name).map((corpse, i) => {
      const angle = ((135 + i * 20) * Math.PI) / 180
      const player = props.game.players.find((p) => p.id === corpse.playerId)
      return {
        playerId: corpse.playerId,
        name: player?.name || corpse.playerId,
        place: place.name,
        x: place.x + place.r * Math.cos(angle),
        y: place.y + place.r * Math.sin(angle),
        resurrectable: canResurrect(props.game, props.meId, player, props.roles),
        reportable: canReport(props.game, props.meId, corpse),
        reportIn: reportCountdown(corpse, props.now),
      }
    }),
  ),
)

/** The corpse whose menu is open, and whether a click locked it (it then stays open until a click elsewhere). */
const openCorpseId = ref<string | null>(null)
const corpsePinned = ref(false)
let corpseHideTimer: ReturnType<typeof setTimeout> | undefined
const openCorpse = computed(() => corpseMarks.value.find((c) => c.playerId === openCorpseId.value) ?? null)
const corpseCard = ref<HTMLElement | null>(null)

/** Whether the viewer can do something with the corpse now. */
const usable = (corpse: CorpseMark) => (corpse.reportable && !corpse.reportIn) || corpse.resurrectable

function openCorpseMenu(corpse: CorpseMark) {
  clearTimeout(corpseHideTimer)
  if (openCorpseId.value !== corpse.playerId) corpsePinned.value = false
  openCorpseId.value = corpse.playerId
}

function closeCorpseMenu() {
  clearTimeout(corpseHideTimer)
  openCorpseId.value = null
  corpsePinned.value = false
}

/** The mouse left the corpse or its menu: the menu closes soon, unless locked or the mouse comes back onto it. */
function leaveCorpse() {
  if (corpsePinned.value) return
  clearTimeout(corpseHideTimer)
  corpseHideTimer = setTimeout(closeCorpseMenu, HIDE_DELAY_MS)
}

function stayOnCorpse() {
  clearTimeout(corpseHideTimer)
}

/** A click on the corpse locks its menu, or unlocks it. */
function onCorpseClick(corpse: CorpseMark) {
  const wasPinned = corpsePinned.value && openCorpseId.value === corpse.playerId
  openCorpseMenu(corpse)
  corpsePinned.value = !wasPinned
}

function onCorpseAction(action: 'report' | 'resurrect', corpse: CorpseMark) {
  closeCorpseMenu()
  if (action === 'report') emit('report', corpse.playerId)
  else emit('resurrect', corpse.playerId)
}

function corpseTitle(corpse: CorpseMark): string {
  return `Corps de ${corpse.name}`
}

const corpseCardStyle = computed(() => {
  const corpse = openCorpse.value
  if (!corpse) return undefined
  return onPage(corpse.x, corpse.y + CORPSE_R + 6)
})

// The menu of a corpse that is gone (reported, brought back, or out of sight) closes.
watch(openCorpse, (corpse) => {
  if (!corpse && openCorpseId.value) closeCorpseMenu()
})

// --- Trickster werewolf: the button of each place ---

/** Half the width of the button of a place, once it asks for a confirmation. */
const CONFIRM_HALF = 52

/** The place whose button waits for a second click: everybody there will be moved, it cannot be taken back. */
const armedPlace = ref<string | null>(null)

/** The buttons of the places, on their rim, top right; none unless the viewer may teleport now. */
const teleportButtons = computed(() => {
  if (!canTeleport(props.game, props.meId, props.roles)) return []
  return places.value.map((place) => {
    const armed = armedPlace.value === place.name
    const x = place.x + place.r * Math.SQRT1_2
    return {
      place: place.name,
      armed,
      // Once wide, it stays within the map.
      x: armed ? Math.min(Math.max(x, CONFIRM_HALF + 4), size.value.width - CONFIRM_HALF - 4) : x,
      y: place.y - place.r * Math.SQRT1_2,
    }
  })
})
watch(() => teleportButtons.value.length, () => (armedPlace.value = null))

function onTeleportClick(place: string) {
  if (props.busy) return
  if (armedPlace.value === place) {
    armedPlace.value = null
    emit('teleport', place)
  } else {
    armedPlace.value = place
  }
}

// --- Card of the hovered player ---

const root = ref<HTMLElement | null>(null)
/** The player whose card is open (the token is found again after each update of the game). */
const hoveredId = ref<string | null>(null)
/** Whether the card was opened by a click: it then stays open until a click elsewhere. */
const pinned = ref(false)
/** The action waiting for confirmation, e.g. `mark:bob` (a mark or a murder cannot be taken back). */
const confirming = ref<string | null>(null)
const hovered = computed(() => tokens.value.find((t) => t.player.id === hoveredId.value) ?? null)

let hideTimer: ReturnType<typeof setTimeout> | undefined
/** Time to go from the token onto its card before it closes. */
const HIDE_DELAY_MS = 180

function open(token: Token) {
  clearTimeout(hideTimer)
  if (hoveredId.value !== token.player.id) {
    pinned.value = false
    confirming.value = null
  }
  hoveredId.value = token.player.id
}

function close() {
  clearTimeout(hideTimer)
  hoveredId.value = null
  pinned.value = false
  confirming.value = null
}

function leave() {
  if (pinned.value) return
  clearTimeout(hideTimer)
  hideTimer = setTimeout(close, HIDE_DELAY_MS)
}

function stay() {
  clearTimeout(hideTimer)
}

function onTokenClick(token: Token) {
  if (token.place.move.ok && !props.busy) {
    emit('move', token.place.name)
    return
  }
  const wasPinned = pinned.value && hoveredId.value === token.player.id
  open(token)
  pinned.value = !wasPinned
}

/** A click on the card locks it (and so does a first click on "Marquer", while the confirmation waits). */
function pin() {
  clearTimeout(hideTimer)
  pinned.value = true
}

/**
 * While the card is not locked, the mouse goes "through" it: passing over a token hidden by the card opens that
 * player's card. Not over a button of the card, which stays usable.
 */
function onCardMove(event: MouseEvent) {
  if (pinned.value || typeof document.elementsFromPoint !== 'function') return
  const below = document.elementsFromPoint(event.clientX, event.clientY)
  if (below.some((el) => el.closest('button'))) return
  const id = below.map((el) => el.closest('[data-token]')?.getAttribute('data-token')).find(Boolean)
  const token = id ? tokens.value.find((t) => t.player.id === id) : undefined
  if (token && token.player.id !== hoveredId.value) open(token)
}

// The card of a player who left the viewer's sight closes.
watch(hovered, (token) => {
  if (!token && hoveredId.value) close()
})

const card = ref<HTMLElement | null>(null)
/** A click anywhere but on the card or a token unlocks (and closes) the card. */
function onDocumentPointerDown(event: PointerEvent) {
  const target = event.target as Element | null
  // A click elsewhere closes the menu of a corpse.
  if (openCorpseId.value && !corpseCard.value?.contains(target) && !target?.closest?.('[data-corpse]')) {
    closeCorpseMenu()
  }
  // So does it cancel a teleportation waiting for its confirmation.
  if (armedPlace.value && !target?.closest?.('[data-teleport]')) armedPlace.value = null
  if (!pinned.value) return
  if (card.value?.contains(target)) return
  if (target?.closest?.('[data-token]') && root.value?.contains(target)) return
  close()
}
onMounted(() => {
  document.addEventListener('pointerdown', onDocumentPointerDown)
  narrowScreen?.addEventListener('change', onScreenChange)
})
onBeforeUnmount(() => {
  narrowScreen?.removeEventListener('change', onScreenChange)
  document.removeEventListener('pointerdown', onDocumentPointerDown)
  clearTimeout(hideTimer)
  clearTimeout(corpseHideTimer)
})

/** Above the token, or below it near the top of the map. */
const cardBelow = computed(() => Boolean(hovered.value && hovered.value.y < size.value.height * 0.3))
const cardStyle = computed(() => {
  const token = hovered.value
  if (!token) return undefined
  const y = cardBelow.value ? token.y + TOKEN_R + 6 : token.y - TOKEN_R - 6
  return onPage(token.x, y)
})

/** "2 marques (dont la tienne)": how many werewolves marked the player tonight, not who. */
function markedBy(player: Player): string | null {
  return describeMarks(props.marks, player.id, props.meId)
}

function onVote(token: Token) {
  emit('vote', token.player.id)
}

type Confirmed = 'mark' | 'assassinate' | 'devour' | 'shoot'

function confirmThen(action: Confirmed, token: Token) {
  const key = `${action}:${token.player.id}`
  if (confirming.value === key) {
    confirming.value = null
    if (action === 'mark') emit('mark', token.player.id)
    else if (action === 'devour') emit('devour', token.player.id)
    else if (action === 'shoot') emit('shoot', token.player.id)
    else emit('assassinate', token.player.id)
  } else {
    confirming.value = key
    pin()
  }
}

const isConfirming = (action: Confirmed, token: Token) => confirming.value === `${action}:${token.player.id}`

/** Whether the viewer can act on the player now (vote, mark, see, protect, assassinate). */
function acts(token: Token): boolean {
  return token.votable || token.markable || token.seeable || token.protectable || token.assassinable || token.devourable || token.shootable
}

function tokenCursor(token: Token): string {
  const clickable = (token.place.move.ok || acts(token)) && !props.busy
  return clickable ? 'cursor-pointer' : 'cursor-default'
}

function placeTitle(place: Place): string {
  const count = `${place.count ?? '?'}/${place.capacity}`
  const hint = place.move.ok
    ? ' · cliquer pour y aller'
    : place.mine && moveBadge.value
      ? ` · ${moveBadge.value.title}`
      : place.reachable
        ? ` · ${place.move.reason}`
        : ''
  const flair = place.lonely ? ' · un joueur seul (ton flair)' : ''
  const full = place.full && !place.known ? ' · plein' : ''
  return `${place.name} — ${count}${full}${flair}${hint}`
}

function onPlaceClick(place: Place) {
  if (place.move.ok && !props.busy) {
    emit('move', place.name)
  }
}
</script>

<template>
  <div ref="root" class="relative">
    <svg :viewBox="`0 ${-TOP} ${size.width} ${viewHeight}`" class="land block h-auto w-full select-none" role="group" :aria-label="`Carte ${map.name}`">
      <defs>
        <!-- Round crop of the avatars, relative to each image's box. -->
        <clipPath id="avatar-clip" clipPathUnits="objectBoundingBox">
          <circle cx="0.5" cy="0.5" r="0.5" />
        </clipPath>
        <marker id="departure-arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="4" markerHeight="4" orient="auto">
          <path d="M0 0 L10 5 L0 10 Z" fill="var(--color-dusk)" />
        </marker>
      </defs>

      <!-- The roads, then the way out of the player's place, while they may take it. -->
      <path
        v-for="path in paths"
        :key="`road-${path.key}`"
        :d="`M${path.x1} ${path.y1}L${path.x2} ${path.y2}`"
        stroke="var(--map-road)" stroke-width="18" stroke-linecap="round"
      />
      <line
        v-for="path in paths"
        :key="path.key"
        :x1="path.x1" :y1="path.y1" :x2="path.x2" :y2="path.y2"
        :stroke="path.fromMe ? 'var(--map-go)' : 'var(--map-clearing)'"
        :stroke-width="path.fromMe ? 3.5 : 2"
        :stroke-dasharray="path.fromMe ? '10 8' : undefined"
        stroke-linecap="round"
      />

      <g class="pointer-events-none" data-test="scenery">
        <g v-for="(fir, i) in firs" :key="i" :transform="`translate(${fir.x} ${fir.y}) scale(${fir.scale})`">
          <path :d="FIR_PATH" fill="var(--map-fir)" />
          <path :d="FIR_CUT_PATH" fill="var(--map-fir-cut)" />
        </g>
      </g>

      <g
        v-for="place in places"
        :key="place.name"
        :data-place="place.name"
        :class="place.move.ok && !busy ? 'cursor-pointer' : 'cursor-default'"
        :role="place.move.ok ? 'button' : undefined"
        :tabindex="place.move.ok ? 0 : undefined"
        :aria-label="placeTitle(place)"
        @mousedown.prevent
        @click="onPlaceClick(place)"
        @keydown.enter.prevent="onPlaceClick(place)"
        @keydown.space.prevent="onPlaceClick(place)"
      >
        <title>{{ placeTitle(place) }}</title>
        <circle
          :cx="place.x" :cy="place.y" :r="place.r"
          fill="var(--map-clearing)"
          :stroke="place.mine || place.move.ok ? 'var(--map-go)' : place.full ? '#b32626' : 'var(--map-rim)'"
          :stroke-width="place.mine || place.full ? 5 : place.move.ok ? 4 : 2.5"
          :stroke-dasharray="place.move.ok ? '6 6' : undefined"
          :class="(place.move.ok || place.mine) && 'halo'"
        />
        <g
          :transform="`translate(${place.x} ${place.y}) scale(${place.r / 34})`"
          :opacity="place.here.length || visited.has(place.name) ? 0.28 : 1"
          class="pointer-events-none"
        >
          <PlaceGlyph :place="place.name" />
        </g>
        <circle :cx="place.x" :cy="place.y" :r="place.r + 8" class="focus-ring" />
        <!-- Warwick's flair: a single player stands here. -->
        <g v-if="place.lonely" class="pointer-events-none" data-test="lonely">
          <circle
            :cx="place.x" :cy="place.y" :r="place.r + 9"
            fill="none" stroke="var(--color-wolf)" stroke-width="3.500" stroke-dasharray="4 7"
            class="animate-pulse"
          />
          <rect
            :x="place.x + place.r * 0.72 - 32" :y="place.y + place.r * 0.72 - 13"
            width="64" height="26" rx="13"
            fill="#b32626" stroke="var(--map-outline)" stroke-width="2"
          />
          <text
            :x="place.x + place.r * 0.72 - 6" :y="place.y + place.r * 0.72 + 5"
            text-anchor="start"
            class="fill-white text-[14px] font-bold"
          >seul</text>
          <Icon name="person" class="text-white" :at="{ x: place.x + place.r * 0.72 - 17, y: place.y + place.r * 0.72, size: 14 }" />
        </g>
        <text
          :x="place.x" :y="place.y + place.r + 25"
          text-anchor="middle"
          class="name font-display text-[27px] font-medium"
        >{{ place.name }}</text>
        <text
          :x="place.x" :y="place.y + place.r + 44"
          text-anchor="middle"
          :class="place.full && 'full'"
          class="name text-[17px] font-bold tabular-nums"
        >{{ place.count !== null ? `${place.count}/${place.capacity}` : place.full ? 'plein' : `?/${place.capacity}` }}</text>
        <!-- On the player's place: moves left this phase (gold), or why they cannot move now (dark). -->
        <g v-if="place.mine && moveBadge" class="pointer-events-none" data-test="move-badge" :data-waiting="moveBadge.waiting">
          <rect
            :x="place.x - 30" :y="place.y - place.r - 25"
            width="60" height="26" rx="13"
            :fill="moveBadge.waiting ? 'var(--color-panel)' : '#f4c443'"
            stroke="var(--print-dark)" stroke-width="1.500"
          />
          <text
            :x="place.x - 1" :y="place.y - place.r - 6.500"
            text-anchor="start"
            :class="moveBadge.waiting ? 'fill-ink' : 'fill-on-glow'"
            class="text-[14px] font-bold tabular-nums"
          >{{ moveBadge.text }}</text>
          <Icon
            :name="moveBadge.waiting && moveBadge.text !== '0' ? 'hourglass' : 'steps'"
            :class="moveBadge.waiting ? 'text-ink' : 'text-on-glow'"
            :at="{ x: place.x - 13, y: place.y - place.r - 12, size: 15 }"
          />
        </g>
      </g>

      <!-- Players the little girl counts without knowing who they are; the clicks go to the place. -->
      <g
        v-for="silhouette in silhouettes"
        :key="`silhouette-${silhouette.key}`"
        :data-silhouette="silhouette.place"
        class="pointer-events-none"
        opacity="0.55"
      >
        <circle :cx="silhouette.x" :cy="silhouette.y" :r="TOKEN_R" fill="#6b7280" stroke="var(--print-dark)" stroke-width="2" />
        <Icon name="person" class="text-white" :at="{ x: silhouette.x, y: silhouette.y, size: 20 }" />
      </g>

      <!-- Corpses found on the viewer's place; clicking one opens its menu. -->
      <g
        v-for="corpse in corpseMarks"
        :key="`corpse-${corpse.playerId}`"
        :data-corpse="corpse.playerId"
        :data-usable="usable(corpse)"
        class="cursor-pointer"
        @mouseenter="openCorpseMenu(corpse)"
        @mouseleave="leaveCorpse"
        @click.stop="onCorpseClick(corpse)"
      >
        <title>{{ corpseTitle(corpse) }}</title>
        <circle
          v-if="usable(corpse)"
          :cx="corpse.x" :cy="corpse.y" :r="CORPSE_R + 5"
          fill="none"
          :stroke="openCorpseId === corpse.playerId ? 'var(--map-go)' : 'var(--color-solo)'"
          :stroke-width="openCorpseId === corpse.playerId ? 3 : 2"
          :stroke-dasharray="openCorpseId === corpse.playerId ? undefined : '4 4'"
          :class="openCorpseId === corpse.playerId ? '' : 'animate-pulse'"
        />
        <circle :cx="corpse.x" :cy="corpse.y" :r="CORPSE_R" fill="var(--color-panel)" stroke="var(--print-dark)" stroke-width="2" />
        <Icon name="skull" class="pointer-events-none text-ink" :at="{ x: corpse.x, y: corpse.y, size: 15 }" />
      </g>

      <!-- Players who just left the viewer's place: an arrow, and their faded token where they went. -->
      <g
        v-for="ghost in ghosts"
        :key="`departure-${ghost.playerId}`"
        :data-departure="ghost.playerId"
        :data-to="ghost.to.name"
        :class="ghost.to.move.ok && !busy ? 'cursor-pointer' : 'cursor-default'"
        @click="onPlaceClick(ghost.to)"
      >
        <title>{{ ghost.name }} est parti vers {{ ghost.to.name }}</title>
        <path
          :d="`M${ghost.arrow.x1} ${ghost.arrow.y1} L${ghost.arrow.x2} ${ghost.arrow.y2}`"
          fill="none" stroke="var(--color-dusk)" stroke-width="5" stroke-dasharray="12 8"
          marker-end="url(#departure-arrow)"
          class="pointer-events-none"
        />
        <g opacity="0.6">
          <circle :cx="ghost.x" :cy="ghost.y" :r="TOKEN_R" :fill="`hsl(${ghost.hue} 45% 38%)`" />
          <image
            v-if="ghost.avatar"
            :href="ghost.avatar"
            :x="ghost.x - TOKEN_R" :y="ghost.y - TOKEN_R"
            :width="TOKEN_R * 2" :height="TOKEN_R * 2"
            clip-path="url(#avatar-clip)"
            preserveAspectRatio="xMidYMid slice"
            @error="brokenAvatars.add(ghost.playerId)"
          />
          <text v-else :x="ghost.x" :y="ghost.y + 5" text-anchor="middle" class="fill-white text-[13px] font-bold">{{ ghost.label }}</text>
        </g>
        <circle :cx="ghost.x" :cy="ghost.y" :r="TOKEN_R" fill="none" stroke="var(--color-dusk)" stroke-width="2" stroke-dasharray="4 3" />
      </g>

      <!-- Tokens above the places, outside their group: hovering one opens the player's card only. -->
      <g
        v-for="token in tokens"
        :key="token.player.id"
        :data-token="token.player.id"
        :aria-label="token.inVoice === null ? token.player.name : `${token.player.name}, ${token.inVoice ? 'en vocal' : 'pas en vocal'}`"
        role="button"
        tabindex="0"
        :class="tokenCursor(token)"
        @mousedown.prevent
        @keydown.enter.prevent="onTokenClick(token)"
        @keydown.space.prevent="onTokenClick(token)"
        @keydown.esc="close"
        @mouseenter="open(token)"
        @mouseleave="leave"
        @click="onTokenClick(token)"
      >
        <!-- Halo of the player whose card is open, or who can be voted against / marked now. -->
        <circle
          v-if="hoveredId === token.player.id || acts(token)"
          :cx="token.x" :cy="token.y" :r="TOKEN_R + 5"
          fill="none"
          :stroke="token.markable || token.devourable ? 'var(--color-wolf)' : token.assassinable ? 'var(--color-solo)' : token.seeable && !token.shootable ? 'var(--color-dusk)' : token.protectable ? 'var(--color-village)' : 'var(--map-go)'"
          :stroke-width="hoveredId === token.player.id ? 3 : 2"
          :stroke-dasharray="hoveredId === token.player.id ? undefined : '4 4'"
          class="pointer-events-none"
        />
        <circle :cx="token.x" :cy="token.y" :r="TOKEN_R" :fill="`hsl(${token.hue} 45% 38%)`" />
        <image
          v-if="token.avatar"
          :href="token.avatar"
          :x="token.x - TOKEN_R" :y="token.y - TOKEN_R"
          :width="TOKEN_R * 2" :height="TOKEN_R * 2"
          clip-path="url(#avatar-clip)"
          preserveAspectRatio="xMidYMid slice"
          class="pointer-events-none"
          @error="brokenAvatars.add(token.player.id)"
        />
        <text v-else :x="token.x" :y="token.y + 5" text-anchor="middle" class="pointer-events-none fill-white text-[13px] font-bold">
          {{ token.label }}
        </text>
        <!-- Ring on top of the avatar: gold for the player, dark for the others. -->
        <circle
          :cx="token.x" :cy="token.y" :r="TOKEN_R"
          fill="none"
          :stroke="token.isMe ? '#f4c443' : 'var(--print-dark)'"
          :stroke-width="token.isMe ? 4 : 2"
        />
        <circle v-if="token.isMe" :cx="token.x" :cy="token.y" :r="TOKEN_R + 2.5" fill="none" stroke="var(--print-dark)" stroke-width="1.500" />
        <circle :cx="token.x" :cy="token.y" :r="TOKEN_R + 8" class="focus-ring" />
        <!-- In voice on Discord or not: bottom right, or bottom center when the shield of the bodyguard is there. -->
        <g
          v-if="token.inVoice !== null"
          class="pointer-events-none"
          data-test="token-voice"
          :data-connected="token.inVoice"
          :transform="token.guarded ? `translate(${token.x} ${token.y + TOKEN_R + 2})` : `translate(${token.x + TOKEN_R * 0.75} ${token.y + TOKEN_R * 0.75})`"
        >
          <circle r="7.5" :fill="token.inVoice ? 'var(--color-voice)' : 'var(--color-wolf-fill)'" stroke="var(--print-dark)" stroke-width="1.500" />
          <Icon :name="token.inVoice ? 'mic' : 'micOff'" class="text-white" :at="{ x: 0, y: 0, size: 10.5 }" />
        </g>
        <!-- The mayor: a medal at the top of the token. -->
        <g v-if="token.isMayor" class="pointer-events-none" data-test="token-mayor">
          <circle :cx="token.x" :cy="token.y - TOKEN_R" r="8.5" fill="#f4c443" stroke="var(--print-dark)" stroke-width="2" />
          <Icon name="mayor" class="text-on-glow" :at="{ x: token.x, y: token.y - TOKEN_R, size: 12 }" />
        </g>
        <!-- Badges: the viewer's vote (gold), a mark of the pack (red). -->
        <g v-if="token.myVote" class="pointer-events-none" data-test="token-my-vote">
          <circle :cx="token.x + TOKEN_R * 0.75" :cy="token.y - TOKEN_R * 0.75" r="7" fill="#f4c443" stroke="var(--print-dark)" stroke-width="2" />
          <text :x="token.x + TOKEN_R * 0.75" :y="token.y - TOKEN_R * 0.75 + 3.5" text-anchor="middle" class="fill-on-glow text-[10px] font-bold">✓</text>
        </g>
        <g v-if="token.lover" class="pointer-events-none" data-test="token-lover">
          <circle :cx="token.x - TOKEN_R * 0.75" :cy="token.y + TOKEN_R * 0.75" r="8" fill="#831843" stroke="var(--print-dark)" stroke-width="2" />
          <Icon name="heart" class="text-white" :at="{ x: token.x - TOKEN_R * 0.75, y: token.y + TOKEN_R * 0.75 + 0.5, size: 10 }" />
        </g>
        <g v-if="token.guarded" class="pointer-events-none" data-test="token-guarded">
          <circle :cx="token.x + TOKEN_R * 0.75" :cy="token.y + TOKEN_R * 0.75" r="8" fill="#065f46" stroke="var(--print-dark)" stroke-width="2" />
          <Icon name="shield" class="text-white" :at="{ x: token.x + TOKEN_R * 0.75, y: token.y + TOKEN_R * 0.75, size: 10 }" />
        </g>
        <circle
          v-if="token.marked"
          :cx="token.x - TOKEN_R * 0.75" :cy="token.y - TOKEN_R * 0.75" r="6"
          fill="#d9362b" stroke="var(--print-dark)" stroke-width="2"
          class="pointer-events-none"
          data-test="token-marked"
        />
      </g>

      <!-- The trickster werewolf's buttons, above everything else: clicking one does not move to the place. -->
      <g
        v-for="button in teleportButtons"
        :key="`teleport-${button.place}`"
        :data-teleport="button.place"
        :data-armed="button.armed"
        :class="busy ? 'cursor-default' : 'cursor-pointer'"
        role="button"
        tabindex="0"
        :aria-disabled="busy"
        :aria-label="button.armed ? `Confirmer la téléportation : ${button.place}` : `Téléporter les joueurs : ${button.place}`"
        @mousedown.prevent
        @click.stop="onTeleportClick(button.place)"
        @keydown.enter.prevent="onTeleportClick(button.place)"
        @keydown.space.prevent="onTeleportClick(button.place)"
        @keydown.esc="armedPlace = null"
      >
        <title>{{ button.armed ? 'Cliquer encore pour confirmer' : `Téléporter tous les joueurs présents : ${button.place}` }}</title>
        <template v-if="button.armed">
          <rect
            :x="button.x - CONFIRM_HALF" :y="button.y - 16"
            :width="CONFIRM_HALF * 2" height="32" rx="16"
            fill="var(--color-wolf-fill)" stroke="var(--print-dark)" stroke-width="2"
          />
          <text :x="button.x" :y="button.y + 5" text-anchor="middle" class="fill-white text-[15px] font-bold">Confirmer ?</text>
        </template>
        <template v-else>
          <circle :cx="button.x" :cy="button.y" r="16" fill="var(--color-panel)" stroke="var(--color-dusk)" stroke-width="2.500" />
          <Icon name="teleport" class="pointer-events-none text-ink" :at="{ x: button.x, y: button.y, size: 19 }" />
        </template>
        <circle :cx="button.x" :cy="button.y" r="21" class="focus-ring" />
      </g>
    </svg>

    <!-- A dead player whose corpse still lies on the map sees nothing: they may yet be brought back to life. -->
    <div
      v-if="buried"
      class="pointer-events-none absolute inset-0 flex items-center justify-center bg-ground/85 p-6 text-center"
      data-test="burial-veil"
    >
      <div class="max-w-sm space-y-1">
        <p class="font-display text-2xl text-ink"><Icon name="skull" /> Ton corps gît à {{ buried.place }}</p>
        <p class="text-sm text-ink-soft">Tant qu'il n'a pas été signalé ou n'a pas disparu, tu ne vois plus rien : on pourrait encore te ramener à la vie.</p>
      </div>
    </div>

    <!-- Menu of a corpse: report it, or (the witch) bring the player back. -->
    <div
      v-if="openCorpse"
      ref="corpseCard"
      role="dialog"
      :aria-label="`Corps de ${openCorpse.name}`"
      data-test="corpse-menu"
      class="absolute z-20 rounded-md border bg-panel px-3 py-2 text-sm"
      :class="[shift(openCorpse.x), corpsePinned ? 'border-accent' : 'border-line']"
      :style="corpseCardStyle"
      :data-pinned="corpsePinned"
      @mouseenter="stayOnCorpse"
      @mouseleave="leaveCorpse"
      @click="corpsePinned = true"
    >
      <p class="whitespace-nowrap font-bold text-ink"><Icon name="skull" /> Corps de {{ openCorpse.name }}</p>
      <p class="mt-0.5 whitespace-nowrap text-xs text-ink-soft">Personne n'a encore signalé sa mort.</p>
      <div v-if="openCorpse.reportable || openCorpse.resurrectable" class="mt-2 flex gap-2">
        <button
          v-if="openCorpse.reportable"
          class="btn-ghost whitespace-nowrap px-3 py-1 text-xs"
          :disabled="busy || openCorpse.reportIn !== null"
          data-test="corpse-report"
          @click.stop="onCorpseAction('report', openCorpse)"
        >
          <Icon name="bell" /> Signaler<span v-if="openCorpse.reportIn" class="tabular-nums"> dans {{ openCorpse.reportIn }}</span>
        </button>
        <button
          v-if="openCorpse.resurrectable"
          class="btn-ghost whitespace-nowrap px-3 py-1 text-xs"
          :disabled="busy"
          data-test="corpse-resurrect"
          @click.stop="onCorpseAction('resurrect', openCorpse)"
        >
          <Icon name="potion" /> Ressusciter
        </button>
      </div>
    </div>

    <div
      v-if="hovered"
      role="dialog"
      :aria-label="hovered.player.name"
      data-test="token-tooltip"
      class="absolute z-20 rounded-md border bg-panel px-3 py-2 text-sm"
      :class="[shift(hovered.x), cardBelow ? '' : '-translate-y-full', pinned ? 'border-accent' : 'border-line']"
      :style="cardStyle"
      :data-pinned="pinned"
      ref="card"
      @mouseenter="stay"
      @mouseleave="leave"
      @mousemove="onCardMove"
      @click="pin"
    >
      <p class="whitespace-nowrap font-bold text-ink" data-test="token-name">
        {{ hovered.player.name || hovered.player.id }}
        <span v-if="hovered.isMe" class="font-normal text-accent">(toi)</span>
      </p>
      <p v-if="knownRoleLabel(hovered.player) || hovered.myVote || hovered.player.voted || hovered.marked" class="mt-0.5 space-x-3 whitespace-nowrap text-xs text-ink-soft">
        <span v-if="knownRoleLabel(hovered.player)" :class="roleColor(hovered.player.role, hovered.player.team)">{{ knownRoleLabel(hovered.player) }}</span>
        <span v-if="game.status === 'RUNNING' && game.phase === 'DAY' && hovered.player.voted">a voté</span>
        <span v-if="hovered.myVote" class="text-accent"><Icon name="vote" /> ton vote</span>
        <span v-if="markedBy(hovered.player)" class="text-wolf"><Icon name="wolf" /> {{ markedBy(hovered.player) }}</span>
      </p>
      <p v-if="hovered.isMayor" class="mt-0.5 whitespace-nowrap text-xs text-accent" data-test="token-is-mayor"><Icon name="mayor" /> maire</p>
      <p v-if="hovered.guarded" class="mt-0.5 whitespace-nowrap text-xs text-village"><Icon name="shield" /> sous ta protection</p>
      <p v-if="hovered.lover && !hovered.isMe" class="mt-0.5 whitespace-nowrap text-xs text-couple"><Icon name="heart" /> amoureux</p>
      <div v-if="acts(hovered)" class="mt-2 flex gap-2">
        <button
          v-if="hovered.votable"
          class="btn-ghost px-3 py-1 text-xs"
          :disabled="busy"
          data-test="token-vote"
          @click.stop="onVote(hovered)"
        >
          {{ voteLabel(game, meId) }}
        </button>
        <button
          v-if="hovered.markable"
          class="px-3 py-1 text-xs"
          :class="isConfirming('mark', hovered) ? 'btn-danger' : 'btn-ghost'"
          :disabled="busy"
          data-test="token-mark"
          @click.stop="confirmThen('mark', hovered)"
        >
          {{ isConfirming('mark', hovered) ? 'Confirmer ?' : 'Marquer' }}
        </button>
        <button
          v-if="hovered.assassinable"
          class="whitespace-nowrap px-3 py-1 text-xs"
          :class="isConfirming('assassinate', hovered) ? 'btn-danger' : 'btn-ghost'"
          :disabled="busy"
          data-test="token-assassinate"
          @click.stop="confirmThen('assassinate', hovered)"
        >
          <template v-if="isConfirming('assassinate', hovered)">Confirmer ?</template><template v-else><Icon name="dagger" /> Assassiner</template>
        </button>
        <button
          v-if="hovered.shootable"
          class="whitespace-nowrap px-3 py-1 text-xs"
          :class="isConfirming('shoot', hovered) ? 'btn-danger' : 'btn-primary'"
          :disabled="busy"
          data-test="token-shoot"
          @click.stop="confirmThen('shoot', hovered)"
        >
          <template v-if="isConfirming('shoot', hovered)">Confirmer ?</template><template v-else><Icon name="bow" /> Tirer</template>
        </button>
        <button
          v-if="hovered.devourable"
          class="whitespace-nowrap px-3 py-1 text-xs"
          :class="isConfirming('devour', hovered) ? 'btn-danger' : 'btn-ghost'"
          :disabled="busy"
          data-test="token-devour"
          @click.stop="confirmThen('devour', hovered)"
        >
          <template v-if="isConfirming('devour', hovered)">Confirmer ?</template><template v-else><Icon name="wolf" /> Dévorer</template>
        </button>
        <button
          v-if="hovered.seeable"
          class="btn-ghost whitespace-nowrap px-3 py-1 text-xs"
          :disabled="busy"
          data-test="token-see"
          @click.stop="emit('see', hovered.player.id)"
        >
          <Icon name="eye" /> Sonder
        </button>
        <button
          v-if="hovered.protectable"
          class="btn-ghost whitespace-nowrap px-3 py-1 text-xs"
          :disabled="busy"
          data-test="token-protect"
          @click.stop="emit('protect', hovered.player.id)"
        >
          <Icon name="shield" /> Protéger
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.land {
  background: var(--map-land);
}
/* The names stay readable over the firs and the roads. */
.name {
  fill: var(--map-text);
  stroke: var(--map-outline);
  stroke-width: 5px;
  stroke-linejoin: round;
  paint-order: stroke;
}
.name.full {
  fill: var(--color-wolf);
}
.halo {
  filter: drop-shadow(0 0 7px var(--map-halo));
}
/* The outline of the browser is a square around the drawing: a ring that follows its shape instead, for the keyboard
   only (a click does not give the focus). */
g:focus {
  outline: none;
}
.focus-ring {
  display: none;
  fill: none;
  stroke: var(--color-accent);
  stroke-width: 4px;
  pointer-events: none;
}
g:focus-visible > .focus-ring {
  display: inline;
}
</style>
