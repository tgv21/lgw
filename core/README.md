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

## Architecture

```
com.lgw.core
├── CoreApplication      # entry point: wires the components, starts the server
├── ServerArguments      # command-line parsing (port)
├── domain/              # value objects: PlayerId, GameId, Team, Player
├── config/              # GameConfiguration + ConfigurationValidator (legality rules)
├── game/                # pure rules, no threads, no I/O
│   ├── Game             # state of a game, applies events, detects the end
│   ├── TeamAssigner     # random team distribution following the composition
│   ├── GameResult       # winning team + winners
│   └── event/           # GameEvent (sealed), KillPlayerEvent, EventOutcome
├── session/             # concurrency
│   ├── GameSession      # one thread per game, event queue, end of thread at game end
│   ├── GameManager      # creates games, routes events, tracks running games
│   └── GameListener     # what happens in games (start, events, end)
├── protocol/            # wire messages (JSON records) + MessageCodec
├── application/         # bridge protocol <-> engine
│   ├── CommandHandler   # backend message -> GameManager call (+ immediate rejection)
│   └── BackendNotifier  # GameListener -> outgoing messages
└── network/             # sockets
    ├── CoreServer       # accepts ONE backend at a time
    ├── BackendConnection# reads/writes newline-delimited JSON
    └── BackendLink      # routes notifications to the connected backend
```

Dependencies only point inward: `network → application → session → game → config/domain`.
`game` and `config` know nothing about threads, sockets or JSON.

### Game lifecycle

1. The backend sends `CREATE_GAME` with the players and the team composition.
2. `ConfigurationValidator` checks it; if illegal → `GAME_REJECTED`, nothing is started.
3. `TeamAssigner` gives a team to each player; a `GameSession` thread named `game-<id>` starts
   and reports `GAME_CREATED` with the assignments.
4. Events (`KILL_PLAYER`) are queued and applied one by one by the game thread. The game, as
   referee, accepts them (`PLAYER_KILLED`) or rejects them (`EVENT_REJECTED`).
5. As soon as a single team has living players, the game is over: `GAME_ENDED` with the
   winners (every player of that team, dead or alive), then the thread ends and the game is
   forgotten (its id can be reused).

### Configuration rules

- a game id, not already used by a running game;
- at least one player, no missing nor duplicate id;
- every team count is strictly positive, at least 2 different teams;
- the composition accounts for exactly the number of players.

### Event rules (minimal)

`KILL_PLAYER` is rejected if the game is unknown/over, the target is unknown, or already dead.

## Socket protocol

> Draft of `docs/protocol-core.md` — to be moved there by an `infra` change.

TCP, UTF-8, **one JSON object per line** (`\n`-terminated). Every message has a `type` field.
Unknown fields are ignored. Only one backend may be connected: any other connection receives an
`ERROR` and is closed. Games keep running if the backend disconnects (messages emitted meanwhile
are dropped).

### Backend → core

| type          | fields                                                        |
|---------------|---------------------------------------------------------------|
| `CREATE_GAME` | `gameId`, `players` (string[]), `teams` (team name → count)   |
| `KILL_PLAYER` | `gameId`, `target`                                            |

```json
{"type":"CREATE_GAME","gameId":"g1","players":["p1","p2","p3","p4","p5"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
{"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
```

Team names: `VILLAGER`, `WEREWOLF`.

### Core → backend

| type             | fields                                              | when                                   |
|------------------|-----------------------------------------------------|----------------------------------------|
| `GAME_CREATED`   | `gameId`, `assignments` (player id → team name)     | game thread started                    |
| `GAME_REJECTED`  | `gameId`, `reason`                                  | illegal configuration                  |
| `PLAYER_KILLED`  | `gameId`, `playerId`                                | kill accepted                          |
| `EVENT_REJECTED` | `gameId`, `eventType`, `reason`                     | event refused (state unchanged)        |
| `GAME_ENDED`     | `gameId`, `winningTeam`, `winners` (string[])       | one team left, thread destroyed        |
| `ERROR`          | `reason`                                            | malformed message / connection refused |
| `CORE_SHUTDOWN`  | `reason`, `interruptedGames` (string[])             | core stopping: last message, then EOF  |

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

- **Unit**: one test class per production class (`domain`, `config`, `game`, `session`,
  `protocol`, `application`, `network`).
- **Integration**: `CoreServerIntegrationTest` (real sockets + real engine) and
  `CoreApplicationIntegrationTest` (fully wired application, concurrent games, `main` launched
  in a separate JVM).
- Helpers in `src/test/java/com/lgw/core/testsupport` (fake backend client, recording listener).
- **Logs of the test runs go to `<tmp>/lgw-core-tests.log`** (overwritten at each run), not to the
  console: `TestLoggingConfiguration` (a JUnit `LauncherSessionListener` registered in
  `META-INF/services`) loads `src/test/resources/logging-test.properties` before any test.
  The output of the JVMs started by the tests goes to a `@TempDir` file as well.
