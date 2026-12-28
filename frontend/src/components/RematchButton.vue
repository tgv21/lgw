<script setup lang="ts">
// Plays again with the players of a game that is over: the first one who clicks hosts a new lobby with the same
// settings, the others join it. Nobody is taken there without clicking.
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/client'
import { api } from '../api/lgw'
import { toastError } from '../composables/useToast'

const props = defineProps<{ gameId: string }>()

const router = useRouter()
const busy = ref(false)

/** The refusals a player may meet, by the reason of the backend. */
const REASONS: Record<string, string> = {
  'the game has already started': 'La nouvelle partie a déjà commencé sans toi.',
  'the game is starting': 'La nouvelle partie a déjà commencé sans toi.',
  'you are still alive in another game': 'Tu es encore en vie dans une autre partie.',
  'this game was not started from a lobby': "Cette partie n'a pas été lancée depuis un salon.",
}

async function rematch() {
  busy.value = true
  try {
    const lobby = await api.rematch(props.gameId)
    // Clicked again by a player of the new game, once it runs: straight to it.
    await router.push(
      lobby.gameId ? { name: 'game', params: { id: lobby.gameId } } : { name: 'lobby', params: { id: lobby.id } },
    )
  } catch (e) {
    const reason = e instanceof ApiError ? REASONS[e.detail] : undefined
    toastError(reason ? { detail: reason } : e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <button type="button" class="btn-primary" :disabled="busy" data-test="rematch" @click="rematch">Rejouer</button>
</template>
