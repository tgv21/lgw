// What a player can do in a game, as shown by the interface. The backend and the core still decide:
// these checks only avoid sending moves that would be refused.

import type { Game, GameMap, GameRole, Phase, Player, VoteResult } from '../api/types'

/** Time between two moves of a player, whatever their speed, as enforced by the core. */
export const MOVE_COOLDOWN_MS = 20000

/** Shortest day or night the core accepts, in seconds. */
export const MIN_PHASE_DURATION_SECONDS = 60

/** The village votes from this day on: there is no vote on the first day. */
export const FIRST_VOTE_DAY = 2

/** Whether the village may vote during the current phase: by day, from day 2. */
export function isVoteDay(game: Game | null | undefined): boolean {
  return game?.phase === 'DAY' && (game.day ?? 1) >= FIRST_VOTE_DAY
}

/**
 * Time before `player` may move again, in ms, never negative: from the end of the wait sent by the backend
 * (`nextMoveAt`) and from the last move made on this page (`lastMoveAt`, epoch ms), whichever ends later.
 */
export function moveCooldownLeftMs(player: Player | null | undefined, now: number, lastMoveAt = 0): number {
  const next = player?.nextMoveAt ? Date.parse(player.nextMoveAt) : NaN
  const fromServer = Number.isNaN(next) ? 0 : next - now
  const fromPage = lastMoveAt ? lastMoveAt + MOVE_COOLDOWN_MS - now : 0
  return Math.max(0, fromServer, fromPage)
}

export interface TeamInfo {
  label: string
  plural: string
  /** Tailwind text color class. */
  color: string
}

export const TEAMS: Record<string, TeamInfo> = {
  VILLAGER: { label: 'Villageois', plural: 'Villageois', color: 'text-moon-300' },
  WEREWOLF: { label: 'Loup-garou', plural: 'Loups-garous', color: 'text-blood-400' },
}

/** Tailwind text color class of a team; empty when unknown. */
export function teamColor(team: string | null | undefined): string {
  return (team && TEAMS[team]?.color) || ''
}

export function teamLabel(team: string | null | undefined, plural = false): string {
  const known = team ? TEAMS[team] : undefined
  if (!known) {
    return team ?? 'Inconnu'
  }
  return plural ? known.plural : known.label
}

export interface RoleInfo {
  label: string
  plural: string
  /** Team the role starts in. */
  team: string
}

/** French names of the roles of the core; an unknown role keeps its name. */
export const ROLES: Record<string, RoleInfo> = {
  villager: { label: 'Villageois', plural: 'Villageois', team: 'VILLAGER' },
  werewolf: { label: 'Loup-garou', plural: 'Loups-garous', team: 'WEREWOLF' },
  idiot: { label: 'Idiot du village', plural: 'Idiots du village', team: 'VILLAGER' },
}

export function roleLabel(role: string | null | undefined, plural = false): string {
  const known = role ? ROLES[role] : undefined
  if (!known) {
    return role ?? 'Inconnu'
  }
  return plural ? known.plural : known.label
}

/** Tailwind text color class of a role (the color of its team); empty when unknown. */
export function roleColor(role: string | null | undefined, team?: string | null): string {
  return teamColor(team ?? (role ? ROLES[role]?.team : null))
}

/**
 * The werewolves' ability: at night, mark living players on the same place, each once. At dawn, the player marked by
 * the most werewolves is devoured (drawn at random on a tie).
 */
export const MARK = 'MARK'

/** By day, vote against a living player, wherever they are; the most voted one is eliminated at dusk. */
export const VOTE = 'VOTE'

/** Passive ability of the werewolves: one more move during the night. */
export const NIGHT_SPEED = 'NIGHT_SPEED'

/**
 * Whether `role` has `ability`, according to the roles of the core. Without them (not loaded yet, or unknown
 * role), the known rules: every role but the idiot votes, only the werewolf marks.
 */
export function roleHasAbility(roles: GameRole[] | null | undefined, role: string | null | undefined, ability: string): boolean {
  if (!role) return false
  const known = roles?.find((r) => r.name === role)
  if (known) return known.abilities.some((a) => a.name === ability)
  if (ability === VOTE) return role !== 'idiot'
  if (ability === MARK || ability === NIGHT_SPEED) return role === 'werewolf'
  return false
}

