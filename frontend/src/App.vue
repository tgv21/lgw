<script setup lang="ts">
import AppHeader from './components/AppHeader.vue'
import ToastList from './components/ToastList.vue'
import { session } from './auth/session'
</script>

<template>
  <div class="min-h-screen bg-[radial-gradient(ellipse_at_top,_var(--color-night-800),_var(--color-night-950)_60%)]">
    <AppHeader v-if="session.user" />
    <main class="mx-auto max-w-7xl px-4 py-6 sm:px-6">
      <RouterView />
    </main>
    <ToastList />
  </div>
</template>
