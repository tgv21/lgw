<script setup lang="ts">
// The chat of a couple: what the two lovers wrote to each other (only them see it), the latest at the bottom, and a
// box to write to the other one while both are alive and the couple stands (500 characters at most).
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import type { Game } from '../api/types'
import { canWriteToPartner, findPlayer, MAX_COUPLE_MESSAGE_LENGTH, mySecrets } from '../lib/game'
import { formatTime } from '../lib/log'

const props = withDefaults(defineProps<{ game: Game; meId?: string | null; busy?: boolean }>(), { meId: null, busy: false })
const emit = defineEmits<{ send: [text: string] }>()

const couple = computed(() => mySecrets(props.game, props.meId).couple)
const partner = computed(() => findPlayer(props.game, couple.value?.partnerId))
const messages = computed(() => couple.value?.messages ?? [])
const writable = computed(() => canWriteToPartner(props.game, props.meId))

const text = ref('')
const left = computed(() => MAX_COUPLE_MESSAGE_LENGTH - text.value.length)
const sendable = computed(() => writable.value && text.value.trim().length > 0 && left.value >= 0 && !props.busy)

function send() {
  if (!sendable.value) return
  emit('send', text.value.trim())
}

/** Empties the box once the message is in the chat (the parent shows the new state). */
const sentCount = ref(messages.value.length)
const list = ref<HTMLElement | null>(null)
const scrollToLatest = () => list.value?.scrollTo?.({ top: list.value.scrollHeight })
// The chat opens on the latest messages.
onMounted(scrollToLatest)
watch(
  () => messages.value.length,
  (length) => {
    const mine = messages.value[length - 1]?.playerId === props.meId
    if (length > sentCount.value && mine) text.value = ''
    sentCount.value = length
    nextTick(scrollToLatest)
  },
)

/** Enter sends, Shift+Enter goes to the next line. */
function onKey(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    send()
  }
}
</script>

<template>
  <div v-if="couple" class="flex h-full flex-col gap-3" data-test="couple-chat">
    <div>
      <h2 class="heading">Ton couple</h2>
      <p class="text-sm text-ink">
        Avec <span class="font-bold text-couple">{{ partner?.name ?? couple.partnerId }}</span>.
        <template v-if="couple.broken">Le couple est brisé.</template>
        <template v-else>Personne d'autre ne lit ces messages.</template>
      </p>
    </div>
    <ol ref="list" class="min-h-0 flex-1 space-y-2 overflow-y-auto" data-test="couple-messages">
      <li v-if="!messages.length" class="text-sm italic text-ink-soft">Aucun message pour l'instant.</li>
      <li
        v-for="(message, i) in messages"
        :key="i"
        class="flex"
        :class="message.playerId === meId ? 'justify-end' : 'justify-start'"
        data-test="couple-message"
      >
        <div
          class="max-w-[85%] rounded-md px-3 py-1.5 text-sm"
          :class="message.playerId === meId ? 'bg-couple/20 text-ink' : 'bg-raised text-ink'"
        >
          <p class="whitespace-pre-wrap break-words">{{ message.text }}</p>
          <p class="mt-0.5 text-right text-xs text-ink-soft tabular-nums">{{ formatTime(message.at) }}</p>
        </div>
      </li>
    </ol>
    <form v-if="writable" class="space-y-1" data-test="couple-form" @submit.prevent="send">
      <textarea
        v-model="text"
        rows="2"
        class="input w-full resize-none text-sm"
        :maxlength="MAX_COUPLE_MESSAGE_LENGTH"
        :placeholder="`Écrire à ${partner?.name ?? 'ton amour'}…`"
        aria-label="Message"
        @keydown="onKey"
      />
      <div class="flex items-center justify-between gap-2">
        <span class="text-xs tabular-nums" :class="left < 50 ? 'text-accent' : 'text-ink-soft'">{{ left }}</span>
        <button type="submit" class="btn-primary px-3 py-1.5 text-sm" :disabled="!sendable">Envoyer</button>
      </div>
    </form>
    <p v-else class="text-xs italic text-ink-soft">Vous ne pouvez plus vous écrire.</p>
  </div>
</template>
