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
├── domain/              # value objects: PlayerId, GameId, Team (incl. SOLO, COUPLE), Phase (DAY / NIGHT), GameTime (day + phase)
├── config/              # GameConfiguration + ConfigurationValidator (legality rules)
├── role/                # roles: pure data, no threads, no I/O
│   ├── Ability          # names + descriptions of what a role may do (active or passive)
│   ├── AbilityPackage   # what a player "is" (WEREWOLF): a set of abilities that go together
│   ├── Role             # name + base team + default speed + packages + own abilities (AbilityGrant: ability + usage limit)
│   ├── UsageLimit       # how often an ability may be used (polymorphic, see below)
│   ├── StandardRoles    # villager, werewolf, idiot, seer, chatty_seer, bodyguard, warwick, assassin, witch,
│   │                    #   bear_tamer, hunter, cupid, kira, infect_father, trickster_werewolf, white_werewolf,
│   │                    #   little_girl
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
│   │                    #   + when each ability was used + revoked / gained abilities + couple
│   ├── Couple           # two lovers who die together + other members (e.g. the cupid)
│   ├── RoleAssigner     # random role distribution following the composition
│   ├── DayVote          # secret ballots of the current day, counted when the day ends
│   ├── NightMarks       # marks of the werewolves during the current night (MarksReport for GET_MARKS)
│   ├── NightState       # all that is recorded for the end of the night (marks, protections, infections, dawn kills)
│   ├── DeathResolver    # a death and what follows (corpse, grief, couple, death abilities), revival
│   ├── VictoryRules     # sides, end of the game and winners
│   ├── MovementRules    # movement constants (shortest and default cooldown)
│   ├── Corpse           # what a dead player leaves where they died, for one day
│   ├── GameStart        # roles, teams, starting places, phase
│   ├── GameResult       # winning team + winners (a SOLO player wins alone; none for a draw)
│   ├── ability/         # what each ability does (see "Abilities" below)
│   └── event/           # GameEvent (sealed: kill, move, ability, couple message), EventOutcome, GameUpdate, DeathCause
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
2. The backend sends `CREATE_GAME` with the map, the players, the role composition, the phase
   duration and, optionally, the move cooldown.
3. `ConfigurationValidator` checks it; if illegal → `GAME_REJECTED`, nothing is started.
4. `GameFactory` gives a role to each player, sets their team to the base team of the role, and
   places them on the spawn points of the map; a `GameSession` thread named `game-<id>` starts and
   reports `GAME_CREATED` with the roles, teams, speeds, starting places and phase (day 1, `DAY`).
5. Every `phaseDurationSeconds` the game switches between `DAY` and `NIGHT` (`PHASE_CHANGED`; the
   day number grows when `DAY` comes back). The first switch happens one period after the start.
   When a `DAY` ends, its vote is counted first: `VOTE_RESULT`, then the `PLAYER_KILLED` of the
   eliminated player (if any), then `PHASE_CHANGED` to the `NIGHT` (unless the elimination ended
   the game). The vote of **day 1 elects the mayor** instead: `MAYOR_ELECTED`, then
   `PHASE_CHANGED`. On a tie from day 2, a living mayor first gets up to 30 s to decide
   (`TIE_BREAK_STARTED`, see Mayor). When a `NIGHT` ends, the
   hunters learn how many werewolves marked them (`MARKS_COUNTED`), then the most marked player dies
   (`PLAYER_KILLED`, `CORPSE_APPEARED`) or is infected (`PLAYER_INFECTED`, `INFECTION_ANNOUNCED`),
   then the victims scheduled for dawn die (Kira, white werewolf, in the order they acted), then
   `PHASE_CHANGED` to the `DAY` (unless a death ended the game). `PHASE_CHANGED` is followed by a
   `CORPSE_REMOVED` for every corpse that lay there for one day, then by the announcements of the new
   phase (`BEAR_GROWLED`). The full order is in [RESOLUTION_ORDER.md](RESOLUTION_ORDER.md).
   **Skipping a phase**: each living player may vote to skip the rest of the phase, or withdraw their
   vote (`SKIP_PHASE` → `PHASE_SKIP_VOTED`). As soon as every living player wants it (also when the last
   one who did not vote dies), the phase ends exactly as above, and the next one lasts its full
   duration from there. The votes only last one phase.
6. Events (`MOVE_PLAYER`, `USE_ABILITY`, and the admin command `KILL_PLAYER`) are queued and
   applied one by one by the game thread, interleaved with the phase changes. The game, as
   referee, accepts them (`PLAYER_MOVED`, `PLAYER_KILLED`, `PLAYER_MARKED`, `VOTE_CAST`...) or rejects them
   (`EVENT_REJECTED`).
