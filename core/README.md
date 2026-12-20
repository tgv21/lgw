# lgw-core — Game logic engine

Engine of Loup Garou World. The core is the **referee of every game**: it validates game
configurations, runs each game in its own thread, checks every external event against the rules
and reports the outcome (and the winners) to the backend.

- **Language**: Java 21, built with Maven
- **Communication**: TCP socket server; a single backend connects to it
- **No dependency** on `backend/` or `frontend/` (only Jackson for JSON)

## Build, test, run

```bash
mvn test                          # unit + integration tests
mvn package                       # builds target/lgw-core.jar (self-contained)
java -jar target/lgw-core.jar 9000   # listens for the backend on port 9000
```

The only argument is the port to listen on (1–65535). Exit code `2` on invalid arguments,
`1` if the port cannot be opened.

### Docker

```bash
docker build -t lgw-core .
docker run -p 9000:9000 lgw-core          # port: CORE_SOCKET_PORT (default 9000)
```

The image builds the jar itself (Maven stage), then runs it on a JRE as a non-root user. It is healthy
once the socket listens (checked in `/proc/net/tcp`, without connecting: the core accepts a single
backend). The whole project runs with `docker compose up` from the repository root.

## Architecture

```
com.lgw.core
├── CoreApplication      # entry point: wires the components, starts the server
├── ServerArguments      # command-line parsing (port)
├── domain/              # value objects: PlayerId, GameId, Team, Player
├── config/              # GameConfiguration + ConfigurationValidator (legality rules)
├── map/                 # map sets: pure data + rules, no threads, no I/O
│   ├── MapGraph         # undirected, unweighted, connected graph of places (MapNode + capacity)
│   ├── MapDefinition    # a map set: graph + spawn points per player count
│   ├── MapCatalog       # every map set, by name
│   ├── MapState         # where each living player stands in a running game (capacities enforced)
│   ├── SpawnAssigner    # random placement on the spawn points
│   └── loader/          # JSON map files bundled in src/main/resources/maps
├── game/                # pure rules, no threads, no I/O
│   ├── Game             # state of a game, applies events, detects the end
│   ├── GameFactory      # validated configuration -> game (teams + spawns + map)
│   ├── TeamAssigner     # random team distribution following the composition
│   ├── MovementRules    # movement constants (5 s cooldown)
│   ├── GameStart        # teams and starting places
│   ├── GameResult       # winning team + winners
│   └── event/           # GameEvent (sealed: kill, move), EventOutcome, GameUpdate
├── session/             # concurrency
│   ├── GameSession      # one thread per game, event queue, end of thread at game end
│   ├── GameManager      # creates games, routes events, tracks running games
│   └── GameListener     # what happens in games (start, events, end)
├── protocol/            # wire messages (JSON records) + MessageCodec
├── application/         # bridge protocol <-> engine
│   ├── CommandHandler   # backend message -> GameManager call / map query (+ immediate replies)
│   ├── BackendNotifier  # GameListener -> outgoing messages
│   └── MapViews         # map sets -> MAP_LIST / MAP_DETAILS
└── network/             # sockets
    ├── CoreServer       # accepts ONE backend at a time
    ├── BackendConnection# reads/writes newline-delimited JSON
    └── BackendLink      # routes notifications to the connected backend
```

Dependencies only point inward: `network → application → session → game → config/map/domain`.
`game`, `map` and `config` know nothing about threads, sockets or JSON (except `map.loader`, which
reads the map files).

### Game lifecycle

1. The backend may first ask which map sets exist (`LIST_MAPS`, `GET_MAP`).
2. The backend sends `CREATE_GAME` with the map, the players and the team composition.
3. `ConfigurationValidator` checks it; if illegal → `GAME_REJECTED`, nothing is started.
4. `GameFactory` gives a team to each player and places them on the spawn points of the map;
   a `GameSession` thread named `game-<id>` starts and reports `GAME_CREATED` with the teams and
   the starting places.
5. Events (`KILL_PLAYER`, `MOVE_PLAYER`) are queued and applied one by one by the game thread. The
   game, as referee, accepts them (`PLAYER_KILLED`, `PLAYER_MOVED`) or rejects them
   (`EVENT_REJECTED`).
6. As soon as a single team has living players, the game is over: `GAME_ENDED` with the
   winners (every player of that team, dead or alive), then the thread ends and the game is
   forgotten (its id can be reused).

### Configuration rules

- a game id, not already used by a running game;
- at least one player, no missing nor duplicate id;
- every team count is strictly positive, at least 2 different teams;
- the composition accounts for exactly the number of players;
- the map set exists and has spawn points for this number of players.

### Event rules

- `KILL_PLAYER` is rejected if the game is unknown/over, the target is unknown, or already dead.
  A dead player leaves the map (their place is freed).
- `MOVE_PLAYER` is rejected if the game is unknown/over, the player is unknown or dead, the
  destination is unknown, not adjacent to the current place (staying is not a move), full, or if
  the player moved less than **5 s** ago (`MovementRules.MOVE_COOLDOWN`). The first move of a
  player needs no wait; a rejected move does not start the cooldown.

