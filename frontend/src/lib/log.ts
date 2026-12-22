// The log of a game, as the narrator tells it: the public announcements (phases, deaths, votes, end), in French.

import type { Game, GameLogEntry, Phase } from '../api/types'
import { findPlayer, phaseLabel, roleLabel, teamLabel } from './game'

/** Color of an announcement. */
export type LogTone = 'day' | 'night' | 'death' | 'vote' | 'end' | 'info'

export interface LogLine {
  icon: string
  /** What happened, e.g. "Bob a été dévoré par les loups-garous" (the title of its card in the log). */
  title: string
  /** More about it, e.g. "Son rôle était : Villageois."; `null` when there is nothing more. */
  detail: string | null
  /** The whole announcement in one sentence (notifications). */
  text: string
  tone: LogTone
}

/** A line whose sentence is its title, then its detail. */
function line(icon: string, tone: LogTone, title: string, detail: string | null = null, text?: string): LogLine {
  const end = /[.!?]$/.test(title) ? '' : '.'
  return { icon, tone, title, detail, text: text ?? `${title}${end}${detail ? ` ${detail}` : ''}` }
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

/** What the narrator says for an entry of the log. */
export function describeLogEntry(game: Game | null | undefined, entry: GameLogEntry, viewerId?: string | null): LogLine {
  switch (entry.type) {
    case 'GAME_STARTED':
      return line('🎲', 'info', `La partie commence : ${phaseLabel(entry.phase, entry.day).toLowerCase()}`)
    case 'PHASE_CHANGED':
      return entry.phase === 'NIGHT'
        ? line('🌙', 'night', `La nuit ${entry.day} tombe : le village s'endort`)
        : line('☀️', 'day', `Jour ${entry.day} : le village se réveille`)
    case 'PLAYER_DIED': {
      const who = subject(game, entry.playerId, viewerId)
      const mine = entry.playerId === viewerId
      // Every death announces the role of the dead player.
      const role = entry.role ? `${mine ? 'Ton' : 'Son'} rôle était : ${roleLabel(entry.role)}.` : null
      switch (entry.cause) {
        case 'WEREWOLVES':
          return line('🐺', 'death', `${who} été dévoré par les loups-garous`, role)
        case 'VOTE':
          return line('⚖️', 'death', `${who} été éliminé par le village`, role)
        case 'ASSASSIN':
          return line('🗡️', 'death', `${who} été assassiné`, role)
        case 'ADMIN':
          return line('☠️', 'death', `${who} été tué par le meneur`, role)
        case 'LEFT':
          return line('🚪', 'death', `${who} quitté la partie et ${mine ? 'meurs' : 'meurt'}`, role)
        default:
          return line('☠️', 'death', `${who} trouvé la mort`, role)
      }
    }
    case 'VOTE_RESULT': {
      // How many votes each player got is not told: only the outcome.
      const title = `Vote du jour ${entry.day}`
      const outcome = !Object.keys(entry.votes ?? {}).length
        ? "personne n'a voté, personne n'est éliminé."
        : entry.playerId
          ? `${nameOf(game, entry.playerId)} est désigné par le village.`
          : "égalité, personne n'est éliminé."
      return line('🗳️', 'vote', title, outcome.charAt(0).toUpperCase() + outcome.slice(1), `${title} : ${outcome}`)
    }
    case 'ROLE_ANNOUNCED':
      // The role only: neither the seen player nor the seer is told.
      return line('🔮', 'info', `La voyante bavarde a vu un joueur : ${roleLabel(entry.role)}`,
        'Elle ne dit pas de qui il s\'agit.')
    case 'IDIOT_REVEALED': {
      const mine = entry.playerId === viewerId
      return mine
        ? line('🤪', 'vote', "Tu es l'idiot du village", "Le village t'épargne, mais tu ne pourras plus voter.")
        : line('🤪', 'vote', `${nameOf(game, entry.playerId)} est l'idiot du village`,
          "Le village l'épargne, mais il ne pourra plus voter.")
    }
    case 'PLAYER_REVIVED': {
      // The witch is not named: only she knows who brought the player back.
      const mine = entry.playerId === viewerId
      const role = entry.role ? `${mine ? 'Ton' : 'Son'} rôle reste connu : ${roleLabel(entry.role)}.` : null
      return mine
        ? line('✨', 'info', 'Tu reviens à la vie', role)
        : line('✨', 'info', `${nameOf(game, entry.playerId)} revient à la vie`, role)
    }
    case 'GAME_ENDED': {
      const winners = (entry.players ?? []).map((id) => nameOf(game, id)).join(', ')
      if (entry.team === 'SOLO') {
        const alone = entry.players?.length === 1 && entry.players[0] === viewerId
        return line('🏆', 'end', alone ? 'Tu as gagné seul !' : `${winners || '?'} a gagné seul !`)
      }
      return line('🏆', 'end', `Les ${teamLabel(entry.team, true)} ont gagné !`, winners ? `Gagnants : ${winners}.` : null)
    }
    case 'GAME_INTERRUPTED':
      return line('⚠️', 'end', 'Partie interrompue', entry.reason ? `${entry.reason}.` : null,
        `Partie interrompue${entry.reason ? ` : ${entry.reason}` : ''}.`)
    default:
      return line('•', 'info', String((entry as GameLogEntry).type))
  }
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
 * eliminated player, or the revelation of the idiot, tells it), the role seen by a chatty seer, a player brought
 * back to life, the end. The phases
 * already show on the screen.
 */
export function isAnnouncement(entry: GameLogEntry): boolean {
  switch (entry.type) {
    case 'PLAYER_DIED':
    case 'ROLE_ANNOUNCED':
    case 'IDIOT_REVEALED':
    case 'PLAYER_REVIVED':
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
