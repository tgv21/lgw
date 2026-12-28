// What a player can do in a game, as shown by the interface. The backend and the core still decide:
// these checks only avoid sending moves that would be refused.

import type { AbilityUse, Corpse, Departure, Game, GameMap, GameRole, MapNode, Phase, Player, PlayerSecrets, Protection, RoleSight, VoteResult } from '../api/types'

/** Time between two moves of a player, in seconds, when the backend does not say the one of the game. */
export const DEFAULT_MOVE_COOLDOWN_SECONDS = 20

/** Shortest time between two moves the core accepts, in seconds; the longest is the length of a phase. */
export const MIN_MOVE_COOLDOWN_SECONDS = 1

/** Shortest day or night the core accepts, in seconds. */
export const MIN_PHASE_DURATION_SECONDS = 60

/** The vote eliminates a player from this day on: on the first day, it elects the mayor. */
export const FIRST_VOTE_DAY = 2

/** Whether the village may vote now: by day, until a tie leaves the choice to the mayor. */
export function isVoteDay(game: Game | null | undefined): boolean {
  return game?.phase === 'DAY' && !game.mayor?.tied.length
}

/** Whether the votes of the day elect the mayor, instead of eliminating a player: on the first day. */
export function isElection(game: Game | null | undefined): boolean {
  return game?.phase === 'DAY' && (game.day ?? 1) < FIRST_VOTE_DAY
}

/** Whether the player is the mayor (dead or alive: the dead mayor remains so until they name a successor). */
export function isMayor(game: Game | null | undefined, playerId: string | null | undefined): boolean {
  return Boolean(playerId) && game?.mayor?.playerId === playerId
}

/** Whether the viewer, the dead mayor, can name `player` their successor now: a living player, while the time lasts. */
export function canNameSuccessor(game: Game | null | undefined, viewerId: string | null | undefined, player: Player): boolean {
  return Boolean(
    game?.status === 'RUNNING' && isMayor(game, viewerId) && game.mayor?.successionEndsAt && player.alive && player.id !== viewerId,
  )
}

/** What the button to vote for or against a player says. */
export function voteLabel(game: Game | null | undefined, voterId: string | null | undefined): string {
  if (isElection(game)) return findPlayer(game, voterId)?.votedFor ? 'Élire plutôt' : 'Élire maire'
  return findPlayer(game, voterId)?.votedFor ? 'Voter plutôt' : 'Voter'
}

/**
 * Time before `player` may move again, in ms, never negative: from the end of the wait sent by the backend
 * (`nextMoveAt`) and from the last move made on this page (`lastMoveAt`, epoch ms), whichever ends later.
 *
 * @param cooldownSeconds time between two moves in this game (`moveCooldownSeconds`)
 */
export function moveCooldownLeftMs(
  player: Player | null | undefined,
  now: number,
  lastMoveAt = 0,
  cooldownSeconds = DEFAULT_MOVE_COOLDOWN_SECONDS,
): number {
  const next = player?.nextMoveAt ? Date.parse(player.nextMoveAt) : NaN
  const fromServer = Number.isNaN(next) ? 0 : next - now
  const fromPage = lastMoveAt ? lastMoveAt + cooldownSeconds * 1000 - now : 0
  return Math.max(0, fromServer, fromPage)
}

/** "2 min", "1 min 30 s", "45 s". */
export function describeDuration(seconds: number): string {
  const minutes = Math.floor(seconds / 60)
  const rest = seconds % 60
  if (!minutes) return `${rest} s`
  return rest ? `${minutes} min ${rest} s` : `${minutes} min`
}

export interface TeamInfo {
  label: string
  plural: string
  /** Tailwind text color class. */
  color: string
}

