# lgw-backend — API

Backend of Loup Garou World: accounts, games, persistence, and gateway between the frontend and the core.

- **Stack**: Java 25 / Spring Boot 4.2 / Maven
- **Authentication**: OAuth2 with Discord
- **To the frontend**: REST API
- **To the core**: TCP socket client, port given as program argument
- **Database**: PostgreSQL (if needed)

## Run

Requirements: JDK 25+ and Maven 3.9+ (or the wrapper: `./mvnw`, `.\mvnw.cmd` on Windows, which downloads Maven).

```bash
export DISCORD_CLIENT_ID=...       # from https://discord.com/developers/applications
export DISCORD_CLIENT_SECRET=...

mvn spring-boot:run -Dspring-boot.run.arguments=9000
# or
mvn package && java -jar target/lgw-backend-0.0.1-SNAPSHOT.jar 9000
```

**PowerShell**: quote every `-D...` argument, or PowerShell splits it at the first dot
(`Unknown lifecycle phase ".run.arguments=..."`):

```powershell
$env:DISCORD_CLIENT_ID = "..."; $env:DISCORD_CLIENT_SECRET = "..."
mvn spring-boot:run "-Dspring-boot.run.arguments=9000"
```

`9000` is the port of the core socket. It can also be given as `--lgw.core.port=9000`
or by the `LGW_CORE_PORT` environment variable. The backend starts even if the core is not up
yet: it keeps retrying in the background.

### Configuration

| Variable                | Default                 | Purpose                                   |
|-------------------------|-------------------------|-------------------------------------------|
| `DISCORD_CLIENT_ID`     | — (required)            | Discord OAuth2 application id             |
| `DISCORD_CLIENT_SECRET` | — (required)            | Discord OAuth2 application secret         |
| `BACKEND_PORT`          | `8080`                  | HTTP port                                 |
| `FRONTEND_URL`          | `http://localhost:5173` | Redirect after login, allowed CORS origin |
| `CORE_SOCKET_HOST`      | `localhost`             | Host of the core                          |

In the Discord developer portal, add the redirect URI
`http://localhost:8080/login/oauth2/code/discord` (adapt host and port).

## Authentication flow

| Endpoint                              | Purpose                                                    |
|---------------------------------------|------------------------------------------------------------|
| `GET /oauth2/authorization/discord`   | Starts the Discord login, then redirects to `FRONTEND_URL` |
| `GET /api/me`                         | Discord account of the logged-in player (401 otherwise)    |
| `POST /api/logout`                    | Ends the session (204). Needs the CSRF token               |
| `GET /actuator/health`                | Health check, public                                       |

The session is kept by the `JSESSIONID` cookie. For `POST`/`PUT`/`DELETE` requests, the frontend
sends back the `XSRF-TOKEN` cookie value in the `X-XSRF-TOKEN` header (Axios does it by default).

## Maps

A map set is a graph of places (each with a capacity) linked by paths, with spawn points per number of
players. The map sets live in the core; the backend **stores a copy**: it downloads them from the core at
each connection (`LIST_MAPS`, then `GET_MAP` for each) and serves them to the frontend from that copy,
even while the core is down (in memory for now).

| Endpoint              | Answer                                                                          |
|-----------------------|---------------------------------------------------------------------------------|
| `GET /api/maps`       | every map set: `name`, `description`, `playerCounts`                            |
| `GET /api/maps/{name}`| the map set: `nodes` (`name`, `capacity`), `edges` (pairs of place names), `spawns` (player count → places). 404 if unknown |

```json
{
  "name": "hamlet", "description": "A handful of houses around a well. …", "playerCounts": [2, 3, 4],
  "nodes": [{"name": "well", "capacity": 4}, {"name": "barn", "capacity": 2}, …],
  "edges": [["well", "barn"], ["well", "orchard"], …],
  "spawns": {"2": ["barn", "chapel"], "3": ["barn", "orchard", "chapel"], …}
}
```

Each game also keeps a copy of its map as it was when the game started (`GET /api/games/{id}/map`), so a
game can always be drawn even if the core's map sets change later.

## Games

The core is the referee of every game: the backend sends it the configuration and the events, and
keeps a copy of each game updated from the core's answers (in memory for now).

| Endpoint                         | Body                                                 | Answer                                                   |
|----------------------------------|------------------------------------------------------|----------------------------------------------------------|
| `POST /api/games`                | `{"map":"village","players":["a","b",…],"teams":{"VILLAGER":3,"WEREWOLF":2}}` | 201 + game: the core validated the configuration, started the game, gave the teams and placed the players on the spawn points. 422 if the core rejects the configuration (unknown map, player count not supported by the map…) |
| `GET /api/games`                 |                                                      | every game, most recent first                            |
| `GET /api/games/{id}`            |                                                      | the game: status, map, players (`team`, `alive`, `position`), winners. 404 if unknown |
| `GET /api/games/{id}/map`        |                                                      | the map set of the game                                  |
| `POST /api/games/{id}/moves`     | `{"playerId":"a","destination":"well"}`              | 200 + game. 409 if the referee refuses: place not adjacent, full or unknown, dead player, or the player moved less than 5 s ago |
| `POST /api/games/{id}/kills`     | `{"target":"a"}`                                     | 200 + game; the dead player leaves the map (`position` null). 409 if the referee refuses (unknown or dead player, game over) |

A game is `RUNNING`, then `ENDED` (one team left: `winningTeam`, `winners`) or `INTERRUPTED` (core shut
down). The end follows the last kill asynchronously: the kill answer may still show `RUNNING`, a
`GET` right after shows `ENDED`. Errors are `application/problem+json` (`title`, `detail` = the core's
reason). 503 when the core is unreachable or does not answer within `lgw.core.response-timeout` (10s).

