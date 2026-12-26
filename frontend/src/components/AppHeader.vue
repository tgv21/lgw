<script setup lang="ts">
import { useRouter } from 'vue-router'
import { logout, session } from '../auth/session'
import DimSwitch from './DimSwitch.vue'
import Icon from './Icon.vue'
import PlayerToken from './PlayerToken.vue'

const router = useRouter()

async function onLogout() {
  await logout()
  router.push({ name: 'login' })
}
</script>

<template>
  <!-- Sticky: stays at the top of the screen while the page scrolls. -->
  <header class="sticky top-0 z-40 bg-ground">
    <div class="mx-auto flex max-w-7xl items-center justify-between px-3 py-3 sm:px-6">
      <RouterLink :to="{ name: 'lobbies' }" class="flex items-center gap-2">
        <img src="/moon.svg" alt="" class="size-6 max-[400px]:hidden sm:size-7" />
        <span class="font-display text-xl font-medium sm:text-2xl whitespace-nowrap text-ink">Loup Garou World</span>
      </RouterLink>
      <div v-if="session.user" class="flex items-center gap-2 sm:gap-3">
        <DimSwitch />
        <PlayerToken :id="session.user.id" :name="session.user.displayName" :avatar-url="session.user.avatarUrl" size="sm" />
        <span class="hidden text-sm text-ink sm:inline">{{ session.user.displayName }}</span>
        <button class="btn-ghost px-3 py-1.5" @click="onLogout">
          <Icon name="door" class="sm:hidden" />
          <span class="max-sm:sr-only">Se déconnecter</span>
        </button>
      </div>
    </div>
  </header>
</template>
