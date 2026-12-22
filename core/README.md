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
├── domain/              # value objects: PlayerId, GameId, Team (incl. SOLO), Phase (DAY / NIGHT), GameTime (day + phase)
├── config/              # GameConfiguration + ConfigurationValidator (legality rules)
├── role/                # roles: pure data, no threads, no I/O
│   ├── Ability          # names + descriptions of what a role may do (active or passive)
│   ├── Role             # name + base team + default speed + abilities (AbilityGrant: ability + usage limit)
│   ├── UsageLimit       # how often an ability may be used (polymorphic, see below)
│   ├── StandardRoles    # villager, werewolf, idiot, seer, chatty_seer, bodyguard, warwick, assassin, witch
│   └── RoleCatalog      # every known role, by name
├── map/                 # map sets: pure data + rules, no threads, no I/O
│   ├── MapGraph         # undirected, unweighted, connected graph of places (MapNode + capacity)
│   ├── MapDefinition    # a map set: graph + spawn points per player count
│   ├── MapCatalog       # every map set, by name
│   ├── MapState         # where each living player stands in a running game (capacities enforced)
│   ├── SpawnAssigner    # random placement on the spawn points
│   └── loader/          # JSON map files bundled in src/main/resources/maps
├── game/                # pure rules, no threads, no I/O
│   ├── Game             # state of a game, applies events, day/night, detects the end
│   ├── GameFactory      # validated configuration -> GameSetup -> game (roles + spawns + map)
│   ├── Player           # a role (fixed) + a team and a speed (may change during the game) + alive/dead
│   │                    #   + when each ability was used + revoked abilities
│   ├── RoleAssigner     # random role distribution following the composition
│   ├── DayVote          # secret ballots of the current day, counted when the day ends
│   ├── NightMarks       # marks of the werewolves during the current night (MarksReport for GET_MARKS)
│   ├── MovementRules    # movement constants (20 s cooldown)
│   ├── Corpse           # what a dead player leaves where they died, for one day
│   ├── GameStart        # roles, teams, starting places, phase
│   ├── GameResult       # winning team + winners (a SOLO player wins alone)
│   ├── ability/         # what each ability does (see "Abilities" below)
│   └── event/           # GameEvent (sealed: kill, move, ability), EventOutcome, GameUpdate, DeathCause
├── session/             # concurrency
│   ├── GameSession      # one thread per game, event queue, end of thread at game end
│   ├── GameManager      # creates games, routes events, tracks running games
│   ├── PhaseScheduler   # periodic day/night ticks (ExecutorPhaseScheduler: one shared daemon thread)
│   └── GameListener     # what happens in games (start, events, updates, end)
├── protocol/            # wire messages (JSON records) + MessageCodec
├── application/         # bridge protocol <-> engine
│   ├── CommandHandler   # backend message -> GameManager call / map query (+ immediate replies)
│   ├── BackendNotifier  # GameListener -> outgoing messages
│   ├── MapViews         # map sets -> MAP_LIST / MAP_DETAILS
│   └── RoleViews        # roles -> ROLE_LIST
└── network/             # sockets
    ├── CoreServer       # accepts ONE backend at a time
    ├── BackendConnection# reads/writes newline-delimited JSON
    └── BackendLink      # routes notifications to the connected backend
