package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The witch: brings back to life, once a game, a player whose corpse lies on her place.
 */
class GameWitchTest {

    private static final PlayerId WITCH = PlayerId.of("witch");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");
    private static final PlayerId ASSASSIN = PlayerId.of("assassin");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(WITCH, StandardRoles.WITCH);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        roles.put(ASSASSIN, StandardRoles.ASSASSIN);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    private EventOutcome resurrect(PlayerId target) {
        return game.apply(new UseAbilityEvent(WITCH, Ability.RESURRECT, target));
    }

    @Test
    void startsInTheVillageWithASpeedOfTwo() {
        assertEquals(Team.VILLAGER, game.teams().get(WITCH));
        assertEquals(2, game.speeds().get(WITCH));
    }

    @Test
    void bringsBackTheVictimOfTheWerewolvesWhereTheyDied() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V1));
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerRevived(WITCH, V1, "a")), resurrect(V1));
        Player revived = game.player(V1).orElseThrow();
        assertTrue(revived.isAlive());
        assertEquals(Optional.of("a"), game.positionOf(V1));
        assertEquals(StandardRoles.VILLAGER, revived.role());
        assertEquals(Team.VILLAGER, revived.team());
        assertEquals(List.of(), game.corpses(), "the corpse is gone");
        assertFalse(game.advancePhase().stream().anyMatch(GameUpdate.CorpseRemoved.class::isInstance));
    }

    @Test
    void duringTheNightToo() {
        game.advancePhase();
        game.apply(new KillPlayerEvent(V1));

        assertTrue(resurrect(V1).accepted());
    }

    @Test
    void onceAGame() {
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(V2));
        resurrect(V1);

        assertEquals(EventOutcome.rejected("RESURRECT already used (limit: 1 per game)"), resurrect(V2));
        game.advancePhase();
        game.advancePhase();
        assertFalse(resurrect(V2).accepted());
    }

    @Test
    void onlyACorpseOnHerPlace() {
        game.apply(new MovePlayerEvent(V1, "b"));
        clock.advance(Duration.ofSeconds(20));
        game.apply(new MovePlayerEvent(V1, "c"));
        game.apply(new KillPlayerEvent(V1));

        assertEquals(EventOutcome.rejected("the corpse of v1 is not on your place"), resurrect(V1));

        assertTrue(game.apply(new MovePlayerEvent(WITCH, "b")).accepted());
        clock.advance(Duration.ofSeconds(20));
        assertTrue(game.apply(new MovePlayerEvent(WITCH, "c")).accepted());
        assertEquals(EventOutcome.applied(new GameUpdate.PlayerRevived(WITCH, V1, "c")), resurrect(V1),
                "a refused resurrection costs nothing");
        assertEquals(Optional.of("c"), game.positionOf(V1));
    }

    @Test
    void notOnAFullPlace() {
        game.apply(new MovePlayerEvent(V1, "b"));
        game.apply(new KillPlayerEvent(V1));
        game.apply(new MovePlayerEvent(WITCH, "b"));
        // b holds a single player: the witch now stands on the corpse and fills the place.

        assertEquals(EventOutcome.rejected("place b is full"), resurrect(V1));
    }

    @Test
    void notAfterTheCorpseIsGone() {
        game.apply(new KillPlayerEvent(V1));
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player v1 left no corpse"), resurrect(V1));
    }

    @Test
    void notAPlayerKilledByTheVillageOrTheAssassin() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(ASSASSIN, Ability.ASSASSINATE, V1));
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.VOTE, V2));
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player v1 left no corpse"), resurrect(V1));
        assertEquals(EventOutcome.rejected("player v2 left no corpse"), resurrect(V2));
    }

    @Test
    void notALivingPlayerNorHerselfOnceDead() {
        assertEquals(EventOutcome.rejected("player v1 is alive"), resurrect(V1));
        game.apply(new KillPlayerEvent(WITCH));
        assertEquals(EventOutcome.rejected("player witch is dead"), resurrect(WITCH));
    }

    @Test
    void theRevivedWerewolfMarksAgainButHisOldMarksAreGone() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V1));
        game.apply(new KillPlayerEvent(W1));
        resurrect(W1);

        assertEquals(Map.of(), game.marks(), "the marks of the dead werewolf are dropped");
        assertTrue(game.apply(new UseAbilityEvent(W1, Ability.MARK, V1)).accepted());
        assertEquals(Map.of(V1, List.of(W1)), game.marks());
    }

    @Test
    void theRevivedWerewolfKeepsHisNightSpeed() {
        game.apply(new KillPlayerEvent(W1));
        game.advancePhase();
        resurrect(W1);

        assertEquals(3, game.speeds().get(W1));
        game.advancePhase();
        assertEquals(2, game.speeds().get(W1));
    }

    @Test
    void theRevivedPlayerVotesAgainButHisOldBallotIsGone() {
        game.advancePhase();
        game.advancePhase();
        game.apply(new UseAbilityEvent(V1, Ability.VOTE, W1));
        game.apply(new KillPlayerEvent(V1));
        resurrect(V1);

        assertEquals(Optional.empty(), game.voteOf(V1));
        List<GameUpdate> updates = game.advancePhase();
        assertEquals(new GameUpdate.VoteResult(2, Map.of(), null), updates.getFirst());
    }

    @Test
    void theRevivalOfAPlayerMayKeepTheGameGoing() {
        game.apply(new KillPlayerEvent(ASSASSIN));
        game.apply(new KillPlayerEvent(W1));
        resurrect(W1);
        game.apply(new KillPlayerEvent(W2));

        assertFalse(game.isOver(), "the revived werewolf still stands");
        assertEquals(new GameUpdate.PlayerKilled(W1, null, DeathCause.ADMIN),
                game.apply(new KillPlayerEvent(W1)).updates().getFirst());
        assertEquals(Team.VILLAGER, game.result().orElseThrow().winningTeam());
        assertEquals(Phase.DAY, game.phase());
    }
}