The endpoints need a logged-in player and the CSRF token, like the rest of `/api`.

### Try it locally

The `dev` profile turns security off (no Discord, no CSRF) to try the API with curl or
[`http/games.http`](http/games.http) (VS Code REST Client / IntelliJ). Never use it in production.

Terminal 1, the core:

```bash
cd core
mvn package -DskipTests
java -jar target/lgw-core.jar 9000
```

Terminal 2, the backend (the quotes are needed in PowerShell, harmless in bash):

```bash
cd backend
mvn spring-boot:run "-Dspring-boot.run.arguments=9000" "-Dspring-boot.run.profiles=dev"
```

Terminal 3, a game. PowerShell:

```powershell
Invoke-RestMethod http://localhost:8080/api/maps                  # the map sets
$game = Invoke-RestMethod -Method Post http://localhost:8080/api/games -ContentType application/json `
  -Body '{"map":"hamlet","players":["alice","bob","carol"],"teams":{"VILLAGER":2,"WEREWOLF":1}}'
$game.players                                   # team and place of each player
(Invoke-RestMethod "http://localhost:8080/api/games/$($game.id)/map").edges   # where they can go
Invoke-RestMethod -Method Post "http://localhost:8080/api/games/$($game.id)/moves" -ContentType application/json `
  -Body '{"playerId":"alice","destination":"well"}'
$wolf = ($game.players | Where-Object team -eq WEREWOLF).id
Invoke-RestMethod -Method Post "http://localhost:8080/api/games/$($game.id)/kills" -ContentType application/json `
  -Body "{`"target`":`"$wolf`"}"
Invoke-RestMethod "http://localhost:8080/api/games/$($game.id)"   # status ENDED, winners
```

bash (in Windows PowerShell 5.1, `curl` is an alias of `Invoke-WebRequest`: use `curl.exe`):

```bash
curl -s localhost:8080/api/maps
curl -s -X POST localhost:8080/api/games -H "Content-Type: application/json" \
  -d '{"map":"hamlet","players":["alice","bob","carol"],"teams":{"VILLAGER":2,"WEREWOLF":1}}'
curl -s -X POST localhost:8080/api/games/<id>/moves -H "Content-Type: application/json" -d '{"playerId":"alice","destination":"well"}'
curl -s -X POST localhost:8080/api/games/<id>/kills -H "Content-Type: application/json" -d '{"target":"carol"}'
curl -s localhost:8080/api/games/<id>
```

## Core socket

Protocol: see `core/README.md` ("Socket protocol"). Newline-delimited JSON in UTF-8, one JSON object
per line, serialized with Jackson. It is asynchronous: the core sends messages on its own
(`GAME_ENDED`, `CORE_SHUTDOWN`) and the messages of different games interleave. So the client does not
pair requests with responses: `CoreSocketClient` sends, and hands every received message to its
listeners (`CoreEventDispatcher` decodes it once for `MapService` and `GameService`). `GameService`
matches each answer with the operation waiting for it (by game id, then within the game by target for
kills, by player for moves, by event type for rejections); `MapService` matches `MAP_LIST` in order and
`MAP_DETAILS` / `MAP_NOT_FOUND` by map name.

### Connection loss and reconnection

A reader thread reads the core's responses as they arrive, so the backend notices at once when the
core closes the connection, even when no request is in progress. The loss is logged, pending requests
fail with a 503, and the client retries in the background: after 1s, 2s, 4s… up to 30s
(`lgw.core.reconnect.initial-delay` / `max-delay`). The same loop connects at startup if the core is
not up yet. A command sent while disconnected tries to connect directly.

```
WARN  Core at localhost:9000 is not reachable (Connection refused); retrying with a delay from 1s up to 30s
INFO  Connected to core at localhost:9000 after 4 attempts
WARN  Connection to core at localhost:9000 lost (closed by core); reconnecting
INFO  Connected to core at localhost:9000 (reconnected after 3 attempts)
```

If the core crashes (end of stream without `CORE_SHUTDOWN`), the backend keeps its games as they were:
the protocol has no way yet to tell which games survived. After a clean shutdown (`CORE_SHUTDOWN`), the
listed games become `INTERRUPTED`.

## Tests

```bash
mvn test                                          # unit and Spring slice tests (fake core)

# End-to-end: whole games through the REST API against the real core, started in its own JVM
mvn -f ../core/pom.xml package -DskipTests
mvn test "-Dlgw.core.jar=../core/target/lgw-core.jar"
```

The console shows only the test results; what each test class prints (Spring and backend logs) is in
`target/surefire-reports/<test class>-output.txt`, next to the reports of the failures.

The end-to-end test (`e2e/GameEndToEndTest`) is skipped without `-Dlgw.core.jar`. It checks the map sets
the backend stored, plays whole games (villagers win, werewolves win, moves on the map), checks the
configurations and moves the core rejects, runs games at the same time, and kills the core to check the
stored maps are still served and the backend reconnects to it once restarted.

`testsupport/FakeCore` is the fake core of the unit tests: it records the commands, answers the map
queries from a small catalog, and delivers its answers on a reader thread like the real socket client.

## Structure

```
backend/
├── src/main/java/com/lgw/backend/
│   ├── auth/      # Discord user, /api/me
│   ├── config/    # Spring Security (+ dev profile), core client and game service beans
│   ├── core/      # socket client to the core, port argument
│   │   └── protocol/  # core messages (CoreCommand, CoreEvent)
│   ├── game/      # games: REST API, GameService (state, positions + matching the core's answers)
│   └── map/       # map sets: REST API, MapService (copy of the core's map sets)
├── src/main/resources/application.yml
├── src/test/      # unit, Spring slice and end-to-end tests
└── http/games.http  # manual test of a game
```
