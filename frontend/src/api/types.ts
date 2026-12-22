// Shapes of the backend REST API answers (see backend/README.md).

export interface User {
  id: string
  username: string
  displayName: string
  avatarUrl: string | null
}

export interface AuthOptions {
  discord: boolean
  devLogin: boolean
}

export interface MapSummary {
  name: string
  description: string
  playerCounts: number[]
}

export interface MapNode {
  name: string
  capacity: number
}

export interface GameMap extends MapSummary {
  nodes: MapNode[]
  /** Undirected links, each one a pair of place names. */
  edges: [string, string][]
  /** Starting places per supported player count. */
  spawns?: Record<string, string[]>
}

/** Number of players per role name (`villager`, `werewolf`…). */
export type Roles = Record<string, number>

export interface Ability {
  /** e.g. `MARK`. */
  name: string
  description: string
  /** Usage limit as described by the core, e.g. `1 per phase`; `passive` for a passive ability. */
  limit: string
  /** Applied by the game on its own (e.g. `NIGHT_SPEED`): it cannot be used. */
  passive?: boolean
}

/** A role of the core (`GET /api/roles`). */
export interface GameRole {
  /** Lowercase, e.g. `werewolf`. */
  name: string
  /** Team the role starts in, uppercase, e.g. `WEREWOLF`. */
  baseTeam: string
  /** How many times a player of this role may move per day and per night at the start (2 today). */
  defaultSpeed?: number | null
  abilities: Ability[]
}

export interface LobbySettings {
  map: string
  /** `null`: automatic composition. */
  roles: Roles | null
  /** Length of a day and of a night; `null`: the server's default. */
  phaseDurationSeconds: number | null
  /** Whether the players see the roles still in play during the game; `null` or omitted: visible. */
  compositionVisible?: boolean | null
}

export type LobbyStatus = 'WAITING' | 'STARTING' | 'STARTED' | 'CLOSED'

export interface LobbyMember {
  id: string
  name: string
  avatarUrl?: string | null
}

export interface Lobby {
  id: string
  status: LobbyStatus
  hostId: string
  map: string
  /** Composition of the game: chosen by the host, or automatic; `null` when the host hid it from the others. */
  roles: Roles | null
  customRoles: boolean
  /** Length of a day and of a night. */
  phaseDurationSeconds: number
  /** Whether the players will see the roles still in play during the game. */
  compositionVisible: boolean
  members: LobbyMember[]
  /** What prevents the start, empty when the lobby is ready. */
  problems: string[]
  gameId: string | null
  createdAt: string
}

export type GameStatus = 'RUNNING' | 'ENDED' | 'INTERRUPTED'

export type Phase = 'DAY' | 'NIGHT'

export interface Player {
  id: string
  name: string
  avatarUrl?: string | null
  /** `null` while hidden from the viewer. */
  role: string | null
  /** `null` while hidden from the viewer. */
  team: string | null
  alive: boolean
  /**
   * Place of the player; `null` once dead, or while the game runs if the player is not on the
   * viewer's place (a player only sees the players on their own place).
   */
  position: string | null
  /** Who killed the player: only shown to the killer while the game runs; `null` for an admin kill, the werewolves or a vote. */
  killedBy?: string | null
  /** Why the player died; `null` while alive. */
  deathCause?: DeathCause | null
  /** Whether the player voted during the current day (seen by everybody). */
  voted?: boolean
  /** Against whom the player voted today: only shown to the voter while the game runs. */
  votedFor?: string | null
  /**
   * How many times the player may move during the current phase (+1 at night for a werewolf): only shown to the
   * player while the game runs; `null` when hidden or unknown.
   */
  speed?: number | null
  /** Moves the player has left this phase; `null` like `speed`. */
  movesLeft?: number | null
  /** When the 20 s wait after the last move ends (ISO date, may be past); `null` if never moved, or hidden. */
  nextMoveAt?: string | null
  /** The role of this living player was announced to everybody (the village idiot spared by the vote). */
  roleRevealed?: boolean
  /** Abilities of their role the player can no longer use (`VOTE` for the revealed idiot). Public. */
  lostAbilities?: string[]
}

/** A role seen by a seer (`SEE`). */
export interface RoleSight {
  day: number
  playerId: string
  role: string
}

/** A protection of the bodyguard (`PROTECT`): it holds until the end of the night of its day. */
export interface Protection {
  day: number
  playerId: string
}

/** The places where exactly one living player stood when Warwick asked (`SPOT_LONERS`). */
export interface Loners {
  /** ISO date. */
  at: string
  /** Number of the night it was asked. */
  day: number
  places: string[]
}

/** A use of an ability on a player: the day (or the night, numbered like its day) and the target. */
export interface AbilityUse {
  day: number
  playerId: string
}

