package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The corpses left by the dead: where, for how long, and which deaths leave none.
 */
class GameCorpseTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    @Test
    void theVictimOfTheWerewolvesLiesWhereTheyDiedDuringTheNextDay() {
        game.advancePhase();
        game.apply(new MovePlayerEvent(V1, "b"));
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V2));

        List<GameUpdate> dawn = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(V2, "a"), new GameUpdate.PhaseChanged(Phase.DAY, 2)), dawn);
        assertEquals(List.of(new Corpse(V2, "a", new GameTime(1, Phase.NIGHT))), game.corpses());

        List<GameUpdate> dusk = game.advancePhase();

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(), null), new GameUpdate.PhaseChanged(Phase.NIGHT, 2),
                new GameUpdate.CorpseRemoved(V2, "a")), dusk);
        assertEquals(List.of(), game.corpses());
    }

    @Test
    void theCorpseLiesWhereThePlayerDiedNotWhereTheyWereMarked() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V1));
        game.apply(new MovePlayerEvent(V1, "b"));

        assertTrue(game.advancePhase().contains(new GameUpdate.CorpseAppeared(V1, "b")));
    }

    @Test
    void anAdministrationKillLeavesACorpseForOneDay() {
        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.ADMIN),
                new GameUpdate.CorpseAppeared(V1, "a")), game.apply(new KillPlayerEvent(V1)).updates());

        assertEquals(List.of(new GameUpdate.MayorElected(Map.of(), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 1)), game.advancePhase(), "still there at night");
        assertEquals(1, game.corpses().size());

        List<GameUpdate> nextDay = game.advancePhase();
        assertEquals(new GameUpdate.CorpseRemoved(V1, "a"), nextDay.getLast());
        assertEquals(List.of(), game.corpses());
    }

    @Test
    void theVoteOfTheVillageLeavesNoCorpse() {
        game.advancePhase();
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.VOTE, V1));

        List<GameUpdate> updates = game.advancePhase();

        assertTrue(updates.contains(new GameUpdate.PlayerKilled(V1, null, DeathCause.VOTE)));
        assertFalse(updates.stream().anyMatch(GameUpdate.CorpseAppeared.class::isInstance));
        assertEquals(List.of(), game.corpses());
    }

    @Test
    void severalCorpsesInOrderOfDeath() {
        game.apply(new KillPlayerEvent(V2));
        game.apply(new KillPlayerEvent(V1));

        assertEquals(List.of(V2, V1), game.corpses().stream().map(Corpse::player).toList());
        assertThrows(UnsupportedOperationException.class, () -> game.corpses().clear());
    }

    @Test
    void aCorpseDoesNotTakeAPlaceOnTheMap() {
        game.apply(new MovePlayerEvent(V1, "b"));
        game.apply(new KillPlayerEvent(V1));

        assertEquals(0, game.occupancy("b"));
        clock.advance(java.time.Duration.ofSeconds(1));
        assertTrue(game.apply(new MovePlayerEvent(V2, "b")).accepted());
    }
}