export const TEAMS: Record<string, TeamInfo> = {
  VILLAGER: { label: 'Villageois', plural: 'Villageois', color: 'text-village' },
  WEREWOLF: { label: 'Loup-Garou', plural: 'Loups-Garous', color: 'text-wolf' },
  /** Not a real team: every solo player plays alone, and wins alone. */
  SOLO: { label: 'Solitaire', plural: 'Solitaires', color: 'text-solo' },
  /** Not a single team either: each couple (two lovers, and its cupid) is a side of its own. */
  COUPLE: { label: 'Couple', plural: 'Amoureux', color: 'text-couple' },
}

/** The solo team: each of its players is a side of their own. */
export const SOLO = 'SOLO'

/** The team of the members of a couple: each couple is a side of its own. */
export const COUPLE = 'COUPLE'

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
  // The roles without power; "Loup-Garou" and "Villageois" are the sides.
  villager: { label: 'Simple Villageois', plural: 'Simples Villageois', team: 'VILLAGER' },
  werewolf: { label: 'Loup-Garou Simple', plural: 'Loups-Garous Simples', team: 'WEREWOLF' },
  idiot: { label: 'Idiot du village', plural: 'Idiots du village', team: 'VILLAGER' },
  seer: { label: 'Voyante', plural: 'Voyantes', team: 'VILLAGER' },
  chatty_seer: { label: 'Voyante bavarde', plural: 'Voyantes bavardes', team: 'VILLAGER' },
  bodyguard: { label: 'Salvateur', plural: 'Salvateurs', team: 'VILLAGER' },
  warwick: { label: 'Warwick', plural: 'Warwicks', team: 'WEREWOLF' },
  assassin: { label: 'Assassin', plural: 'Assassins', team: 'SOLO' },
  witch: { label: 'Sorcière', plural: 'Sorcières', team: 'VILLAGER' },
  bear_tamer: { label: "Montreur d'ours", plural: "Montreurs d'ours", team: 'VILLAGER' },
  hunter: { label: 'Chasseur', plural: 'Chasseurs', team: 'VILLAGER' },
  little_girl: { label: 'Petite fille', plural: 'Petites filles', team: 'VILLAGER' },
  cupid: { label: 'Cupidon', plural: 'Cupidons', team: 'SOLO' },
  kira: { label: 'Kira', plural: 'Kiras', team: 'SOLO' },
  infect_father: { label: 'Infect Père des Loups', plural: 'Infects Pères des Loups', team: 'WEREWOLF' },
  trickster_werewolf: { label: 'Loup-Garou Trublion', plural: 'Loups-Garous Trublions', team: 'WEREWOLF' },
  white_werewolf: { label: 'Loup-Garou Blanc', plural: 'Loups-Garous Blancs', team: 'SOLO' },
}

/**
 * What the viewer knows of a player's role: the role itself, or only their side when the role is hidden but not the
 * side ("Loup-Garou"); `null` when they know neither.
 */
