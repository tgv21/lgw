# lgw-backend — API

Backend of Loup Garou World: accounts, games, persistence, and gateway between the frontend and the core.

- **Stack**: Java 25 / Spring Boot 4.2 / Maven
- **Authentication**: OAuth2 with Discord
- **To the frontend**: REST API
- **To the core**: TCP socket client, port given as program argument
- **Database**: PostgreSQL, for the HTTP sessions and the history of the games (`postgres` profile)

## Run

Requirements: JDK 25+ and Maven 3.9+ (or the wrapper: `./mvnw`, `.\mvnw.cmd` on Windows, which downloads Maven).

The Discord credentials go in `backend/.env` (ignored by git), read at startup when the backend runs
from `backend/`:

```bash
cp .env.example .env               # then fill in DISCORD_CLIENT_ID and DISCORD_CLIENT_SECRET
                                   # from https://discord.com/developers/applications → your app → OAuth2
mvn spring-boot:run -Dspring-boot.run.arguments=9000
# or
mvn package && java -jar target/lgw-backend-0.0.1-SNAPSHOT.jar 9000
```

Environment variables of the same name win over `.env` (e.g. on a server).

**PowerShell**: quote every `-D...` argument, or PowerShell splits it at the first dot
(`Unknown lifecycle phase ".run.arguments=..."`):

```powershell
Copy-Item .env.example .env        # then fill it in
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
| `DISCORD_BOT_TOKEN`     | — (no voice)            | Token of the Discord bot of the proximity voice (see Proximity voice) |
| `DISCORD_GUILD_ID`      | — (no voice)            | Id of the Discord server holding the voice channels |
| `DISCORD_VOICE_CATEGORY_ID` | — (no voice)        | Id of the category holding every voice channel of the game; it must exist |
| `DISCORD_VOICE_HUB`     | `Rejoindre le jeu`      | Name of the voice channel to join to play |
| `LGW_ADMINS`            | — (nobody)              | Discord ids of the administrators, comma-separated (admin kill) |
| `LGW_PHASE_DURATION_SECONDS` | `120`              | Duration of a day and of a night when the lobby does not choose one |
| `LGW_MOVE_COOLDOWN_SECONDS` | `20`                | Minimum time between two moves of a player when the lobby does not choose one (brought between 1 s and the duration of a phase) |
| `LGW_GAME_RETENTION`    | `6h`                    | How long a game that is over stays readable; it is then forgotten when another game starts |
| `LGW_LOBBY_ABSENCE_GRACE` | `20s`                 | How long a member may no longer have the lobby open before leaving it |

In the Discord developer portal (OAuth2 → Redirects), add the redirect URI
`http://localhost:5173/login/oauth2/code/discord` when logging in through the frontend (Vite proxy),
and `http://localhost:8080/login/oauth2/code/discord` to log in on the backend directly (adapt host and port).

### Docker

```bash
docker build -t lgw-backend .
docker run -p 8080:8080 -e CORE_SOCKET_HOST=core -e LGW_CORE_PORT=9000 \
  -e DISCORD_CLIENT_ID=... -e DISCORD_CLIENT_SECRET=... lgw-backend
```

