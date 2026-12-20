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

## Games

The core is the referee of every game: the backend sends it the configuration and the events, and
keeps a copy of each game updated from the core's answers (in memory for now).

| Endpoint                         | Body                                                 | Answer                                                   |
|----------------------------------|------------------------------------------------------|----------------------------------------------------------|
| `POST /api/games`                | `{"players":["a","b",…],"teams":{"VILLAGER":3,"WEREWOLF":2}}` | 201 + game: the core validated the configuration, started the game and gave the teams. 422 if the core rejects the configuration |
| `GET /api/games`                 |                                                      | every game, most recent first                            |
| `GET /api/games/{id}`            |                                                      | the game: status, players (team, alive), winners. 404 if unknown |
| `POST /api/games/{id}/kills`     | `{"target":"a"}`                                     | 200 + game. 409 if the referee refuses (unknown or dead player, game over) |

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
$game = Invoke-RestMethod -Method Post http://localhost:8080/api/games -ContentType application/json `
  -Body '{"players":["alice","bob","carol"],"teams":{"VILLAGER":2,"WEREWOLF":1}}'
$game.players                                   # team of each player
$wolf = ($game.players | Where-Object team -eq WEREWOLF).id
Invoke-RestMethod -Method Post "http://localhost:8080/api/games/$($game.id)/kills" -ContentType application/json `
  -Body "{`"target`":`"$wolf`"}"
Invoke-RestMethod "http://localhost:8080/api/games/$($game.id)"   # status ENDED, winners
```

bash (in Windows PowerShell 5.1, `curl` is an alias of `Invoke-WebRequest`: use `curl.exe`):

```bash
curl -s -X POST localhost:8080/api/games -H "Content-Type: application/json" \
  -d '{"players":["alice","bob","carol"],"teams":{"VILLAGER":2,"WEREWOLF":1}}'
curl -s -X POST localhost:8080/api/games/<id>/kills -H "Content-Type: application/json" -d '{"target":"carol"}'
curl -s localhost:8080/api/games/<id>
```

## Core socket

Protocol: see `core/README.md` ("Socket protocol"). Newline-delimited JSON in UTF-8, one JSON object
per line, serialized with Jackson. It is asynchronous: the core sends messages on its own
(`GAME_ENDED`, `CORE_SHUTDOWN`) and the messages of different games interleave. So the client does not
pair requests with responses: `CoreSocketClient` sends, and hands every received message to its
listeners; `GameService` matches each answer with the operation waiting for it (by game id, and for
kills by target or order within the game).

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

The end-to-end test (`e2e/GameEndToEndTest`) is skipped without `-Dlgw.core.jar`. It plays whole games
(villagers win, werewolves win), checks the configurations the core rejects, runs games at the same
time, and kills the core to check the backend reconnects to it once restarted.

## Structure

```
backend/
├── src/main/java/com/lgw/backend/
│   ├── auth/      # Discord user, /api/me
│   ├── config/    # Spring Security (+ dev profile), core client and game service beans
│   ├── core/      # socket client to the core, port argument
│   │   └── protocol/  # core messages (CoreCommand, CoreEvent)
│   └── game/      # games: REST API, GameService (state + matching the core's answers)
├── src/main/resources/application.yml
├── src/test/      # unit, Spring slice and end-to-end tests
└── http/games.http  # manual test of a game
```
