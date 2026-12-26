<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import VillageScene from '../components/VillageScene.vue'
import { loginAsDev, loginWithDiscord, session } from '../auth/session'

const route = useRoute()
const router = useRouter()
const devName = ref('')
const error = ref('')

async function onDevLogin() {
  error.value = ''
  try {
    const user = await loginAsDev(devName.value)
    if (!user) {
      error.value = 'Le serveur a refusé la connexion de dev.'
      return
    }
    router.replace(typeof route.query.redirect === 'string' ? route.query.redirect : { name: 'lobbies' })
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  }
}
</script>

<template>
  <!-- The village at night fills the screen; what one reads and does is on the left, away from the moon. -->
  <section class="relative isolate sm:pt-[6vh]">
    <VillageScene class="fixed inset-x-0 bottom-0 -z-10 h-[62vh] w-full sm:h-full" />
    <h1 class="font-display text-6xl leading-[0.85] font-medium text-ink sm:text-8xl">Loup<br />Garou<br />World</h1>
    <p class="mt-5 max-w-sm text-base text-ink">
      La nuit tombe sur le village. Rejoins une partie, déplace-toi sur la carte, et méfie-toi de tes voisins.
    </p>

    <div class="card mt-8 max-w-sm space-y-6">
      <button v-if="session.options.discord" class="btn w-full bg-[#5865F2] py-3 text-white hover:bg-[#4752c4]" @click="loginWithDiscord">
        <svg viewBox="0 0 24 24" class="h-5 w-5 fill-current" aria-hidden="true">
          <path d="M20.3 4.4A19.8 19.8 0 0 0 15.4 3l-.6 1.3a18.4 18.4 0 0 0-5.6 0L8.6 3a19.7 19.7 0 0 0-4.9 1.5C.6 9.1-.3 13.6.1 18a19.9 19.9 0 0 0 6 3l1.3-2a12.9 12.9 0 0 1-2-1l.5-.4a14.2 14.2 0 0 0 12.2 0l.5.4c-.6.4-1.3.7-2 1l1.3 2a19.8 19.8 0 0 0 6-3c.5-5.1-.8-9.6-3.6-13.6ZM8 15.3c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4Zm8 0c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4Z" />
        </svg>
        Se connecter avec Discord
      </button>

      <form v-if="session.options.devLogin" class="space-y-3" @submit.prevent="onDevLogin">
        <p class="text-xs text-ink-soft">
          <span class="rounded bg-raised px-1.5 py-0.5 font-bold text-accent">dev</span>
          Le backend tourne avec le profil <code>dev</code> : choisis un nom de joueur. Un onglet = un joueur.
        </p>
        <label class="label" for="dev-name">Nom du joueur</label>
        <input id="dev-name" v-model="devName" class="input" placeholder="Alice" maxlength="32" autocomplete="off" />
        <button class="btn-primary w-full" :disabled="!devName.trim()">Entrer dans le village</button>
      </form>

      <p v-if="error" class="text-sm text-wolf">{{ error }}</p>
    </div>
  </section>
</template>