The image builds the jar itself (Maven stage), then runs it on a JRE as a non-root user; it is healthy
once `/actuator/health` answers `UP`. Behind a proxy (the frontend's nginx, HTTPS in front of it), it
trusts `X-Forwarded-Proto` from private networks (`SERVER_FORWARD_HEADERS_STRATEGY=native`), so the Discord
redirect URI follows the scheme the browser used. The configuration comes from the environment (table above, plus
`LGW_CORE_PORT` and `SPRING_PROFILES_ACTIVE`); `backend/.env` is not copied into the image. The whole
project runs with `docker compose up` from the repository root.

## Authentication flow

| Endpoint                              | Purpose                                                    |
|---------------------------------------|------------------------------------------------------------|
| `GET /oauth2/authorization/discord`   | Starts the Discord login, then redirects to `FRONTEND_URL` |
| `GET /api/me`                         | Account of the logged-in player (401 otherwise)            |
| `GET /api/auth/options`               | Public: `{"discord":true,"devLogin":false}`, the login buttons the frontend shows |
| `POST /api/logout`                    | Ends the session (204). Needs the CSRF token               |
| `GET /actuator/health`                | Health check, public                                       |

The session is kept by the `SESSION` cookie (`JSESSIONID` without the `postgres` profile). With the
`postgres` profile (set by docker compose), sessions are stored in PostgreSQL (`SPRING_SESSION` tables, created
at the first start): players stay logged in across restarts and redeploys, for `LGW_SESSION_TIMEOUT` (default
`30d`) without any visit. Without it, sessions stay in memory and are lost on restart. For `POST`/`PUT`/`DELETE` requests, the frontend
sends back the `XSRF-TOKEN` cookie value in the `X-XSRF-TOKEN` header (Axios does it by default).

**Dev login** (`dev` profile only, `lgw.dev-login=true`): no Discord, the player is whoever the
`X-Lgw-Dev-User` header names (letters, digits, `-`, `_`, at most 32), shown with the URL-encoded
`X-Lgw-Dev-Name` header if given. The frontend uses it in dev mode to play several players locally, one
tab per player.

## Lobbies

Players gather in a lobby before a game (in memory for now). Every endpoint needs a logged-in player.

| Endpoint                          | Body                                          | Answer                                       |
|-----------------------------------|-----------------------------------------------|----------------------------------------------|
| `POST /api/lobbies`               | `{"map":"hamlet","roles":{"villager":2,"werewolf":1},"phaseDurationSeconds":90,"moveCooldownSeconds":15,"compositionVisible":false,"teamsVisible":true}` (`roles`, `phaseDurationSeconds`, `moveCooldownSeconds`, `compositionVisible` and `teamsVisible` optional; so are `randomTeams` and `balancedRoles`, see "Roles in play", `randomCouple`, see "Couples", and `chattySeer`, see "Roles in play") | 201 + lobby; the player is its host and first member |
| `GET /api/lobbies`                |                                               | the open lobbies (waiting, or game running), most recent first |
| `GET /api/lobbies/events`         |                                               | the open lobbies live (Server-Sent Events, see below) |
| `GET /api/lobbies/{id}`           |                                               | the lobby. 404 if unknown                    |
| `GET /api/lobbies/{id}/events`    |                                               | the lobby live (Server-Sent Events, see below). 404 if unknown |
| `POST /api/lobbies/{id}/join`     |                                               | 200 + lobby. 409 once the game has started   |
| `POST /api/lobbies/{id}/leave`    |                                               | 200 + lobby (a new host if the host left), 204 if the last member left: the lobby is deleted |
| `POST /api/lobbies/{id}/host`     | `{"memberId":"bob"}`                          | 200 + lobby: the host hands the lobby over to another member. Host only (403); 409 if not a member or the game has started |
| `PUT /api/lobbies/{id}/settings`  | `{"map":"village","roles":null,"phaseDurationSeconds":null,"moveCooldownSeconds":null,"compositionVisible":true,"teamsVisible":false}` | 200 + lobby. Host only (403); 400 if a value is out of bounds |
| `POST /api/lobbies/{id}/start`    |                                               | 200 + lobby with `gameId`. Host only (403); 409 if not ready; 422 if the core rejects the configuration |
| `POST /api/games/{id}/rematch`    |                                               | 200 + lobby: once the game is over (ended or interrupted), its players gather again (see below). 403 if not one of its players; 404 if unknown; 409 if it is still running, was not started from a lobby, if the player is still alive in another game, or if the rematch started without them |

A lobby is `WAITING`, `STARTING` (with the core), `STARTED`, then `CLOSED` once its game is over (ended or
interrupted): a closed lobby leaves `GET /api/lobbies` and is forgotten, the game stays readable. Without chosen `roles`, the
composition follows the number of players: one werewolf per 4 players (at least one), the others
villagers (`customRoles: false`); without a chosen `phaseDurationSeconds`, a day and a night last
`LGW_PHASE_DURATION_SECONDS`. A day or a night lasts at least 60 s: a shorter `phaseDurationSeconds` is
refused with 400 (here and in `POST /api/games`), as the core would. So is a `moveCooldownSeconds` (minimum time
between two moves of a player) below 1 s or above the duration of a phase; without one,
`LGW_MOVE_COOLDOWN_SECONDS` applies. `problems` lists what prevents the start, e.g.
`"the map hamlet is for 2 to 4 players, there is 1 player"`, `"the roles account for 3 players, there
are 2"`, `"unknown role seer"` or `"the roles must make at least 2 teams"`: the host can start once it is
empty. Roles chosen with 0 players are left out of the game. The players of the game are the members (Discord ids),
shown with their Discord names and avatars.

**A lobby always has its host in it.** A member leaves with `POST /leave`, or by no longer having the lobby
open: the lobby stream (`GET /api/lobbies/{id}/events`) tells the backend who has the page open. When the last
stream of a member closes (tab closed, page left), they leave the lobby after `LGW_LOBBY_ABSENCE_GRACE` (20s),
unless a stream of theirs opens again in between (page reloaded, network back). A member who never opened a
stream (API clients, tests) is not concerned. While the lobby waits only: the players of a started game stay. When the host
leaves, the first member (in order of arrival) who has the lobby open becomes the host, else the first member;
the last member leaving deletes the lobby. The host may also hand the lobby over at any time (`POST /host`).
The backend notices a closed stream when it next writes to it, at the latest at the next heartbeat
(`lgw.live.heartbeat`, 20s).

**Playing again.** The first player who asks for a rematch creates a lobby with the settings of the last game and becomes
its host; the others who ask join that lobby. Nobody is added without asking. If everybody left it, or its game is over too,
the next one who asks creates another. The route is under `/api/games` so that the edge router of the deployments
(`deploy/README.md`) reaches the version holding the game.

**Leaving a game for another lobby.** A player who closes the page of a running game may come back to it at any
time. But joining another lobby (`POST /join`) or creating one (`POST /api/lobbies`) abandons the games where they
are still alive: the backend asks the core to kill them there (`KILL_PLAYER`), their `deathCause` becomes `LEFT`,
and, as for every death, their `role` and `team` are announced to everybody. Best effort: the
player joins the lobby even if the core refuses or does not answer.

## Roles

The roles live in the core; the backend downloads them at each connection (`LIST_ROLES`) and serves them
from that copy.

| Endpoint          | Answer                                                                              |
|-------------------|-------------------------------------------------------------------------------------|
| `GET /api/roles`  | every role: `name` (lowercase, e.g. `werewolf`), `baseTeam` (`WEREWOLF`), `defaultSpeed` (moves per phase at the start, 2), `abilities` (`name`, `description`, `limit`, `passive`, e.g. `MARK`, `unlimited`, `false`; `NIGHT_SPEED`, `passive`, `true`) |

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
| `POST /api/games`                | `{"map":"village","players":["a","b",…],"roles":{"villager":3,"werewolf":2},"phaseDurationSeconds":120,"moveCooldownSeconds":20}` (`phaseDurationSeconds` and `moveCooldownSeconds` optional) | 201 + game: the core validated the configuration, started the game by day, gave the roles and placed the players on the spawn points. 422 if the core rejects the configuration (unknown map, player count not supported by the map…) |
| `GET /api/games`                 |                                                      | every game, most recent first                            |
| `GET /api/games/{id}`            |                                                      | the game: status, map, `phase` (`DAY` / `NIGHT`), `day` (1, 2…), `phaseDurationSeconds`, `moveCooldownSeconds`, `phaseEndsAt` (while running), players (`name`, `avatarUrl`, `role`, `team`, `alive`, `position`, `killedBy`, `deathCause`, `voted`, `votedFor`, `speed`, `movesLeft`, `nextMoveAt`, `roleRevealed`, `lostAbilities`, `gainedAbilities`), `voteResults`, `compositionVisible`, `rolesInPlay`, `teamsVisible`, `teamsInPlay`, `extraCapacity`, `serverTime`, winners, `log`, `secrets`, `corpses`, `fullPlaces`, `departures`, `mayor`, `revision`. 404 if unknown |
| `GET /api/games/{id}/events`     |                                                      | the game live, as this player sees it (Server-Sent Events, see below). 404 if unknown |
| `GET /api/games/{id}/map`        |                                                      | the map set of the game                                  |
| `POST /api/games/{id}/moves`     | `{"destination":"well"}`                             | 200 + game: the logged-in player moves. 403 for `"playerId"` of someone else. 409 if the referee refuses: place not adjacent, full or unknown, dead player, no move left this phase, or the player moved less than `moveCooldownSeconds` ago |
| `POST /api/games/{id}/abilities` | `{"ability":"MARK","target":"a"}`, `{"ability":"VOTE","target":"a"}`, `SEE`, `PROTECT`, `ASSASSINATE`, `RESURRECT` (target: the dead player), `{"ability":"SPOT_LONERS"}`, `{"ability":"COUNT_PLAYERS"}`, `{"ability":"PAIR","target":"a","secondTarget":"b"}`, `{"ability":"GUESS","target":"a","role":"seer"}`, `SHOOT` (dead hunter), `DEVOUR`, `{"ability":"INFECT"}`, `{"ability":"TELEPORT","place":"square"}` | 200 + game: the logged-in player uses an ability of their role. 403 if they are not a living player of the game (a dead hunter may `SHOOT` during the phase of their death and the next one; or for `"playerId"` of someone else), 409 if the referee refuses: not their role's ability, passive ability (`NIGHT_SPEED`, `GOSSIP`, `VILLAGE_IDIOT`), ability lost (the revealed idiot's `VOTE`), wrong phase, vote while the mayor breaks a tie, same player protected two days in a row, target elsewhere or dead, already marked by this werewolf, limit reached |
| `POST /api/games/{id}/couple-messages` | `{"text":"see you at the mill"}`          | 200 + game: the logged-in lover writes to the other one (`secrets.<lover>.couple.messages`). 403 if they are not a living lover of an unbroken couple, 409 if the text is blank, longer than 500 characters, or the game is over |
| `POST /api/games/{id}/phase-skip` | `{"skip":true}` (`false`: withdraw)                | 200 + game: the logged-in player votes to skip the rest of the phase, which ends at once when every living player voted. 403 if they are not a player of the game, 409 if they are dead or the game is over |
| `POST /api/games/{id}/tie-break` | `{"target":"a"}`                                     | 200 + game: the logged-in player, the mayor, chooses who is eliminated among the tied players. 403 if they are not a player of the game, 409 if they are not the mayor, there is no tie or the target is not tied |
| `POST /api/games/{id}/successor` | `{"target":"a"}`                                     | 200 + game: the logged-in player, the dead mayor whose corpse is gone, makes a living player the new mayor. 403 if they are not a player of the game, 409 if the referee refuses |
| `POST /api/games/{id}/reports`   | `{"corpse":"a"}`                                     | 200 + game: the logged-in player reports the corpse of `a`, lying on their place: the death is announced to everybody (decided by the backend, which then tells the core that the corpse is gone: `REMOVE_CORPSE`). 403 for `"playerId"` of someone else, 409 if the game is over, the player is dead, no corpse of `a` lies on their place, or it appeared less than 10 s ago |
| `GET /api/games/{id}/marks`      |                                                      | the marks of the current night, asked to the core (`GET_MARKS`): `{"gameId":"g1","phase":"NIGHT","day":1,"marks":{"a":["w1","w2"]}}` (marked player → werewolves who marked them; only marked players). Werewolves only (dead or alive), 403 for the other players. 409 once the game is over, 404 if unknown |
| `POST /api/games/{id}/kills`     | `{"target":"a"}`                                     | 200 + game: **administration**, kills `target` whatever the phase (`killedBy` stays null). Administrators only (`LGW_ADMINS`), 403 for the other players. 409 if the referee refuses (unknown or dead target, game over) |

