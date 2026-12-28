package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The order of the resolutions of a phase change, as documented in {@code RESOLUTION_ORDER.md}.
 */
class GameResolutionOrderTest {

    private static final PlayerId HUNTER = PlayerId.of("hunter");
    private static final PlayerId TAMER = PlayerId.of("tamer");
    private static final PlayerId CUPID = PlayerId.of("cupid");
    private static final PlayerId SEER = PlayerId.of("seer");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId KIRA = PlayerId.of("kira");
    private static final PlayerId WHITE = PlayerId.of("white");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private final MutableClock clock = new MutableClock();

    /** Everyone on {@code a}. */
    private Game game(Object... playersAndRoles) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        for (int i = 0; i < playersAndRoles.length; i += 2) {
            roles.put((PlayerId) playersAndRoles[i], (Role) playersAndRoles[i + 1]);
        }
        return TestGames.game(GameId.of("g1"), roles, clock);
    }

    private static void use(Game game, PlayerId user, Ability ability, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(user, ability, target)).accepted(), user + " " + ability);
    }

    @Test
    void dawn() {
        Game game = game(HUNTER, StandardRoles.HUNTER, TAMER, StandardRoles.BEAR_TAMER, CUPID, StandardRoles.CUPID,
                SEER, StandardRoles.SEER, V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER,
                V3, StandardRoles.VILLAGER, KIRA, StandardRoles.KIRA, WHITE, StandardRoles.WHITE_WEREWOLF,
                W1, StandardRoles.WEREWOLF);
        game.apply(new KillPlayerEvent(V3));
        game.advancePhase();
        assertTrue(game.apply(new UseAbilityEvent(CUPID, Ability.PAIR, V1, V2, null)).accepted());
        use(game, W1, Ability.MARK, V1);
        use(game, WHITE, Ability.MARK, V1);
        use(game, W1, Ability.MARK, HUNTER);
        assertTrue(game.apply(new UseAbilityEvent(KIRA, Ability.GUESS, SEER, null, "seer")).accepted());
        use(game, WHITE, Ability.DEVOUR, HUNTER);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(
                new GameUpdate.MarksCounted(HUNTER, 1),
                new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.PlayerKilled(V2, null, DeathCause.LOVE),
                new GameUpdate.CorpseAppeared(V2, "a"),
                new GameUpdate.CoupleLeft(1, V1, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, V2, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, CUPID, Team.VILLAGER),
                new GameUpdate.PlayerKilled(SEER, KIRA, DeathCause.KIRA),
                new GameUpdate.CorpseAppeared(SEER, "a"),
                new GameUpdate.PlayerKilled(HUNTER, WHITE, DeathCause.WHITE_WEREWOLF),
                new GameUpdate.CorpseAppeared(HUNTER, "a"),
                new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT),
                new GameUpdate.PhaseChanged(Phase.DAY, 2),
                new GameUpdate.CorpseRemoved(V3, "a"),
                new GameUpdate.BearGrowled(TAMER, "a", 2)), updates);
    }

    @Test
    void theDeathsScheduledForDawnFollowTheOrderOfTheNight() {
        Game game = game(KIRA, StandardRoles.KIRA, WHITE, StandardRoles.WHITE_WEREWOLF, SEER, StandardRoles.SEER,
                V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        use(game, WHITE, Ability.DEVOUR, V1);
        assertTrue(game.apply(new UseAbilityEvent(KIRA, Ability.GUESS, SEER, null, "seer")).accepted());

        List<GameUpdate> deaths = game.advancePhase().stream().filter(GameUpdate.PlayerKilled.class::isInstance).toList();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, WHITE, DeathCause.WHITE_WEREWOLF),
                new GameUpdate.PlayerKilled(SEER, KIRA, DeathCause.KIRA)), deaths);
    }

    @Test
    void dusk() {
        Game game = game(CUPID, StandardRoles.CUPID, HUNTER, StandardRoles.HUNTER, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF, W2, StandardRoles.WEREWOLF);
        game.advancePhase();
        assertTrue(game.apply(new UseAbilityEvent(CUPID, Ability.PAIR, HUNTER, V1, null)).accepted());
        use(game, W1, Ability.MARK, V2);
        game.advancePhase();
        use(game, W1, Ability.VOTE, HUNTER);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(
                new GameUpdate.VoteResult(2, Map.of(HUNTER, 1), HUNTER),
                new GameUpdate.PlayerKilled(HUNTER, null, DeathCause.VOTE),
                new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT),
                new GameUpdate.PlayerKilled(V1, null, DeathCause.LOVE),
                new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.CoupleLeft(1, HUNTER, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, V1, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, CUPID, Team.VILLAGER),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2),
                new GameUpdate.CorpseRemoved(V2, "a")), updates);
    }

    @Test
    void aDeathThatEndsTheGameStopsThePhaseChange() {
        Game game = game(TAMER, StandardRoles.BEAR_TAMER, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        use(game, W1, Ability.MARK, TAMER);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(TAMER, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(TAMER, "a")), updates);
        assertEquals(Phase.NIGHT, game.phase());
        assertFalse(game.advancePhase().iterator().hasNext(), "nothing happens once the game is over");
    }
}