/** What a player learnt with their abilities, only shown to them while the game runs. */
export interface PlayerSecrets {
  seenRoles: RoleSight[]
  protections: Protection[]
  /** Last answer during the current night; `null` if not asked since nightfall. */
  loners: Loners | null
  /** The players the assassin killed (`ASSASSINATE`); `day` is the night. */
  kills?: AbilityUse[]
  /** The players the witch brought back to life (`RESURRECT`). */
  revivals?: AbilityUse[]
}

/** A corpse on the map, not reported yet: the werewolves' victim leaves one where they died, for one day. */
export interface Corpse {
  playerId: string
  place: string
}

/**
 * `WEREWOLVES`: the most marked player, killed at the end of the night. `LEFT`: the player joined another lobby
 * while alive in the game; their role is then announced to everybody.
 */
export type DeathCause = 'ADMIN' | 'WEREWOLVES' | 'VOTE' | 'ASSASSIN' | 'LEFT'

export type GameLogType =
  | 'GAME_STARTED'
  | 'PHASE_CHANGED'
  | 'PLAYER_DIED'
  | 'VOTE_STARTED'
  | 'VOTE_RESULT'
  | 'ROLE_ANNOUNCED'
  | 'IDIOT_REVEALED'
  | 'PLAYER_REVIVED'
  | 'GAME_ENDED'
  | 'GAME_INTERRUPTED'

/**
 * An announcement of the narrator, the same for every player. The fields that do not apply to its type are
 * absent (see backend/README.md, "Log").
 */
export interface GameLogEntry {
  /** When the backend learnt it (ISO date). */
  at: string
  type: GameLogType
  /** Phase and day of that moment (the new phase, for `PHASE_CHANGED`). */
  phase: Phase
  day: number
  /**
   * `PLAYER_DIED`: who died; `VOTE_RESULT`: the eliminated player (absent on a tie or without votes);
   * `IDIOT_REVEALED`: the village idiot spared by the vote.
   */
  playerId?: string
  /** `PLAYER_DIED`. */
  cause?: DeathCause
  /**
   * `PLAYER_DIED`, `IDIOT_REVEALED`: the announced role and team. `ROLE_ANNOUNCED`: the role seen by a chatty seer
   * (never whose). `GAME_ENDED`: `team` is the winning team.
   */
  role?: string
  team?: string
  /** `VOTE_RESULT`: number of votes against each player who got some. */
  votes?: Record<string, number>
  /** `GAME_ENDED`: the winners (a single one when `team` is `SOLO`). */
  players?: string[]
  /** `GAME_INTERRUPTED`. */
  reason?: string
  /** `PLAYER_DIED`: who reported the corpse, which announced the death. */
  reporterId?: string
  /**
   * A secret entry, only told to some players: a death by the werewolves (the victim and the pack) or the assassin
   * (the victim and the assassin), without the role; a resurrection (the witch and the revived player).
   */
  secret?: boolean
}

/** The marks of the werewolves during the current night (`GET /api/games/{id}/marks`, werewolves only). */
export interface Marks {
  gameId: string
  /** `DAY` (no marks) or `NIGHT`. */
  phase: Phase
  day: number
  /** The werewolves who marked each player (player id → werewolf ids), only marked players. */
  marks: Record<string, string[]>
}

/** The vote of a day, revealed when the day ends. */
export interface VoteResult {
  day: number
  /** Number of votes against each player who got at least one. */
  votes: Record<string, number>
  /** The only most voted player, eliminated; `null` on a tie or without votes. */
  eliminatedId: string | null
}

export interface Game {
  id: string
  status: GameStatus
  map: string
  /** The game starts by day 1, then day and night alternate. */
  phase: Phase
  day: number
  phaseDurationSeconds: number
  /** End of the current phase (ISO date) while the game runs. */
  phaseEndsAt?: string | null
  players: Player[]
  /** The vote of each day that ended, oldest first. */
  voteResults?: VoteResult[]
  /** Whether the players see the roles still in play while the game runs (a setting of the lobby). */
  compositionVisible?: boolean
  /** Number of living players of each role; `null` while the game runs if the composition is hidden. */
  rolesInPlay?: Roles | null
  winningTeam?: string | null
  winners?: string[] | null
  interruptionReason?: string | null
  createdBy?: string | null
  createdAt?: string
  /** What the narrator announced to everybody, oldest first. */
  log?: GameLogEntry[]
  /** What each player learnt with their abilities; while the game runs, only the viewer's own entry. */
  secrets?: Record<string, PlayerSecrets>
  /** The corpses not reported yet; while the game runs, a living player only sees those of their place. */
  corpses?: Corpse[]
  /** The full places; while the game runs, a living player only learns it for the places next to theirs. */
  fullPlaces?: string[]
  /** Grows with every change: of two states of the game, the one with the higher revision is the latest. */
  revision?: number
}