Games are normally started from a lobby; `POST /api/games` is for tools and tests.

**Skipping a phase**: `phaseSkip` is `{"voted":true}`: whether the viewer voted. Neither who voted, nor how many players
did, nor how many votes are needed is ever sent: it would help to guess how many players are alive.

**Day and night**: a game starts on day 1, then the core switches between `DAY` and `NIGHT` every
`phaseDurationSeconds` (`PHASE_CHANGED`); `phaseEndsAt` is when the current phase ends, computed by the
backend. `serverTime` is when the backend sent the state: a browser whose clock is off corrects every date with it.

**Speed**: a player moves at most `speed` times per day and per night, and waits `moveCooldownSeconds` between two moves
(also across a phase change); the core enforces both. `speed` starts at the `defaultSpeed` of the role
(`GAME_CREATED` gives it: 2, 3 for Warwick); a role with the passive `NIGHT_SPEED` (werewolf, Warwick) has
+1 at night: the backend applies it from the stored roles, as the core does not announce speed changes.
`movesLeft` is `speed` minus the moves accepted since the phase started, and `nextMoveAt` the end of the
wait after the last move (the time the backend learnt it, plus `moveCooldownSeconds`; it may be past). These three fields are
only shown to the player while the game runs (a speed growing at night would betray a werewolf).