/**
 * Whether `voterId` can vote against `target` now: by day from day 2, a living player whose role votes, against
 * another living player (wherever they are). Voting again replaces the vote; voting for the same player again is
 * useless.
 */
export function canVote(
  game: Game | null | undefined,
  voterId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const voter = findPlayer(game, voterId)
  return Boolean(
    game?.status === 'RUNNING' &&
      isVoteDay(game) &&
      voter?.alive &&
      roleHasAbility(roles, voter.role, VOTE) &&
      target?.alive &&
      target.id !== voterId &&
      voter.votedFor !== target.id,
  )
}

/** The vote of the last day that ended, if any. */
export function lastVoteResult(game: Game | null | undefined): VoteResult | null {
  const results = game?.voteResults ?? []
  return results[results.length - 1] ?? null
}

/** "Bob a été éliminé par le village (3 voix).", "Égalité : personne n'est éliminé.", "Personne n'a voté.". */
export function describeVoteResult(game: Game | null | undefined, result: VoteResult): string {
  if (result.eliminatedId) {
    const name = findPlayer(game, result.eliminatedId)?.name ?? result.eliminatedId
    const count = result.votes[result.eliminatedId] ?? 0
    return `${name} a été éliminé par le village (${count} voix).`
  }
  return Object.keys(result.votes).length ? "Égalité : personne n'est éliminé." : "Personne n'a voté : personne n'est éliminé."
}

/**
 * When a dead player died ("Nuit 1", from the log of the game), and how only for the vote ("Jour 1, éliminé par
 * le village"): the other causes are not told. `null` without details.
 */
export function deathLabel(game: Game | null | undefined, player: Player): string | null {
  const death = game?.log?.find((entry) => entry.type === 'PLAYER_DIED' && entry.playerId === player.id)
  const moment = death ? phaseLabel(death.phase, death.day) : null
  const cause = player.deathCause === 'VOTE' ? 'éliminé par le village' : null
  return [moment, cause].filter(Boolean).join(', ') || null
}

/** "Jour 2", "Nuit 2". */
export function phaseLabel(phase: Phase | null | undefined, day: number | null | undefined): string {
  return `${phase === 'NIGHT' ? 'Nuit' : 'Jour'} ${day ?? 1}`
}

/** Time left before `endsAt` (ISO date), in ms, never negative; 0 when unknown. */
export function phaseLeftMs(endsAt: string | null | undefined, now: number): number {
  const end = endsAt ? Date.parse(endsAt) : NaN
  return Number.isNaN(end) ? 0 : Math.max(0, end - now)
}

