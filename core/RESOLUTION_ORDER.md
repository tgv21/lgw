# Resolution order

This document lists, in order, everything the core resolves on its own: at each phase change (end of
a day, end of a night, start of the next phase) and when a player dies. The order of the messages sent
to the backend is the order of this document.

The order is enforced by `Game` (`advancePhase`, `closeVote`, `closeNight`, `startPhase`),
`NightState.close` (the choice of the victims of a night) and `DeathResolver` (`die`), and locked by
`GameResolutionOrderTest`: update them with this file.

## How it works

There is no generic event bus. A phase change runs a **fixed pipeline** in `Game`; at some steps of the
pipeline, the game calls a **hook** on the passive abilities of each player (`PassiveAbility`):

| hook                | when                                                              | called for                                    | used by                 |
|---------------------|-------------------------------------------------------------------|-----------------------------------------------|-------------------------|
| `onVotedOut`        | the vote designates the player, instead of the death              | the living designated player, not revoked     | `VILLAGE_IDIOT`         |
| `onNightEnded`      | end of the night, marks known, before any death of the night      | every living player, not revoked              | `SENSE_MARKS` (hunter)  |
| `onPhaseStarted`    | a new phase starts (state changes only, no message)               | every player, dead or alive, revoked or not   | `NIGHT_SPEED`           |
| `afterPhaseStarted` | a new phase started, after every `onPhaseStarted`                 | every living player, not revoked              | `GROWL` (bear tamer)    |
| `afterUse`          | right after an accepted `USE_ABILITY` of the player               | the user, if still alive, not revoked         | `GOSSIP` (chatty seer)  |

Players are always visited in **configuration order** (the order of the players in `CREATE_GAME`),
and the abilities of a player in role order, then the abilities gained during the game.

Events sent by the backend (`MOVE_PLAYER`, `USE_ABILITY`, `KILL_PLAYER`, `SEND_COUPLE_MESSAGE`, `SKIP_PHASE`,
`BREAK_TIE`, `NAME_SUCCESSOR`, `REMOVE_CORPSE`) are
not part of this order: the game thread applies them one by one, in arrival order, between two phase
changes. Most night actions only **record** something (marks, protections, infection, deaths
scheduled for dawn) that is resolved at the end of the night, below.

When every living player voted `SKIP_PHASE`, the phase ends right after the updates of the event that
made it unanimous, in the order below.

## End of a day