**Marks of the werewolves**: at night only, a werewolf marks a living player standing on the same place at
that moment (`{"ability":"MARK","target":"a"}`); the answer comes once the core accepted it (`PLAYER_MARKED`),
and nobody dies right away. A werewolf may mark as many players as they like, each once (another werewolf
included), and cannot take a mark back; a mark stays if the target moves away. The werewolves follow the marks
with `GET /api/games/{id}/marks`: the backend asks the core (`GET_MARKS`) each time, so the answer includes a
mark accepted just before. Every accepted mark is a change of the game (an `update` on its stream), so the
other werewolves can ask again. When the night ends, the player marked by the most living werewolves dies
(`deathCause` `WEREWOLVES`, no `killedBy`), drawn at random on a tie; nobody dies without marks. The marks are
then cleared. This death answers no request: it comes on its own, before the `PHASE_CHANGED` to the day (or
`GAME_ENDED` if it ends the game).

**Vote**: by day (on day 1 to elect the mayor, see below; from day 2 to eliminate a player), every living player whose role has `VOTE` (every role; not the revealed idiot) votes against
another living player, wherever they stand (`{"ability":"VOTE","target":"a"}`); voting again the same day
replaces the vote. The answer comes once the core accepted it (`VOTE_CAST`): `voted` is `true` for the voter,
seen by everybody, and `votedFor` (the target) is only shown to the voter. When the day ends, the core reveals
the votes: `voteResults` gets `{"day":2,"votes":{"a":2,"b":1},"eliminatedId":"a"}` (`votes`: only the players
who got some; `eliminatedId`: the only most voted player, `null` on a tie the mayor did not break, or without votes), the eliminated
player dies (`deathCause` `VOTE`, no `killedBy`), and the votes of the day are cleared. `deathCause` (`ADMIN`,
`WEREWOLVES`, `VOTE`, `ASSASSIN`, `LOVE`, `HUNTER`, `KIRA`, `WHITE_WEREWOLF`, `LEFT` for a player who joined another lobby, see Lobbies) is public once the
death is announced (see Corpses).

**Mayor**: `mayor` is `null` until the vote of day 1 elects one (`MAYOR_ELECTED`), and stays so if nobody voted; then
`{"playerId":"a","tied":[],"successionEndsAt":null}`. When a vote is tied and the mayor is alive, `tied` lists the tied
players and `phaseEndsAt` is the end of the time the mayor has (`TIE_BREAK_STARTED`, 30 s at most); the votes are closed
and the day ends with their choice. Once the mayor is dead and their corpse gone (reported or not), `successionEndsAt` is
set, for them only: they name the next one before that date (30 s), otherwise the core draws one at random. Until then `playerId` does not change, so that it does not betray a
secret death.

**Log**: `log` lists what the narrator announced, oldest first. Most entries are public; a `secret` one (`"secret":true`)
is only listed for the players it is told to (and the dead; everybody once the game is over).
Each entry has `at` (when the backend learnt it), `type`, and the `phase` and `day` of that moment; the fields
that do not apply are left out:

| `type`             | Fields                                                                     |
|--------------------|----------------------------------------------------------------------------|
| `GAME_STARTED`     | —                                                                          |
| `PHASE_CHANGED`    | `phase` and `day` are the new phase                                        |
| `MAYOR_ELECTED`    | `votes` (player id → count), `playerId` the mayor (absent without votes)   |
| `TIE_BREAK`        | `playerId` the mayor who has to choose, `players` the tied players         |
| `MAYOR_NAMED`      | `playerId` the new mayor, `players` the previous one, `reason` `RANDOM` if drawn at random |
| `VOTE_STARTED`     | the vote of `day` is open: each day from day 2, right after its `PHASE_CHANGED` |
| `VOTE_RESULT`      | `votes` (player id → count), `playerId` the eliminated player (absent on a tie the mayor did not break, or without votes); `day` is the day voted |
| `PLAYER_DIED`      | `playerId`, `cause` (`ADMIN`, `WEREWOLVES`, `VOTE`, `ASSASSIN`, `LOVE`, `HUNTER`, `KIRA`, `WHITE_WEREWOLF`, `LEFT`), `role` and `team` of the dead player; `reporterId` when the report of the corpse announced it; `infected` `true` when the dead player had been infected (only with the role). Never the killer. Secret, without `role` nor `team`, for a death by the werewolves (told to the victim and the pack), the assassin, Kira or the white werewolf (the victim and the killer), and for a lover dying of grief (`LOVE`) while the death of the other lover is still secret (told to whoever knew it). The hunter's shot is public |
| `DEATH_ABILITY`    | `playerId` died but may still use `ability` (`SHOOT`) during this phase and the next. Secret: told to them |
| `MARKS_SENSED`     | `playerId` the hunter, `count` the werewolves who marked them during the night that ends. Secret: told to them |
| `BEAR_GROWLED`     | `count` the werewolves on the place of the bear tamer (white, in a couple and infected included, even the tamer): each day from day 2. `playerId` the tamer and `place` their place: only for the tamer while the game runs |
| `PLAYER_INFECTED`  | `playerId` was infected instead of devoured. Secret: told to them and to the pack |
| `INFECTION_ANNOUNCED` | somebody was infected, nobody named |
| `COUPLE_FORMED`    | `players` the lover told, then the other lover. Secret: told to that lover |
| `COUPLE_JOINED`    | `playerId` the cupid, `players` the lovers of the couple they formed and joined. Secret: told to the cupid |
| `COUPLE_LEFT`      | `playerId`'s couple broke: they are back in `team` (every member, lovers included, dead or alive). Secret: told to them |
| `TELEPORTED`       | `playerId` was sent to `place` by a trickster werewolf. Secret: told to them, not by whom |
| `PLACES_ENLARGED`  | every place holds one more player: `count` more than at the start |
| `PLAYER_REVIVED`   | `playerId` back to life. Secret: told to them and the witch only |
| `ROLE_ANNOUNCED`   | `role`: a chatty seer saw a player with this role (neither the player nor the seer is told) |
| `IDIOT_REVEALED`   | `playerId` the village idiot designated by the vote, who survives, with `role` and `team`; `day` is the day voted |
| `GAME_ENDED`       | `team` the winning team (`SOLO`: a solo player won alone; `COUPLE`: a couple; absent for a draw, nobody left alive), `players` the winners (empty for a draw) |
| `GAME_INTERRUPTED` | `reason`                                                                   |

