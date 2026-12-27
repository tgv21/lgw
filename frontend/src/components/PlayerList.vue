<script setup lang="ts">
// The players of a game, the living first: name, role when known (the role of the dead is announced), place when
// seen, when the dead died (and how, for the vote only), who is the mayor; the "Voter" buttons by day and the
// werewolf's "Marquer" buttons at night, with the marks of the
// pack (only given to the werewolves), the seer's "Sonder" and the bodyguard's "Protéger" buttons by day, the
// assassin's "Assassiner" and the trickster werewolf's "Téléporter" at night; on a corpse of the viewer's place, "Signaler" (the death is announced) and the
// witch's "Ressusciter"; the dead mayor's "Nommer maire", to name their successor. A death nobody announced is not shown: the player still looks alive, unless the viewer
// knows (the backend decides).
import { computed, ref } from 'vue'
import type { Game, GameRole, Player } from '../api/types'
import Icon from './Icon.vue'
import PlayerToken from './PlayerToken.vue'
import VoiceBadge from './VoiceBadge.vue'
import {
  describeMarks,
  canAssassinate,
  canDevour,
  canShoot,
  knownLovers,
  canMark,
  canNameSuccessor,
  canProtect,
  canReport,
  canResurrect,
  canSee,
  canTeleport,
  corpseOf,
  canVote,
  isMayor,
  voteLabel,
  deathLabel,
  findPlayer,
  isHidden,
  knownRoleLabel,
  protectionOf,
  reportCountdown,
  roleColor,
  type MarksByTarget,
  VOTE,
} from '../lib/game'

const props = withDefaults(
  defineProps<{ game: Game; meId?: string | null; busy?: boolean; marks?: MarksByTarget | null; roles?: GameRole[] | null; now?: number }>(),
  {
    meId: null,
    busy: false,
    marks: null,
    roles: null,
    now: () => Date.now(),
  },
)
const emit = defineEmits<{
  shoot: [playerId: string]
  devour: [playerId: string]
  mark: [playerId: string]
  vote: [playerId: string]
  see: [playerId: string]
  protect: [playerId: string]
  teleport: [playerId: string]
  assassinate: [playerId: string]
  resurrect: [playerId: string]
  report: [playerId: string]
  successor: [playerId: string]
}>()

/** The player the viewer (a bodyguard) protects tonight, or today for the coming night. */
const protectedId = computed(() => protectionOf(props.game, props.meId, props.game.day)?.playerId ?? null)

type Confirmed = 'mark' | 'assassinate' | 'resurrect' | 'report' | 'shoot' | 'devour' | 'successor'

/** The lovers the viewer knows (their partner, or those the cupid paired). */
const lovers = computed(() => new Set(knownLovers(props.game, props.meId)))

/** The action waiting for confirmation, e.g. `mark:bob` (a mark, a murder, a resurrection cannot be taken back). */
const confirming = ref<string | null>(null)

function confirmThen(action: Confirmed, player: Player) {
  const key = `${action}:${player.id}`
  if (confirming.value === key) {
    confirming.value = null
    if (action === 'mark') emit('mark', player.id)
    else if (action === 'assassinate') emit('assassinate', player.id)
    else if (action === 'shoot') emit('shoot', player.id)
    else if (action === 'devour') emit('devour', player.id)
    else if (action === 'report') emit('report', player.id)
    else if (action === 'successor') emit('successor', player.id)
    else emit('resurrect', player.id)
  } else {
    confirming.value = key
  }
}

const isConfirming = (action: Confirmed, player: Player) => confirming.value === `${action}:${player.id}`

/** For whom the viewer voted today. */
const myVote = () => findPlayer(props.game, props.meId)?.votedFor ?? null

/** The living first (in the order of the game), then the dead, in the order they died. */
const ordered = computed(() => {
  const deaths = (props.game.log ?? [])
    .filter((entry) => entry.type === 'PLAYER_DIED' && entry.playerId)
    .map((entry) => entry.playerId!)
  const deathRank = (id: string) => {
    const rank = deaths.lastIndexOf(id)
    return rank < 0 ? deaths.length : rank
  }
  const living = props.game.players.filter((p) => p.alive)
  const dead = props.game.players.filter((p) => !p.alive).sort((a, b) => deathRank(a.id) - deathRank(b.id))
  return [...living, ...dead]
})

/** "2 marques (dont la tienne)": how many werewolves marked the player tonight, not who. */
function markedBy(player: Player): string | null {
  return describeMarks(props.marks, player.id, props.meId)
}
</script>