Day 1 elects the mayor: `MAYOR_ELECTED` (always sent; the most voted player, drawn at random on a tie,
nobody without votes), then [Start of the next phase](#start-of-the-next-phase).

From day 2, if the vote is tied and the mayor is alive, the day does not end yet: `TIE_BREAK_STARTED`.
The steps below follow once the mayor chose (`BREAK_TIE`), or without elimination when the time is up,
or when the mayor or every tied player is dead.

1. **Vote count**: only the ballots of living voters against living players count. `VOTE_RESULT`
   (always sent, even without votes).
2. **Elimination** of the only most voted player, if any, or of the tied one the mayor chose (otherwise
   nobody on a tie):
   1. the `onVotedOut` hooks of that player, in order: the first one that saves them replaces the
      death (`IDIOT_REVEALED` for the village idiot);
   2. otherwise the player dies with cause `VOTE`: see [A death](#a-death) (no corpse).
3. The ballots are cleared.
4. **End check**: if a single side (or nobody) is left, the game is over: `GAME_ENDED`, and the next
   phase does not start.
5. [Start of the next phase](#start-of-the-next-phase) (the night).

## End of a night

All the victims of the night are chosen **before anyone dies** (steps 1 to 3), so a killer who dies at
dawn still kills, and two last players may kill each other (draw).

1. **Werewolf victim**: only the marks of living markers on living players count; the most marked
   player is the victim (drawn at random on a tie; none without marks).
2. **Protection**: the victim is saved if a bodyguard who protected them is still alive.
3. **Choices for dawn**: an infection counts if an infect father who armed it is still alive; the
   deaths scheduled by Kira (right `GUESS`) and the white werewolf (`DEVOUR`) count if their killer is
   still alive. Marks, protections, infections and scheduled deaths are then cleared.
4. **`onNightEnded` hooks** of every living player: `MARKS_COUNTED` for each hunter (they learn it
   even if they die next).
5. **Fate of the werewolf victim** (unless saved):
   - infected if an infection counts: `PLAYER_INFECTED`, then `INFECTION_ANNOUNCED` (no death);
   - otherwise killed with cause `WEREWOLVES`: see [A death](#a-death).
6. **Deaths scheduled for dawn**, in the order they were scheduled during the night (Kira and the white
   werewolf in the order they acted): each victim still alive dies (causes `KIRA`, `WHITE_WEREWOLF`):
   see [A death](#a-death). A player already dead (e.g. the werewolf victim) does not die twice.
7. **End check**: if a single side (or nobody) is left, `GAME_ENDED`, and the next phase does not
   start.
8. [Start of the next phase](#start-of-the-next-phase) (the next day).

## Start of the next phase

1. The phase changes (the day number grows when the day comes back).
2. **`onPhaseStarted` hooks** of every player: `NIGHT_SPEED` gives its bonus at nightfall and takes it
   back at daybreak (no message; the new speeds apply at once).
3. **`afterPhaseStarted` hooks** of every living player (computed now, sent at step 5): at daybreak,
   `GROWL` counts the werewolves (whoever holds the `WEREWOLF` package, whatever their team; the tamer
   included) on the place of each bear tamer (after the deaths of the night, so a dead werewolf is not
   counted).
4. `PHASE_CHANGED`, `PLACES_ENLARGED` (day 3, 5, 7…), then a `CORPSE_REMOVED` for each corpse lying there for one day (the corpses of the
   deaths of the same phase the day before), in order of death.
5. The announcements of step 3: `BEAR_GROWLED` for each living bear tamer (at daybreak only, from day
   2: day 1 starts with the game, without phase change).

## A death

Whatever its cause (vote, werewolves, Kira, white werewolf, assassin, hunter, love, administration),
a death resolves in this order:

1. The player leaves the map. Their ballot, marks, protection, armed infection and scheduled death are
   dropped, and so are those against them.
2. `PLAYER_KILLED` (with `infected` when the player had been infected), then `CORPSE_APPEARED` if the
   cause leaves a corpse (all but `VOTE` and `ASSASSIN`).
3. `DEATH_ABILITY_AVAILABLE` for each ability the dead player may still use (the hunter's `SHOOT`, if
   not used yet). The shot itself is an event of the hunter, later.
4. If the player was a **lover** of a couple, the couple breaks:
   1. the other lover, if alive, dies with cause `LOVE`: this whole list again for them (their
      `DEATH_ABILITY_AVAILABLE` included), before step 2 below;
   2. every member of the couple (lovers first, then the cupid), dead or alive, gets back the team
      they are supposed to have: `COUPLE_LEFT` for each.

A dead **mayor** may name a successor once no corpse of theirs is left: `SUCCESSION_OPENED` comes after the
death when it leaves no corpse, otherwise after the `CORPSE_REMOVED` of their corpse.
Without a choice in 30 s, `MAYOR_NAMED` comes on its own, between two events: a phase change does not wait for it.

The end of the game is checked after the whole death (and, at a phase change, after all the deaths of
the step), never in the middle of a couple's deaths.

## Example: a busy dawn

Night 1: the cupid paired `v1` and `v2`; the werewolves marked `v1` twice and the hunter once; Kira
guessed the seer right, then the white werewolf devoured the hunter. A villager `v3` was killed by an
admin during day 1. When the night ends:

```
MARKS_COUNTED            hunter, 1
PLAYER_KILLED            v1, WEREWOLVES
CORPSE_APPEARED          v1
PLAYER_KILLED            v2, LOVE
CORPSE_APPEARED          v2
COUPLE_LEFT              v1 → VILLAGER
COUPLE_LEFT              v2 → VILLAGER
COUPLE_LEFT              cupid → VILLAGER
PLAYER_KILLED            seer, KIRA (killer kira)
CORPSE_APPEARED          seer
PLAYER_KILLED            hunter, WHITE_WEREWOLF (killer white)
CORPSE_APPEARED          hunter
DEATH_ABILITY_AVAILABLE  hunter, SHOOT
PHASE_CHANGED            DAY, 2
CORPSE_REMOVED           v3
BEAR_GROWLED             tamer, 2
```