The secret entries that speak to one player (`COUPLE_FORMED`, `COUPLE_JOINED`, `COUPLE_LEFT`, `MARKS_SENSED`,
`DEATH_ABILITY`, `TELEPORTED`) are told to nobody else while the game runs, not even to the dead, who see the other
secret ones.

At the end of a day: `VOTE_RESULT`, then the `PLAYER_DIED` of the eliminated player (or `IDIOT_REVEALED` for the
first elimination of the village idiot), then `PHASE_CHANGED`. At the
end of a night: the secret `PLAYER_DIED` of the werewolves' victim, then `PHASE_CHANGED`.

**Seers, bodyguard, Warwick, village idiot**: what a player learns with an ability is in `secrets`
(player id → what they learnt), only shown to that player while the game runs (`secrets` holds the viewer
alone, or nothing):

- `SEE` (seer, chatty seer): by day (day 1 included), once per day, any other living player of their
  place. The answer comes with `ROLE_SEEN`: `secrets.<seer>.seenRoles` gets `{"day":1,"playerId":"a","role":"werewolf"}`
  and the seer sees the `role` and `team` of that player in `players` from then on. For the chatty seer,
  the core then sends `ROLE_ANNOUNCED`: a public `ROLE_ANNOUNCED` log entry with the role only.
- `PROTECT` (bodyguard): by day, once per day, any living player of their place (themselves included), never the same one two
  days in a row. The answer comes with `PLAYER_PROTECTED`: `secrets.<bodyguard>.protections` gets
  `{"day":1,"playerId":"a"}`. If the werewolves' victim at the end of that night is protected (and the bodyguard
  alive), nobody dies.
- `SPOT_LONERS` (Warwick): at night, no target, as often as they like. The answer comes with `LONERS_SPOTTED`:
  `secrets.<warwick>.loners` is `{"at":"…","day":1,"places":["mill"]}`, the places where exactly one living player
  stood at that moment (Warwick included); cleared at the next phase change. Warwick does not need to ask: at
  nightfall and after every move and death of the night, the backend sends `SPOT_LONERS` itself for each living
  Warwick, so `loners` (and the game stream) follows the night on its own; until the core answers, the backend
  counts again the places a move, a death or a resurrection changed.
- `COUNT_PLAYERS` (little girl): at night, no target, as often as she likes. The answer comes with `PLAYERS_COUNTED`:
  `secrets.<little girl>.headcount` is `{"at":"…","day":1,"counts":{"mill":2,"well":0}}`, the number of living players
  on every place (herself included), not who they are; cleared at the next phase change and at her death. Like
  Warwick's `loners`, the backend asks for it itself and keeps it up to date during the night.
- `VILLAGE_IDIOT` (idiot, passive): the first time the vote designates them, they survive: `VOTE_RESULT` is
  followed by `IDIOT_REVEALED` instead of a death. Their role and team are shown to everybody
  (`roleRevealed`: `true`), they lose the vote (`lostAbilities`: `["VOTE"]`) and an `IDIOT_REVEALED` log
  entry tells it. A second elimination kills them.

**Corpses, assassin, witch, solo team**:

- **Secret deaths and corpses**: a death by the werewolves or the assassin is not announced. For the other
  players, the victim is still alive (`alive` `true`, no `deathCause`, no place, no role, still counted in
  `rolesInPlay`); only the victim, the werewolves (or the assassin), and whoever found the corpse know it. The
  werewolves' victim leaves a corpse where they died (`CORPSE_APPEARED`; the assassin's leaves none, and the
  backend keeps no corpse of an announced death). `corpses` lists them, `[{"playerId":"a","place":"mill","reportableAt":"…"}]`, but
  a living player only sees those of their own place: being there when it appears, or getting there, is finding
  it. Anyone alive on that place may report it (`POST /api/games/{id}/reports`): the death is announced (public
  `PLAYER_DIED` with the role and `reporterId`), and the corpse is taken away. Not during the first 10 s
  (`reportableAt`, 409 before): the witch has that time to bring the player back, and the delay is the same without a
  witch, not to tell whether there is one. Unreported, a corpse goes away one
  day later (`CORPSE_REMOVED`), and the death stays secret. A corpse takes no room on its place.
- `ASSASSINATE` (assassin): at night, a living player on the same place; once a night, never two nights in a row.
  The answer comes with the death (`PLAYER_KILLED`, `deathCause` `ASSASSIN`, `killedBy` the assassin), secret: only
  the assassin and the victim know it, and there is no corpse to find. The salvateur (`PROTECT`) does not stop it. `secrets.<assassin>.kills` lists `{"day":1,"playerId":"a"}` (`day`: the night).