## Map sets

Bundled in `src/main/resources/maps/`, listed in `index.txt`, loaded at startup (the core refuses
to start, exit code `1`, if one is invalid). Currently: `hamlet` (2–4 players) and `village`
(2–8 players).

```json
{
  "name": "village",
  "description": "free text",
  "nodes": [ {"name": "square", "capacity": 6}, {"name": "church", "capacity": 3} ],
  "edges": [ ["square", "church"] ],
  "spawns": { "2": ["square", "church"] }
}
```

- the graph is undirected, unweighted and must be connected; node names are unique, capacities
  strictly positive; no loop, no duplicate edge;
- for each supported player count `n`, `spawns` lists exactly `n` places (one per player, a place
  may repeat within its capacity). Players are placed on them randomly at game start.

## Socket protocol

> Draft of `docs/protocol-core.md` — to be moved there by an `infra` change.

TCP, UTF-8, **one JSON object per line** (`\n`-terminated). Every message has a `type` field.
Unknown fields are ignored. Only one backend may be connected: any other connection receives an
`ERROR` and is closed. Games keep running if the backend disconnects (messages emitted meanwhile
are dropped).

### Backend → core

| type          | fields                                                        |
|---------------|---------------------------------------------------------------|
| `CREATE_GAME` | `gameId`, `map`, `players` (string[]), `teams` (team name → count) |
| `KILL_PLAYER` | `gameId`, `target`                                            |
| `MOVE_PLAYER` | `gameId`, `playerId`, `destination`                           |
| `LIST_MAPS`   | —                                                             |
| `GET_MAP`     | `map`                                                         |

```json
{"type":"LIST_MAPS"}
{"type":"GET_MAP","map":"village"}
{"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3","p4","p5"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
{"type":"MOVE_PLAYER","gameId":"g1","playerId":"p1","destination":"square"}
{"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
```

Team names: `VILLAGER`, `WEREWOLF`.

### Core → backend

| type             | fields                                              | when                                   |
|------------------|-----------------------------------------------------|----------------------------------------|
| `GAME_CREATED`   | `gameId`, `map`, `assignments` (player id → team name), `positions` (player id → place) | game thread started |
| `GAME_REJECTED`  | `gameId`, `reason`                                  | illegal configuration                  |
| `PLAYER_KILLED`  | `gameId`, `playerId`                                | kill accepted                          |
| `PLAYER_MOVED`   | `gameId`, `playerId`, `from`, `to`                  | move accepted                          |
| `EVENT_REJECTED` | `gameId`, `eventType`, `reason`                     | event refused (state unchanged)        |
| `GAME_ENDED`     | `gameId`, `winningTeam`, `winners` (string[])       | one team left, thread destroyed        |
| `ERROR`          | `reason`                                            | malformed message / connection refused |
| `CORE_SHUTDOWN`  | `reason`, `interruptedGames` (string[])             | core stopping: last message, then EOF  |
| `MAP_LIST`       | `maps` (`name`, `description`, `playerCounts`)[]    | answer to `LIST_MAPS`                  |
| `MAP_DETAILS`    | `name`, `description`, `nodes` (`name`, `capacity`)[], `edges` (place pairs), `spawns` (player count → places) | answer to `GET_MAP` |
| `MAP_NOT_FOUND`  | `map`, `reason`                                     | `GET_MAP` on an unknown map            |

Messages of a given game are always sent in order (`GAME_CREATED` first, `GAME_ENDED` last);
messages of different games may interleave.

### Core shutdown

On SIGTERM / SIGINT (Ctrl+C) the shutdown hook:
1. refuses new games (`GAME_REJECTED` with `core is shutting down`);
2. stops every running game without a winner (pending events → `EVENT_REJECTED`); a game whose
   final event was already queued still ends normally (`GAME_ENDED`);
3. sends `CORE_SHUTDOWN` listing the interrupted games, then closes the connection.

The backend can thus tell a clean shutdown (`CORE_SHUTDOWN` then end of stream) from a crash
(end of stream alone, e.g. SIGKILL, which skips shutdown hooks).

```json
{"type":"CORE_SHUTDOWN","reason":"core is shutting down","interruptedGames":["g1","g2"]}
```

## Tests

- **Unit**: one test class per production class (`domain`, `config`, `map`, `game`, `session`,
  `protocol`, `application`, `network`); `BundledMapsTest` checks the shipped map sets. Time is
  controlled with `MutableClock` (movement cooldown).
- **Integration**: `CoreServerIntegrationTest` (real sockets + real engine) and
  `CoreApplicationIntegrationTest` (fully wired application, concurrent games, `main` launched
  in a separate JVM).
- Helpers in `src/test/java/com/lgw/core/testsupport` (fake backend client, recording listener).
- **Logs of the test runs go to `<tmp>/lgw-core-tests.log`** (overwritten at each run), not to the
  console: `TestLoggingConfiguration` (a JUnit `LauncherSessionListener` registered in
  `META-INF/services`) loads `src/test/resources/logging-test.properties` before any test.
  The output of the JVMs started by the tests goes to a `@TempDir` file as well.
