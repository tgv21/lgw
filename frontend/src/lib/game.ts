// What a player can do in a game, as shown by the interface. The backend and the core still decide:
// these checks only avoid sending moves that would be refused.

import type { Game, GameMap, Player } from '../api/types'

/** Time between two moves of a player, as enforced by the core. */
export const MOVE_COOLDOWN_MS = 5000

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
  if (cooldownLeftMs > 0) {
    return { ok: false, reason: `Encore ${Math.ceil(cooldownLeftMs / 1000)} s avant de pouvoir bouger.` }
  }
  return { ok: true }
}

/** Whether `killer` can kill `target`: any living player kills any other living player. */
export function canKill(game: Game | null | undefined, killerId: string | null | undefined, target: Player | null | undefined): boolean {
  const killer = findPlayer(game, killerId)
  return Boolean(game?.status === 'RUNNING' && killer?.alive && target?.alive && target.id !== killerId)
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
