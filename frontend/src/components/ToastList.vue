<script setup lang="ts">
import Icon from './Icon.vue'
import { dismiss, toasts } from '../composables/useToast'
</script>

<template>
  <div class="pointer-events-none fixed inset-x-0 bottom-4 z-50 flex flex-col items-center gap-2 px-4">
    <TransitionGroup name="toast">
      <button
        v-for="t in toasts"
        :key="t.id"
        role="status"
        class="pointer-events-auto flex max-w-md items-start gap-2 rounded-md text-left px-4 py-2 text-sm"
        :class="t.kind === 'error' ? 'bg-wolf-fill text-white' : 'bg-raised text-ink'"
        @click="dismiss(t.id)"
      >
        <Icon v-if="t.icon" :name="t.icon" class="mt-[0.15rem]" />
        <span>{{ t.message }}</span>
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
@media (prefers-reduced-motion: reduce) {
  .toast-enter-from,
  .toast-leave-to {
    transform: none;
  }
}
</style>
