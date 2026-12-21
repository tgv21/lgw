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
  /** Usage limit as described by the core, e.g. `1 per phase`. */
  limit: string
}

/** A role of the core (`GET /api/roles`). */
export interface GameRole {
  /** Lowercase, e.g. `werewolf`. */
  name: string
  /** Team the role starts in, uppercase, e.g. `WEREWOLF`. */
  baseTeam: string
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
}

/** `WEREWOLVES`: the most marked player, killed at the end of the night. */
export type DeathCause = 'ADMIN' | 'WEREWOLVES' | 'VOTE'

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
}