export function knownRoleLabel(player: Pick<Player, 'role' | 'team'> | null | undefined): string | null {
  if (player?.role) return roleLabel(player.role)
  if (player?.team) return teamLabel(player.team)
  return null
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

/** The roles of one team, as the lobby shows them. */
export interface RoleGroup {
  team: string
  label: string
  roles: string[]
}

const GROUP_LABELS: Record<string, string> = { VILLAGER: 'Villageois', WEREWOLF: 'Loups-Garous', SOLO: 'Solo' }

/**
 * The roles by base team: the villagers, the werewolves, the solo roles, then any other team (in the order met);
 * the roles keep their order within a team. `baseTeamOf` gives the team of a role (that of the core), else the
 * known one is used.
 */
export function groupRolesByTeam(roles: string[], baseTeamOf: (role: string) => string | null | undefined = () => null): RoleGroup[] {
  const groups = new Map<string, string[]>(Object.keys(GROUP_LABELS).map((team) => [team, []]))
  for (const role of roles) {
    const team = baseTeamOf(role) ?? ROLES[role]?.team ?? 'OTHER'
    if (!groups.has(team)) groups.set(team, [])
    groups.get(team)!.push(role)
  }
  return [...groups]
    .filter(([, members]) => members.length > 0)
    .map(([team, members]) => ({ team, label: GROUP_LABELS[team] ?? (team === 'OTHER' ? 'Autres' : teamLabel(team, true)), roles: members }))
}

/** How many players a team has. */
export interface TeamCount {
  team: string
  label: string
  count: number
}

/** The size of each team: always the villagers, the werewolves and the solo players (0 included), then any other. */
export function teamCounts(teams: Record<string, number> | null | undefined): TeamCount[] {
  const names = [...new Set([...Object.keys(GROUP_LABELS), ...Object.keys(teams ?? {})])]
  return names.map((team) => ({ team, label: GROUP_LABELS[team] ?? teamLabel(team, true), count: teams?.[team] ?? 0 }))
}

/**
 * The werewolves' ability: at night, mark living players on the same place, each once. At dawn, the player marked by
 * the most werewolves is devoured (drawn at random on a tie).
 */
export const MARK = 'MARK'

/** By day, vote for a living player, wherever they are: at dusk, the most voted one is elected mayor (day 1) or eliminated. */
export const VOTE = 'VOTE'

/** Passive ability of the werewolves: one more move during the night. */
export const NIGHT_SPEED = 'NIGHT_SPEED'

/** The seers' ability: by day, once per day, learn the role of another living player of their place. */
export const SEE = 'SEE'

/**
 * The bodyguard's ability: by day, once per day, protect a living player of their place (themselves included) from the werewolves
 * of the following night; never the same player two days in a row.
 */
export const PROTECT = 'PROTECT'

/** Warwick's ability: at night, list the places where exactly one living player stands. */
export const SPOT_LONERS = 'SPOT_LONERS'

/** The little girl's ability: at night, how many living players stand on each place, not who. */
export const COUNT_PLAYERS = 'COUNT_PLAYERS'

/** The assassin's ability: at night, kill at once a living player on the same place; never two nights in a row. */
export const ASSASSINATE = 'ASSASSINATE'

/** The witch's ability: once per game, bring back to life a player whose corpse lies on her place. */
export const RESURRECT = 'RESURRECT'

/** Passive ability of the chatty seer: every role seen is announced to everybody. */
export const GOSSIP = 'GOSSIP'

/** Passive ability of the idiot: survives the first elimination by the village, but loses the vote. */
export const VILLAGE_IDIOT = 'VILLAGE_IDIOT'

/** The hunter's ability: once dead, during the phase of the death and the next one, shoot a living player, anywhere. */
export const SHOOT = 'SHOOT'

/** Passive ability of the hunter: at dawn, how many werewolves marked them during the night. */
export const SENSE_MARKS = 'SENSE_MARKS'

/** Passive ability of the bear tamer: at daybreak, the village hears how many werewolves stand by the tamer. */
export const GROWL = 'GROWL'

/** The cupid's ability: the first night, pair two living players (themselves allowed), who die together. */
export const PAIR = 'PAIR'

/** Kira's ability: once a night, name the role of a living player; if right, they die at dawn. */
export const GUESS = 'GUESS'

/** The infect father's ability: once a game, at night, the victim of the werewolves is infected instead of killed. */
export const INFECT = 'INFECT'

/** The white werewolf's ability: a night out of two, a living player of their place dies at dawn. */
export const DEVOUR = 'DEVOUR'

/** The trickster werewolf's ability: at night, once per night, send another living player to a random place. */
export const TELEPORT = 'TELEPORT'

/** Longest message of the chat of a couple. */
export const MAX_COUPLE_MESSAGE_LENGTH = 500

/** Who has each ability, when the roles of the core are not known (not loaded yet, or unknown role). */
const KNOWN_ABILITIES: Record<string, string[]> = {
  villager: [VOTE],
  werewolf: [MARK, VOTE, NIGHT_SPEED],
  warwick: [MARK, SPOT_LONERS, VOTE, NIGHT_SPEED],
  seer: [SEE, VOTE],
  chatty_seer: [SEE, VOTE, GOSSIP],
  bodyguard: [PROTECT, VOTE],
  idiot: [VOTE, VILLAGE_IDIOT],
  assassin: [ASSASSINATE, VOTE],
  witch: [RESURRECT, VOTE],
  bear_tamer: [VOTE, GROWL],
  hunter: [SHOOT, VOTE, SENSE_MARKS],
  little_girl: [COUNT_PLAYERS, VOTE],
  cupid: [PAIR, VOTE],
  kira: [GUESS, VOTE],
  infect_father: [MARK, INFECT, VOTE, NIGHT_SPEED],
  trickster_werewolf: [MARK, TELEPORT, VOTE, NIGHT_SPEED],
  white_werewolf: [MARK, DEVOUR, VOTE, NIGHT_SPEED],
}

/**
 * Whether `role` has `ability`, according to the roles of the core. Without them (not loaded yet, or unknown
 * role), the known rules (`KNOWN_ABILITIES`).
 */
export function roleHasAbility(roles: GameRole[] | null | undefined, role: string | null | undefined, ability: string): boolean {
  if (!role) return false
  const known = roles?.find((r) => r.name === role)
  if (known) return known.abilities.some((a) => a.name === ability)
  return KNOWN_ABILITIES[role]?.includes(ability) ?? false
}

/**
 * Whether `player` may still use `ability`: their role has it, or they gained it (an infected player marks), and they
 * did not lose it (the revealed idiot's vote).
 */
export function hasAbility(player: Player | null | undefined, ability: string, roles?: GameRole[] | null): boolean {
  return Boolean(
    player &&
      (roleHasAbility(roles, player.role, ability) || player.gainedAbilities?.includes(ability)) &&
      !player.lostAbilities?.includes(ability),
  )
}

/** Whether `player` marks with the werewolves (a werewolf, the white werewolf, an infected player…): the pack. */
export function inPack(player: Player | null | undefined, roles?: GameRole[] | null): boolean {
  return hasAbility(player, MARK, roles)
}

/** What the viewer learnt with their abilities (sent to them only). */
export function mySecrets(game: Game | null | undefined, viewerId: string | null | undefined): PlayerSecrets {
  const found = viewerId ? game?.secrets?.[viewerId] : undefined
  return {
    seenRoles: found?.seenRoles ?? [],
    protections: found?.protections ?? [],
    loners: found?.loners ?? null,
    kills: found?.kills ?? [],
    revivals: found?.revivals ?? [],
    sensedMarks: found?.sensedMarks ?? [],
    deathAbility: found?.deathAbility ?? null,
    shots: found?.shots ?? [],
    guesses: found?.guesses ?? [],
    preys: found?.preys ?? [],
    infection: found?.infection ?? null,
    infected: found?.infected ?? null,
    pairing: found?.pairing ?? null,
    couple: found?.couple ?? null,
    teleports: found?.teleports ?? [],
    headcount: found?.headcount ?? null,
  }
}

/**
 * The places where a single player stands, as the viewer's flair (Warwick, `SPOT_LONERS`) last found them, without
 * the viewer's own place: the core counts Warwick when he is alone, which he already knows.
 */
export function lonelyPlaces(game: Game | null | undefined, viewerId: string | null | undefined): string[] {
  const own = findPlayer(game, viewerId)?.position
  return (mySecrets(game, viewerId).loners?.places ?? []).filter((place) => place !== own)
}

/** How many players stand on each place, for the viewer who counts them at night (the little girl); empty otherwise. */
export function headcounts(game: Game | null | undefined, viewerId: string | null | undefined): Record<string, number> {
  if (game?.status !== 'RUNNING' || game.phase !== 'NIGHT') return {}
  return mySecrets(game, viewerId).headcount?.counts ?? {}
}

/** The role the viewer saw today with `SEE`, if any. */
export function todaysSight(game: Game | null | undefined, viewerId: string | null | undefined): RoleSight | null {
  return mySecrets(game, viewerId).seenRoles.find((sight) => sight.day === game?.day) ?? null
}

/** The protection of the bodyguard on `day`, if any. */
export function protectionOf(game: Game | null | undefined, viewerId: string | null | undefined, day: number): Protection | null {
  return mySecrets(game, viewerId).protections.find((p) => p.day === day) ?? null
}

/**
 * Whether `seerId` can see the role of `target` now (`SEE`): by day (day 1 included), a living seer who did not see
 * anybody today, another living player of their place whose role they did not see yet.
 */
export function canSee(
  game: Game | null | undefined,
  seerId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const seer = findPlayer(game, seerId)
  const seen = mySecrets(game, seerId).seenRoles
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'DAY' &&
      seer?.alive &&
      hasAbility(seer, SEE, roles) &&
      !todaysSight(game, seerId) &&
      target?.alive &&
      target.id !== seerId &&
      target.position &&
      target.position === seer.position &&
      !seen.some((sight) => sight.playerId === target.id),
  )
}

