<script setup lang="ts">
// The map of a game: places (circles sized by capacity), paths, and the living players the viewer can see
// (while the game runs, only those on the viewer's place). The places where the player can go are
// highlighted; clicking one asks to move there. Hovering a player's token shows their name.
import { computed, reactive, ref } from 'vue'
import type { Game, GameMap, MapNode, Player } from '../api/types'
import { layoutGraph } from '../lib/layout'
import { canMoveTo, initials, neighbours, occupants, playerHue, seesPlace, type MoveCheck } from '../lib/game'

const props = withDefaults(
  defineProps<{
    map: GameMap
    game: Game
    meId?: string | null
    cooldownLeft?: number
    busy?: boolean
  }>(),
  { meId: null, cooldownLeft: 0, busy: false },
)
const emit = defineEmits<{ move: [place: string] }>()

const WIDTH = 1000
const HEIGHT = 640

interface Place extends MapNode {
  x: number
  y: number
  r: number
  /** Living players on the place, among those the viewer sees. */
  here: Player[]
  /** Whether the viewer knows who is on the place (otherwise `here` may miss players). */
  known: boolean
  full: boolean
  mine: boolean
  reachable: boolean
  move: MoveCheck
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
}

const positions = computed(() =>
  layoutGraph(props.map.nodes.map((n) => n.name), props.map.edges, { width: WIDTH, height: HEIGHT }),
)
const people = computed(() => occupants(props.game))
const me = computed(() => props.game.players.find((p) => p.id === props.meId) ?? null)
const myNeighbours = computed(() => (me.value?.alive ? neighbours(props.map, me.value.position) : new Set<string>()))

function radius(node: MapNode): number {
  return 34 + Math.min(node.capacity, 8) * 5
}

const places = computed<Place[]>(() =>
  props.map.nodes.map((node) => {
    const here = people.value[node.name] ?? []
    const known = seesPlace(props.game, props.meId, node.name)
    return {
      ...node,
      x: positions.value[node.name]?.x ?? 0,
      y: positions.value[node.name]?.y ?? 0,
      r: radius(node),
      here,
      known,
      full: known && here.length >= node.capacity,
      mine: Boolean(me.value?.alive && me.value.position === node.name),
      reachable: myNeighbours.value.has(node.name),
      move: canMoveTo(props.map, props.game, props.meId, node.name, props.cooldownLeft),
    }
  }),
)

const paths = computed(() =>
  props.map.edges.map(([a, b]) => {
    const from = positions.value[a]
    const to = positions.value[b]
    const fromMe = Boolean(me.value?.alive && (me.value.position === a || me.value.position === b))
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
      }
    })
  }),
)

/** The token under the mouse: its player's name is shown above it. */
const hovered = ref<Token | null>(null)
const tooltipStyle = computed(() =>
  hovered.value
    ? {
        left: `${(hovered.value.x / WIDTH) * 100}%`,
        top: `${((hovered.value.y - TOKEN_R - 6) / HEIGHT) * 100}%`,
      }
    : undefined,
)

function placeTitle(place: Place): string {
  const count = place.known ? `${place.here.length}/${place.capacity}` : `?/${place.capacity}`
  const hint = place.move.ok ? ' · cliquer pour y aller' : place.reachable ? ` · ${place.move.reason}` : ''
  return `${place.name} — ${count}${hint}`
}

function onPlaceClick(place: Place) {
  if (place.move.ok && !props.busy) {
    emit('move', place.name)
  }
}
</script>

<template>
  <div class="relative">
    <svg :viewBox="`0 0 ${WIDTH} ${HEIGHT}`" class="h-auto w-full select-none" role="img" :aria-label="`Carte ${map.name}`">
      <defs>
        <radialGradient id="place" cx="50%" cy="40%" r="65%">
          <stop offset="0%" stop-color="#26305a" />
          <stop offset="100%" stop-color="#121834" />
        </radialGradient>
        <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
          <feGaussianBlur stdDeviation="6" result="blur" />
          <feMerge><feMergeNode in="blur" /><feMergeNode in="SourceGraphic" /></feMerge>
        </filter>
        <!-- Round crop of the avatars, relative to each image's box. -->
        <clipPath id="avatar-clip" clipPathUnits="objectBoundingBox">
          <circle cx="0.5" cy="0.5" r="0.5" />
        </clipPath>
      </defs>

      <line
        v-for="path in paths"
        :key="path.key"
        :x1="path.x1" :y1="path.y1" :x2="path.x2" :y2="path.y2"
        :stroke="path.fromMe ? '#f5c46b' : '#33406a'"
        :stroke-width="path.fromMe ? 4 : 3"
        :stroke-dasharray="path.fromMe ? '10 8' : undefined"
        stroke-linecap="round"
      />

      <g
        v-for="place in places"
        :key="place.name"
        :data-place="place.name"
        :class="place.move.ok && !busy ? 'cursor-pointer' : 'cursor-default'"
        @click="onPlaceClick(place)"
      >
        <title>{{ placeTitle(place) }}</title>
        <circle
          :cx="place.x" :cy="place.y" :r="place.r"
          fill="url(#place)"
          :stroke="place.mine ? '#f5c46b' : place.move.ok ? '#fbe2a8' : place.full ? '#b32626' : '#33406a'"
          :stroke-width="place.mine || place.move.ok ? 4 : 2"
          :stroke-dasharray="place.move.ok ? '6 6' : undefined"
          :filter="place.move.ok || place.mine ? 'url(#glow)' : undefined"
          class="transition-all"
        />
        <text
          :x="place.x" :y="place.y + place.r + 22"
          text-anchor="middle"
          class="fill-slate-200 font-display text-[22px]"
        >{{ place.name }}</text>
        <text
          :x="place.x + place.r * 0.72" :y="place.y - place.r * 0.72"
          text-anchor="middle"
          :class="place.full ? 'fill-blood-400' : 'fill-slate-400'"
          class="text-[15px] font-semibold"
        >{{ place.known ? place.here.length : '?' }}/{{ place.capacity }}</text>
      </g>

      <!-- Tokens above the places, outside their group: hovering one shows the player's name only. -->
      <g
        v-for="token in tokens"
        :key="token.player.id"
        :data-token="token.player.id"
        :aria-label="token.player.name"
        :class="token.place.move.ok && !busy ? 'cursor-pointer' : 'cursor-default'"
        @mouseenter="hovered = token"
        @mouseleave="hovered = null"
        @click="onPlaceClick(token.place)"
      >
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
          :stroke="token.isMe ? '#f5c46b' : '#070a14'"
          :stroke-width="token.isMe ? 3 : 2"
        />
      </g>
    </svg>

    <div
      v-if="hovered"
      role="tooltip"
      data-test="token-tooltip"
      class="pointer-events-none absolute z-10 -translate-x-1/2 -translate-y-full whitespace-nowrap rounded-lg border border-night-600 bg-night-950/95 px-2.5 py-1 text-sm font-semibold text-slate-100 shadow-lg shadow-black/40"
      :style="tooltipStyle"
    >
      {{ hovered.player.name || hovered.player.id }}
      <span v-if="hovered.isMe" class="font-normal text-moon-400">(toi)</span>
    </div>
  </div>
</template>