<template>
  <ul class="divide-y divide-line">
    <li v-for="player in ordered" :key="player.id" class="flex items-start gap-3 py-3" :data-player="player.id">
      <span class="relative inline-flex">
        <PlayerToken :id="player.id" :name="player.name" :avatar-url="player.avatarUrl" :dead="!player.alive" />
        <VoiceBadge :player-id="player.id" :in-voice="game.inVoice" />
      </span>
      <div class="min-w-0 flex-1">
        <p class="truncate text-sm font-bold" :class="!player.alive && 'text-ink-soft line-through'">
          <span v-if="isMayor(game, player.id)" class="text-accent" title="Maire" data-test="mayor"><Icon name="mayor" /><span class="sr-only">Maire :</span></span>
          {{ player.name }}
          <span v-if="player.id === meId" class="font-normal text-accent">(toi)</span>
        </p>
        <p class="flex flex-wrap gap-x-3 text-xs text-ink-soft">
          <span v-if="knownRoleLabel(player)" :class="roleColor(player.role, player.team)">{{ knownRoleLabel(player) }}</span>
          <span v-else class="italic">Rôle inconnu</span>
          <span v-if="isHidden(player)" class="italic">lieu inconnu</span>
          <span v-else-if="player.alive">{{ player.position }}</span>
          <span v-else class="text-wolf">mort<template v-if="deathLabel(game, player)"> ({{ deathLabel(game, player) }})</template></span>
          <template v-if="!player.alive && corpseOf(game, player.id)">
            <span class="text-ink" data-test="corpse"><Icon name="skull" /> corps à {{ corpseOf(game, player.id)!.place }}, pas encore signalé</span>
          </template>
          <template v-if="game.status === 'RUNNING' && player.alive && player.roleRevealed">
            <span class="text-accent" data-test="revealed">révélé<template v-if="player.lostAbilities?.includes(VOTE)">, ne vote plus</template></span>
          </template>
          <template v-if="game.status === 'RUNNING' && player.alive && protectedId === player.id">
            <span class="text-village" data-test="protected"><Icon name="shield" /> protégé {{ game.phase === 'NIGHT' ? 'cette nuit' : 'la nuit prochaine' }}</span>
          </template>
          <template v-if="lovers.has(player.id)">
            <span class="text-couple" data-test="lover"><Icon name="heart" /> amoureux</span>
          </template>
          <template v-if="game.status === 'RUNNING' && player.alive && markedBy(player)">
            <span class="text-wolf" data-test="marked"><Icon name="wolf" /> {{ markedBy(player) }}</span>
          </template>
        </p>
        <!-- What the viewer can do with them, under their name: there is room for two or three buttons. -->
        <div class="flex flex-wrap items-center gap-2 not-empty:mt-2">
          <span v-if="myVote() === player.id && game.status === 'RUNNING'" class="text-xs font-bold text-accent" data-test="my-vote"><Icon name="vote" /> ton vote</span>
          <button
            v-if="canNameSuccessor(game, meId, player)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('successor', player) ? 'btn-primary' : 'btn-ghost'"
            :disabled="busy"
            data-test="successor"
            @click="confirmThen('successor', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('successor', player)">Confirmer ?</template><template v-else><Icon name="mayor" /> Nommer maire</template>
          </button>
          <button
            v-if="canVote(game, meId, player, roles)"
            class="btn-ghost px-3 py-1.5 text-xs"
            :disabled="busy"
            data-test="vote"
            @click="emit('vote', player.id)"
          >
            {{ voteLabel(game, meId) }}
          </button>
          <button
            v-if="canSee(game, meId, player, roles)"
            class="btn-ghost px-3 py-1.5 text-xs"
            :disabled="busy"
            data-test="see"
            @click="emit('see', player.id)"
          >
            <Icon name="eye" /> Sonder
          </button>
          <button
            v-if="canProtect(game, meId, player, roles)"
            class="btn-ghost px-3 py-1.5 text-xs"
            :disabled="busy"
            data-test="protect"
            @click="emit('protect', player.id)"
          >
            <Icon name="shield" /> Protéger
          </button>
          <button
            v-if="canTeleport(game, meId, player, roles)"
            class="btn-ghost px-3 py-1.5 text-xs"
            :disabled="busy"
            data-test="teleport"
            @click="emit('teleport', player.id)"
          >
            <Icon name="teleport" /> Téléporter
          </button>
          <button
            v-if="canMark(game, meId, player, marks, roles)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('mark', player) ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy"
            data-test="mark"
            @click="confirmThen('mark', player)"
            @blur="confirming = null"
          >
            {{ isConfirming('mark', player) ? 'Confirmer ?' : 'Marquer' }}
          </button>
          <button
            v-if="canShoot(game, meId, player, now)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('shoot', player) ? 'btn-danger' : 'btn-primary'"
            :disabled="busy"
            data-test="shoot"
            @click="confirmThen('shoot', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('shoot', player)">Confirmer ?</template><template v-else><Icon name="bow" /> Tirer</template>
          </button>
          <button
            v-if="canDevour(game, meId, player, roles)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('devour', player) ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy"
            data-test="devour"
            @click="confirmThen('devour', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('devour', player)">Confirmer ?</template><template v-else><Icon name="wolf" /> Dévorer</template>
          </button>
          <button
            v-if="canAssassinate(game, meId, player, roles)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('assassinate', player) ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy"
            data-test="assassinate"
            @click="confirmThen('assassinate', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('assassinate', player)">Confirmer ?</template><template v-else><Icon name="dagger" /> Assassiner</template>
          </button>
          <button
            v-if="canReport(game, meId, corpseOf(game, player.id))"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('report', player) ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy || reportCountdown(corpseOf(game, player.id), now) !== null"
            data-test="report"
            @click="confirmThen('report', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('report', player)">Confirmer ?</template><template v-else><Icon name="bell" /> Signaler<span v-if="reportCountdown(corpseOf(game, player.id), now)" class="tabular-nums"> dans {{ reportCountdown(corpseOf(game, player.id), now) }}</span></template>
          </button>
          <button
            v-if="canResurrect(game, meId, player, roles)"
            class="px-3 py-1.5 text-xs"
            :class="isConfirming('resurrect', player) ? 'btn-primary' : 'btn-ghost'"
            :disabled="busy"
            data-test="resurrect"
            @click="confirmThen('resurrect', player)"
            @blur="confirming = null"
          >
            <template v-if="isConfirming('resurrect', player)">Confirmer ?</template><template v-else><Icon name="potion" /> Ressusciter</template>
          </button>
        </div>
      </div>
    </li>
  </ul>
</template>