/**
 * Whether `bodyguardId` can protect `target` now (`PROTECT`): by day, a living bodyguard who did not protect anybody
 * today, a living player of their place (themselves included) who was not protected by them yesterday.
 */
export function canProtect(
  game: Game | null | undefined,
  bodyguardId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const bodyguard = findPlayer(game, bodyguardId)
  if (!game) return false
  return Boolean(
    game.status === 'RUNNING' &&
      game.phase === 'DAY' &&
      bodyguard?.alive &&
      hasAbility(bodyguard, PROTECT, roles) &&
      !protectionOf(game, bodyguardId, game.day) &&
      target?.alive &&
      target.position &&
      target.position === bodyguard.position &&
      protectionOf(game, bodyguardId, game.day - 1)?.playerId !== target.id,
  )
}

/**
 * Whether `tricksterId` can teleport `target` now (`TELEPORT`): at night, a living trickster werewolf who did not
 * teleport anybody tonight, another living player, wherever they are.
 */
export function canTeleport(
  game: Game | null | undefined,
  tricksterId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const trickster = findPlayer(game, tricksterId)
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      trickster?.alive &&
      hasAbility(trickster, TELEPORT, roles) &&
      !tonightsTeleport(game, tricksterId) &&
      target?.alive &&
      target.id !== tricksterId,
  )
}