7. As soon as a single **side** has living players, the game is over (a side is a team, except
   that every `SOLO` player is a side of their own, and every couple too). If several players die at
   once and **nobody** is left alive, the game ends in a **draw** (`winningTeam` `null`, no winner).
   The game checks this before
   and after every event (accepted or rejected) and every phase change, so a change of team is
   taken into account at the next event or phase change at the latest; once over, the winner never
   changes. Then `GAME_ENDED` is sent with the
   winners (every player of that team, dead or alive; only the winner for `SOLO`; the members of the
   couple for `COUPLE`), then the day/night cycle and the thread
   stop and the game is forgotten (its id can be reused).

### Configuration rules

- a game id, not already used by a running game;
- at least one player, no missing nor duplicate id;
- every role of the composition exists (see `LIST_ROLES`) and its count is strictly positive;
- the players make at least 2 different sides: the base teams of the roles, each player of a
  `SOLO` role counting as a team of their own (2 assassins are enough, 1 is not);
- the composition accounts for exactly the number of players;
- with a random couple: at least 3 players, and no role with `PAIR` (cupid);
- the phase duration is given, in seconds, and is at least **60** (one minute,
  `ConfigurationValidator.MIN_PHASE_DURATION_SECONDS`);
- the map set exists and has spawn points for this number of players.

### Roles and teams

| role          | base team  | speed | abilities                                                                 |
|---------------|------------|-------|---------------------------------------------------------------------------|
| `villager`    | `VILLAGER` | 2     | `VOTE`                                                                    |
| `werewolf`    | `WEREWOLF` | 2     | `WEREWOLF` package, `VOTE`                                                |
| `warwick`     | `WEREWOLF` | 3     | `WEREWOLF` package, `SPOT_LONERS`, `VOTE`                                 |
| `seer`        | `VILLAGER` | 2     | `SEE` (1 per phase), `VOTE`                                               |
| `chatty_seer` | `VILLAGER` | 2     | `SEE` (1 per phase), `VOTE`, `GOSSIP` (passive)                           |
| `bodyguard`   | `VILLAGER` | 2     | `PROTECT` (1 per phase), `VOTE`                                           |
| `idiot`       | `VILLAGER` | 2     | `VOTE`, `VILLAGE_IDIOT` (passive)                                         |
| `witch`       | `VILLAGER` | 2     | `RESURRECT` (1 per game), `VOTE`                                          |
| `assassin`    | `SOLO`     | 3     | `ASSASSINATE` (1 per phase, not two days in a row), `VOTE`                |
| `bear_tamer`  | `VILLAGER` | 2     | `VOTE`, `GROWL` (passive)                                                 |
| `hunter`      | `VILLAGER` | 2     | `SHOOT` (1 per game, once dead), `VOTE`, `SENSE_MARKS` (passive)          |
| `little_girl` | `VILLAGER` | 2     | `COUNT_PLAYERS`, `VOTE`                                                   |
| `cupid`       | `SOLO`     | 2     | `PAIR` (1 per game, first night), `VOTE`                                  |
| `kira`        | `SOLO`     | 3     | `GUESS` (1 per phase), `VOTE`                                             |
| `infect_father` | `WEREWOLF` | 2   | `WEREWOLF` package, `INFECT` (1 per game), `VOTE`                         |
| `trickster_werewolf` | `WEREWOLF` | 2 | `WEREWOLF` package, `TELEPORT` (1 per phase), `VOTE`                 |
| `white_werewolf` | `SOLO`  | 2     | `WEREWOLF` package, `DEVOUR` (1 per phase, not two days in a row), `VOTE` |

Unless stated, an ability is unlimited. Every role votes.
Voting is an ability like any other, so each role decides whether (and how often) it votes.

A player has a **role** (fixed for the whole game), a **team** (initially the base team of the
role) and a **speed** (initially the default speed of the role). Team and speed are stored apart
from the role so that they may change during a game; the winners are computed from the current
teams.

**Being vs. playing for a team**: these are two different questions, and the vocabulary matters.

- A player **is** a werewolf when they hold the `WEREWOLF` **package** (`player.is(AbilityPackage.WEREWOLF)`),
  from their role or gained during the game. A package (`AbilityPackage`) is a set of abilities that go
  together: `WEREWOLF` = `MARK` + `NIGHT_SPEED` (passive).