```

`game.ability` belongs to the game layer: the rules act on the game only through `AbilityContext`,
which `Game` implements. Dependencies only point inward: `network → application → session → game → config/map/role/domain`.
`game`, `map`, `role` and `config` know nothing about threads, sockets or JSON (except `map.loader`, which
reads the map files).

### Game lifecycle

1. The backend may first ask which map sets and roles exist (`LIST_MAPS`, `GET_MAP`, `LIST_ROLES`).
2. The backend sends `CREATE_GAME` with the map, the players, the role composition and the phase
   duration.
3. `ConfigurationValidator` checks it; if illegal → `GAME_REJECTED`, nothing is started.
4. `GameFactory` gives a role to each player, sets their team to the base team of the role, and
   places them on the spawn points of the map; a `GameSession` thread named `game-<id>` starts and
   reports `GAME_CREATED` with the roles, teams, speeds, starting places and phase (day 1, `DAY`).
5. Every `phaseDurationSeconds` the game switches between `DAY` and `NIGHT` (`PHASE_CHANGED`; the
   day number grows when `DAY` comes back). The first switch happens one period after the start.
   When a `DAY` ends, its vote is counted first: `VOTE_RESULT`, then the `PLAYER_KILLED` of the
   eliminated player (if any), then `PHASE_CHANGED` to the `NIGHT` (unless the elimination ended
   the game). **Day 1 has no vote**: it ends with `PHASE_CHANGED` alone. When a `NIGHT` ends, the
   most marked player dies first (`PLAYER_KILLED`, `CORPSE_APPEARED`), then `PHASE_CHANGED` to the
   `DAY` (unless that death ended the game). `PHASE_CHANGED` is followed by a `CORPSE_REMOVED` for
   every corpse that lay there for one day.
6. Events (`MOVE_PLAYER`, `USE_ABILITY`, and the admin command `KILL_PLAYER`) are queued and
   applied one by one by the game thread, interleaved with the phase changes. The game, as
   referee, accepts them (`PLAYER_MOVED`, `PLAYER_KILLED`, `PLAYER_MARKED`, `VOTE_CAST`...) or rejects them
   (`EVENT_REJECTED`).
7. As soon as a single **side** has living players, the game is over (a side is a team, except
   that every `SOLO` player is a side of their own). The game checks this before
   and after every event (accepted or rejected) and every phase change, so a change of team is
   taken into account at the next event or phase change at the latest; once over, the winner never
   changes. Then `GAME_ENDED` is sent with the
   winners (every player of that team, dead or alive; only the winner for `SOLO`), then the day/night cycle and the thread
   stop and the game is forgotten (its id can be reused).

### Configuration rules

- a game id, not already used by a running game;
- at least one player, no missing nor duplicate id;
- every role of the composition exists (see `LIST_ROLES`) and its count is strictly positive;
- the players make at least 2 different sides: the base teams of the roles, each player of a
  `SOLO` role counting as a team of their own (2 assassins are enough, 1 is not);
- the composition accounts for exactly the number of players;
- the phase duration is given, in seconds, and is at least **60** (one minute,
  `ConfigurationValidator.MIN_PHASE_DURATION_SECONDS`);
- the map set exists and has spawn points for this number of players.

### Roles and teams

| role          | base team  | speed | abilities                                                                 |
|---------------|------------|-------|---------------------------------------------------------------------------|
| `villager`    | `VILLAGER` | 2     | `VOTE`                                                                    |
| `werewolf`    | `WEREWOLF` | 2     | `MARK`, `VOTE`, `NIGHT_SPEED` (passive)                                   |
| `warwick`     | `WEREWOLF` | 3     | `MARK`, `SPOT_LONERS`, `VOTE`, `NIGHT_SPEED` (passive)                    |
| `seer`        | `VILLAGER` | 2     | `SEE` (1 per phase), `VOTE`                                               |
| `chatty_seer` | `VILLAGER` | 2     | `SEE` (1 per phase), `VOTE`, `GOSSIP` (passive)                           |
| `bodyguard`   | `VILLAGER` | 2     | `PROTECT` (1 per phase), `VOTE`                                           |
| `idiot`       | `VILLAGER` | 2     | `VOTE`, `VILLAGE_IDIOT` (passive)                                         |
| `witch`       | `VILLAGER` | 2     | `RESURRECT` (1 per game), `VOTE`                                          |
| `assassin`    | `SOLO`     | 3     | `ASSASSINATE` (1 per phase, not two days in a row), `VOTE`                |

Unless stated, an ability is unlimited. Every role votes; every werewolf marks and has `NIGHT_SPEED`.
Voting is an ability like any other, so each role decides whether (and how often) it votes.

A player has a **role** (fixed for the whole game), a **team** (initially the base team of the
role) and a **speed** (initially the default speed of the role). Team and speed are stored apart
from the role so that they may change during a game; the winners are computed from the current
teams.

**Solo team**: `SOLO` is not a real team. Every player of that team plays alone, against everyone
else, other `SOLO` players included: two assassins are not together. A `SOLO` player wins only if
they are the last living player (`GAME_ENDED` with `winningTeam` `SOLO` and that player alone as
winner). It is the base team of the solo roles (the assassin).

### Abilities

`Ability` (in `role`) only names an ability; what it does is its **rule**, in `game.ability`.
`AbilityRules.of(ability)` gives the rule of every ability (an exhaustive `switch`: an ability
without a rule does not compile). Rules are stateless and shared by every game; the state (ballots,
marks, protections) lives in the game, reached through `AbilityContext`.

```
AbilityRule (sealed)
├── ActiveAbility            used by the player (USE_ABILITY)
│   ├── ResurrectAbility     any phase, a corpse on the user's place
│   └── PhaseAbility         usable during one phase only (+ optional extra condition)
│       ├── SpotLonersAbility        NIGHT, no target
│       └── TargetedAbility  + target given, known, alive, not the user (unless allowed)
│           ├── VoteAbility          DAY, from day 2
│           ├── SeeAbility           DAY
│           ├── ProtectAbility       DAY, self allowed, not the same player two days in a row
│           ├── MarkAbility          NIGHT, same place, once per target
│           └── AssassinateAbility   NIGHT, same place, kills at once (no corpse)
└── PassiveAbility           applied by the game through hooks (no-op by default)
    ├── NightSpeedAbility    onPhaseStarted: +1 speed at nightfall, -1 at daybreak
    ├── GossipAbility        afterUse: a RoleSeen is followed by a RoleAnnounced
    └── VillageIdiotAbility  onVotedOut: survives, revealed, VOTE (and itself) revoked