/** Whom the viewer (a trickster werewolf) teleported during the current night; `null` if nobody. */
export function tonightsTeleport(game: Game | null | undefined, viewerId: string | null | undefined): AbilityUse | null {
  if (game?.phase !== 'NIGHT') return null
  return mySecrets(game, viewerId).teleports?.find((use) => use.day === game.day) ?? null
}

/** How many players a place holds for now: its capacity on the map, and the seats gained since the start. */
export function capacityOf(game: Game | null | undefined, node: Pick<MapNode, 'capacity'>): number {
  return node.capacity + (game?.extraCapacity ?? 0)
}

/** The corpse of `playerId`, if it still lies on the map. */
export function corpseOf(game: Game | null | undefined, playerId: string | null | undefined): Corpse | null {
  return game?.corpses?.find((corpse) => corpse.playerId === playerId) ?? null
}

/** Whether `next` may replace `current`: not an older state of the same game (see `Game.revision`). */
export function isNewer(current: Game | null | undefined, next: Game): boolean {
  if (!current || current.id !== next.id) return true
  return (next.revision ?? 0) >= (current.revision ?? 0)
}

/**
 * Whether `playerId` can report `corpse`: alive in a running game, on the place of the corpse. They may still have to
 * wait, see `reportCountdown`.
 */