/** "1:05", "0:09". */
export function formatCountdown(ms: number): string {
  const seconds = Math.ceil(ms / 1000)
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

/** Places linked to `place`. */
export function neighbours(map: GameMap | null | undefined, place: string | null | undefined): Set<string> {
  const result = new Set<string>()
  for (const [a, b] of map?.edges ?? []) {
    if (a === place) result.add(b)
    if (b === place) result.add(a)
  }
  return result
}

/** Living players on each place, among those the viewer can see: {place: [player…]}. */
export function occupants(game: Game | null | undefined): Record<string, Player[]> {
  const byPlace: Record<string, Player[]> = {}
  for (const player of game?.players ?? []) {
    if (player.alive && player.position) {
      ;(byPlace[player.position] ??= []).push(player)
    }
  }
  return byPlace
}

export function findPlayer(game: Game | null | undefined, playerId: string | null | undefined): Player | null {
  return game?.players?.find((player) => player.id === playerId) ?? null
}

/**
 * Whether the viewer knows who is on `place`. While the game runs, the backend only sends a living player
 * the positions of the players on their own place: the other places may hold players they cannot see.
 * The dead and the spectators see every place.
 */
export function seesPlace(game: Game | null | undefined, viewerId: string | null | undefined, place: string): boolean {
  if (!game || game.status !== 'RUNNING') return true
  const me = findPlayer(game, viewerId)
  return !me?.alive || me.position === place
}

/** Whether a living player is hidden from the viewer (not on the same place). */
export function isHidden(player: Player): boolean {
  return player.alive && !player.position
}

export interface MoveCheck {
  ok: boolean
  reason?: string
}

/**
 * Whether the player can move to `place` now. A place is only known to be full when the viewer sees who is
 * on it: otherwise the core decides.
 *
 * @param cooldownLeftMs time before the player may move again
 */
export function canMoveTo(
  map: GameMap | null | undefined,
  game: Game | null | undefined,
  playerId: string | null | undefined,
  place: string,
  cooldownLeftMs = 0,
): MoveCheck {
  const me = findPlayer(game, playerId)
  if (!game || game.status !== 'RUNNING') return { ok: false, reason: 'La partie est terminée.' }
  if (!me) return { ok: false, reason: 'Tu ne joues pas dans cette partie.' }
  if (!me.alive) return { ok: false, reason: 'Les morts ne se déplacent plus.' }
  if (me.position === place) return { ok: false, reason: 'Tu es déjà ici.' }
  if (!neighbours(map, me.position).has(place)) return { ok: false, reason: "Ce lieu n'est pas relié au tien." }
  const node = map?.nodes?.find((n) => n.name === place)
  const here = occupants(game)[place]?.length ?? 0
  if (node && here >= node.capacity) return { ok: false, reason: 'Ce lieu est plein.' }
  if (me.movesLeft === 0) {
    return { ok: false, reason: `Plus de déplacement avant ${game.phase === 'NIGHT' ? "l'aube" : 'la nuit'}.` }
  }
  if (cooldownLeftMs > 0) {
    return { ok: false, reason: `Encore ${Math.ceil(cooldownLeftMs / 1000)} s avant de pouvoir bouger.` }
  }
  return { ok: true }
}

/** Werewolf ids who marked each player tonight (player id → werewolf ids). */
export type MarksByTarget = Record<string, string[]>

/**
 * Whether `markerId` can mark `target` now (`MARK`): a living werewolf, at night, a living player on the same
 * place (another werewolf included), not already marked by them tonight (`marks`, when known).
 */
export function canMark(
  game: Game | null | undefined,
  markerId: string | null | undefined,
  target: Player | null | undefined,
  marks?: MarksByTarget | null,
  roles?: GameRole[] | null,
): boolean {
  const marker = findPlayer(game, markerId)
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      marker?.alive &&
      roleHasAbility(roles, marker.role, MARK) &&
      target?.alive &&
      target.id !== markerId &&
      target.position &&
      target.position === marker.position &&
      !(markerId && marks?.[target.id]?.includes(markerId)),
  )
}

export interface MarkCount {
  id: string
  name: string
  /** Names of the werewolves who marked the player ("toi" for the viewer). */
  by: string[]
}

/** The marked players, most marked first (then by name), with who marked them. */
export function markCounts(
  game: Game | null | undefined,
  marks: MarksByTarget | null | undefined,
  viewerId?: string | null,
): MarkCount[] {
  const nameOf = (id: string) => (id === viewerId ? 'toi' : (findPlayer(game, id)?.name ?? id))
  return Object.entries(marks ?? {})
    .filter(([, by]) => by.length > 0)
    .map(([id, by]) => ({ id, name: findPlayer(game, id)?.name ?? id, by: by.map(nameOf) }))
    .sort((a, b) => b.by.length - a.by.length || a.name.localeCompare(b.name))
}

/** "2 à 4 joueurs", "2, 4 ou 6 joueurs". */
export function describePlayerCounts(counts: number[] = []): string {
  if (counts.length === 0) return 'aucun nombre de joueurs'
  const first = counts[0]!
  const last = counts[counts.length - 1]!
  if (counts.length === 1) return `${first} joueur${first > 1 ? 's' : ''}`
  const isRange = last - first === counts.length - 1
  if (isRange) return `${first} à ${last} joueurs`
  return `${counts.slice(0, -1).join(', ')} ou ${last} joueurs`
}

/** Initials shown in a token when there is no avatar. */
export function initials(name = ''): string {
  const words = name.trim().split(/\s+/).filter(Boolean)
  const [first, second] = words
  if (!first) return '?'
  if (!second) return first.slice(0, 2).toUpperCase()
  return (first.charAt(0) + second.charAt(0)).toUpperCase()
}

/** A stable color for a player, from their id. */
export function playerHue(id = ''): number {
  let hash = 0
  for (const char of id) {
    hash = (hash * 31 + char.charCodeAt(0)) % 360
  }
  return hash
}
