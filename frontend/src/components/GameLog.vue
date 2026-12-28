<script setup lang="ts">
// The log of a game: what the narrator announced to everybody (phases, votes, deaths, end), and what only the viewer
// was told (secret), by phase, oldest first: the latest announcements come at the bottom (the panel scrolls down
// to them).
import Icon from './Icon.vue'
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

/** Each card: a light background of its color, its title in that color. */
const cards: Record<LogTone, { box: string; title: string }> = {
  death: { box: 'bg-wolf/12', title: 'text-wolf' },
  vote: { box: 'bg-glow/15', title: 'text-accent' },
  end: { box: 'bg-glow/15', title: 'text-accent' },
  night: { box: 'bg-dusk/12', title: 'text-dusk' },
  day: { box: 'bg-glow/15', title: 'text-accent' },
  info: { box: 'bg-raised', title: 'text-ink' },
}
</script>

<template>
  <div data-test="game-log">
    <p v-if="!sections.length" class="text-sm text-ink-soft">Le meneur n'a encore rien annoncé.</p>
    <ol v-else class="space-y-8 py-2">
      <li v-for="section in sections" :key="section.key" :data-section="`${section.phase}-${section.day}`">
        <!-- The phase: centered, larger, with some room around it. -->
        <h3 class="text-center" :class="section.phase === 'NIGHT' ? 'text-dusk' : 'text-accent'">
          <span class="font-display text-2xl font-medium"><Icon :name="section.phase === 'NIGHT' ? 'moon' : 'sun'" /> {{ phaseLabel(section.phase, section.day) }}</span>
          <span v-if="section.at" class="mt-0.5 block text-xs text-ink-soft tabular-nums">{{ formatTime(section.at) }}</span>
        </h3>
        <!-- What happened during it: one card each, all of the same width. -->
        <ul v-if="section.lines.length" class="mt-4 space-y-3">
          <li
            v-for="line in section.lines"
            :key="line.key"
            class="w-full rounded-md px-3 py-2.5"
            :class="cards[line.tone].box"
            :data-tone="line.tone"
            :data-secret="line.secret ? 'true' : undefined"
            data-test="log-entry"
          >
            <!-- The icon in its own column: the title and the text under it start at the same place. -->
            <div class="flex items-start gap-2">
              <Icon :name="line.icon" class="mt-[0.15rem]" :class="cards[line.tone].title" />
              <div class="min-w-0 flex-1">
                <div class="flex items-start gap-2">
                  <p class="min-w-0 flex-1 text-sm font-bold" :class="cards[line.tone].title" data-test="log-title">{{ line.title }}</p>
                  <span class="shrink-0 pt-0.5 text-xs text-ink-soft tabular-nums">{{ line.time }}</span>
                </div>
                <p v-if="line.detail" class="mt-1 whitespace-pre-line text-sm text-ink" data-test="log-detail">{{ line.detail }}</p>
                <p v-if="line.secret" class="mt-1 text-xs italic text-ink-soft" data-test="log-secret"><Icon name="lock" /> Secret : le village n'a pas été prévenu.</p>
              </div>
            </div>
          </li>
        </ul>
        <p v-else class="mt-3 text-center text-xs italic text-ink-soft">Rien à signaler pour l'instant.</p>
      </li>
    </ol>
  </div>
</template>