- A player is **in the werewolf team** when `player.team()` is `WEREWOLF`: it only says who they win with.

The white werewolf is a werewolf in the `SOLO` team; a werewolf in a couple is a werewolf in the `COUPLE`
team; an infected player becomes a werewolf **and** joins the werewolf team. A rule about what players are
(the bear's `GROWL`) must look at the package; a rule about who wins must look at the team. Packages are
internal to the core: `ROLE_LIST` lists the abilities of a role one by one, those of its packages first.

**Solo team**: `SOLO` is not a real team. Every player of that team plays alone, against everyone
else, other `SOLO` players included: two assassins are not together. A `SOLO` player wins only if
they are the last living player (`GAME_ENDED` with `winningTeam` `SOLO` and that player alone as
winner). It is the base team of the solo roles (the assassin, Kira, the white werewolf, the cupid).
The **cupid** only plays alone until they form a couple: they then win with it and, if it breaks, are in the
`VILLAGER` team. A cupid who formed no couple during the first night stays alone.

**Couples**: `COUPLE` is not a single team either: it is the team of the members of a couple, and
**each couple is a side of its own** (two couples never win together). A couple is built on two
**lovers** (chosen by a cupid, `PAIR`): when one dies, whatever the cause, the other dies at once
(`PLAYER_KILLED` with `cause` `LOVE`, with a corpse) and the couple is **broken**. A couple may hold
other members, who are not lovers (the cupid who formed it joins it): they win with the couple but
do not die with it. A player is in one couple at most. Each member keeps the team they are
**supposed to have** (their own team, initially the base team of their role), which may change while
they are in the couple (e.g. infected: it becomes `WEREWOLF`, and the member gains `MARK` and
`NIGHT_SPEED`, but still plays and wins with the couple). When the couple breaks, **every member, dead
or alive, lovers included**, leaves it and gets back the team they are supposed to have
(`COUPLE_LEFT` for each of them): a dead lover then wins with that team, dead or alive, and a lover
brought back to life by the witch is not in the couple any more. The couple wins when only its members are left alive (`GAME_ENDED` with
`winningTeam` `COUPLE` and its members, lovers first, dead or alive). The two living
lovers of a couple may write to each other at will (`SEND_COUPLE_MESSAGE` → `COUPLE_MESSAGE`); when a
player becomes a lover, they are told with the name of the other lover (`COUPLE_FORMED`).

**Random couple**: with `randomCouple` in `CREATE_GAME`, two players drawn at random, whatever their roles, are lovers
from the start: their two `COUPLE_FORMED` follow `GAME_CREATED` (whose teams are still those of the roles). Nobody else
is in the couple. It needs at least 3 players, and no cupid in the composition.

### Abilities

`Ability` (in `role`) only names an ability; what it does is its **rule**, in `game.ability`.
`AbilityRules.of(ability)` gives the rule of every ability (an exhaustive `switch`: an ability
without a rule does not compile). Rules are stateless and shared by every game; the state (ballots,
marks, protections) lives in the game, reached through `AbilityContext`.

```
AbilityRule (sealed)
├── ActiveAbility            used by the player (USE_ABILITY), with an AbilityTarget (player, second player, role)
│   ├── ResurrectAbility     any phase, a corpse on the user's place
│   ├── ShootAbility         usableWhenDead: any phase, only once dead, until the end of the phase after the death
│   └── PhaseAbility         usable during one phase only (+ optional extra condition)
│       ├── SpotLonersAbility        NIGHT, no target
│       ├── CountPlayersAbility      NIGHT, no target
│       ├── PairAbility              NIGHT of day 1, two different living players in no couple
│       ├── GuessAbility             NIGHT, a living player + a role name; right → dies at dawn
│       ├── InfectAbility            NIGHT, no target; the victim of the werewolves is infected
│       └── TargetedAbility  + target given, known, alive, not the user (unless allowed)
│           ├── VoteAbility          DAY (day 1: election of the mayor)
│           ├── SeeAbility           DAY
│           ├── ProtectAbility       DAY, self allowed, not the same player two days in a row
│           ├── MarkAbility          NIGHT, same place, once per target
│           ├── AssassinateAbility   NIGHT, same place, kills at once (no corpse)
│           └── DevourAbility        NIGHT, same place, dies at dawn
└── PassiveAbility           applied by the game through hooks (no-op by default)
    ├── NightSpeedAbility    onPhaseStarted: +1 speed at nightfall, -1 at daybreak (only if given)
    ├── GossipAbility        afterUse: a RoleSeen is followed by a RoleAnnounced
    ├── VillageIdiotAbility  onVotedOut: survives, revealed, VOTE (and itself) revoked
    ├── SenseMarksAbility    onNightEnded: number of werewolves who marked the owner
    └── GrowlAbility         afterPhaseStarted: at daybreak, number of werewolves on the owner's place
```

Before a rule is called, the game checks, in this order: the user exists and is alive (unless the
rule is `usableWhenDead`), they hold the ability, from their role or gained during the game
(`role <role> cannot use <ABILITY>`), the ability is not passive
(`<ABILITY> is passive and cannot be used`), it was not revoked (`player <id> can no longer use
<ABILITY>`), and its usage limit. The rule then checks the phase (`<ABILITY> can only be used
during the day|night`), its extra condition, and the target. After an accepted use, the passive
abilities of the user may add updates (`afterUse`), if the user is still alive.

Passive hooks: `onPhaseStarted` is called for every player of a role granting the ability, dead or
alive, revoked or not, so that a temporary effect is always undone as it was done (the night speed
never accumulates: a werewolf moves 2 times per day and 3 per night, Warwick 3 and 4; the bonus is
only removed if it was given, so a player infected during a night is not slowed down at daybreak).
`afterUse`, `onVotedOut`, `onNightEnded` and `afterPhaseStarted` only apply to a living player whose
ability was not revoked.

A player may **gain** abilities their role does not grant: an infected player gains the `WEREWOLF`
package (`MARK` and `NIGHT_SPEED`). When a player dies holding an ability usable when
dead that they may still use (the hunter's `SHOOT`), they are told (`DEATH_ABILITY_AVAILABLE`).

To add a role, combine existing packages and abilities in `StandardRoles`. To add an ability: a constant in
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
  `ADMIN`; the player leaves a corpse. Like every death, it kills the other lover of a lover.
- **Corpses**: a dead player leaves a **corpse** on the place where they died (`CORPSE_APPEARED`,
  right after `PLAYER_KILLED`), except when the village votes them out (`VOTE`) or the assassin kills
  them (`ASSASSIN`) (`DeathCause.leavesCorpse()`). A corpse lies there for **one day**: it disappears
  when the phase of the death comes back the next day (`CORPSE_REMOVED`, right after that
  `PHASE_CHANGED`), or as soon as the backend sends `REMOVE_CORPSE` (it was reported; same answer). The victim of the werewolves (who dies when night `n` ends) thus lies there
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
  - `VOTE` (every role): only during the `DAY`: for a mayor on day 1, against a player from
    day 2 (`Game.FIRST_VOTE_DAY`), and no more once the mayor is breaking a tie; needs a target that exists, is not
    the player themselves and is alive, **wherever** they stand. Voting again the same day
    replaces the previous vote. The answer is `VOTE_CAST`, which names the voter only: votes stay
    secret until the end of the day.
- **End of the vote**, when the `DAY` ends: only the votes of living voters against living players
  count (a vote of or against a player who died during the day is dropped). `VOTE_RESULT` reveals
  the number of votes against each player who got at least one. The only most voted player is
  eliminated (`PLAYER_KILLED` with `cause` `VOTE`, `killerId` `null`); nobody is eliminated
  without votes, or on a tie the mayor does not break. The ballots are then cleared for the next day.
- **Mayor**: at the end of day 1, the most voted player becomes mayor (`MAYOR_ELECTED`, with the
  number of votes); drawn at random on a tie, nobody without votes.
  - **Tie** (from day 2): if the mayor is alive, `TIE_BREAK_STARTED` lists the tied players and the
    day goes on for 30 s at most (`Game.TIE_BREAK_DURATION`, never longer than a phase), without
    votes. `BREAK_TIE` by the mayor names one of them (possibly themselves): `VOTE_RESULT`, the
    elimination and the night follow at once. Without a choice in time, or if the mayor or every
    tied player dies meanwhile, nobody is eliminated. Without a living mayor, a tie eliminates nobody.
  - **Succession**: a dead mayor whose corpse is gone (or who left none) gets `SUCCESSION_OPENED` and
    may name a living player with `NAME_SUCCESSOR` (`MAYOR_NAMED`) within 30 s
    (`Game.SUCCESSION_DURATION`), whatever the phase; the successor is then drawn at random among the
    living players. Until then, nobody else is mayor. A mayor brought back to life stays mayor.
  - `SEE` (seer, chatty seer): only during the `DAY` (day 1 included), once per day; needs a
    target that exists, is not the player themselves, is alive and stands **on the same place**. The answer
    is `ROLE_SEEN` (**for the seer only**: target and role). For the chatty seer (`GOSSIP`), it is
    followed by `ROLE_ANNOUNCED` (**for every player**: the role only, neither the target nor the seer).
  - `PROTECT` (bodyguard): only during the `DAY`, once per day; needs a living target, **the
    bodyguard included**, **on the same place**. The answer is `PLAYER_PROTECTED` (**for the bodyguard
    only**). The protection holds until the end of the following night. The bodyguard cannot
    protect the same player (themselves included) **two days in a row** (`player <id> cannot be
    protected two days in a row`); after a day without protection, they may again.
  - `SPOT_LONERS` (Warwick): only during the `NIGHT`, unlimited, no target (a given one is
    ignored). The answer is `LONERS_SPOTTED` (**for Warwick only**): the places where exactly one
    living player stands at that moment (Warwick included, if alone), in map order.
  - `COUNT_PLAYERS` (little girl): only during the `NIGHT`, unlimited, no target (a given one is
    ignored). The answer is `PLAYERS_COUNTED` (**for the little girl only**): how many living players
    stand on every place at that moment (0 included, herself included), but not who.
  - `ASSASSINATE` (assassin): only during the `NIGHT`, once per night and **never two nights in a
    row** (`everyOtherPhase`); needs a living target, not the assassin, on the **same place**. The
    target dies at once: `PLAYER_KILLED` with `cause` `ASSASSIN` and the assassin as `killerId`, and
    **no corpse**. The bodyguard does not protect from it.
  - `SHOOT` (hunter): **only once dead**, during the phase of the death or the next one (`SHOOT can
    only be used after your death`, `SHOOT can only be used until the end of the phase after your
    death`), **once per game**; needs a living target, not the hunter, **wherever** they stand. The
    target dies at once: `PLAYER_KILLED` with `cause` `HUNTER` and the hunter as `killerId`, with a
    corpse. A hunter brought back to life who has not shot may shoot after their next death.
  - `PAIR` (cupid): only during the **first night** (`PAIR can only be used during the first night`),
    **once per game**; needs `target` and `secondTarget` (`PAIR needs a second target`): two different
    living players (`the two lovers must be different players`), the cupid included, wherever they
    stand, in no couple yet (`player <id> is already in a couple`). They become the lovers of a new
    couple (numbered from 1 in the game): `COUPLE_FORMED` for each lover, with the other one. The
    cupid then joins the couple (`COUPLE_JOINED`), unless already in one (e.g. a lover).
  - `GUESS` (Kira): only during the `NIGHT`, **once per night**; needs a living target, not Kira,
    wherever they stand, and a `role` (`GUESS needs a role`). The answer is `ROLE_GUESSED` (**for Kira
    only**), whether right or wrong. If the role name is exactly the role of the target, the target
    dies **when the night ends** (`PLAYER_KILLED` with `cause` `KIRA` and Kira as `killerId`, with a
    corpse), if both are still alive then. The bodyguard does not protect from it.
  - `TELEPORT` (trickster werewolf): only during the `NIGHT`, once per night; needs a `place` of the map
    (`TELEPORT needs a place`, `unknown place: <name>`), adjacent or not, and no target. Every living player standing
    there, **the trickster included**, goes to a random place that is not full, other than this one, each drawn on
    their own. Whoever finds every other place full stays; if nobody can leave, the use is refused (`every other
    place is full`). It is not one of their moves: neither their speed nor their cooldown is touched. The answer is
    one `PLAYER_TELEPORTED` per player (**for that player**, who is not told who did it), then `PLACE_SCATTERED`
    (**for the trickster**, who is not told whom it moved). An empty place is accepted, and the use is spent.
  - `INFECT` (infect father): only during the `NIGHT`, **once per game**, no target. The answer is
    `INFECTION_ARMED` (**for the infect father only**). When the night ends, if the infect father is
    still alive, the victim of the werewolves is **infected instead of killed**: they join the
    werewolf team (their role does not change; for a member of a couple, the team they are supposed to
    have becomes `WEREWOLF` while they stay in the `COUPLE` team), gain `MARK` and `NIGHT_SPEED`, and
    are told
    (`PLAYER_INFECTED`, **for that player only**); every player learns that someone was infected
    (`INFECTION_ANNOUNCED`, nobody named). A protected victim is neither killed nor infected; without
    victim, the infection is lost.
  - `DEVOUR` (white werewolf): only during the `NIGHT`, once per night and **never two nights in a
    row**; needs a living target, not the white werewolf, on the **same place**. The answer is
    `PREY_CHOSEN` (**for the white werewolf only**); the target dies **when the night ends**, after the
    victim of the werewolves (`PLAYER_KILLED` with `cause` `WHITE_WEREWOLF`, with a corpse), if both
    are still alive then. The bodyguard does not protect from it.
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
- **Passive abilities**: `SENSE_MARKS` (hunter): when each night ends, before its deaths, the living
  hunter learns how many living werewolves marked them (`MARKS_COUNTED`, **for the hunter only**,
  0 included). `GROWL` (bear tamer): when each day starts (from day 2: day 1 starts with the game),
  the number of living werewolves (whoever is a werewolf, whatever their team: the white werewolf, a werewolf
  in a couple, an infected player, even the tamer) on the place of the living bear tamer is announced
  (`BEAR_GROWLED`, **for every player**, with the tamer and the place).
- **Couple chat** (`SEND_COUPLE_MESSAGE`): only a living lover of an unbroken couple (`player <id> is
  not a lover of a couple`), any phase, unlimited; the text must not be blank (`message is empty`)
  nor longer than 500 characters (`message is too long (at most 500 characters)`). The answer is
  `COUPLE_MESSAGE` (**for both lovers**).
- **End of the night**: all the victims are chosen first (the victim of the werewolves, then the deaths
  scheduled by living white werewolves and Kiras), then they die, so a killer who dies at dawn still
  kills; a player is never killed twice. Two last players may thus kill each other: a draw.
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
  if the player moved less than the **move cooldown** ago (`moveCooldownSeconds` of the game, 20 s by
  default, from 1 s to the phase duration; whatever the speed, also across a phase change). The first move of a player needs no wait; a rejected move costs no
  move and does not start the cooldown.

## Map sets

Bundled in `src/main/resources/maps/`, listed in `index.txt`, loaded at startup (the core refuses
to start, exit code `1`, if one is invalid). Currently: `hamlet` (2–4 players) and `village`
(2–8 players).

```json
{
  "name": "village",
  "description": "free text",
  "nodes": [ {"name": "square", "capacity": 5}, {"name": "church", "capacity": 3} ],
  "edges": [ ["square", "church"] ],
  "spawns": { "2": ["square", "church"] }
}
```

- every two days, when the day starts (day 3, 5, 7…), **every place gains a seat** (`PLACES_ENLARGED`), so that a
  group cannot block a place for ever;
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
| `CREATE_GAME` | `gameId`, `map`, `players` (string[]), `roles` (role name → count), `phaseDurationSeconds` (int ≥ 60), `moveCooldownSeconds` (optional int, 1 to `phaseDurationSeconds`, default 20), `randomCouple` (optional boolean, default `false`) |
| `MOVE_PLAYER` | `gameId`, `playerId`, `destination`                           |
| `USE_ABILITY` | `gameId`, `playerId`, `ability`, `target` (optional), `secondTarget` (optional, `PAIR`), `role` (optional, `GUESS`), `place` (optional, `TELEPORT`) |
| `SEND_COUPLE_MESSAGE` | `gameId`, `playerId` (a lover), `text`                |
| `SKIP_PHASE`  | `gameId`, `playerId`, `skip` (boolean: vote, or withdraw the vote) |
| `BREAK_TIE`   | `gameId`, `playerId` (the mayor), `target` (one of the tied players) |
| `NAME_SUCCESSOR` | `gameId`, `playerId` (the dead mayor), `target` (a living player) |
| `REMOVE_CORPSE` | `gameId`, `playerId` (the dead player): their corpse was reported |
| `KILL_PLAYER` | `gameId`, `target` — admin command                            |
| `LIST_MAPS`   | —                                                             |
| `GET_MAP`     | `map`                                                         |
| `LIST_ROLES`  | —                                                             |
| `LIST_GAMES`  | — (asked at each connection: which games survived)            |
| `GET_MARKS`   | `gameId` — answered once every message sent before it for this game is handled |

```json
{"type":"LIST_MAPS"}
{"type":"GET_MAP","map":"village"}
{"type":"LIST_ROLES"}
{"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3","p4","p5"],"roles":{"villager":3,"werewolf":2},"phaseDurationSeconds":120,"moveCooldownSeconds":15}
{"type":"MOVE_PLAYER","gameId":"g1","playerId":"p1","destination":"square"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"MARK","target":"p1"}
{"type":"GET_MARKS","gameId":"g1"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p2","ability":"VOTE","target":"p4"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p3","ability":"PAIR","target":"p1","secondTarget":"p5"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"GUESS","target":"p2","role":"seer"}
{"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"TELEPORT","place":"square"}
{"type":"SEND_COUPLE_MESSAGE","gameId":"g1","playerId":"p1","text":"see you at the mill"}
{"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
```

Role names: `villager`, `werewolf`, `idiot`, `seer`, `chatty_seer`, `bodyguard`, `warwick`,
`assassin`, `witch`, `bear_tamer`, `hunter`, `cupid`, `kira`, `infect_father`, `trickster_werewolf`,
`white_werewolf`, `little_girl`.
Team names: `VILLAGER`, `WEREWOLF`, `SOLO`, `COUPLE`. Ability names: `MARK`, `VOTE`, `SEE`, `PROTECT`,
`ASSASSINATE`, `RESURRECT`, `SPOT_LONERS`, `COUNT_PLAYERS`, `SHOOT`, `PAIR`, `GUESS`, `INFECT`, `TELEPORT`, `DEVOUR`
(`NIGHT_SPEED`, `GOSSIP`, `VILLAGE_IDIOT`, `SENSE_MARKS` and `GROWL` are passive: they cannot be used).

### Core → backend

| type             | fields                                              | when                                   |
|------------------|-----------------------------------------------------|----------------------------------------|
| `GAME_CREATED`   | `gameId`, `map`, `roles` (player id → role name), `teams` (player id → team name), `speeds` (player id → speed), `positions` (player id → place), `phase`, `day`, `phaseDurationSeconds`, `moveCooldownSeconds` | game thread started |
| `GAME_REJECTED`  | `gameId`, `reason`                                  | illegal configuration                  |
| `PLAYER_KILLED`  | `gameId`, `playerId`, `infected` (boolean: the dead player had been infected, even if revived since), `killerId` (the assassin / hunter / Kira / white werewolf for `ASSASSIN` / `HUNTER` / `KIRA` / `WHITE_WEREWOLF`, otherwise `null`), `cause` (`ADMIN`/`WEREWOLVES`/`VOTE`/`ASSASSIN`/`LOVE`/`HUNTER`/`KIRA`/`WHITE_WEREWOLF`) | a player died (not sent for a protected or infected victim nor for the first elimination of the idiot) |
| `DEATH_ABILITY_AVAILABLE` | `gameId`, `playerId`, `ability` (e.g. `SHOOT`) | right after the death of a player who may still use an ability — for that player only |
| `MARKS_COUNTED`  | `gameId`, `playerId`, `marks` (int)                 | end of each night, for each living hunter — for that player only |
| `BEAR_GROWLED`   | `gameId`, `playerId` (the bear tamer), `place`, `werewolves` (int) | start of each day from day 2, after `PHASE_CHANGED` — for every player |
| `COUPLE_FORMED`  | `gameId`, `couple` (int, from 1), `playerId` (a lover), `partnerId` | `PAIR` accepted, once per lover — for that lover only |
| `COUPLE_JOINED`  | `gameId`, `couple`, `playerId` (e.g. the cupid), `lovers` (string[]) | after the `COUPLE_FORMED` of a couple the cupid joins — for that player only |
| `COUPLE_LEFT`    | `gameId`, `couple`, `playerId`, `team` (their team from now on) | a couple broke: for each member, lovers included, dead or alive — for that player only |
| `COUPLE_MESSAGE` | `gameId`, `couple`, `playerId` (the writer), `recipientId`, `text` | `SEND_COUPLE_MESSAGE` accepted — for both lovers |
| `ROLE_GUESSED`   | `gameId`, `playerId` (Kira), `target`, `role`       | `GUESS` accepted (right or wrong) — for Kira only |
| `PREY_CHOSEN`    | `gameId`, `playerId` (the white werewolf), `target` | `DEVOUR` accepted — for the white werewolf only |
| `INFECTION_ARMED` | `gameId`, `playerId` (the infect father)           | `INFECT` accepted — for the infect father only |
| `PLAYER_INFECTED` | `gameId`, `playerId`                               | end of the night, instead of the `PLAYER_KILLED` of the victim — for that player only |
| `INFECTION_ANNOUNCED` | `gameId` (no player)                           | right after `PLAYER_INFECTED` — for every player |
| `CORPSE_APPEARED` | `gameId`, `playerId`, `place`                      | right after a `PLAYER_KILLED` that leaves a corpse — for the whole village |
| `PLAYER_TELEPORTED` | `gameId`, `playerId` (the trickster werewolf), `target`, `from`, `to` | `TELEPORT` accepted, once per player who left the place — for the target, without the trickster |
| `PLACE_SCATTERED` | `gameId`, `playerId` (the trickster werewolf), `place` | `TELEPORT` accepted, after the `PLAYER_TELEPORTED` (none if the place was empty) — for the trickster only |
| `PLACES_ENLARGED` | `gameId`, `extraCapacity` (seats every place gained since the start) | start of day 3, 5, 7…, right after `PHASE_CHANGED` — for every player |
| `CORPSE_REMOVED` | `gameId`, `playerId`, `place`                       | one day after the death, right after `PHASE_CHANGED`, or `REMOVE_CORPSE` accepted — for the whole village |
| `PLAYER_REVIVED` | `gameId`, `reviverId` (the witch), `playerId`, `place` | `RESURRECT` accepted — for the whole village |
| `PLAYER_MARKED`  | `gameId`, `playerId` (the werewolf), `target`       | mark accepted                          |
| `MARKS`          | `gameId`, `phase`, `day`, `marks` (marked player id → werewolf ids, only marked players) | answer to `GET_MARKS` |
| `QUERY_REJECTED` | `gameId`, `query` (e.g. `GET_MARKS`), `reason`      | query on an unknown/finished game      |
| `ROLE_SEEN`      | `gameId`, `playerId` (the seer), `target`, `role`   | `SEE` accepted — for the seer only     |
| `ROLE_ANNOUNCED` | `gameId`, `role` (no player)                        | after the `ROLE_SEEN` of a chatty seer — for every player |
| `PLAYER_PROTECTED` | `gameId`, `playerId` (the bodyguard), `target`    | `PROTECT` accepted — for the bodyguard only |
| `IDIOT_REVEALED` | `gameId`, `playerId`                                | village idiot voted out, after `VOTE_RESULT` — for the whole village |
| `LONERS_SPOTTED` | `gameId`, `playerId`, `places` (string[], map order) | `SPOT_LONERS` accepted — for that player only |
| `PLAYERS_COUNTED` | `gameId`, `playerId`, `counts` (place → number of living players, every place, map order) | `COUNT_PLAYERS` accepted — for that player only |
| `VOTE_CAST`      | `gameId`, `playerId` (the voter; no target)         | vote accepted                          |
| `VOTE_RESULT`    | `gameId`, `day`, `votes` (player id → count, only players with votes), `eliminatedId` (`null` on a tie nobody broke / no vote) | end of each day from day 2, before `PHASE_CHANGED` |
| `MAYOR_ELECTED`  | `gameId`, `votes` (player id → count), `playerId` (`null` without votes) | end of day 1, before `PHASE_CHANGED` — for every player |
| `TIE_BREAK_STARTED` | `gameId`, `playerId` (the mayor), `tied` (string[]), `durationSeconds` | tied vote with a living mayor — for every player |
| `SUCCESSION_OPENED` | `gameId`, `playerId` (the dead mayor), `durationSeconds` | the corpse of the mayor is gone — for them only |
| `MAYOR_NAMED`    | `gameId`, `previousId`, `playerId` (the new mayor), `random` (boolean) | `NAME_SUCCESSOR` accepted, or drawn at `random` when the time is up — for every player |
| `PHASE_CHANGED`  | `gameId`, `phase` (`DAY`/`NIGHT`), `day`            | every `phaseDurationSeconds`, or at once when every living player voted `SKIP_PHASE` |
| `PHASE_SKIP_VOTED` | `gameId`, `playerId`, `skip`                      | `SKIP_PHASE` accepted — anonymous: only for the voter |
| `PLAYER_MOVED`   | `gameId`, `playerId`, `from`, `to`                  | move accepted                          |
| `EVENT_REJECTED` | `gameId`, `eventType`, `reason`                     | event refused (state unchanged)        |
| `GAME_ENDED`     | `gameId`, `winningTeam` (`SOLO` for a solo winner, `COUPLE` for a couple, `null` for a draw), `winners` (string[], empty for a draw) | one side left (or nobody), thread destroyed |
| `ERROR`          | `reason`                                            | malformed message / connection refused |
| `CORE_SHUTDOWN`  | `reason`, `interruptedGames` (string[])             | core stopping: last message, then EOF  |
| `GAME_LIST`      | `gameIds` (string[], the running games)             | answer to `LIST_GAMES`; the `GAME_ENDED` of a game no longer listed was sent before (dropped if no backend was connected) |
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
