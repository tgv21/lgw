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
  /** Minimum time between two moves of a player, from 1 s to the length of a phase; `null`: the server's default. */
  moveCooldownSeconds?: number | null
  /** Whether the players see the roles still in play during the game; `null` or omitted: visible. */
  compositionVisible?: boolean | null
  /** Whether they see how many players each team has, even if the composition is hidden; `null` or omitted: no. */
  teamsVisible?: boolean | null
  /**
   * Number of players per team (`VILLAGER`, `WEREWOLF`, `SOLO`), to have the roles drawn at the start without anybody
   * knowing them, not even the host; `null` or omitted: not drawn.
   */
  randomTeams?: Record<string, number> | null
  /**
   * Whether a balanced composition is drawn at the start (`roles` and `randomTeams` are then ignored); `null` or
   * omitted: no. `compositionVisible` tells whether it is shown once the game runs.
   */
  balancedRoles?: boolean | null
  /** Whether two players drawn at random are lovers from the start, without a cupid; `null` or omitted: no. */
  randomCouple?: boolean | null
  /** Whether the seers of the game, if any, are chatty: what they see is announced to everybody; `null` or omitted: no. */
  chattySeer?: boolean | null
}

export type LobbyStatus = 'WAITING' | 'STARTING' | 'STARTED' | 'CLOSED'

export interface LobbyMember {
  id: string
  name: string
  avatarUrl?: string | null
}

