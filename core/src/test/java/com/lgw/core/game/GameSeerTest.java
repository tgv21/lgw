package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Ability#SEE} of the seer and of the chatty seer ({@link Ability#GOSSIP}).
 */
class GameSeerTest {

    private static final PlayerId SEER = PlayerId.of("seer");
    private static final PlayerId CHATTY = PlayerId.of("chatty");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId WARWICK = PlayerId.of("warwick");

    private Game game;

    private static final PlayerId FAR = PlayerId.of("far");

    /** Everyone on {@code a}, but a werewolf on {@code c}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(SEER, StandardRoles.SEER);
        roles.put(CHATTY, StandardRoles.CHATTY_SEER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(WARWICK, StandardRoles.WARWICK);
        roles.put(FAR, StandardRoles.WEREWOLF);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        positions.put(FAR, "c");
        game = TestGames.game(GameId.of("g1"), roles, positions, new MutableClock());
    }

    private EventOutcome see(PlayerId seer, PlayerId target) {
        return game.apply(new UseAbilityEvent(seer, Ability.SEE, target));
    }

    @Test
    void theSeerLearnsTheRoleOfAPlayerFromTheFirstDay() {
        assertEquals(EventOutcome.applied(new GameUpdate.RoleSeen(SEER, W1, "werewolf")), see(SEER, W1));
    }

    @Test
    void theSeersOnlySeeThePlayersOfTheirPlace() {
        assertEquals(EventOutcome.rejected("player far is not on the same place"), see(SEER, FAR));
        assertEquals(EventOutcome.rejected("player far is not on the same place"), see(CHATTY, FAR));
        assertTrue(see(SEER, W1).accepted(), "a refused use costs nothing");
    }

    @Test
    void theSeerSeesOncePerDay() {
        see(SEER, W1);

        assertEquals(EventOutcome.rejected("SEE already used (limit: 1 per phase)"), see(SEER, V1));

        game.advancePhase();
        game.advancePhase();
        assertEquals(EventOutcome.applied(new GameUpdate.RoleSeen(SEER, WARWICK, "warwick")), see(SEER, WARWICK));
    }

    @Test
    void notDuringTheNight() {
        game.advancePhase();

        assertEquals(EventOutcome.rejected("SEE can only be used during the day"), see(SEER, W1));
        game.advancePhase();
        assertTrue(see(SEER, W1).accepted(), "a refused use costs nothing");
    }

    @Test
    void needsAnotherLivingPlayer() {
        assertEquals(EventOutcome.rejected("SEE needs a target"), see(SEER, null));
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), see(SEER, SEER));
        game.apply(new KillPlayerEvent(V1));
        assertEquals(EventOutcome.rejected("player v1 is already dead"), see(SEER, V1));
        assertTrue(see(SEER, CHATTY).accepted());
    }

    @Test
    void theSeerDoesNotGossip() {
        assertEquals(List.of(new GameUpdate.RoleSeen(SEER, CHATTY, "chatty_seer")), see(SEER, CHATTY).updates());
    }

    @Test
    void theChattySeerAlsoAnnouncesTheRoleToEveryone() {
        assertEquals(EventOutcome.applied(new GameUpdate.RoleSeen(CHATTY, WARWICK, "warwick"),
                new GameUpdate.RoleAnnounced("warwick")), see(CHATTY, WARWICK));
    }

    @Test
    void theChattySeerFollowsTheSameRules() {
        see(CHATTY, V1);

        assertEquals(EventOutcome.rejected("SEE already used (limit: 1 per phase)"), see(CHATTY, W1));
        game.advancePhase();
        assertEquals(EventOutcome.rejected("SEE can only be used during the day"),
                see(CHATTY, W1));
    }

    @Test
    void aVillagerCannotSee() {
        assertEquals(EventOutcome.rejected("role villager cannot use SEE"), see(V1, W1));
    }
}
