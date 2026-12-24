package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The cupid: during the first night, makes two players the lovers of a new couple, and joins it.
 */
class GameCupidTest {

    private static final PlayerId CUPID = PlayerId.of("cupid");
    private static final PlayerId CUPID2 = PlayerId.of("cupid2");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(CUPID, StandardRoles.CUPID);
        roles.put(CUPID2, StandardRoles.CUPID);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    private EventOutcome pair(PlayerId cupid, PlayerId first, PlayerId second) {
        return game.apply(new UseAbilityEvent(cupid, Ability.PAIR, first, second, null));
    }

    @Test
    void startsInTheVillageWithASpeedOfTwo() {
        assertEquals(Team.VILLAGER, game.teams().get(CUPID));
        assertEquals(2, game.speeds().get(CUPID));
    }

    @Test
    void pairsTwoPlayersDuringTheFirstNightAndJoinsTheirCouple() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleFormed(1, V1, W1), new GameUpdate.CoupleFormed(1, W1, V1),
                new GameUpdate.CoupleJoined(1, CUPID, List.of(V1, W1))), pair(CUPID, V1, W1));
        assertEquals(Team.COUPLE, game.teams().get(V1));
        assertEquals(Team.COUPLE, game.teams().get(W1));
        assertEquals(Team.COUPLE, game.teams().get(CUPID));
        Couple couple = game.couples().getFirst();
        assertEquals(List.of(V1, W1, CUPID), couple.members());
        assertEquals(List.of(CUPID), couple.others());
        assertEquals(Team.VILLAGER, game.player(V1).orElseThrow().ownTeam());
        assertEquals(Team.WEREWOLF, game.player(W1).orElseThrow().ownTeam());
    }

    @Test
    void pairsPlayersWhereverTheyStand() {
        game.apply(new MovePlayerEvent(V1, "b"));
        game.advancePhase();

        assertTrue(pair(CUPID, V1, V2).accepted());
        assertEquals(Optional.of("b"), game.positionOf(V1));
    }

    @Test
    void onlyDuringTheFirstNight() {
        assertEquals(EventOutcome.rejected("PAIR can only be used during the night"), pair(CUPID, V1, V2));
        game.advancePhase();
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("PAIR can only be used during the first night"), pair(CUPID, V1, V2));
        assertEquals(List.of(), game.couples());
    }

    @Test
    void onceAGame() {
        game.advancePhase();
        pair(CUPID, V1, V2);

        assertEquals(EventOutcome.rejected("PAIR already used (limit: 1 per game)"), pair(CUPID, V3, W1));
    }

    @Test
    void needsTwoDifferentLivingPlayers() {
        game.apply(new KillPlayerEvent(V3));
        game.advancePhase();

        assertEquals(EventOutcome.rejected("PAIR needs a target"), pair(CUPID, null, V2));
        assertEquals(EventOutcome.rejected("PAIR needs a second target"), pair(CUPID, V1, null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), pair(CUPID, V1, PlayerId.of("ghost")));
        assertEquals(EventOutcome.rejected("player v3 is already dead"), pair(CUPID, V3, V1));
        assertEquals(EventOutcome.rejected("player v3 is already dead"), pair(CUPID, V1, V3));
        assertEquals(EventOutcome.rejected("the two lovers must be different players"), pair(CUPID, V1, V1));
        assertTrue(pair(CUPID, V1, V2).accepted(), "a refused pairing costs nothing");
    }

    @Test
    void mayChooseThemselvesAndIsThenALover() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleFormed(1, CUPID, V1),
                new GameUpdate.CoupleFormed(1, V1, CUPID)), pair(CUPID, CUPID, V1));
        assertEquals(List.of(CUPID, V1), game.couples().getFirst().members());
        assertEquals(Team.COUPLE, game.teams().get(CUPID));
    }

    @Test
    void cannotChooseAPlayerAlreadyInACouple() {
        game.advancePhase();
        pair(CUPID, V1, V2);

        assertEquals(EventOutcome.rejected("player v1 is already in a couple"), pair(CUPID2, V3, V1));
        assertEquals(EventOutcome.rejected("player cupid is already in a couple"), pair(CUPID2, CUPID, V3),
                "nor a cupid who joined a couple");
        assertEquals(EventOutcome.applied(new GameUpdate.CoupleFormed(2, V3, W1), new GameUpdate.CoupleFormed(2, W1, V3),
                new GameUpdate.CoupleJoined(2, CUPID2, List.of(V3, W1))), pair(CUPID2, V3, W1));
        assertEquals(2, game.couples().size());
    }

    @Test
    void aCupidAlreadyInACoupleDoesNotJoinTheNewOne() {
        game.advancePhase();
        pair(CUPID, CUPID2, V1);

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleFormed(2, V2, V3), new GameUpdate.CoupleFormed(2, V3, V2)),
                pair(CUPID2, V2, V3));
        assertEquals(List.of(V2, V3), game.couples().get(1).members());
        assertEquals(game.couples().getFirst(), game.player(CUPID2).orElseThrow().couple().orElseThrow());
    }

    @Test
    void notOnceDead() {
        game.advancePhase();
        game.apply(new KillPlayerEvent(CUPID));

        assertEquals(EventOutcome.rejected("player cupid is dead"), pair(CUPID, V1, V2));
    }
}
