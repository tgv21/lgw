package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Ability#TELEPORT} of the trickster werewolf.
 */
class GameTricksterTest {

    private static final PlayerId TRICKSTER = PlayerId.of("trickster");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");

    private Game game;

    @BeforeEach
    void setUp() {
        game = newGame(new Random(0));
    }

    /** The trickster and V1 on {@code a}, V2 on {@code c}. */
    private static Game newGame(Random random) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(TRICKSTER, StandardRoles.TRICKSTER_WEREWOLF);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        return TestGames.game(GameId.of("g1"), roles, Map.of(TRICKSTER, "a", V1, "a", V2, "c"), new MutableClock(),
                random);
    }

    private static EventOutcome teleport(Game game, PlayerId target) {
        return game.apply(new UseAbilityEvent(TRICKSTER, Ability.TELEPORT, target));
    }

    @Test
    void sendsAPlayerToAnotherRandomPlaceEvenOneThatIsNotAdjacent() {
        Set<String> landings = new HashSet<>();
        Random random = new Random(0);
        for (int i = 0; i < 50; i++) {
            Game game = newGame(random);
            game.advancePhase();
            EventOutcome outcome = teleport(game, V1);
            GameUpdate.PlayerTeleported update =
                    assertInstanceOf(GameUpdate.PlayerTeleported.class, outcome.updates().getFirst());
            assertEquals(new GameUpdate.PlayerTeleported(TRICKSTER, V1, "a", update.to()), update);
            assertEquals(update.to(), game.positionOf(V1).orElseThrow());
            landings.add(update.to());
        }
        assertEquals(Set.of("b", "c"), landings);
    }

    @Test
    void reachesAPlayerOfAnotherPlaceAndSkipsTheFullOnes() {
        game.apply(new MovePlayerEvent(V1, "b"));
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerTeleported(TRICKSTER, V2, "c", "a")),
                teleport(game, V2), "b only holds one player");
    }

    @Test
    void costsTheTeleportedPlayerNoMove() {
        game.advancePhase();
        teleport(game, V2);
        String place = game.positionOf(V2).orElseThrow();

        assertTrue(game.apply(new MovePlayerEvent(V2, place.equals("b") ? "c" : "b")).accepted());
    }

    @Test
    void onceANightAndOnlyAtNight() {
        assertEquals(EventOutcome.rejected("TELEPORT can only be used during the night"), teleport(game, V1));
        game.advancePhase();
        assertTrue(teleport(game, V1).accepted());
        assertEquals(EventOutcome.rejected("TELEPORT already used (limit: 1 per phase)"), teleport(game, V1));

        game.advancePhase();
        game.advancePhase();
        assertTrue(teleport(game, V1).accepted());
    }

    @Test
    void needsAnotherLivingPlayer() {
        game.advancePhase();
        assertEquals(EventOutcome.rejected("TELEPORT needs a target"), teleport(game, null));
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), teleport(game, TRICKSTER));
        game.apply(new KillPlayerEvent(V1));
        assertEquals(EventOutcome.rejected("player v1 is already dead"), teleport(game, V1));
    }

    @Test
    void marksLikeTheOtherWerewolves() {
        game.advancePhase();
        assertTrue(game.apply(new UseAbilityEvent(TRICKSTER, Ability.MARK, V1)).accepted());
    }
}
