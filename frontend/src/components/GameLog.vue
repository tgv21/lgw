<script setup lang="ts">
// The log of a game: what the narrator announced to everybody (phases, votes, deaths, end), by phase,
// oldest first: the latest announcements come at the bottom (the panel scrolls down to them).
import { computed } from 'vue'
import type { Game } from '../api/types'
import { phaseLabel } from '../lib/game'
import { describeLogEntry, formatTime, logSections, type LogTone } from '../lib/log'

const props = withDefaults(defineProps<{ game: Game; meId?: string | null }>(), { meId: null })

const sections = computed(() =>
  logSections(props.game.log)
    .map((section) => ({
      ...section,
      lines: section.entries.map((entry, i) => ({
        key: `${section.key}-${i}`,
        time: formatTime(entry.at),
        ...describeLogEntry(props.game, entry, props.meId),
      })),
    })),
)

const tones: Record<LogTone, string> = {
  day: 'text-moon-300',
  night: 'text-indigo-300',
  death: 'text-blood-400',
  vote: 'text-slate-200',
  end: 'text-moon-300 font-semibold',
  info: 'text-slate-300',
}
</script>

<template>
  <div data-test="game-log">
    <p v-if="!sections.length" class="text-sm text-slate-400">Le meneur n'a encore rien annoncé.</p>
    <ol v-else class="space-y-4">
      <li v-for="section in sections" :key="section.key" :data-section="`${section.phase}-${section.day}`">
        <h3 class="flex items-baseline justify-between border-b border-night-700/70 pb-1 text-xs font-semibold tracking-wide uppercase" :class="section.phase === 'NIGHT' ? 'text-indigo-300' : 'text-moon-400'">
          <span>{{ section.phase === 'NIGHT' ? '🌙' : '☀️' }} {{ phaseLabel(section.phase, section.day) }}</span>
          <span v-if="section.at" class="font-normal text-slate-500">{{ formatTime(section.at) }}</span>
        </h3>
        <ul v-if="section.lines.length" class="mt-2 space-y-1.5">
          <li v-for="line in section.lines" :key="line.key" class="flex gap-2 text-sm" data-test="log-entry">
            <span class="w-5 shrink-0 text-center" aria-hidden="true">{{ line.icon }}</span>
            <span class="min-w-0 flex-1" :class="tones[line.tone]">{{ line.text }}</span>
            <span class="shrink-0 text-xs text-slate-500 tabular-nums">{{ line.time }}</span>
          </li>
        </ul>
        <p v-else class="mt-2 text-xs italic text-slate-500">Rien à signaler pour l'instant.</p>
      </li>
    </ol>
  </div>
</template>
