package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Couples: two lovers who die together, other members who win with them, one side per couple, and the
 * chat of the lovers.
 */
class GameCoupleTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId CUPID = PlayerId.of("cupid");
    private static final PlayerId CUPID2 = PlayerId.of("cupid2");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");
    private static final PlayerId WITCH = PlayerId.of("witch");

    private final MutableClock clock = new MutableClock();

    /** Everyone on {@code a}. */
    private Game game(Object... playersAndRoles) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        for (int i = 0; i < playersAndRoles.length; i += 2) {
            roles.put((PlayerId) playersAndRoles[i], (Role) playersAndRoles[i + 1]);
        }
        return TestGames.game(GAME_ID, roles, clock);
    }

    /** cupid, v1, v2, v3, w1, w2: night 1, v1 and w1 are lovers, the cupid joined them. */
    private Game pairedGame() {
        Game game = game(CUPID, StandardRoles.CUPID, V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER,
                V3, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF, W2, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, V1, W1);
        return game;
    }

    private static void pair(Game game, PlayerId cupid, PlayerId first, PlayerId second) {
        assertTrue(game.apply(new UseAbilityEvent(cupid, Ability.PAIR, first, second, null)).accepted());
    }

    private static EventOutcome say(Game game, PlayerId sender, String text) {
        return game.apply(new SendCoupleMessageEvent(sender, text));
    }

    @Test
    void whenALoverDiesTheOtherDiesAtOnceAndEveryMemberGoesBackToTheirTeam() {
        Game game = pairedGame();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.ADMIN), new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.PlayerKilled(W1, null, DeathCause.LOVE), new GameUpdate.CorpseAppeared(W1, "a"),
                new GameUpdate.CoupleLeft(1, V1, Team.VILLAGER), new GameUpdate.CoupleLeft(1, W1, Team.WEREWOLF),
                new GameUpdate.CoupleLeft(1, CUPID, Team.VILLAGER)), game.apply(new KillPlayerEvent(V1)).updates());
        assertTrue(game.couples().getFirst().isBroken());
        assertEquals(Team.VILLAGER, game.teams().get(CUPID));
        assertEquals(Team.VILLAGER, game.teams().get(V1), "the dead lovers are back in their team too");
        assertEquals(Team.WEREWOLF, game.teams().get(W1));
        for (PlayerId member : List.of(V1, W1, CUPID)) {
            assertEquals(Optional.empty(), game.player(member).orElseThrow().couple(), member.value());
        }
    }

    @Test
    void theCupidPlaysAloneUntilTheyFormACouple() {
        Game game = game(CUPID, StandardRoles.CUPID, V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER,
                W1, StandardRoles.WEREWOLF);
        assertEquals(Team.SOLO, game.teams().get(CUPID));

        game.apply(new KillPlayerEvent(W1));

        assertFalse(game.isOver(), "a cupid without a couple is not with the village");
    }

    @Test
    void aCupidWhoOutlivesTheirCoupleWinsWithTheVillage() {
        Game game = pairedGame();
        game.apply(new KillPlayerEvent(V1));

        game.apply(new KillPlayerEvent(W2));

        GameResult result = game.result().orElseThrow();
        assertEquals(Team.VILLAGER, result.winningTeam());
        assertTrue(result.winners().contains(CUPID));
    }

    /** v1, v2, v3, w1 with a random couple. */
    private Game randomCoupleGame(long seed) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        return new Game(new GameSetup(GAME_ID, roles, TestMaps.line(), positions, Duration.ofSeconds(60),
                Duration.ofSeconds(20), true), clock, new Random(seed));
    }

    @Test
    void theRandomCoupleIsDrawnOnceAmongAllThePlayers() {
        Set<PlayerId> drawn = new HashSet<>();
        for (int seed = 0; seed < 50; seed++) {
            Game game = randomCoupleGame(seed);

            List<GameUpdate> updates = game.drawCouple();

            Couple couple = game.couples().getFirst();
            PlayerId first = couple.lovers().get(0);
            PlayerId second = couple.lovers().get(1);
            assertEquals(List.of(new GameUpdate.CoupleFormed(1, first, second),
                    new GameUpdate.CoupleFormed(1, second, first)), updates);
            assertEquals(List.of(first, second), couple.members(), "no cupid");
            assertEquals(Team.COUPLE, game.teams().get(first));
            assertFalse(game.isOver());
            assertEquals(List.of(), game.drawCouple(), "only once");
            drawn.addAll(couple.lovers());
        }
        assertEquals(Set.of(V1, V2, V3, W1), drawn);
    }

    @Test
    void thereIsNoRandomCoupleUnlessAskedFor() {
        Game game = game(V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF);

        assertEquals(List.of(), game.drawCouple());
        assertEquals(List.of(), game.couples());
    }

    @Test
    void theOtherMembersDoNotDieWithTheCouple() {
        Game game = pairedGame();

        assertEquals(List.of(new GameUpdate.PlayerKilled(CUPID, null, DeathCause.ADMIN),
                new GameUpdate.CorpseAppeared(CUPID, "a")), game.apply(new KillPlayerEvent(CUPID)).updates());
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertTrue(game.player(W1).orElseThrow().isAlive());
        assertFalse(game.couples().getFirst().isBroken());
    }

    @Test
    void theWerewolvesKillingALoverKillTheOtherToo() {
        Game game = pairedGame();
        game.apply(new UseAbilityEvent(W2, Ability.MARK, V1));

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.PlayerKilled(W1, null, DeathCause.LOVE), new GameUpdate.CorpseAppeared(W1, "a"),
                new GameUpdate.CoupleLeft(1, V1, Team.VILLAGER), new GameUpdate.CoupleLeft(1, W1, Team.WEREWOLF),
                new GameUpdate.CoupleLeft(1, CUPID, Team.VILLAGER)), updates.subList(0, 7));
    }

    @Test
    void theVillageVotingOutALoverKillsTheOtherToo() {
        Game game = pairedGame();
        game.advancePhase();
        game.apply(new UseAbilityEvent(V2, Ability.VOTE, W1));

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(new GameUpdate.PlayerKilled(W1, null, DeathCause.VOTE), updates.get(1));
        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.LOVE), updates.get(2));
    }

    @Test
    void theCoupleWinsWhenOnlyItsMembersAreLeft() {
        Game game = pairedGame();
        game.apply(new KillPlayerEvent(V2));
        game.apply(new KillPlayerEvent(V3));
        assertFalse(game.isOver());

        game.apply(new KillPlayerEvent(W2));

        assertEquals(new GameResult(GAME_ID, Team.COUPLE, List.of(V1, W1, CUPID)), game.result().orElseThrow(),
                "lovers first, then the other members");
    }

    @Test
    void aDeadMemberStillWinsWithTheCouple() {
        Game game = pairedGame();
        game.apply(new KillPlayerEvent(CUPID));
        game.apply(new KillPlayerEvent(V2));
        game.apply(new KillPlayerEvent(V3));
        game.apply(new KillPlayerEvent(W2));

        assertEquals(new GameResult(GAME_ID, Team.COUPLE, List.of(V1, W1, CUPID)), game.result().orElseThrow());
    }

    @Test
    void theMembersOfABrokenCoupleWinWithTheirTeamDeadOrAlive() {
        Game game = pairedGame();
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(W2));

        assertEquals(new GameResult(GAME_ID, Team.VILLAGER, List.of(CUPID, V1, V2, V3)), game.result().orElseThrow(),
                "the dead villager lover is a villager again, the dead werewolf lover a werewolf");
    }

    @Test
    void twoCouplesNeverWinTogether() {
        Game game = game(CUPID, StandardRoles.CUPID, CUPID2, StandardRoles.CUPID, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, V3, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, V1, V2);
        pair(game, CUPID2, V3, W1);

        assertFalse(game.isOver(), "every player is in a couple, but there are two couples");
        game.apply(new KillPlayerEvent(V3));
        assertEquals(Team.VILLAGER, game.teams().get(CUPID2));
        assertFalse(game.isOver(), "the released cupid is not with the other couple");

        game.apply(new KillPlayerEvent(CUPID2));
        assertEquals(new GameResult(GAME_ID, Team.COUPLE, List.of(V1, V2, CUPID)), game.result().orElseThrow(),
                "only the members of the winning couple win");
    }

    @Test
    void twoWerewolvesInLoveFormTheirOwnSide() {
        Game game = game(CUPID, StandardRoles.CUPID, V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF,
                W2, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, W1, W2);
        game.apply(new KillPlayerEvent(V1));

        assertEquals(new GameResult(GAME_ID, Team.COUPLE, List.of(W1, W2, CUPID)), game.result().orElseThrow());
    }

    @Test
    void theLoversChatAsMuchAsTheyLike() {
        Game game = pairedGame();

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleMessage(1, V1, W1, "hello")), say(game, V1, "hello"));
        assertEquals(EventOutcome.applied(new GameUpdate.CoupleMessage(1, W1, V1, "hi")), say(game, W1, "hi"));
        game.advancePhase();
        for (int i = 0; i < 20; i++) {
            assertTrue(say(game, V1, "message " + i).accepted(), "during the day too, without limit");
        }
    }

    @Test
    void eachCoupleHasItsOwnChat() {
        Game game = game(CUPID, StandardRoles.CUPID, CUPID2, StandardRoles.CUPID, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, V3, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, V1, V2);
        pair(game, CUPID2, V3, W1);

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleMessage(2, W1, V3, "psst")), say(game, W1, "psst"));
    }

    @Test
    void onlyTheLivingLoversChat() {
        Game game = pairedGame();

        assertEquals(EventOutcome.rejected("player cupid is not a lover of a couple"), say(game, CUPID, "me too"));
        assertEquals(EventOutcome.rejected("player v2 is not a lover of a couple"), say(game, V2, "hey"));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), say(game, PlayerId.of("ghost"), "boo"));
        game.apply(new KillPlayerEvent(V1));
        assertEquals(EventOutcome.rejected("player w1 is dead"), say(game, W1, "farewell"));
    }

    @Test
    void aMessageIsNeitherBlankNorTooLong() {
        Game game = pairedGame();

        assertEquals(EventOutcome.rejected("message is empty"), say(game, V1, " "));
        assertEquals(EventOutcome.rejected("message is too long (at most 500 characters)"), say(game, V1, "x".repeat(501)));
        assertTrue(say(game, V1, "x".repeat(Game.MAX_COUPLE_MESSAGE_LENGTH)).accepted());
    }

    @Test
    void aRevivedLoverIsNotInTheCoupleAnyMoreAndANewCoupleMayBeFormedWithoutThem() {
        Game game = game(CUPID, StandardRoles.CUPID, CUPID2, StandardRoles.CUPID, WITCH, StandardRoles.WITCH,
                V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER, V3, StandardRoles.VILLAGER,
                W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, V1, V2);
        game.apply(new KillPlayerEvent(V2));
        game.apply(new UseAbilityEvent(WITCH, Ability.RESURRECT, V1));

        assertEquals(Team.VILLAGER, game.teams().get(V1));
        pair(game, CUPID2, V1, V3);
        assertEquals(List.of(V1, V3, CUPID2), game.player(V1).orElseThrow().couple().orElseThrow().members(),
                "the revived lover is free to be paired again");
    }

    @Test
    void aRevivedLoverIsBackInTheirOwnTeamAndOutOfTheCouple() {
        Game game = game(CUPID, StandardRoles.CUPID, WITCH, StandardRoles.WITCH, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF, W2, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, V1, W1);
        game.apply(new KillPlayerEvent(V1));

        assertTrue(game.apply(new UseAbilityEvent(WITCH, Ability.RESURRECT, W1)).accepted());

        assertEquals(Team.WEREWOLF, game.teams().get(W1));
        assertEquals(Optional.empty(), game.player(W1).orElseThrow().couple());
        assertEquals(EventOutcome.rejected("player w1 is not a lover of a couple"), say(game, W1, "where are you?"));
    }

    @Test
    void anAssassinWhoKillsTheirLoverDiesOfGrief() {
        PlayerId assassin = PlayerId.of("assassin");
        Game game = game(CUPID, StandardRoles.CUPID, assassin, StandardRoles.ASSASSIN, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        pair(game, CUPID, assassin, V1);

        List<GameUpdate> updates = game.apply(new UseAbilityEvent(assassin, Ability.ASSASSINATE, V1)).updates();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, assassin, DeathCause.ASSASSIN),
                new GameUpdate.PlayerKilled(assassin, null, DeathCause.LOVE), new GameUpdate.CorpseAppeared(assassin, "a"),
                new GameUpdate.CoupleLeft(1, assassin, Team.SOLO), new GameUpdate.CoupleLeft(1, V1, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, CUPID, Team.VILLAGER)), updates);
    }
}