- `RESURRECT` (witch): day or night, once per game, `target` a dead player whose corpse lies on her place (with
  room left there), not reported yet (409 otherwise). The answer comes with `PLAYER_REVIVED`: the player is alive
  again on that place and their corpse is gone. Nothing is announced (their death was secret): a secret
  `PLAYER_REVIVED` log entry tells the witch and them. `secrets.<witch>.revivals` lists it.
- **Full places**: `fullPlaces` lists the places holding as many living players as their capacity plus `extraCapacity`
  (the seats every place gained: one every two days, `PLACES_ENLARGED`, at dawn of days 3, 5, 7…); a living
  player only learns it for the places linked to theirs (where they could go).
- **Departures**: when a player moves, the living players of the place they left learn where they went:
  `departures` lists `{"playerId":"a","from":"barn","to":"well","until":"…"}` to them only. `until` is the move plus
  `moveCooldownSeconds`, the earliest that player may move again: the page must not show it any longer. An entry may stay in the
  list after `until`, until the next move of the game drops it.
- **Revision**: `revision` grows with every change of the game. An answer to a request may arrive after a newer
  live update: keep the state with the higher revision.
- **Couples** (`PAIR`, cupid, the first night): `target` and `secondTarget` become lovers (team `COUPLE`); the cupid
  joins the couple. `secrets.<member>.couple` is `{"number":1,"lovers":["a","b"],"partnerId":"b","broken":false,"messages":[…]}`
  (`partnerId` and `messages` only for a lover); `secrets.<cupid>.pairing` is `{"day":1,"lovers":["a","b"]}`. A member
  sees the `team` of the lovers; the lovers do not see the cupid. When a lover dies, the other one dies too
  (`LOVE`) and the couple is broken: every member, the lovers included, dead or alive, is back in the team they are
  supposed to have (`COUPLE_LEFT`, from the core): a lover brought back to life is not in the couple any more, and
  may be paired again (`couple` is then the new one). The cupid is a `SOLO` role: alone until they form a couple, and in
  the `VILLAGER` team once it is broken. With `randomCouple: true` in the lobby settings (off by default, told to every
  member), there is no cupid: two players drawn at random by the core are lovers from the start. It needs at least 3
  players; the drawn compositions leave the cupid out, and choosing one is a `problem` of the lobby.
- **Hunter**: `secrets.<hunter>.sensedMarks` lists `{"day":1,"marks":2}` each night; once dead,
  `secrets.<hunter>.deathAbility` is `{"ability":"SHOOT","until":"…"}` while they may shoot (`shots` once done).
- **Trickster werewolf** (`TELEPORT`): at night, once per night, chooses a `place`: every living player there, the
  trickster included, goes to a random other place that is not full. `secrets.<trickster>.teleports` lists
  `{"day":1,"place":"square"}`, without whom it moved nor where they landed; it is not a move of these players (no wait,
  no `departures`). An empty place is accepted, and the use is spent.
- **Kira** (`GUESS`): `secrets.<kira>.guesses` lists `{"day":1,"playerId":"a","role":"seer"}`, right or wrong. **White
  werewolf** (`DEVOUR`): `secrets.<white>.preys` lists `{"day":1,"playerId":"a"}`. **Infect father** (`INFECT`):
  `secrets.<father>.infection` is the night he armed it; the infected player gets `secrets.<player>.infected` (the
  night) and `gainedAbilities` `["MARK","NIGHT_SPEED"]` (only shown to them), and joins the werewolves (a member of
  a couple stays in the `COUPLE` team until it breaks, then becomes a werewolf). The announced death of a player who
  had been infected (even revived since) carries `"infected":true` (`PLAYER_KILLED.infected` of the core).
- **The pack**: the players who mark (a werewolf, Warwick, the infect father, the white werewolf, an infected player)
  see each other with the team `WEREWOLF`, whatever their real team (the white werewolf, a werewolf in a couple), and
  see the marks (`GET /api/games/{id}/marks`).
