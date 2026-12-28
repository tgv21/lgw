// The log of a game, as the narrator tells it: the public announcements (phases, deaths, votes, end), and the secret
// entries told to the viewer only (a murder in the dark, a resurrection), in French.

import type { IconName } from './icons'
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
  icon: IconName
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

/** A line whose sentence is its title, then its detail (which may hold several lines). */
function line(icon: IconName, tone: LogTone, title: string, detail: string | null = null, text?: string): LogLine {
  const end = /[.!?]$/.test(title) ? '' : '.'
  return { icon, tone, title, detail, text: text ?? `${title}${end}${detail ? ` ${detail.replace(/\n/g, ' ')}` : ''}` }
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

function nameOf(game: Game | null | undefined, playerId: string | undefined): string {
  if (!playerId) return '?'
  return findPlayer(game, playerId)?.name ?? playerId
}

/** "Bob a été dévoré par les loups-garous", "Tu meurs de chagrin": how a player died, in one sentence. */
function howDied(cause: GameLogEntry['cause'], name: string, mine: boolean): string {
  const has = mine ? 'Tu as' : `${name} a`
  switch (cause) {
    case 'WEREWOLVES':
      return `${has} été dévoré par les loups-garous`
    case 'VOTE':
      return `${has} été éliminé par le village`
    case 'ASSASSIN':
      return `${has} été assassiné`
    case 'ADMIN':
      return `${has} été tué par le meneur`
    case 'HUNTER':
      return `${has} été abattu par le chasseur`
    case 'LOVE':
      return mine ? 'Ton amour est mort : tu meurs de chagrin' : `${name} est mort de chagrin`
    case 'KIRA':
      return mine ? "Tu meurs d'une crise cardiaque" : `${name} est mort d'une crise cardiaque`
    case 'WHITE_WEREWOLF':
      return `${has} été dévoré par le loup-garou blanc`
    case 'LEFT':
      return mine ? 'Tu as quitté la partie et meurs' : `${name} a quitté la partie et meurt`
    default:
      return `${has} trouvé la mort`
  }
}

/** The icon of a death. */
function deathIcon(cause: GameLogEntry['cause']): IconName {
  switch (cause) {
    case 'WEREWOLVES':
    case 'WHITE_WEREWOLF':
      return 'wolf'
    case 'VOTE':
      return 'scales'
    case 'ASSASSIN':
      return 'dagger'
    case 'HUNTER':
      return 'bow'
    case 'LOVE':
      return 'brokenHeart'
    case 'KIRA':
      return 'brokenHeart'
    case 'LEFT':
      return 'door'
    default:
      return 'skull'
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
      return line('dice', 'info', `La partie commence : ${phaseLabel(entry.phase, entry.day).toLowerCase()}`,
        'Votez avant la nuit pour élire le maire : il tranchera les égalités.')
    case 'PHASE_CHANGED':
      return entry.phase === 'NIGHT'
        ? line('moon', 'night', `La nuit ${entry.day} tombe : le village s'endort`)
        : line('sun', 'day', `Jour ${entry.day} : le village se réveille`)
    case 'PLAYER_DIED': {
      const mine = entry.playerId === viewerId
      const name = nameOf(game, entry.playerId)
      // An announced death says how the player died, then their role (and whether they had been infected), each on
      // its own line.
      const role = entry.role ? `${mine ? 'Ton' : 'Son'} rôle était : ${roleLabel(entry.role)}.` : null
      const infected = entry.infected ? `${mine ? 'Tu avais' : 'Il avait'} été infecté par les loups-garous.` : null
      const how = howDied(entry.cause, name, mine)
      if (entry.reporterId) {
        // Found and reported: the death is announced to everybody.
        const reporter = entry.reporterId === viewerId ? 'Tu as' : `${nameOf(game, entry.reporterId)} a`
        return line('bell', 'death', `${reporter} signalé le corps de ${mine ? 'toi' : name}`,
          [`${how}.`, role, infected].filter(Boolean).join('\n'))
      }
      if (entry.secret) {
        // Nobody else was told: the victim, and the assassin or the pack.
        if (entry.cause === 'ASSASSIN') {
          if (mine) return line('dagger', 'death', 'Tu as été assassiné', "Personne d'autre que l'assassin ne le sait.")
          if (findPlayer(game, entry.playerId)?.killedBy === viewerId) {
            return line('dagger', 'death', `Tu as assassiné ${name}`, "En toute discrétion : personne d'autre ne le sait.")
          }
          return line('dagger', 'death', `${name} a été assassiné`, 'En secret.')
        }
        const killedByMe = findPlayer(game, entry.playerId)?.killedBy === viewerId
        const untilReported = 'Sa mort reste secrète tant que personne ne signale son corps.'
        if (entry.cause === 'KIRA') {
          if (mine) return line('brokenHeart', 'death', "Tu meurs d'une crise cardiaque", 'Kira a deviné ton rôle. Ta mort reste secrète tant que personne ne signale ton corps.')
          return line('brokenHeart', 'death', killedByMe ? `Tu avais deviné juste : ${name} est mort d'une crise cardiaque` : `${name} est mort d'une crise cardiaque`, untilReported)
        }
        if (entry.cause === 'WHITE_WEREWOLF') {
          if (mine) return line('wolf', 'death', 'Tu as été dévoré par le loup-garou blanc', 'Ta mort reste secrète tant que personne ne signale ton corps.')
          return line('wolf', 'death', killedByMe ? `Tu as dévoré ${name}` : `${name} a été dévoré par le loup-garou blanc`, untilReported)
        }
        if (entry.cause === 'LOVE') {
          return mine
            ? line('brokenHeart', 'death', 'Ton amour est mort : tu meurs de chagrin', 'Ta mort reste secrète tant que personne ne signale ton corps.')
            : line('brokenHeart', 'death', `${name} est mort de chagrin`, untilReported)
        }
        return mine
          ? line('wolf', 'death', 'Tu as été dévoré par les loups-garous', 'Ta mort reste secrète tant que personne ne signale ton corps.')
          : line('wolf', 'death', `${name} a été dévoré par la meute`, 'Seule la meute le sait, tant que personne ne signale son corps.')
      }
      return line(deathIcon(entry.cause), 'death', how, [role, infected].filter(Boolean).join('\n') || null)
    }
    case 'VOTE_STARTED':
      return line('vote', 'vote', 'Le vote est ouvert')
    case 'VOTE_RESULT': {
      // How many votes each player got is not told: only the outcome.
      const title = `Vote du jour ${entry.day}`
      const outcome = !Object.keys(entry.votes ?? {}).length
        ? "personne n'a voté, personne n'est éliminé."
        : entry.playerId
          ? `${nameOf(game, entry.playerId)} est désigné par le village.`
          : "égalité, personne n'est éliminé."
      return line('vote', 'vote', title, outcome.charAt(0).toUpperCase() + outcome.slice(1), `${title} : ${outcome}`)
    }
    case 'MAYOR_ELECTED': {
      if (!entry.playerId) return line('mayor', 'vote', 'Pas de maire', "Personne n'a voté : une égalité n'éliminera personne.")
      return line('mayor', 'vote', entry.playerId === viewerId ? 'Tu es élu maire' : `${nameOf(game, entry.playerId)} est élu maire`,
        entry.playerId === viewerId ? 'En cas d\'égalité, tu choisis qui est éliminé.' : 'En cas d\'égalité, le maire choisit qui est éliminé.')
    }
    case 'TIE_BREAK': {
      const tied = (entry.players ?? []).map((id) => (id === viewerId ? 'toi' : nameOf(game, id))).join(', ')
      return line('mayor', 'vote', `Égalité au vote du jour ${entry.day}`,
        `${entry.playerId === viewerId ? 'Tu dois' : 'Le maire doit'} trancher entre : ${tied}.`)
    }
    case 'MAYOR_NAMED': {
      const previous = entry.players?.[0]
      return line('mayor', 'vote', entry.playerId === viewerId ? 'Tu deviens maire' : `${nameOf(game, entry.playerId)} devient maire`,
        entry.reason === 'RANDOM'
          ? `${previous === viewerId ? "Tu n'as" : `${nameOf(game, previous)}, l'ancien maire, n'a`} pas choisi à temps : le sort a décidé.`
          : previous === viewerId ? "C'est toi qui l'as choisi." : `${nameOf(game, previous)}, l'ancien maire, a fait son choix.`)
    }
    case 'ROLE_ANNOUNCED':
      // The role only: neither the seen player nor the seer is told.
      return line('eye', 'info', `La voyante bavarde a vu un joueur : ${roleLabel(entry.role)}`,
        'Elle ne dit pas de qui il s\'agit.')
    case 'IDIOT_REVEALED': {
      const mine = entry.playerId === viewerId
      return mine
        ? line('mask', 'vote', "Tu es l'idiot du village", "Le village t'épargne, mais tu ne pourras plus voter.")
        : line('mask', 'vote', `${nameOf(game, entry.playerId)} est l'idiot du village`,
          "Le village l'épargne, mais il ne pourra plus voter.")
    }
    case 'PLAYER_REVIVED': {
      // Secret: only the witch and the revived player are told.
      const name = nameOf(game, entry.playerId)
      if (entry.playerId === viewerId) {
        return line('potion', 'info', 'Tu reviens à la vie', "La sorcière t'a ramené ; le village n'en sait rien.")
      }
      if ((mySecrets(game, viewerId).revivals ?? []).some((revival) => revival.playerId === entry.playerId)) {
        return line('potion', 'info', `Tu as ramené ${name} à la vie`, "Personne d'autre ne le sait.")
      }
      return line('potion', 'info', `${name} revient à la vie`, 'En secret.')
    }
    case 'BEAR_GROWLED': {
      // Never whose bear it is: that would give the role of its tamer away.
      const bear = entry.playerId && entry.playerId === viewerId ? 'Ton ours' : "L'ours"
      const count = entry.count ?? 0
      return count > 0
        ? line('bear', 'info', `${bear} grogne ${count} fois`, `Il sent ${werewolves(count)} sur son lieu.`)
        : line('bear', 'info', `${bear} reste calme`, 'Aucun loup-garou sur son lieu.')
    }
    case 'INFECTION_ANNOUNCED':
      return line('drop', 'night', 'Quelqu\'un a été infecté cette nuit', 'La victime des loups-garous n\'est pas morte : elle joue désormais avec eux.')
    case 'PLAYER_INFECTED':
      return entry.playerId === viewerId
        ? line('drop', 'night', 'Tu as été infecté', 'Tu restes en vie et gardes ton rôle, mais tu joues désormais avec les loups-garous : la nuit, tu marques avec la meute et te déplaces une fois de plus.')
        : line('drop', 'night', `${nameOf(game, entry.playerId)} a été infecté`, 'Il rejoint la meute.')
    case 'MARKS_SENSED': {
      const count = entry.count ?? 0
      return line('paw', 'night', count ? `${werewolves(count).charAt(0).toUpperCase() + werewolves(count).slice(1)} t'${count > 1 ? 'ont' : 'a'} marqué cette nuit` : "Aucun loup-garou ne t'a marqué cette nuit", 'Ton flair de chasseur.')
    }
    case 'DEATH_ABILITY':
      return line('bow', 'death', 'Il te reste une balle !', 'Tu es mort, mais tu peux encore tirer sur un joueur, où qu\'il soit, jusqu\'à la fin de la phase suivante : choisis ta cible dans l\'onglet Rôle.')
    case 'COUPLE_FORMED': {
      const partner = entry.players?.[1]
      return line('heart', 'info', `Tu es amoureux de ${partner === viewerId ? 'toi' : nameOf(game, partner)}`,
        'Si l\'un de vous meurt, l\'autre meurt de chagrin. Vous gagnez ensemble, contre tous : parlez-vous dans l\'onglet Chat.')
    }
    case 'COUPLE_JOINED': {
      const lovers = (entry.players ?? []).map((id) => (id === viewerId ? 'toi' : nameOf(game, id))).join(' et ')
      return line('heart', 'info', `Tu as uni ${lovers}`, 'Tu rejoins leur couple : tu gagnes avec eux, sans mourir avec eux.')
    }
    case 'COUPLE_LEFT':
      return line('brokenHeart', 'info', 'Ton couple est brisé', `Tu retournes dans ton camp : ${teamLabel(entry.team)}.`)
    case 'TELEPORTED':
      // Secret: only the player is told, not who did it.
      return entry.playerId === viewerId
        ? line('teleport', 'night', `Tu as été téléporté${entry.place ? ` : ${entry.place}` : ''}`, "Un loup-garou trublion t'a envoyé sur un lieu au hasard.")
        : line('teleport', 'night', `${nameOf(game, entry.playerId)} a été téléporté${entry.place ? ` : ${entry.place}` : ''}`, 'En secret.')
    case 'PLACES_ENLARGED':
      return line('door', 'day', 'Le village s\'agrandit', 'Chaque lieu accueille un joueur de plus.')
    case 'GAME_ENDED': {
      const winners = (entry.players ?? []).map((id) => nameOf(game, id)).join(', ')
      if (!entry.team) return line('scales', 'end', 'Égalité : personne ne gagne', 'Les derniers joueurs sont morts en même temps.')
      if (entry.team === 'COUPLE') return line('heart', 'end', 'Le couple a gagné !', winners ? `Gagnants : ${winners}.` : null)
      if (entry.team === 'SOLO') {
        const alone = entry.players?.length === 1 && entry.players[0] === viewerId
        return line('trophy', 'end', alone ? 'Tu as gagné seul !' : `${winners || '?'} a gagné seul !`)
      }
      return line('trophy', 'end', `Les ${teamLabel(entry.team, true)} ont gagné !`, winners ? `Gagnants : ${winners}.` : null)
    }
    case 'GAME_INTERRUPTED':
      return line('warning', 'end', 'Partie interrompue', entry.reason ? `${entry.reason}.` : null,
        `Partie interrompue${entry.reason ? ` : ${entry.reason}` : ''}.`)
    default:
      return line('bell', 'info', String((entry as GameLogEntry).type))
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
 * Whether an entry pops up when it arrives: only the start of a day or a night, and the teleportation of the viewer,
 * who would not understand why they are elsewhere. The other announcements wait in the log (its tab counts them), so
 * that the pop-ups stay readable.
 */
export function popsUp(entry: GameLogEntry): boolean {
  return entry.type === 'PHASE_CHANGED' || entry.type === 'TELEPORTED'
}

/** "14:05". */
export function formatTime(iso: string | null | undefined): string {
  const date = iso ? new Date(iso) : null
  if (!date || Number.isNaN(date.getTime())) return ''
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}