```

Before a rule is called, the game checks, in this order: the user exists and is alive, their role
grants the ability (`role <role> cannot use <ABILITY>`), the ability is not passive
(`<ABILITY> is passive and cannot be used`), it was not revoked (`player <id> can no longer use
<ABILITY>`), and its usage limit. The rule then checks the phase (`<ABILITY> can only be used
during the day|night`), its extra condition, and the target. After an accepted use, the passive
abilities of the user may add updates (`afterUse`).

Passive hooks: `onPhaseStarted` is called for every player of a role granting the ability, dead or
alive, revoked or not, so that a temporary effect is always undone as it was done (the night speed
never accumulates: a werewolf moves 2 times per day and 3 per night, Warwick 3 and 4).
`afterUse` and `onVotedOut` only apply to a living player whose ability was not revoked.

To add a role, combine existing abilities in `StandardRoles`. To add an ability: a constant in
`Ability`, a rule extending the right base class, a line in `AbilityRules`, and a `GameUpdate`
(+ its protocol message) if it reports something new.

### Usage limits

A role grants each of its abilities with a `UsageLimit` (`AbilityGrant`), so the same ability may be
limited differently by two roles. Each player remembers when (`GameTime`: day + phase) they used
each ability; only **accepted** uses are recorded, a rejected use costs nothing. Before applying an
ability, the game asks the limit how many uses remain at the current moment, given the past uses.

| limit                    | description   | counts the past uses...      |
|--------------------------|---------------|------------------------------|
| `UsageLimit.unlimited()` | `unlimited`   | never                        |
| `UsageLimit.perPhase(n)` | `n per phase` | of the current day, or night |
| `UsageLimit.perGame(n)`  | `n per game`  | of the whole game            |
| `UsageLimit.everyOtherPhase()` | `1 per phase, not two days in a row` | of the current phase and of the same phase the day before |

`perPhase` and `perGame` extend `CountingLimit` ("at most n uses per window"): a new kind of count
(per day, every other night...) only defines which past uses fall in the current window. Any other
rule implements `UsageLimit` directly. A night-only ability with `perPhase(1)` is once per night.
A limit counts the accepted uses of an ability: for `MARK`, each mark is one use.

### Event rules

- `KILL_PLAYER` is an **administration command** (used by admins during a game, not by players):
  rejected if the game is unknown/over, the target is unknown, or already dead. It ignores the
  phase. A dead player leaves the map (their place is freed). `killerId` is `null`, `cause` is
  `ADMIN`; the player leaves a corpse.
- **Corpses**: a dead player leaves a **corpse** on the place where they died (`CORPSE_APPEARED`,
  right after `PLAYER_KILLED`), except when the village votes them out (`VOTE`) or the assassin kills
  them (`ASSASSIN`) (`DeathCause.leavesCorpse()`). A corpse lies there for **one day**: it disappears
  when the phase of the death comes back the next day (`CORPSE_REMOVED`, right after that
  `PHASE_CHANGED`). The victim of the werewolves (who dies when night `n` ends) thus lies there
  during day `n + 1`. A corpse takes no room on the place. When a player dies, their ballot, their
  marks and their protection, and those against them, are dropped (so nothing of it counts again if
  they come back to life).
- `USE_ABILITY` is how players act in the game. Rejected if the game is unknown/over, the ability
  is unknown, the player is unknown or dead, their role does not have the ability, or its usage
  limit is reached (`<ABILITY> already used (limit: <description>)`).
  - `MARK` (werewolf): only during the `NIGHT`; needs a target that exists, is not the player
    themselves, is alive and stands on the **same place** at the time of the mark (the mark stays
    if the target moves away afterwards). A werewolf may mark **as many players as it likes**, but
    each player only once (`player <id> is already marked by <werewolf>`); another werewolf
    included. The answer is `PLAYER_MARKED`; nobody dies right away.
  - `VOTE` (every role): only during the `DAY`, **from day 2** (`there is no VOTE on
    the first day`; `Game.FIRST_VOTE_DAY`); needs a target that exists, is not
    the player themselves and is alive, **wherever** they stand. Voting again the same day
    replaces the previous vote. The answer is `VOTE_CAST`, which names the voter only: votes stay
    secret until the end of the day.
- **End of the vote**, when the `DAY` ends: only the votes of living voters against living players
  count (a vote of or against a player who died during the day is dropped). `VOTE_RESULT` reveals
  the number of votes against each player who got at least one. The only most voted player is
  eliminated (`PLAYER_KILLED` with `cause` `VOTE`, `killerId` `null`); nobody is eliminated on a tie
  or without votes. The ballots are then cleared for the next day.
  - `SEE` (seer, chatty seer): only during the `DAY` (day 1 included), once per day; needs a
    target that exists, is not the player themselves and is alive, wherever they stand. The answer
    is `ROLE_SEEN` (**for the seer only**: target and role). For the chatty seer (`GOSSIP`), it is
    followed by `ROLE_ANNOUNCED` (**for every player**: the role only, neither the target nor the seer).
  - `PROTECT` (bodyguard): only during the `DAY`, once per day; needs a living target, **the
    bodyguard included**, wherever they stand. The answer is `PLAYER_PROTECTED` (**for the bodyguard
    only**). The protection holds until the end of the following night. The bodyguard cannot
    protect the same player (themselves included) **two days in a row** (`player <id> cannot be
    protected two days in a row`); after a day without protection, they may again.
  - `SPOT_LONERS` (Warwick): only during the `NIGHT`, unlimited, no target (a given one is
    ignored). The answer is `LONERS_SPOTTED` (**for Warwick only**): the places where exactly one
    living player stands at that moment (Warwick included, if alone), in map order.
  - `ASSASSINATE` (assassin): only during the `NIGHT`, once per night and **never two nights in a
    row** (`everyOtherPhase`); needs a living target, not the assassin, on the **same place**. The
    target dies at once: `PLAYER_KILLED` with `cause` `ASSASSIN` and the assassin as `killerId`, and
    **no corpse**. The bodyguard does not protect from it.
  - `RESURRECT` (witch): during the `DAY` or the `NIGHT`, **once per game**; needs a dead player
    whose corpse lies on the **witch's place** (`player <id> is alive`, `player <id> left no
    corpse`, `the corpse of <id> is not on your place`), and room on that place (`place <p> is
    full`). The player comes back to life there with their role, team and speed; their corpse is
    gone. The answer is `PLAYER_REVIVED` (**for the whole village**).
- **Elimination of the village idiot** (`VILLAGE_IDIOT`): the first time the vote designates the
  idiot, they do not die: `VOTE_RESULT` (with them as `eliminatedId`) is followed by
  `IDIOT_REVEALED` (**for the whole village**) instead of `PLAYER_KILLED`; they stay on the map and
  lose `VOTE` for the rest of the game. If the village designates them again, they die. Werewolves
  and admins kill them normally.
- **Kill of the werewolves**, when the `NIGHT` ends: only the marks of living werewolves on living
  players count. The player marked by the most werewolves dies (`PLAYER_KILLED` with `cause`
  `WEREWOLVES`, `killerId` `null`); on a tie, the victim is **drawn at random** among the tied
  players; nobody dies if nobody is marked. **Nobody dies either if the victim is protected** by a
  bodyguard still alive at the end of the night (no other victim is drawn). The marks and the
  protections are then cleared for the next night.
- `MOVE_PLAYER` is rejected if the game is unknown/over, the player is unknown or dead, the
  destination is unknown, not adjacent to the current place (staying is not a move), full, if the
  player already moved as many times as their **speed** during the current phase (`player <id> has
  no move left this phase (speed: <n>)`; the count starts again with every day and every night), or
  if the player moved less than **20 s** ago (`MovementRules.MOVE_COOLDOWN`, whatever the speed,
  also across a phase change). The first move of a player needs no wait; a rejected move costs no
  move and does not start the cooldown.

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
| `CREATE_GAME` | `gameId`, `map`, `players` (string[]), `roles` (role name → count), `phaseDurationSeconds` (int ≥ 60) |
| `MOVE_PLAYER` | `gameId`, `playerId`, `destination`                           |
| `USE_ABILITY` | `gameId`, `playerId`, `ability`, `target` (optional)          |
| `KILL_PLAYER` | `gameId`, `target` — admin command                            |
| `LIST_MAPS`   | —                                                             |
| `GET_MAP`     | `map`                                                         |
| `LIST_ROLES`  | —                                                             |
| `GET_MARKS`   | `gameId` — answered once every message sent before it for this game is handled |

```json
{"type":"LIST_MAPS"}
{"type":"GET_MAP","map":"village"}
{"type":"LIST_ROLES"}
{"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3","p4","p5"],"roles":{"villager":3,"werewolf":2},"phaseDurationSeconds":120}
{"type":"MOVE_PLAYER","gameId":"g1","playerId":"p1","destination":"square"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"MARK","target":"p1"}
{"type":"GET_MARKS","gameId":"g1"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p2","ability":"VOTE","target":"p4"}
{"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
```

Role names: `villager`, `werewolf`, `idiot`, `seer`, `chatty_seer`, `bodyguard`, `warwick`,
`assassin`, `witch`. Team names: `VILLAGER`, `WEREWOLF`, `SOLO`. Ability names: `MARK`, `VOTE`,
`SEE`, `PROTECT`, `ASSASSINATE`, `RESURRECT`, `SPOT_LONERS`
(`NIGHT_SPEED`, `GOSSIP` and `VILLAGE_IDIOT` are passive: they cannot be used).

### Core → backend

| type             | fields                                              | when                                   |
|------------------|-----------------------------------------------------|----------------------------------------|
| `GAME_CREATED`   | `gameId`, `map`, `roles` (player id → role name), `teams` (player id → team name), `speeds` (player id → speed), `positions` (player id → place), `phase`, `day`, `phaseDurationSeconds` | game thread started |
| `GAME_REJECTED`  | `gameId`, `reason`                                  | illegal configuration                  |
| `PLAYER_KILLED`  | `gameId`, `playerId`, `killerId` (the assassin for `ASSASSIN`, otherwise `null`), `cause` (`ADMIN`/`WEREWOLVES`/`VOTE`/`ASSASSIN`) | a player died (not sent for a protected victim nor for the first elimination of the idiot) |
| `CORPSE_APPEARED` | `gameId`, `playerId`, `place`                      | right after a `PLAYER_KILLED` that leaves a corpse — for the whole village |
| `CORPSE_REMOVED` | `gameId`, `playerId`, `place`                       | one day after the death, right after `PHASE_CHANGED` — for the whole village |
| `PLAYER_REVIVED` | `gameId`, `reviverId` (the witch), `playerId`, `place` | `RESURRECT` accepted — for the whole village |
| `PLAYER_MARKED`  | `gameId`, `playerId` (the werewolf), `target`       | mark accepted                          |
| `MARKS`          | `gameId`, `phase`, `day`, `marks` (marked player id → werewolf ids, only marked players) | answer to `GET_MARKS` |
| `QUERY_REJECTED` | `gameId`, `query` (e.g. `GET_MARKS`), `reason`      | query on an unknown/finished game      |
| `ROLE_SEEN`      | `gameId`, `playerId` (the seer), `target`, `role`   | `SEE` accepted — for the seer only     |
| `ROLE_ANNOUNCED` | `gameId`, `role` (no player)                        | after the `ROLE_SEEN` of a chatty seer — for every player |
| `PLAYER_PROTECTED` | `gameId`, `playerId` (the bodyguard), `target`    | `PROTECT` accepted — for the bodyguard only |
| `IDIOT_REVEALED` | `gameId`, `playerId`                                | village idiot voted out, after `VOTE_RESULT` — for the whole village |
| `LONERS_SPOTTED` | `gameId`, `playerId`, `places` (string[], map order) | `SPOT_LONERS` accepted — for that player only |
| `VOTE_CAST`      | `gameId`, `playerId` (the voter; no target)         | vote accepted                          |
| `VOTE_RESULT`    | `gameId`, `day`, `votes` (player id → count, only players with votes), `eliminatedId` (`null` on a tie / no vote) | end of each day from day 2, before `PHASE_CHANGED` |
| `PHASE_CHANGED`  | `gameId`, `phase` (`DAY`/`NIGHT`), `day`            | every `phaseDurationSeconds`           |
| `PLAYER_MOVED`   | `gameId`, `playerId`, `from`, `to`                  | move accepted                          |
| `EVENT_REJECTED` | `gameId`, `eventType`, `reason`                     | event refused (state unchanged)        |
| `GAME_ENDED`     | `gameId`, `winningTeam` (`SOLO` for a solo winner), `winners` (string[]) | one side left, thread destroyed |
| `ERROR`          | `reason`                                            | malformed message / connection refused |
| `CORE_SHUTDOWN`  | `reason`, `interruptedGames` (string[])             | core stopping: last message, then EOF  |
| `MAP_LIST`       | `maps` (`name`, `description`, `playerCounts`)[]    | answer to `LIST_MAPS`                  |
| `MAP_DETAILS`    | `name`, `description`, `nodes` (`name`, `capacity`)[], `edges` (place pairs), `spawns` (player count → places) | answer to `GET_MAP` |
| `MAP_NOT_FOUND`  | `map`, `reason`                                     | `GET_MAP` on an unknown map            |
| `ROLE_LIST`      | `roles` (`name`, `baseTeam`, `defaultSpeed`, `abilities` (`name`, `description`, `limit` (`passive` for a passive one), `passive`)[])[] | answer to `LIST_ROLES` |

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

- **Unit**: one test class per production class (`domain`, `config`, `map`, `role`, `game`,
  `session`, `protocol`, `application`, `network`); `BundledMapsTest` checks the shipped map sets.
  Time is controlled with `MutableClock` (movement cooldown) and the day/night cycle with
  `ManualPhaseScheduler` (ticks fired by the test).
- **Integration**: `CoreServerIntegrationTest` (real sockets + real engine) and
  `CoreApplicationIntegrationTest` (fully wired application, concurrent games, `main` launched
  in a separate JVM).
- Helpers in `src/test/java/com/lgw/core/testsupport` (fake backend client, recording listener).
- **Logs of the test runs go to `<tmp>/lgw-core-tests.log`** (overwritten at each run), not to the
  console: `TestLoggingConfiguration` (a JUnit `LauncherSessionListener` registered in
  `META-INF/services`) loads `src/test/resources/logging-test.properties` before any test.
  The output of the JVMs started by the tests goes to a `@TempDir` file as well.
