// Endpoints of the backend REST API (see backend/README.md).

import { http } from './client'
import type { AuthOptions, Game, GameMap, GameRole, Lobby, LobbySettings, MapSummary, Marks, Roles, User } from './types'

const id = (value: string) => encodeURIComponent(value)

export const api = {
  // Account
  authOptions: () => http.get<AuthOptions>('/api/auth/options'),
  me: () => http.get<User>('/api/me'),
  logout: () => http.post<null>('/api/logout'),

  // Maps and roles
  maps: () => http.get<MapSummary[]>('/api/maps'),
  map: (name: string) => http.get<GameMap>(`/api/maps/${id(name)}`),
  roles: () => http.get<GameRole[]>('/api/roles'),

  // Lobbies
  lobbies: () => http.get<Lobby[]>('/api/lobbies'),
  /** Server-Sent Events of the open lobbies (see useLive). */
  lobbiesEvents: () => '/api/lobbies/events',
  lobby: (lobbyId: string) => http.get<Lobby>(`/api/lobbies/${id(lobbyId)}`),
  /** Server-Sent Events of a lobby (see useLive). */
  lobbyEvents: (lobbyId: string) => `/api/lobbies/${id(lobbyId)}/events`,
  createLobby: (map: string, roles: Roles | null = null) => http.post<Lobby>('/api/lobbies', { map, roles }),
  joinLobby: (lobbyId: string) => http.post<Lobby>(`/api/lobbies/${id(lobbyId)}/join`),
  leaveLobby: (lobbyId: string) => http.post<Lobby | null>(`/api/lobbies/${id(lobbyId)}/leave`),
  /** The host hands the lobby over to another member. */
  transferHost: (lobbyId: string, memberId: string) =>
    http.post<Lobby>(`/api/lobbies/${id(lobbyId)}/host`, { memberId }),
  updateLobby: (lobbyId: string, settings: LobbySettings) =>
    http.put<Lobby>(`/api/lobbies/${id(lobbyId)}/settings`, settings),
  startLobby: (lobbyId: string) => http.post<Lobby>(`/api/lobbies/${id(lobbyId)}/start`),

  // Games (killing is an ability: the kills endpoint is for administrators)
  game: (gameId: string) => http.get<Game>(`/api/games/${id(gameId)}`),
  /** Server-Sent Events of a game, as the player sees it (see useLive). */
  gameEvents: (gameId: string) => `/api/games/${id(gameId)}/events`,
  /** Once the game is over: the lobby where its players gather again, created with the same settings or joined. */
  rematch: (gameId: string) => http.post<Lobby>(`/api/games/${id(gameId)}/rematch`),
  gameMap: (gameId: string) => http.get<GameMap>(`/api/games/${id(gameId)}/map`),
  move: (gameId: string, destination: string) => http.post<Game>(`/api/games/${id(gameId)}/moves`, { destination }),
  /** `extra`: the second lover for `PAIR`, the role named for `GUESS`, the place for `TELEPORT`. */
  useAbility: (gameId: string, ability: string, target: string | null = null, extra: { secondTarget?: string; role?: string; place?: string } = {}) =>
    http.post<Game>(`/api/games/${id(gameId)}/abilities`, { ability, target, ...extra }),
  /** A living lover writes to the other one (500 characters at most). */
  sendCoupleMessage: (gameId: string, text: string) => http.post<Game>(`/api/games/${id(gameId)}/couple-messages`, { text }),
  /** An anonymous vote to skip the rest of the phase (or its withdrawal): it takes every living player. */
  skipPhase: (gameId: string, skip: boolean) => http.post<Game>(`/api/games/${id(gameId)}/phase-skip`, { skip }),
  /** The mayor chooses which of the tied players is eliminated. */
  breakTie: (gameId: string, target: string) => http.post<Game>(`/api/games/${id(gameId)}/tie-break`, { target }),
  /** The dead mayor names the living player who takes their place. */
  nameSuccessor: (gameId: string, target: string) => http.post<Game>(`/api/games/${id(gameId)}/successor`, { target }),
  /** Reports the corpse of `corpse`, lying on the player's place: the death is announced to everybody. */
  report: (gameId: string, corpse: string) => http.post<Game>(`/api/games/${id(gameId)}/reports`, { corpse }),
  /** The marks of the current night: werewolves only (403 for the others). */
  marks: (gameId: string) => http.get<Marks>(`/api/games/${id(gameId)}/marks`),
}