export function canReport(game: Game | null | undefined, playerId: string | null | undefined, corpse: Corpse | null | undefined): boolean {
  const me = findPlayer(game, playerId)
  return Boolean(game?.status === 'RUNNING' && me?.alive && corpse && me.position && corpse.place === me.position)
}

/** The time left before `corpse` may be reported ("0:07"), `null` once it may. */
export function reportCountdown(corpse: Corpse | null | undefined, now: number): string | null {
  const left = phaseLeftMs(corpse?.reportableAt, now)
  return left > 0 ? formatCountdown(left) : null
}

/** The corpses lying on `place`. */
export function corpsesOn(game: Game | null | undefined, place: string | null | undefined): Corpse[] {
  return (game?.corpses ?? []).filter((corpse) => corpse.place === place)
}

/**
 * Whether `assassinId` can kill `target` now (`ASSASSINATE`): at night, a living assassin who killed nobody tonight
 * nor last night, another living player on the same place.
 */
export function canAssassinate(
  game: Game | null | undefined,
  assassinId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const assassin = findPlayer(game, assassinId)
  if (!game) return false
  const kills = mySecrets(game, assassinId).kills ?? []
  return Boolean(
    game.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      assassin?.alive &&
      hasAbility(assassin, ASSASSINATE, roles) &&
      !kills.some((kill) => kill.day === game.day || kill.day === game.day - 1) &&
      target?.alive &&
      target.id !== assassinId &&
      target.position &&
      target.position === assassin.position,
  )
}

/**
 * Whether `witchId` can bring `dead` back to life now (`RESURRECT`): day or night, a living witch who never did,
 * a dead player whose corpse lies on her place. Whether the place is full, the core decides.
 */
export function canResurrect(
  game: Game | null | undefined,
  witchId: string | null | undefined,
  dead: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const witch = findPlayer(game, witchId)
  const corpse = corpseOf(game, dead?.id)
  return Boolean(
    game?.status === 'RUNNING' &&
      witch?.alive &&
      hasAbility(witch, RESURRECT, roles) &&
      !(mySecrets(game, witchId).revivals ?? []).length &&
      dead &&
      !dead.alive &&
      corpse &&
      corpse.place === witch.position,
  )
}

/** Whether `playerId` can list the places where a single player stands now (`SPOT_LONERS`): a living Warwick, at night. */
export function canSpotLoners(game: Game | null | undefined, playerId: string | null | undefined, roles?: GameRole[] | null): boolean {
  const player = findPlayer(game, playerId)
  return Boolean(game?.status === 'RUNNING' && game.phase === 'NIGHT' && player?.alive && hasAbility(player, SPOT_LONERS, roles))
}

// --- Roles of the couples ---

/**
 * The shot the viewer (a dead hunter) may still take, if any: `until` is the end of the phase after their death (ISO
 * date, approximate). `null` once taken, too late, or for anybody else.
 */
export function pendingShot(game: Game | null | undefined, viewerId: string | null | undefined, now = Date.now()) {
  const shot = mySecrets(game, viewerId).deathAbility
  const me = findPlayer(game, viewerId)
  if (game?.status !== 'RUNNING' || !me || me.alive || shot?.ability !== SHOOT) return null
  if (shot.until && Date.parse(shot.until) <= now) return null
  return shot
}

/** Whether `hunterId` can shoot `target` now (`SHOOT`): a dead hunter who still has their shot, a living player. */
export function canShoot(
  game: Game | null | undefined,
  hunterId: string | null | undefined,
  target: Player | null | undefined,
  now = Date.now(),
): boolean {
  return Boolean(pendingShot(game, hunterId, now) && target?.alive && target.id !== hunterId)
}

