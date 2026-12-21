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

export type Teams = Record<string, number>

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
  teams: Teams
  customTeams: boolean
  members: LobbyMember[]
  /** What prevents the start, empty when the lobby is ready. */
  problems: string[]
  gameId: string | null
  createdAt: string
}

export type GameStatus = 'RUNNING' | 'ENDED' | 'INTERRUPTED'

export interface Player {
  id: string
  name: string
  avatarUrl?: string | null
  /** `null` while hidden from the viewer. */
  team: string | null
  alive: boolean
  /**
   * Place of the player; `null` once dead, or while the game runs if the player is not on the
   * viewer's place (a player only sees the players on their own place).
   */
  position: string | null
}

export interface Game {
  id: string
  status: GameStatus
  map: string
  players: Player[]
  winningTeam?: string | null
  winners?: string[] | null
  interruptionReason?: string | null
  createdBy?: string | null
  createdAt?: string
}
