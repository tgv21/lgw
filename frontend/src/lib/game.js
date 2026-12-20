// What a player can do in a game, as shown by the interface. The backend and the core still decide:
// these checks only avoid sending moves that would be refused.

/** Time between two moves of a player, as enforced by the core. */
export const MOVE_COOLDOWN_MS = 5000

export const TEAMS = {
  VILLAGER: { label: 'Villageois', plural: 'Villageois', color: 'text-moon-300' },
  WEREWOLF: { label: 'Loup-garou', plural: 'Loups-garous', color: 'text-blood-400' },
}

export function teamLabel(team, plural = false) {
  const known = TEAMS[team]
  if (!known) {
    return team ?? 'Inconnu'
  }
  return plural ? known.plural : known.label
}

/** Places linked to `place`. */
export function neighbours(map, place) {
  const result = new Set()
  for (const [a, b] of map?.edges ?? []) {
    if (a === place) result.add(b)
    if (b === place) result.add(a)
  }
  return result
}

/** Living players on each place: {place: [player…]}. */
export function occupants(game) {
  const byPlace = {}
  for (const player of game?.players ?? []) {
    if (player.alive && player.position) {
      ;(byPlace[player.position] ??= []).push(player)
    }
  }
  return byPlace
}

export function findPlayer(game, playerId) {
  return game?.players?.find((player) => player.id === playerId) ?? null
}

/**
 * Whether the player can move to `place` now.
 *
 * @param {number} cooldownLeftMs time before the player may move again
 * @returns {{ok: boolean, reason?: string}}
 */
export function canMoveTo(map, game, playerId, place, cooldownLeftMs = 0) {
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
export function canKill(game, killerId, target) {
  const killer = findPlayer(game, killerId)
  return Boolean(
    game?.status === 'RUNNING' && killer?.alive && target?.alive && target.id !== killerId,
  )
}

/** "2 à 4 joueurs", "2, 4 ou 6 joueurs". */
export function describePlayerCounts(counts = []) {
  if (counts.length === 0) return 'aucun nombre de joueurs'
  if (counts.length === 1) return `${counts[0]} joueur${counts[0] > 1 ? 's' : ''}`
  const isRange = counts.at(-1) - counts[0] === counts.length - 1
  if (isRange) return `${counts[0]} à ${counts.at(-1)} joueurs`
  return `${counts.slice(0, -1).join(', ')} ou ${counts.at(-1)} joueurs`
}

/** Initials shown in a token when there is no avatar. */
export function initials(name = '') {
  const words = name.trim().split(/\s+/).filter(Boolean)
  if (words.length === 0) return '?'
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase()
  return (words[0][0] + words[1][0]).toUpperCase()
}

/** A stable color for a player, from their id. */
export function playerHue(id = '') {
  let hash = 0
  for (const char of id) {
    hash = (hash * 31 + char.charCodeAt(0)) % 360
  }
  return hash
}