/** Whether `cupidId` can pair two lovers now (`PAIR`): a living cupid, during the first night, who did not yet. */
export function canPair(game: Game | null | undefined, cupidId: string | null | undefined, roles?: GameRole[] | null): boolean {
  const cupid = findPlayer(game, cupidId)
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      game.day === 1 &&
      cupid?.alive &&
      hasAbility(cupid, PAIR, roles) &&
      !mySecrets(game, cupidId).pairing,
  )
}

/** The role Kira named tonight, if any. */
export function tonightsGuess(game: Game | null | undefined, kiraId: string | null | undefined): RoleSight | null {
  if (game?.phase !== 'NIGHT') return null
  return (mySecrets(game, kiraId).guesses ?? []).find((guess) => guess.day === game.day) ?? null
}

/**
 * Whether `kiraId` can name the role of `target` now (`GUESS`): at night, a living Kira who did not name anybody
 * tonight, another living player, wherever they are.
 */
export function canGuess(
  game: Game | null | undefined,
  kiraId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const kira = findPlayer(game, kiraId)
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      kira?.alive &&
      hasAbility(kira, GUESS, roles) &&
      !tonightsGuess(game, kiraId) &&
      target?.alive &&
      target.id !== kiraId,
  )
}

/**
 * Whether `whiteId` can devour `target` now (`DEVOUR`): at night, a living white werewolf who chose nobody tonight nor
 * last night, another living player on the same place.
 */
export function canDevour(
  game: Game | null | undefined,
  whiteId: string | null | undefined,
  target: Player | null | undefined,
  roles?: GameRole[] | null,
): boolean {
  const white = findPlayer(game, whiteId)
  if (!game) return false
  const preys = mySecrets(game, whiteId).preys ?? []
  return Boolean(
    game.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      white?.alive &&
      hasAbility(white, DEVOUR, roles) &&
      !preys.some((prey) => prey.day === game.day || prey.day === game.day - 1) &&
      target?.alive &&
      target.id !== whiteId &&
      target.position &&
      target.position === white.position,
  )
}

/** Whether `fatherId` can arm his infection now (`INFECT`): at night, a living infect father who never did. */
export function canInfect(game: Game | null | undefined, fatherId: string | null | undefined, roles?: GameRole[] | null): boolean {
  const father = findPlayer(game, fatherId)
  return Boolean(
    game?.status === 'RUNNING' &&
      game.phase === 'NIGHT' &&
      father?.alive &&
      hasAbility(father, INFECT, roles) &&
      mySecrets(game, fatherId).infection == null,
  )
}

/** Whether `playerId` can write to the other lover now: a living lover of a couple that is not broken. */
export function canWriteToPartner(game: Game | null | undefined, playerId: string | null | undefined): boolean {
  const couple = mySecrets(game, playerId).couple
  return Boolean(game?.status === 'RUNNING' && findPlayer(game, playerId)?.alive && couple?.partnerId && !couple.broken)
}

/** The lovers the viewer knows (their partner, or those the cupid paired), the viewer included. */
export function knownLovers(game: Game | null | undefined, viewerId: string | null | undefined): string[] {
  const secrets = mySecrets(game, viewerId)
  return secrets.couple?.lovers ?? secrets.pairing?.lovers ?? []
}

/**
 * Whether `voterId` can vote for `target` now: by day, a living player whose role votes (and who did
 * not lose the vote), for another living player (wherever they are). Voting again replaces the vote; voting for
 * the same player again is useless.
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
      hasAbility(voter, VOTE, roles) &&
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
    const spared = game?.log?.some(
      (entry) => entry.type === 'IDIOT_REVEALED' && entry.playerId === result.eliminatedId && entry.day === result.day,
    )
    if (spared) {
      return `${name} a été désigné par le village (${count} voix), mais c'est l'idiot du village : il est épargné.`
    }
    return `${name} a été éliminé par le village (${count} voix).`
  }
  return Object.keys(result.votes).length ? "Égalité : personne n'est éliminé." : "Personne n'a voté : personne n'est éliminé."
}

/**
 * When a dead player died ("Nuit 1", from the log of the game), and how only for the vote ("Jour 1, éliminé par
 * le village"): the other causes are not told. `null` without details.
 */