- **Solo team** (`SOLO`, the assassin's team): every solo player is a side of their own, other solo players
  included (two assassins are not together, and are enough to start a lobby). A solo player only wins as the last
  one alive: `winningTeam` `SOLO`, `winners` that player alone.

**Roles in play**: `rolesInPlay` counts the living players of each role, e.g. `{"villager":2,"werewolf":1}`
(a role nobody alive has is left out), so the players know which roles are still in the game without knowing
who has them. The lobby host may hide it (`compositionVisible: false` in the lobby settings, visible by
default): `rolesInPlay` is then `null` while the game runs, and in the lobby itself only the host gets the
`roles` (`null` for everybody else, in every lobby answer, list and stream). This setting belongs to the backend
only: the core does not know it. Once the game is over, `rolesInPlay` is always shown.

With `teamsVisible: true` (off by default), a hidden composition still tells how many players each team has, by the base
team of their role (a couple or an infection does not show): `teams` in the lobby, e.g. `{"VILLAGER":4,"WEREWOLF":2}`,
and `teamsInPlay` (living players) in the game; both `null` when hidden.

With `randomTeams`, e.g. `{"VILLAGER":5,"WEREWOLF":2,"SOLO":1}`, the host only gives the size of each team: the backend
draws the roles when the game starts, and nobody knows them, not even the host (`randomRoles: true`, `roles: null` and
`teams` in the lobby; `rolesInPlay: null` and `teamsInPlay` in the game, until it is over). Every role of a team is as
likely; one with a power is drawn once (a solo one again only when they all were), the simple villager and werewolf as
often as they come. `roles`, `compositionVisible` and `teamsVisible` are then ignored.

**History of the games**: with the `postgres` profile, each game that ends is kept in PostgreSQL (tables `finished_game`
and `finished_game_player`): map, number of players, duration, sum of the weights, winning team, and for each player their
role, teams, fate and whether they won, but not who they are. The interrupted games are not kept. To see how often each team
and role wins, and adjust `composition.yml`, from the root of the repository:

```bash
docker compose exec -T db psql -U lgw -d lgw < backend/stats/balance.sql
```

With `chattySeer: true` (off by default, told to every member), every seer of the game is a `chatty_seer`: the `seer`
chosen by the host becomes one, and the drawn compositions draw a `chatty_seer` instead of a `seer`. Otherwise there is no
chatty seer: never both in the same game. A `chatty_seer` in `roles` counts as a `seer`.

With `balancedRoles: true`, the host chooses no role at all: a balanced composition is drawn when the game starts
(`balancedRoles: true`, `roles: null` and `teams: null` in the lobby, for the host too). `roles` and `randomTeams` are then
ignored; `compositionVisible` and `teamsVisible` apply once the game runs, so with `compositionVisible: false` the host
does not know the roles either. Each role has a weight in
[`composition.yml`](src/main/resources/composition.yml), above 0 if it helps the village, below 0 if it helps the werewolves, about 0 for the solo roles (against both):
random compositions are drawn until the sum of the weights is within `tolerance` of 0 (else the closest one is taken). At
least one werewolf and one villager; at most one werewolf per `players-per-werewolf` players (2.6: a single one up to 5
players, whose role is then drawn first, all as likely). Each player has a `solo-chance` to play alone, at most one per
`players-per-solo`. A role without a weight is never drawn. All but `players-per-solo` may be decimal (`0.5`). A `composition.yml` in the working directory of the
backend overrides the packaged values, one by one.

**Secret roles**: while a game runs, a player sees their own role and team only (a werewolf also sees the
`team` of the other werewolves, not their exact `role`; a seer sees the players they saw); the others' `role` and `team` are `null`, except for the
dead (a death announces the role and team of the player to everybody) and the revealed village idiot. `killedBy` is only shown to the killer, and `votedFor` only to the voter. Every role, team and killer
is shown once the game is over.

**Limited sight**: while a game runs, a living player only sees the players on the same place as them: the
others' `position` is `null` (check `alive` to tell a hidden player from a dead one). A dead player
sees every position (but not the secret teams). A logged-in player outside the game (spectator) only gets what is
public, since it may be another account of a player: no position, secret death, corpse nor secret log entry. A dead player
whose corpse still lies on the map (a secret death, not reported yet: they may still be brought back to life) sees
no place at all, only their own corpse in `corpses`, until it is reported or goes away. Every
position is shown once the game is over.

Without a logged-in player (`dev` profile without the dev login header), everything is shown and
`playerId` says who moves.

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
  -Body '{"map":"hamlet","players":["alice","bob","carol"],"roles":{"villager":2,"werewolf":1}}'
$game.players                                   # role, team and place of each player
(Invoke-RestMethod "http://localhost:8080/api/games/$($game.id)/map").edges   # where they can go
Invoke-RestMethod -Method Post "http://localhost:8080/api/games/$($game.id)/moves" -ContentType application/json `
  -Body '{"playerId":"alice","destination":"well"}'
$wolf = ($game.players | Where-Object team -eq WEREWOLF).id
# Admin kill (dev profile without a logged-in player: allowed; players use /abilities at night)
Invoke-RestMethod -Method Post "http://localhost:8080/api/games/$($game.id)/kills" -ContentType application/json `
  -Body "{`"target`":`"$wolf`"}"
Invoke-RestMethod "http://localhost:8080/api/games/$($game.id)"   # status ENDED, winners
```

bash (in Windows PowerShell 5.1, `curl` is an alias of `Invoke-WebRequest`: use `curl.exe`):

```bash
curl -s localhost:8080/api/maps
curl -s -X POST localhost:8080/api/games -H "Content-Type: application/json" \
  -d '{"map":"hamlet","players":["alice","bob","carol"],"roles":{"villager":2,"werewolf":1}}'
curl -s -X POST localhost:8080/api/games/<id>/moves -H "Content-Type: application/json" -d '{"playerId":"alice","destination":"well"}'
curl -s -X POST localhost:8080/api/games/<id>/kills -H "Content-Type: application/json" -d '{"target":"carol"}'
curl -s localhost:8080/api/games/<id>
```

## Live updates

Instead of polling, the frontend follows the list of lobbies, a lobby or a game with **Server-Sent Events**
(`GET /api/lobbies/events`, `GET /api/lobbies/{id}/events`, `GET /api/games/{id}/events`, `Accept: text/event-stream`), with the session
cookie (or the dev login headers) like any other request:

```
event:update
data:{"id":"…","status":"RUNNING","phase":"NIGHT",…}

:ping

