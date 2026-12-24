// The log of a game, as the narrator tells it: the public announcements (phases, deaths, votes, end), and the secret
// entries told to the viewer only (a murder in the dark, a resurrection), in French.

import type { Game, GameLogEntry, Phase } from '../api/types'
import { findPlayer, mySecrets, phaseLabel, roleLabel, teamLabel } from './game'

/** "un loup-garou", "2 loups-garous", "aucun loup-garou". */
function werewolves(count: number): string {
  if (count === 0) return 'aucun loup-garou'
  return count === 1 ? 'un loup-garou' : `${count} loups-garous`
}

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
  /** Told to the viewer only (and a few others), not to the village. */
  secret?: boolean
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

/** "dévoré par les loups-garous": how a reported player died. */
function howDied(cause: GameLogEntry['cause']): string | null {
  switch (cause) {
    case 'WEREWOLVES':
      return 'dévoré par les loups-garous'
    case 'ASSASSIN':
      return 'assassiné'
    case 'KIRA':
      return 'tué par Kira'
    case 'WHITE_WEREWOLF':
      return 'dévoré par le loup-garou blanc'
    case 'LOVE':
      return 'mort de chagrin'
    case 'HUNTER':
      return 'abattu par le chasseur'
    default:
      return null
  }
}

/** What the narrator says for an entry of the log. */
export function describeLogEntry(game: Game | null | undefined, entry: GameLogEntry, viewerId?: string | null): LogLine {
  const told = tell(game, entry, viewerId)
  return entry.secret ? { ...told, secret: true } : told
}

