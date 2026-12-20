<script setup>
// The map of a game: places (circles sized by capacity), paths, and the living players on each place.
// The places where the player can go are highlighted; clicking one asks to move there.
import { computed, reactive } from 'vue'
import { layoutGraph } from '../lib/layout.js'
import { canMoveTo, initials, neighbours, occupants, playerHue } from '../lib/game.js'

const props = defineProps({
  map: { type: Object, required: true },
  game: { type: Object, required: true },
  meId: { type: String, default: null },
  cooldownLeft: { type: Number, default: 0 },
  busy: { type: Boolean, default: false },
})
const emit = defineEmits(['move'])

const WIDTH = 1000
const HEIGHT = 640

const positions = computed(() =>
  layoutGraph(props.map.nodes.map((n) => n.name), props.map.edges, { width: WIDTH, height: HEIGHT }),
)
const people = computed(() => occupants(props.game))
const me = computed(() => props.game.players.find((p) => p.id === props.meId) ?? null)
const myNeighbours = computed(() => (me.value?.alive ? neighbours(props.map, me.value.position) : new Set()))

function radius(node) {
  return 34 + Math.min(node.capacity, 8) * 5
}

const places = computed(() =>
  props.map.nodes.map((node) => {
    const here = people.value[node.name] ?? []
    const move = canMoveTo(props.map, props.game, props.meId, node.name, props.cooldownLeft)
    return {
      ...node,
      ...positions.value[node.name],
      r: radius(node),
      here,
      full: here.length >= node.capacity,
      mine: me.value?.alive && me.value.position === node.name,
      reachable: myNeighbours.value.has(node.name),
      move,
    }
  }),
)

const paths = computed(() =>
  props.map.edges.map(([a, b]) => {
    const from = positions.value[a]
    const to = positions.value[b]
    const fromMe = me.value?.alive && (me.value.position === a || me.value.position === b)
    return { key: `${a}|${b}`, x1: from?.x, y1: from?.y, x2: to?.x, y2: to?.y, fromMe }
  }),
)

/** Radius of a player's token on the map. */
const TOKEN_R = 18

/** Players whose avatar could not be loaded: their initials are shown instead. */
const brokenAvatars = reactive(new Set())

/** Tokens of the players on a place, on a small circle inside it. */
function tokens(place) {
  const count = place.here.length
  const ring = count <= 1 ? 0 : Math.min(place.r - TOKEN_R - 2, 12 + count * 5)
  return place.here.map((player, i) => {
    const angle = (2 * Math.PI * i) / Math.max(count, 1) - Math.PI / 2
    return {
      player,
      x: place.x + ring * Math.cos(angle),
      y: place.y + ring * Math.sin(angle),
      hue: playerHue(player.id),
      label: initials(player.name || player.id),
      avatar: player.avatarUrl && !brokenAvatars.has(player.id) ? player.avatarUrl : null,
      isMe: player.id === props.meId,
    }
  })
}

function onPlaceClick(place) {
  if (place.move.ok && !props.busy) {
    emit('move', place.name)
  }
}
</script>

<template>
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
      :stroke-dasharray="path.fromMe ? '10 8' : null"
      stroke-linecap="round"
    />

    <g
      v-for="place in places"
      :key="place.name"
      :data-place="place.name"
      :class="place.move.ok && !busy ? 'cursor-pointer' : 'cursor-default'"
      @click="onPlaceClick(place)"
    >
      <title>{{ place.name }} — {{ place.here.length }}/{{ place.capacity }}{{ place.move.ok ? ' · cliquer pour y aller' : place.reachable ? ' · ' + place.move.reason : '' }}</title>
      <circle
        :cx="place.x" :cy="place.y" :r="place.r"
        fill="url(#place)"
        :stroke="place.mine ? '#f5c46b' : place.move.ok ? '#fbe2a8' : place.full ? '#b32626' : '#33406a'"
        :stroke-width="place.mine || place.move.ok ? 4 : 2"
        :stroke-dasharray="place.move.ok ? '6 6' : null"
        :filter="place.move.ok || place.mine ? 'url(#glow)' : null"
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
      >{{ place.here.length }}/{{ place.capacity }}</text>

      <g v-for="token in tokens(place)" :key="token.player.id" :data-token="token.player.id">
        <title>{{ token.player.name }}{{ token.isMe ? ' (toi)' : '' }}</title>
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
    </g>
  </svg>
</template>
