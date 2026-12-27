<script setup lang="ts">
// The vote to skip the rest of the phase, for a living player. Anonymous: only the number of votes is shown, and not how
// many are missing, which would betray a death nobody reported yet.
import type { Phase, PhaseSkip } from '../api/types'
import Icon from './Icon.vue'

defineProps<{ phase: Phase; skip: PhaseSkip; busy?: boolean }>()
defineEmits<{ vote: [skip: boolean] }>()
</script>

<template>
  <div class="flex items-center justify-between gap-3">
    <p id="phase-skip-rule" class="text-sm text-ink-soft sm:sr-only">Vote anonyme, à l'unanimité</p>
    <button
      type="button"
      class="btn h-9 border px-3 py-0"
      :class="skip.voted ? 'border-accent text-accent not-disabled:hover:bg-raised' : 'border-transparent bg-raised text-ink not-disabled:hover:bg-line'"
      :disabled="busy"
      aria-describedby="phase-skip-rule"
      title="Vote anonyme : la phase se termine dès que tous les joueurs vivants l'ont demandé."
      data-test="phase-skip"
      @click="$emit('vote', !skip.voted)"
    >
      <Icon name="skip" />
      {{ skip.voted ? 'Retirer mon vote' : phase === 'NIGHT' ? 'Passer la nuit' : 'Passer le jour' }}
      <span v-if="skip.votes" class="font-normal tabular-nums" data-test="phase-skip-votes">{{ skip.votes }} vote{{ skip.votes > 1 ? 's' : '' }}</span>
    </button>
  </div>
</template>