function tell(game: Game | null | undefined, entry: GameLogEntry, viewerId?: string | null): LogLine {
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
      const name = nameOf(game, entry.playerId)
      if (entry.reporterId) {
        // Found and reported: the death is announced to everybody.
        const reporter = entry.reporterId === viewerId ? 'Tu as' : `${nameOf(game, entry.reporterId)} a`
        const how = howDied(entry.cause)
        const detail = [how ? `Mort : ${how}.` : null, role].filter(Boolean).join(' ') || null
        return line('📢', 'death', `${reporter} signalé le corps de ${mine ? 'toi' : name}`, detail)
      }
      if (entry.secret) {
        // Nobody else was told: the victim, and the assassin or the pack.
        if (entry.cause === 'ASSASSIN') {
          if (mine) return line('🗡️', 'death', 'Tu as été assassiné', "Personne d'autre que l'assassin ne le sait.")
          if (findPlayer(game, entry.playerId)?.killedBy === viewerId) {
            return line('🗡️', 'death', `Tu as assassiné ${name}`, "En toute discrétion : personne d'autre ne le sait.")
          }
          return line('🗡️', 'death', `${name} a été assassiné`, 'En secret.')
        }
        const killedByMe = findPlayer(game, entry.playerId)?.killedBy === viewerId
        const untilReported = 'Sa mort reste secrète tant que personne ne signale son corps.'
        if (entry.cause === 'KIRA') {
          if (mine) return line('📓', 'death', 'Kira a deviné ton rôle : tu meurs', 'Ta mort reste secrète tant que personne ne signale ton corps.')
          return line('📓', 'death', killedByMe ? `Tu avais deviné juste : ${name} est mort` : `${name} a été tué par Kira`, untilReported)
        }
        if (entry.cause === 'WHITE_WEREWOLF') {
          if (mine) return line('🐺', 'death', 'Tu as été dévoré par le loup-garou blanc', 'Ta mort reste secrète tant que personne ne signale ton corps.')
          return line('🐺', 'death', killedByMe ? `Tu as dévoré ${name}` : `${name} a été dévoré par le loup-garou blanc`, untilReported)
        }
        if (entry.cause === 'LOVE') {
          return mine
            ? line('💔', 'death', 'Ton amour est mort : tu meurs de chagrin', 'Ta mort reste secrète tant que personne ne signale ton corps.')
            : line('💔', 'death', `${name} est mort de chagrin`, untilReported)
        }
        return mine
          ? line('🐺', 'death', 'Tu as été dévoré par les loups-garous', 'Ta mort reste secrète tant que personne ne signale ton corps.')
          : line('🐺', 'death', `${name} a été dévoré par la meute`, 'Seule la meute le sait, tant que personne ne signale son corps.')
      }
      switch (entry.cause) {
        case 'WEREWOLVES':
          return line('🐺', 'death', `${who} été dévoré par les loups-garous`, role)
        case 'VOTE':
          return line('⚖️', 'death', `${who} été éliminé par le village`, role)
        case 'ASSASSIN':
          return line('🗡️', 'death', `${who} été assassiné`, role)
        case 'ADMIN':
          return line('☠️', 'death', `${who} été tué par le meneur`, role)
        case 'HUNTER':
          return line('🏹', 'death', `${who} été abattu par le chasseur`, role)
        case 'LOVE':
          return line('💔', 'death', mine ? 'Ton amour est mort : tu meurs de chagrin' : `${name} est mort de chagrin`, role)
        case 'KIRA':
          return line('📓', 'death', `${who} été tué par Kira`, role)
        case 'WHITE_WEREWOLF':
          return line('🐺', 'death', `${who} été dévoré par le loup-garou blanc`, role)
        case 'LEFT':
          return line('🚪', 'death', `${who} quitté la partie et ${mine ? 'meurs' : 'meurt'}`, role)
        default:
          return line('☠️', 'death', `${who} trouvé la mort`, role)
      }
    }
    case 'VOTE_STARTED':
      return line('🗳️', 'vote', 'Le vote est ouvert',
        'Vote contre un joueur depuis la liste ou la carte : le plus voté est éliminé au crépuscule.')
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
      // Secret: only the witch and the revived player are told.
      const name = nameOf(game, entry.playerId)
      if (entry.playerId === viewerId) {
        return line('✨', 'info', 'Tu reviens à la vie', "La sorcière t'a ramené ; le village n'en sait rien.")
      }
      if ((mySecrets(game, viewerId).revivals ?? []).some((revival) => revival.playerId === entry.playerId)) {
        return line('✨', 'info', `Tu as ramené ${name} à la vie`, "Personne d'autre ne le sait.")
      }
      return line('✨', 'info', `${name} revient à la vie`, 'En secret.')
    }
    case 'BEAR_GROWLED': {
      const tamer = entry.playerId === viewerId ? 'ton ours' : `l'ours de ${nameOf(game, entry.playerId)}`
      const count = entry.count ?? 0
      return count > 0
        ? line('🐻', 'info', `${tamer.charAt(0).toUpperCase() + tamer.slice(1)} grogne`, `Il sent ${werewolves(count)} à ${entry.place ?? '?'}.`)
        : line('🐻', 'info', `${tamer.charAt(0).toUpperCase() + tamer.slice(1)} reste calme`, `Aucun loup-garou à ${entry.place ?? '?'}.`)
    }
    case 'INFECTION_ANNOUNCED':
      return line('🦠', 'night', 'Quelqu\'un a été infecté cette nuit', 'La victime des loups-garous n\'est pas morte : elle joue désormais avec eux.')
    case 'PLAYER_INFECTED':
      return entry.playerId === viewerId
        ? line('🦠', 'night', 'Tu as été infecté', 'Tu restes en vie et gardes ton rôle, mais tu joues désormais avec les loups-garous : la nuit, tu marques avec la meute et te déplaces une fois de plus.')
        : line('🦠', 'night', `${nameOf(game, entry.playerId)} a été infecté`, 'Il rejoint la meute.')
    case 'MARKS_SENSED': {
      const count = entry.count ?? 0
      return line('🐾', 'night', count ? `${werewolves(count).charAt(0).toUpperCase() + werewolves(count).slice(1)} t'${count > 1 ? 'ont' : 'a'} marqué cette nuit` : "Aucun loup-garou ne t'a marqué cette nuit", 'Ton flair de chasseur.')
    }
    case 'DEATH_ABILITY':
      return line('🏹', 'death', 'Il te reste une balle !', 'Tu es mort, mais tu peux encore tirer sur un joueur, où qu\'il soit, jusqu\'à la fin de la phase suivante : choisis ta cible dans l\'onglet Rôle.')
    case 'COUPLE_FORMED': {
      const partner = entry.players?.[1]
      return line('💘', 'info', `Tu es amoureux de ${partner === viewerId ? 'toi' : nameOf(game, partner)}`,
        'Si l\'un de vous meurt, l\'autre meurt de chagrin. Vous gagnez ensemble, contre tous : parlez-vous dans l\'onglet Couple.')
    }
    case 'COUPLE_JOINED': {
      const lovers = (entry.players ?? []).map((id) => (id === viewerId ? 'toi' : nameOf(game, id))).join(' et ')
      return line('💘', 'info', `Tu as uni ${lovers}`, 'Tu rejoins leur couple : tu gagnes avec eux, sans mourir avec eux.')
    }
    case 'COUPLE_LEFT':
      return line('💔', 'info', 'Ton couple est brisé', `Tu retournes dans ton camp : ${teamLabel(entry.team)}.`)
    case 'GAME_ENDED': {
      const winners = (entry.players ?? []).map((id) => nameOf(game, id)).join(', ')
      if (!entry.team) return line('🤝', 'end', 'Égalité : personne ne gagne', 'Les derniers joueurs sont morts en même temps.')
      if (entry.team === 'COUPLE') return line('💘', 'end', 'Le couple a gagné !', winners ? `Gagnants : ${winners}.` : null)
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
 * Whether an entry is worth a notification when it arrives: the opening of the vote, deaths, a vote without elimination (the death of the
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
    case 'VOTE_STARTED':
    case 'BEAR_GROWLED':
    case 'INFECTION_ANNOUNCED':
    case 'PLAYER_INFECTED':
    case 'MARKS_SENSED':
    case 'DEATH_ABILITY':
    case 'COUPLE_FORMED':
    case 'COUPLE_JOINED':
    case 'COUPLE_LEFT':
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
