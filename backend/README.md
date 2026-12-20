# lgw-backend — API

Backend of Loup Garou World: accounts, games, persistence, and gateway between the frontend and the core.

- **Stack**: Java 25 / Spring Boot 4.2 / Maven
- **Authentication**: OAuth2 with Discord
- **To the frontend**: REST API
- **To the core**: TCP socket client, port given as program argument
- **Database**: PostgreSQL (if needed)

## Run

Requirements: JDK 25+. Maven is optional, the wrapper (`./mvnw`) downloads it.

```bash
export DISCORD_CLIENT_ID=...       # from https://discord.com/developers/applications
export DISCORD_CLIENT_SECRET=...

./mvnw spring-boot:run -Dspring-boot.run.arguments=9000
# or
./mvnw package && java -jar target/lgw-backend-0.0.1-SNAPSHOT.jar 9000
```

`9000` is the port of the core socket. It can also be given as `--lgw.core.port=9000`
or by the `LGW_CORE_PORT` environment variable. The backend starts even if the core is not up
yet: it reconnects on the next request.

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

## Core socket

Newline-delimited JSON in UTF-8, serialized with Jackson: each request is one compact JSON
document on one line, answered by one JSON document on one line. The message types are still
to be defined in `docs/protocol-core.md`.

```java
Ack ack = coreSocketClient.request(new Move("move", playerId, x, y), Ack.class); // typed response
JsonNode state = coreSocketClient.request(Map.of("type", "state"));            // untyped response
```

A response that is not valid JSON, or does not fit the expected type, raises
`CoreProtocolException`; the connection is kept.

### Connection loss and reconnection

A reader thread reads the core's responses as they arrive, so the backend notices at once when the
core closes the connection, even when no request is in progress. The loss is logged, pending requests
fail with an `IOException`, and the client retries in the background: after 1s, 2s, 4s… up to 30s
(`lgw.core.reconnect.initial-delay` / `max-delay`). The same loop connects at startup if the core is
not up yet. A request made while disconnected tries to connect directly.

```
WARN  Core at localhost:9000 is not reachable (Connection refused); retrying with a delay from 1s up to 30s
INFO  Connected to core at localhost:9000 after 4 attempts
WARN  Connection to core at localhost:9000 lost (closed by core); reconnecting
INFO  Connected to core at localhost:9000 (reconnected after 3 attempts)
```

The core must not send messages on its own for now: each line it sends is taken as the response
to the oldest pending request (an unexpected line is logged and ignored).

## Tests

```bash
./mvnw test
```

## Structure

```
backend/
├── src/main/java/com/lgw/backend/
│   ├── auth/      # Discord user, /api/me
│   ├── config/    # Spring Security, core client bean
│   └── core/      # socket client to the core, port argument
├── src/main/resources/application.yml
└── src/test/      # unit and Spring slice tests
```
