// The log of a game, as the narrator tells it: the public announcements (phases, deaths, votes, end), in French.

import type { Game, GameLogEntry, Phase } from '../api/types'
import { findPlayer, phaseLabel, roleLabel, teamLabel } from './game'

/** Color of an announcement. */
export type LogTone = 'day' | 'night' | 'death' | 'vote' | 'end' | 'info'

export interface LogLine {
  icon: string
  text: string
  tone: LogTone
}

/** The announcements of a phase: what happened between nightfall and dawn, or dawn and nightfall. */
export interface LogSection {
  key: string
  phase: Phase
  day: number
  /** When the phase started, if the log says it (ISO date). */
  at: string | null
  entries: GameLogEntry[]
}

/** "Bob a", "Tu as". */
function subject(game: Game | null | undefined, playerId: string | undefined, viewerId?: string | null): string {
  if (playerId && playerId === viewerId) return 'Tu as'
  return `${nameOf(game, playerId)} a`
}

function nameOf(game: Game | null | undefined, playerId: string | undefined): string {
  if (!playerId) return '?'
  return findPlayer(game, playerId)?.name ?? playerId
}

/** "Bob (3), Alice (1)": most voted first. */
function voteCounts(game: Game | null | undefined, votes: Record<string, number>): string {
  return Object.entries(votes)
    .sort(([a, x], [b, y]) => y - x || nameOf(game, a).localeCompare(nameOf(game, b)))
    .map(([id, count]) => `${nameOf(game, id)} (${count})`)
    .join(', ')
}

/** What the narrator says for an entry of the log. */
export function describeLogEntry(game: Game | null | undefined, entry: GameLogEntry, viewerId?: string | null): LogLine {
  switch (entry.type) {
    case 'GAME_STARTED':
      return { icon: '🎲', text: `La partie commence : ${phaseLabel(entry.phase, entry.day).toLowerCase()}.`, tone: 'info' }
    case 'PHASE_CHANGED':
      return entry.phase === 'NIGHT'
        ? { icon: '🌙', text: `La nuit ${entry.day} tombe : le village s'endort.`, tone: 'night' }
        : { icon: '☀️', text: `Jour ${entry.day} : le village se réveille.`, tone: 'day' }
    case 'PLAYER_DIED': {
      const who = subject(game, entry.playerId, viewerId)
      const mine = entry.playerId === viewerId
      switch (entry.cause) {
        case 'WEREWOLVES':
          return { icon: '🐺', text: `${who} été dévoré par les loups-garous.`, tone: 'death' }
        case 'VOTE':
          return { icon: '⚖️', text: `${who} été éliminé par le village.`, tone: 'death' }
        case 'ADMIN':
          return { icon: '☠️', text: `${who} été tué par le meneur.`, tone: 'death' }
        case 'LEFT': {
          const role = entry.role ? ` ${mine ? 'Ton' : 'Son'} rôle était : ${roleLabel(entry.role)}.` : ''
          return { icon: '🚪', text: `${who} quitté la partie et ${mine ? 'meurs' : 'meurt'}.${role}`, tone: 'death' }
        }
        default:
          return { icon: '☠️', text: `${who} trouvé la mort.`, tone: 'death' }
      }
    }
    case 'VOTE_RESULT': {
      const votes = entry.votes ?? {}
      if (!Object.keys(votes).length) {
        return { icon: '🗳️', text: `Vote du jour ${entry.day} : personne n'a voté, personne n'est éliminé.`, tone: 'vote' }
      }
      const outcome = entry.playerId
        ? `${nameOf(game, entry.playerId)} est désigné par le village.`
        : "égalité, personne n'est éliminé."
      return { icon: '🗳️', text: `Vote du jour ${entry.day} : ${voteCounts(game, votes)}. ${capitalize(outcome)}`, tone: 'vote' }
    }
    case 'GAME_ENDED': {
      const winners = (entry.players ?? []).map((id) => nameOf(game, id)).join(', ')
      return {
        icon: '🏆',
        text: `Les ${teamLabel(entry.team, true)} ont gagné !${winners ? ` Gagnants : ${winners}.` : ''}`,
        tone: 'end',
      }
    }
    case 'GAME_INTERRUPTED':
      return { icon: '⚠️', text: `Partie interrompue${entry.reason ? ` : ${entry.reason}` : ''}.`, tone: 'end' }
    default:
      return { icon: '•', text: String((entry as GameLogEntry).type), tone: 'info' }
  }
}

function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1)
}

/**
 * The log by phase, oldest first: a new section starts with the game and at each change of phase (which is not
 * an entry of the section: the section shows it).
 */
export function logSections(log: GameLogEntry[] | null | undefined): LogSection[] {
  const sections: LogSection[] = []
  for (const entry of log ?? []) {
    const opens = entry.type === 'GAME_STARTED' || entry.type === 'PHASE_CHANGED'
    const last = sections[sections.length - 1]
    if (opens || !last) {
      sections.push({
        key: `${sections.length}-${entry.phase}-${entry.day}`,
        phase: entry.phase,
        day: entry.day,
        at: opens ? entry.at : null,
        entries: opens ? [] : [entry],
      })
    } else {
      last.entries.push(entry)
    }
  }
  return sections
}

/**
 * Whether an entry is worth a notification when it arrives: deaths, a vote without elimination (the death of the
 * eliminated player tells it), the end. The phases already show on the screen.
 */
export function isAnnouncement(entry: GameLogEntry): boolean {
  switch (entry.type) {
    case 'PLAYER_DIED':
    case 'GAME_ENDED':
    case 'GAME_INTERRUPTED':
      return true
    case 'VOTE_RESULT':
      return !entry.playerId
    default:
      return false
  }
}

/** "14:05". */
export function formatTime(iso: string | null | undefined): string {
  const date = iso ? new Date(iso) : null
  if (!date || Number.isNaN(date.getTime())) return ''
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}
