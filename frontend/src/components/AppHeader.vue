<script setup lang="ts">
import { useRouter } from 'vue-router'
import { logout, session } from '../auth/session'
import PlayerToken from './PlayerToken.vue'

const router = useRouter()

async function onLogout() {
  await logout()
  router.push({ name: 'login' })
}
</script>

<template>
  <!-- Sticky: stays at the top of the screen while the page scrolls. -->
  <header class="sticky top-0 z-40 border-b border-night-700/70 bg-night-950/80 backdrop-blur">
    <div class="mx-auto flex max-w-7xl items-center justify-between px-4 py-3 sm:px-6">
      <RouterLink :to="{ name: 'lobbies' }" class="flex items-center gap-2">
        <img src="/moon.svg" alt="" class="h-7 w-7" />
        <span class="font-display text-xl text-moon-300">Loup Garou World</span>
      </RouterLink>
      <div v-if="session.user" class="flex items-center gap-3">
        <PlayerToken :id="session.user.id" :name="session.user.displayName" :avatar-url="session.user.avatarUrl" size="sm" />
        <span class="hidden text-sm text-slate-300 sm:inline">{{ session.user.displayName }}</span>
        <button class="btn-ghost px-3 py-1.5" @click="onLogout">Se déconnecter</button>
      </div>
    </div>
  </header>
</template>