export interface Lobby {
  /** Ids of the players in the voice channels of the game; `null`: unknown (no voice on this server). */
  inVoice?: string[] | null
  id: string
  status: LobbyStatus
  hostId: string
  map: string
  /** Composition of the game: chosen by the host, or automatic; `null` when the host hid it from the others, or when it is drawn. */
  roles: Roles | null
  customRoles: boolean
  /** Length of a day and of a night. */
  phaseDurationSeconds: number
  /** Minimum time between two moves of a player; omitted by an older backend: 20. */
  moveCooldownSeconds?: number
  /** Whether the players will see the roles still in play during the game. */
  compositionVisible: boolean
  /** Whether the players see how many of them each team has, even if the composition is hidden. */
  teamsVisible?: boolean
  /** Number of players per team (`VILLAGER`, `WEREWOLF`, `SOLO`); `null` unless `teamsVisible`. */
  teams?: Record<string, number> | null
  /** Whether the roles are drawn at the start, from `teams`: `roles` is then `null` for the host too. */
  randomRoles?: boolean
  /** Whether a balanced composition is drawn at the start: `roles` and `teams` are then `null` for the host too. */
  balancedRoles?: boolean
  /** Whether two players drawn at random are lovers from the start of the game. */
  randomCouple?: boolean
  /** Whether the seers of the game, if any, will be chatty seers. */
  chattySeer?: boolean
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
  /** When the wait after the last move ends (ISO date, may be past); `null` if never moved, or hidden. */
  nextMoveAt?: string | null
  /** The role of this living player was announced to everybody (the village idiot spared by the vote). */
  roleRevealed?: boolean
  /** Abilities of their role the player can no longer use (`VOTE` for the revealed idiot). Public. */
  lostAbilities?: string[]
  /** Abilities the player gained beyond their role (`MARK`, `NIGHT_SPEED` once infected): only shown to them. */
  gainedAbilities?: string[]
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

/** How many living players stood on each place when the little girl counted them (`COUNT_PLAYERS`), not who. */
export interface Headcount {
  /** ISO date. */
  at: string
  /** Number of the night it was asked. */
  day: number
  /** Place → number of living players, 0 included. */
  counts: Record<string, number>
}

/** A use of an ability on a player: the day (or the night, numbered like its day) and the target. */
export interface AbilityUse {
  day: number
  playerId: string
}

/** A use of an ability on a place. */
export interface PlaceUse {
  day: number
  place: string
}

/** How many werewolves marked the hunter during a night (`SENSE_MARKS`). */
export interface MarkSense {
  /** Number of the night. */
  day: number
  marks: number
}

/** An ability a dead player may still use (the hunter's `SHOOT`), and until when (ISO date, approximate). */
export interface DeathAbility {
  ability: string
  until: string | null
}

/** The couple a cupid formed (`PAIR`). */
export interface Pairing {
  day: number
  lovers: string[]
}

/** A message of the chat of a couple. */
export interface CoupleChatMessage {
  /** ISO date. */
  at: string
  playerId: string
  text: string
}

/** The couple of the viewer, as they know it. */
export interface CoupleSecrets {
  number: number
  /** The two lovers, who die together. */
  lovers: string[]
  /** The other lover, for a lover; `null` for a member who is not a lover (the cupid). */
  partnerId: string | null
  /** A lover died: the couple no longer wins, its other members are back in their team. */
  broken: boolean
  /** What the lovers wrote to each other, oldest first (lovers only). */
  messages: CoupleChatMessage[]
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
  /** Hunter: how many werewolves marked them, night after night. */
  sensedMarks?: MarkSense[]
  /** Dead hunter: the shot they may still take, and until when; `null` otherwise. */
  deathAbility?: DeathAbility | null
  /** Hunter: the players they shot once dead. */
  shots?: AbilityUse[]
  /** Kira: the roles they named (`day`: the night), right or wrong. */
  guesses?: RoleSight[]
  /** White werewolf: the players they chose to devour at dawn. */
  preys?: AbilityUse[]
  /** Infect father: the night he armed his infection; `null` if not yet. */
  infection?: number | null
  /** The night the werewolves infected the viewer; `null` if never. */
  infected?: number | null
  /** Cupid: the lovers they paired; `null` if not yet. */
  pairing?: Pairing | null
  /** The couple of the viewer (or the one they were in, once broken); `null` if none. */
  couple?: CoupleSecrets | null
  /** Trickster werewolf: the places they emptied (`TELEPORT`), without whom it moved nor where they landed. */
  teleports?: PlaceUse[]
  /** Little girl: the last count of the current night; `null` if not asked since nightfall. */
  headcount?: Headcount | null
}

/** A player who left the place of the viewer. */
export interface Departure {
  playerId: string
  from: string
  to: string
  /** End of the wait of that player after the move (ISO date): they may be elsewhere afterwards. */
  until: string
}

/** A corpse on the map, not reported yet: the werewolves' victim leaves one where they died, for one day. */
export interface Corpse {
  playerId: string
  place: string
  /** From when it may be reported (ISO date); the witch may bring the player back before that. */
  reportableAt?: string
}

/**
 * `WEREWOLVES`: the most marked player, killed at the end of the night. `LEFT`: the player joined another lobby
 * while alive in the game; their role is then announced to everybody.
 */
export type DeathCause = 'ADMIN' | 'WEREWOLVES' | 'VOTE' | 'ASSASSIN' | 'LOVE' | 'HUNTER' | 'KIRA' | 'WHITE_WEREWOLF' | 'LEFT'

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
  | 'BEAR_GROWLED'
  | 'INFECTION_ANNOUNCED'
  | 'PLAYER_INFECTED'
  | 'MARKS_SENSED'
  | 'DEATH_ABILITY'
  | 'COUPLE_FORMED'
  | 'COUPLE_JOINED'
  | 'COUPLE_LEFT'
  | 'TELEPORTED'
  | 'PLACES_ENLARGED'
  | 'MAYOR_ELECTED'
  | 'TIE_BREAK'
  | 'MAYOR_NAMED'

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
   * `IDIOT_REVEALED`: the village idiot spared by the vote. `MAYOR_ELECTED`: the mayor (absent without votes);
   * `TIE_BREAK`: the mayor who decides; `MAYOR_NAMED`: the new mayor.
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
  /** `VOTE_RESULT`, `MAYOR_ELECTED`: number of votes for each player who got some. */
  votes?: Record<string, number>
  /**
   * `GAME_ENDED`: the winners (a single one when `team` is `SOLO`). `TIE_BREAK`: the tied players; `MAYOR_NAMED`: the
   * previous mayor.
   */
  players?: string[]
  /** `GAME_INTERRUPTED`; `MAYOR_NAMED`: `RANDOM` when the new mayor was drawn at random. */
  reason?: string
  /** `PLAYER_DIED`: who reported the corpse, which announced the death. */
  reporterId?: string
  /** `BEAR_GROWLED`: the place of the bear tamer; like `playerId`, only told to the tamer while the game runs. `TELEPORTED`: where the player landed. */
  place?: string
  /** `BEAR_GROWLED`: the werewolves next to the tamer; `MARKS_SENSED`: the marks of the night; `PLACES_ENLARGED`: the seats gained since the start. */
  count?: number
  /** `DEATH_ABILITY`: the ability the dead player may still use (`SHOOT`). */
  ability?: string
  /** `PLAYER_DIED` announced with the role: the dead player had been infected. */
  infected?: boolean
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

/** The anonymous votes to skip the current phase: it ends at once when every living player voted. */
export interface PhaseSkip {
  /** Whether the viewer voted. */
  voted: boolean
}

/** The mayor, elected on the first day: they decide when a vote is tied, and name their successor once dead. */
export interface Mayor {
  /** Still the dead mayor until they have a successor. */
  playerId: string
  /** The tied players the mayor chooses from now; empty outside of a tie. */
  tied: string[]
  /**
   * Set when the viewer is the dead mayor, who may name their successor until then (ISO date); one is then drawn at
   * random.
   */
  successionEndsAt: string | null
}

export interface Game {
  id: string
  status: GameStatus
  map: string
  /** The game starts by day 1, then day and night alternate. */
  phase: Phase
  day: number
  phaseDurationSeconds: number
  /** Minimum time between two moves of a player; omitted by an older backend: 20. */
  moveCooldownSeconds?: number
  /** End of the current phase (ISO date) while the game runs. */
  phaseEndsAt?: string | null
  /** The votes to skip the phase; missing once the game is over, or with an older backend. */
  phaseSkip?: PhaseSkip | null
  /** `null` before the election, and when nobody voted; missing with an older backend. */
  mayor?: Mayor | null
  players: Player[]
  /** The vote of each day that ended, oldest first. */
  voteResults?: VoteResult[]
  /** Whether the players see the roles still in play while the game runs (a setting of the lobby). */
  compositionVisible?: boolean
  /** Number of living players of each role; `null` while the game runs if the composition is hidden. */
  rolesInPlay?: Roles | null
  /** Whether the players see `teamsInPlay` even if the composition is hidden (a setting of the lobby). */
  teamsVisible?: boolean
  /** Number of living players of each team, by the team of their role; `null` while hidden. */
  teamsInPlay?: Record<string, number> | null
  /** Seats every place gained since the start of the game, on top of the capacities of the map. */
  extraCapacity?: number
  /** When the backend sent this state (ISO date): its clock is the one of the other dates. */
  serverTime?: string | null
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
  /** Who the viewer saw leave their place, and where they went: not to be shown after `until`. */
  departures?: Departure[]
  /** Grows with every change: of two states of the game, the one with the higher revision is the latest. */
  revision?: number
  /** Ids of the players in the voice channels of the game; `null`: unknown (no voice on this server). */
  inVoice?: string[] | null
}