export function deathLabel(game: Game | null | undefined, player: Player): string | null {
  // The last death: a player brought back to life by the witch may die again.
  const death = [...(game?.log ?? [])].reverse().find((entry) => entry.type === 'PLAYER_DIED' && entry.playerId === player.id)
  const moment = death ? phaseLabel(death.phase, death.day) : null
  const cause =
    player.deathCause === 'VOTE' ? 'éliminé par le village'
    : player.deathCause === 'ASSASSIN' ? 'assassiné'
    : player.deathCause === 'HUNTER' ? 'abattu par le chasseur'
    : player.deathCause === 'LOVE' ? 'mort de chagrin'
    : null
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
 * The dead see every place, the spectators none.
 */
export function seesPlace(game: Game | null | undefined, viewerId: string | null | undefined, place: string): boolean {
  if (seesEverything(game, viewerId)) return true
  const me = findPlayer(game, viewerId)
  return Boolean(me?.alive && me.position === place)
}

/**
 * Whether the viewer watches the whole map: once the game is over, or a dead player whose corpse is gone
 * (while it lies on the map, they may yet be brought back to life: they see nothing, see `awaitsBurial`). A spectator
 * only knows what is public.
 */
export function seesEverything(game: Game | null | undefined, viewerId: string | null | undefined): boolean {
  if (!game || game.status !== 'RUNNING') return true
  const me = findPlayer(game, viewerId)
  return Boolean(me && !me.alive && !corpseOf(game, me.id))
}

/** Whether the viewer is dead and their corpse still lies on the map: until it is gone, they see nothing. */
export function awaitsBurial(game: Game | null | undefined, viewerId: string | null | undefined): boolean {
  const me = findPlayer(game, viewerId)
  return Boolean(game?.status === 'RUNNING' && me && !me.alive && corpseOf(game, me.id))
}

/**
 * The players the viewer saw leave their place, while it is still worth showing where they went: until they may move
 * again, and not once the viewer sees where they are (or knows they died).
 */
export function recentDepartures(game: Game | null | undefined, now: number): Departure[] {
  if (game?.status !== 'RUNNING') return []
  return (game.departures ?? []).filter((departure) => {
    const showable = Date.parse(departure.until) > now
    const player = findPlayer(game, departure.playerId)
    return showable && Boolean(player && isHidden(player))
  })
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
  if ((node && here >= capacityOf(game, node)) || game.fullPlaces?.includes(place)) return { ok: false, reason: 'Ce lieu est plein.' }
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
      hasAbility(marker, MARK, roles) &&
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
  /** How many werewolves marked the player (who marked whom is not shown). */
  count: number
  /** Whether one of the marks is the viewer's. */
  mine: boolean
}

/** The marked players, most marked first (then by name), with how many marks each. */
export function markCounts(
  game: Game | null | undefined,
  marks: MarksByTarget | null | undefined,
  viewerId?: string | null,
): MarkCount[] {
  return Object.entries(marks ?? {})
    .filter(([, by]) => by.length > 0)
    .map(([id, by]) => ({ id, name: findPlayer(game, id)?.name ?? id, count: by.length, mine: Boolean(viewerId && by.includes(viewerId)) }))
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name))
}

/** "2 marques (dont la tienne)": how many werewolves marked the player tonight, not who; `null` without marks. */
export function describeMarks(marks: MarksByTarget | null | undefined, playerId: string, viewerId?: string | null): string | null {
  const by = marks?.[playerId] ?? []
  if (!by.length) return null
  const mine = Boolean(viewerId && by.includes(viewerId))
  return `${by.length} marque${by.length > 1 ? 's' : ''}${mine ? (by.length > 1 ? ' (dont la tienne)' : ' (la tienne)') : ''}`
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
