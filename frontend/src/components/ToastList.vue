<script setup lang="ts">
import { dismiss, toasts } from '../composables/useToast'
</script>

<template>
  <div class="pointer-events-none fixed inset-x-0 bottom-4 z-50 flex flex-col items-center gap-2 px-4">
    <TransitionGroup name="toast">
      <button
        v-for="t in toasts"
        :key="t.id"
        role="status"
        class="pointer-events-auto max-w-md rounded-xl px-4 py-2 text-sm shadow-lg shadow-black/40"
        :class="t.kind === 'error' ? 'bg-blood-600 text-white' : 'bg-night-700 text-slate-100'"
        @click="dismiss(t.id)"
      >
        {{ t.message }}
      </button>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.toast-enter-active,
.toast-leave-active {
  transition: all 0.2s ease;
}
.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
</style>
