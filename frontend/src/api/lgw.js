// Endpoints of the backend REST API (see backend/README.md).

import { http } from './client.js'

const id = (value) => encodeURIComponent(value)

export const api = {
  // Account
  authOptions: () => http.get('/api/auth/options'),
  me: () => http.get('/api/me'),
  logout: () => http.post('/api/logout'),

  // Maps
  maps: () => http.get('/api/maps'),
  map: (name) => http.get(`/api/maps/${id(name)}`),

  // Lobbies
  lobbies: () => http.get('/api/lobbies'),
  lobby: (lobbyId) => http.get(`/api/lobbies/${id(lobbyId)}`),
  createLobby: (map, teams = null) => http.post('/api/lobbies', { map, teams }),
  joinLobby: (lobbyId) => http.post(`/api/lobbies/${id(lobbyId)}/join`),
  leaveLobby: (lobbyId) => http.post(`/api/lobbies/${id(lobbyId)}/leave`),
  updateLobby: (lobbyId, map, teams) => http.put(`/api/lobbies/${id(lobbyId)}/settings`, { map, teams }),
  startLobby: (lobbyId) => http.post(`/api/lobbies/${id(lobbyId)}/start`),

  // Games
  game: (gameId) => http.get(`/api/games/${id(gameId)}`),
  gameMap: (gameId) => http.get(`/api/games/${id(gameId)}/map`),
  move: (gameId, destination) => http.post(`/api/games/${id(gameId)}/moves`, { destination }),
  kill: (gameId, target) => http.post(`/api/games/${id(gameId)}/kills`, { target }),
}
