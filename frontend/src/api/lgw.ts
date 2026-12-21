// Endpoints of the backend REST API (see backend/README.md).

import { http } from './client'
import type { AuthOptions, Game, GameMap, Lobby, MapSummary, Teams, User } from './types'

const id = (value: string) => encodeURIComponent(value)

export const api = {
  // Account
  authOptions: () => http.get<AuthOptions>('/api/auth/options'),
  me: () => http.get<User>('/api/me'),
  logout: () => http.post<null>('/api/logout'),

  // Maps
  maps: () => http.get<MapSummary[]>('/api/maps'),
  map: (name: string) => http.get<GameMap>(`/api/maps/${id(name)}`),

  // Lobbies
  lobbies: () => http.get<Lobby[]>('/api/lobbies'),
  lobby: (lobbyId: string) => http.get<Lobby>(`/api/lobbies/${id(lobbyId)}`),
  createLobby: (map: string, teams: Teams | null = null) => http.post<Lobby>('/api/lobbies', { map, teams }),
  joinLobby: (lobbyId: string) => http.post<Lobby>(`/api/lobbies/${id(lobbyId)}/join`),
  leaveLobby: (lobbyId: string) => http.post<Lobby | null>(`/api/lobbies/${id(lobbyId)}/leave`),
  updateLobby: (lobbyId: string, map: string, teams: Teams | null) =>
    http.put<Lobby>(`/api/lobbies/${id(lobbyId)}/settings`, { map, teams }),
  startLobby: (lobbyId: string) => http.post<Lobby>(`/api/lobbies/${id(lobbyId)}/start`),

  // Games
  game: (gameId: string) => http.get<Game>(`/api/games/${id(gameId)}`),
  gameMap: (gameId: string) => http.get<GameMap>(`/api/games/${id(gameId)}/map`),
  move: (gameId: string, destination: string) => http.post<Game>(`/api/games/${id(gameId)}/moves`, { destination }),
  kill: (gameId: string, target: string) => http.post<Game>(`/api/games/${id(gameId)}/kills`, { target }),
}
