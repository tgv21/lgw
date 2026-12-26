<script setup lang="ts">
import AppHeader from './components/AppHeader.vue'
import ToastList from './components/ToastList.vue'
import { session } from './auth/session'
</script>

<template>
  <div class="min-h-screen bg-ground">
    <AppHeader v-if="session.user" />
    <main class="mx-auto max-w-7xl px-3 py-4 sm:px-6 sm:py-6">
      <RouterView />
    </main>
    <ToastList />
  </div>
</template>