event:gone
data:lobby:…
```

- `update`: the whole list, lobby or game, exactly as `GET` answers it to this player (secret roles and limited
  sight included). Sent at once, then after each change: any lobby created, changed or deleted for the list; member joining or leaving, settings, start, end of the
  game for a lobby; move, kill, phase, end, interruption for a game. Changes coming together are sent as one.
- `gone`: the lobby was deleted (last member left) or the game is unknown; the stream ends.
- `:ping` comments every `lgw.live.heartbeat` (20s) keep the connection open through proxies. A stream ends
  after `lgw.live.timeout` (30m): the browser opens a new one.

`GameService` and `LobbyService` announce their changes to listeners; `LiveUpdates` (package `live/`) keeps the
open streams per lobby or game and sends, on a single thread, each subscriber its own view. Behind a proxy,
turn its buffering off for these routes (nginx: `proxy_buffering off`), or the events arrive late.

## Proximity voice

With `DISCORD_BOT_TOKEN`, `DISCORD_GUILD_ID` and `DISCORD_VOICE_CATEGORY_ID`, a Discord bot moves the players between voice channels so that they
hear who is around them. Without them, or while Discord does not answer, the game works as usual, without voice.

A player joins the hub channel ("Rejoindre le jeu") once; the bot then does everything. All the channels are in the
configured category:

| Channel | Who is in it |
|---|---|
| Hub (`DISCORD_VOICE_HUB`) | whoever is neither in a lobby nor in a running game. The only one players join by themselves; back there when the game ends |
| `🐺 Salon de <host>` | the members of a lobby, until its game starts. Seen by everybody, locked: the bot lets the members in |
| `<uuid>` | in a game, a group of players who hear each other. Hidden: the list of channels would tell who is with whom |

- **Groups**: the living players of a place are a group, a player alone too (they hear nobody). The dead who see the
  whole map share one group; a dead player whose corpse is still on the map is alone (they may be brought back to life),
  and so is a dead hunter who may still shoot: they only join the dead once they shot, or once it is too late.
- **As few channels as possible**: a channel belongs to a group, not to a place, and is reused by any group of any
  game. The players who stay on a place keep their channel, those who move change; but
  players leaving together for an empty place, with nobody staying behind, keep theirs. A channel (of a lobby or a group) is created when
  somebody has to go there, and deleted as soon as nobody is in it; only the hub stays.
- **The rest of the server is left alone**: the bot creates and deletes channels in the category only, and only deletes
  those it made (recognized by their name and the permissions it gave itself on them). Other channels may live in the
  category too.
- `inVoice`, in a lobby (`GET /api/lobbies/{id}`, its answers and its stream; not in the list of lobbies) and in a game,
  lists the ids of the players who are in these channels, never in which one. `null` while the voice is off or not
  connected. Somebody joining or leaving the voice is an `update` of the streams.
- A player who is not in these channels (not in voice, or in another channel of the server) is never moved.
- Two versions of the backend side by side each manage their own channels, and share the hub. The empty channels a
  crashed backend left behind are deleted at the next start; whoever is still in one has to join the hub again.

Setup: in the Discord developer portal, open the app used for the login → Bot, copy the token, then invite the bot with
`https://discord.com/oauth2/authorize?client_id=<DISCORD_CLIENT_ID>&scope=bot&permissions=17826832` (View Channels, Manage
Channels, Connect, Move Members), create the category and put its id in `backend/.env`. If the category is private, give
the bot these permissions on it. No privileged intent is needed. The players are recognized by their Discord login, so
they need the same account on the site and in voice; with the dev login, use a Discord user id as player name.

`VoicePlan` says who should be together, `VoiceRooms` compares it with where everybody is after each change and moves the
differences, `JdaVoiceServer` talks to Discord. Discord limits how fast members are moved: a large game may take a few
seconds to settle when everybody moves at once (start of the game).

## Core socket

Protocol: see `core/README.md` ("Socket protocol"). Newline-delimited JSON in UTF-8, one JSON object
per line, serialized with Jackson. It is asynchronous: the core sends messages on its own
(`PHASE_CHANGED`, `VOTE_RESULT` and the elimination that follows it, the kill of the werewolves at the end of a night, `GAME_ENDED`, `CORE_SHUTDOWN`) and the messages of different games interleave. So the client does not
pair requests with responses: `CoreSocketClient` sends, and hands every received message to its
listeners (`CoreEventDispatcher` decodes it once for `MapService`, `RoleService` and `GameService`). `GameService`
matches each answer with the operation waiting for it (by game id, then within the game by target for
admin kills (`PLAYER_KILLED` with cause `ADMIN`), by werewolf for marks (`PLAYER_MARKED`), by voter for votes (`VOTE_CAST`), by player for moves, by event type for rejections; `GET_MARKS` gets the next `MARKS` / `QUERY_REJECTED` of its game, in order); `MapService` matches `MAP_LIST` in order and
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

If the connection is lost without `CORE_SHUTDOWN`, the backend keeps its games as they were until it reconnects. It then
asks the core which games it runs (`LIST_GAMES`): those missing from the answer (`GAME_LIST`) become `INTERRUPTED`: the core
crashed, or they ended while the connection was down. An older core does not know `LIST_GAMES`: the games stay as they were. After a clean shutdown (`CORE_SHUTDOWN`), the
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
the backend stored, plays whole games (villagers win, werewolves win, moves on the map, the mayor elected on day 1), checks the
configurations and moves the core rejects, runs games at the same time, and kills the core to check the
stored maps are still served and the backend reconnects to it once restarted.

`testsupport/FakeCore` is the fake core of the unit tests: it records the commands, answers the map
queries from a small catalog, and delivers its answers on a reader thread like the real socket client.

## Structure

```
backend/
├── src/main/java/com/lgw/backend/
│   ├── auth/      # Discord user, @CurrentUser (Discord or dev login), /api/me
│   ├── config/    # Spring Security (+ dev profile), core client and game service beans
│   ├── core/      # socket client to the core, port argument
│   │   └── protocol/  # core messages (CoreCommand, CoreEvent)
│   ├── game/      # games: REST API, GameService (state, phases, positions + matching the core's answers)
│   ├── live/      # Server-Sent Events: LiveUpdates (streams per lobby or game)
│   ├── lobby/     # lobbies: REST API, LobbyService (members, settings, start)
│   ├── map/       # map sets: REST API, MapService (copy of the core's map sets)
│   ├── role/      # roles: REST API, RoleService (copy of the core's roles)
│   └── voice/     # proximity voice: Discord bot moving the players between voice channels
├── src/main/resources/application.yml
├── src/test/      # unit, Spring slice and end-to-end tests
└── http/games.http  # manual test of a game
```
