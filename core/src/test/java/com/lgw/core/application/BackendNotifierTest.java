package com.lgw.core.application;

import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.protocol.InfectionAnnouncedMessage;
import com.lgw.core.protocol.PlayerInfectedMessage;
import com.lgw.core.protocol.InfectionArmedMessage;
import com.lgw.core.protocol.PreyChosenMessage;
import com.lgw.core.protocol.RoleGuessedMessage;
import com.lgw.core.protocol.CoupleLeftMessage;
import com.lgw.core.protocol.CoupleChatMessage;
import com.lgw.core.protocol.CoupleJoinedMessage;
import com.lgw.core.protocol.CoupleFormedMessage;
import com.lgw.core.protocol.BearGrowledMessage;
import com.lgw.core.protocol.DeathAbilityAvailableMessage;
import com.lgw.core.protocol.MarksCountedMessage;
import com.lgw.core.protocol.PlayerRevivedMessage;
import com.lgw.core.protocol.CorpseRemovedMessage;
import com.lgw.core.protocol.CorpseAppearedMessage;
import com.lgw.core.protocol.LonersSpottedMessage;
import com.lgw.core.protocol.IdiotRevealedMessage;
import com.lgw.core.protocol.PlayerProtectedMessage;
import com.lgw.core.protocol.RoleAnnouncedMessage;
import com.lgw.core.protocol.RoleSeenMessage;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.MarksMessage;
import com.lgw.core.protocol.PhaseChangedMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.protocol.PlayersCountedMessage;
import com.lgw.core.protocol.PlayerMarkedMessage;
import com.lgw.core.protocol.PlayerMovedMessage;
import com.lgw.core.protocol.VoteCastMessage;
import com.lgw.core.protocol.VoteResultMessage;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BackendNotifierTest {

    private static final GameId GAME_ID = GameId.of("g1");

    private final List<OutgoingMessage> sent = new ArrayList<>();
    private final BackendNotifier notifier = new BackendNotifier(sent::add);

    @Test
    void reportsTheCreationWithRolesTeamsSpeedsPositionsAndPhase() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        roles.put(PlayerId.of("p2"), StandardRoles.VILLAGER);
        Map<PlayerId, Team> teams = new LinkedHashMap<>();
        teams.put(PlayerId.of("p1"), Team.WEREWOLF);
        teams.put(PlayerId.of("p2"), Team.VILLAGER);
        Map<PlayerId, Integer> speeds = new LinkedHashMap<>();
        speeds.put(PlayerId.of("p1"), 3);
        speeds.put(PlayerId.of("p2"), 2);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(PlayerId.of("p1"), "church");
        positions.put(PlayerId.of("p2"), "farm");

        notifier.onGameStarted(new GameStart(GAME_ID, "village", roles, teams, speeds, positions, Phase.DAY, 1,
                Duration.ofSeconds(90), Duration.ofSeconds(15)));

        Map<String, String> expectedRoles = new LinkedHashMap<>();
        expectedRoles.put("p1", "werewolf");
        expectedRoles.put("p2", "villager");
        Map<String, String> expectedTeams = new LinkedHashMap<>();
        expectedTeams.put("p1", "WEREWOLF");
        expectedTeams.put("p2", "VILLAGER");
        Map<String, Integer> expectedSpeeds = new LinkedHashMap<>();
        expectedSpeeds.put("p1", 3);
        expectedSpeeds.put("p2", 2);
        Map<String, String> expectedPositions = new LinkedHashMap<>();
        expectedPositions.put("p1", "church");
        expectedPositions.put("p2", "farm");
        assertEquals(List.of(new GameCreatedMessage("g1", "village", expectedRoles, expectedTeams, expectedSpeeds,
                expectedPositions,
                "DAY", 1, 90, 15)), sent);
        GameCreatedMessage created = (GameCreatedMessage) sent.getFirst();
        assertEquals(List.of("p1", "p2"), List.copyOf(created.roles().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.teams().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.speeds().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.positions().keySet()));
    }

    @Test
    void reportsAMarkWithItsTarget() {
        PlayerId marker = PlayerId.of("p1");
        PlayerId target = PlayerId.of("p2");
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(marker, Ability.MARK, target),
                List.of(new GameUpdate.PlayerMarked(marker, target)));

        assertEquals(List.of(new PlayerMarkedMessage("g1", "p1", "p2")), sent);
    }

    @Test
    void reportsWhatTheSeersSee() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.SEE, PlayerId.of("p2")),
                List.of(new GameUpdate.RoleSeen(PlayerId.of("p1"), PlayerId.of("p2"), "werewolf"),
                        new GameUpdate.RoleAnnounced("werewolf")));

        assertEquals(List.of(new RoleSeenMessage("g1", "p1", "p2", "werewolf"),
                new RoleAnnouncedMessage("g1", "werewolf")), sent);
    }

    @Test
    void reportsAProtection() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.PROTECT, PlayerId.of("p2")),
                List.of(new GameUpdate.PlayerProtected(PlayerId.of("p1"), PlayerId.of("p2"))));

        assertEquals(List.of(new PlayerProtectedMessage("g1", "p1", "p2")), sent);
    }

    @Test
    void reportsTheRevealOfTheVillageIdiot() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.IdiotRevealed(PlayerId.of("p3"))));

        assertEquals(List.of(new IdiotRevealedMessage("g1", "p3")), sent);
    }

    @Test
    void reportsTheCountedPlayers() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.COUNT_PLAYERS, null),
                List.of(new GameUpdate.PlayersCounted(PlayerId.of("p1"), Map.of("farm", 2, "mill", 0))));

        assertEquals(List.of(new PlayersCountedMessage("g1", "p1", Map.of("farm", 2, "mill", 0))), sent);
    }

    @Test
    void reportsTheSpottedLoners() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.SPOT_LONERS, null),
                List.of(new GameUpdate.LonersSpotted(PlayerId.of("p1"), List.of("farm", "mill"))));

        assertEquals(List.of(new LonersSpottedMessage("g1", "p1", List.of("farm", "mill"))), sent);
    }

    @Test
    void reportsTheKillOfTheWerewolvesWithoutKiller() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.PlayerKilled(PlayerId.of("p2"), null,
                DeathCause.WEREWOLVES), new GameUpdate.PhaseChanged(Phase.DAY, 2)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", null, "WEREWOLVES"),
                new PhaseChangedMessage("g1", "DAY", 2)), sent);
    }

    @Test
    void reportsTheMarksInPlayerOrder() {
        Map<PlayerId, List<PlayerId>> marks = new LinkedHashMap<>();
        marks.put(PlayerId.of("p3"), List.of(PlayerId.of("p1"), PlayerId.of("p2")));
        marks.put(PlayerId.of("p1"), List.of(PlayerId.of("p2")));
        notifier.onMarksReported(new MarksReport(GAME_ID, new GameTime(2, Phase.NIGHT), marks));

        Map<String, List<String>> expected = new LinkedHashMap<>();
        expected.put("p3", List.of("p1", "p2"));
        expected.put("p1", List.of("p2"));
        assertEquals(List.of(new MarksMessage("g1", "NIGHT", 2, expected)), sent);
        assertEquals(List.of("p3", "p1"), List.copyOf(((MarksMessage) sent.getFirst()).marks().keySet()));
    }

    @Test
    void reportsNoMarksDuringTheDay() {
        notifier.onMarksReported(new MarksReport(GAME_ID, new GameTime(1, Phase.DAY), Map.of()));

        assertEquals(List.of(new MarksMessage("g1", "DAY", 1, Map.of())), sent);
    }

    @Test
    void reportsAVoteWithoutItsTarget() {
        PlayerId voter = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(voter, Ability.VOTE, PlayerId.of("p2")),
                List.of(new GameUpdate.VoteCast(voter)));

        assertEquals(List.of(new VoteCastMessage("g1", "p1")), sent);
    }

    @Test
    void reportsTheEndOfTheVoteThenTheEliminationAndTheNight() {
        Map<PlayerId, Integer> votes = new LinkedHashMap<>();
        votes.put(PlayerId.of("p2"), 2);
        votes.put(PlayerId.of("p1"), 1);
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.VoteResult(4, votes, PlayerId.of("p2")),
                new GameUpdate.PlayerKilled(PlayerId.of("p2"), null, DeathCause.VOTE),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 4)));

        Map<String, Integer> expectedVotes = new LinkedHashMap<>();
        expectedVotes.put("p2", 2);
        expectedVotes.put("p1", 1);
        assertEquals(List.of(new VoteResultMessage("g1", 4, expectedVotes, "p2"),
                new PlayerKilledMessage("g1", "p2", null, "VOTE"),
                new PhaseChangedMessage("g1", "NIGHT", 4)), sent);
        assertEquals(List.of("p2", "p1"), List.copyOf(((VoteResultMessage) sent.getFirst()).votes().keySet()));
    }

    @Test
    void reportsAVoteWithoutElimination() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.VoteResult(1, Map.of(), null)));

        assertEquals(List.of(new VoteResultMessage("g1", 1, Map.of(), null)), sent);
    }

    @Test
    void reportsAPhaseChange() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.PhaseChanged(Phase.NIGHT, 3)));

        assertEquals(List.of(new PhaseChangedMessage("g1", "NIGHT", 3)), sent);
    }

    @Test
    void reportsARejectedAbility() {
        notifier.onEventRejected(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.MARK, null),
                "MARK needs a target");

        assertEquals(List.of(new EventRejectedMessage("g1", "USE_ABILITY", "MARK needs a target")), sent);
    }

    @Test
    void reportsAKill() {
        PlayerId p2 = PlayerId.of("p2");
        notifier.onEventAccepted(GAME_ID, new KillPlayerEvent(p2), List.of(new GameUpdate.PlayerKilled(p2, null, DeathCause.ADMIN)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", null, "ADMIN")), sent);
    }

    @Test
    void reportsAMove() {
        PlayerId p1 = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new MovePlayerEvent(p1, "mill"),
                List.of(new GameUpdate.PlayerMoved(p1, "farm", "mill")));

        assertEquals(List.of(new PlayerMovedMessage("g1", "p1", "farm", "mill")), sent);
    }

    @Test
    void reportsEveryUpdateOfAnEventInOrder() {
        PlayerId p1 = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new MovePlayerEvent(p1, "mill"),
                List.of(new GameUpdate.PlayerMoved(p1, "farm", "mill"), new GameUpdate.PlayerKilled(p1, null, DeathCause.ADMIN)));

        assertEquals(List.of(new PlayerMovedMessage("g1", "p1", "farm", "mill"),
                        new PlayerKilledMessage("g1", "p1", null, "ADMIN")),
                sent);
    }

    @Test
    void reportsARejectedMove() {
        notifier.onEventRejected(GAME_ID, new MovePlayerEvent(PlayerId.of("p1"), "mill"), "place mill is full");

        assertEquals(List.of(new EventRejectedMessage("g1", "MOVE_PLAYER", "place mill is full")), sent);
    }

    @Test
    void reportsARejectedEvent() {
        notifier.onEventRejected(GAME_ID, new KillPlayerEvent(PlayerId.of("p2")), "player p2 is already dead");

        assertEquals(List.of(new EventRejectedMessage("g1", "KILL_PLAYER", "player p2 is already dead")), sent);
    }

    @Test
    void reportsTheWinners() {
        notifier.onGameEnded(new GameResult(GAME_ID, Team.VILLAGER, List.of(PlayerId.of("p1"), PlayerId.of("p3"))));

        assertEquals(List.of(new GameEndedMessage("g1", "VILLAGER", List.of("p1", "p3"))), sent);
    }

    @Test
    void requiresASender() {
        assertThrows(NullPointerException.class, () -> new BackendNotifier(null));
    }

    @Test
    void reportsTheCorpsesAndTheRevivals() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.CorpseAppeared(PlayerId.of("p2"), "farm"),
                new GameUpdate.CorpseRemoved(PlayerId.of("p2"), "farm"),
                new GameUpdate.PlayerRevived(PlayerId.of("p1"), PlayerId.of("p3"), "mill")));

        assertEquals(List.of(new CorpseAppearedMessage("g1", "p2", "farm"), new CorpseRemovedMessage("g1", "p2", "farm"),
                new PlayerRevivedMessage("g1", "p1", "p3", "mill")), sent);
    }

    @Test
    void reportsTheKillOfAnAssassin() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.ASSASSINATE, PlayerId.of("p2")),
                List.of(new GameUpdate.PlayerKilled(PlayerId.of("p2"), PlayerId.of("p1"), DeathCause.ASSASSIN)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", "p1", "ASSASSIN")), sent);
    }

    @Test
    void reportsTheUpdatesOfTheHunterAndTheBearTamer() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.MarksCounted(PlayerId.of("p1"), 2),
                new GameUpdate.DeathAbilityAvailable(PlayerId.of("p1"), Ability.SHOOT),
                new GameUpdate.BearGrowled(PlayerId.of("p2"), "farm", 1)));

        assertEquals(List.of(new MarksCountedMessage("g1", "p1", 2), new DeathAbilityAvailableMessage("g1", "p1", "SHOOT"),
                new BearGrowledMessage("g1", "p2", "farm", 1)), sent);
    }

    @Test
    void reportsTheShotOfTheHunter() {
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.SHOOT, PlayerId.of("p2")),
                List.of(new GameUpdate.PlayerKilled(PlayerId.of("p2"), PlayerId.of("p1"), DeathCause.HUNTER)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", "p1", "HUNTER")), sent);
    }

    @Test
    void reportsTheUpdatesOfTheCouples() {
        PlayerId p1 = PlayerId.of("p1");
        PlayerId p2 = PlayerId.of("p2");
        PlayerId cupid = PlayerId.of("cupid");
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(cupid, Ability.PAIR, p1, p2, null),
                List.of(new GameUpdate.CoupleFormed(1, p1, p2), new GameUpdate.CoupleJoined(1, cupid, List.of(p1, p2))));
        notifier.onEventAccepted(GAME_ID, new SendCoupleMessageEvent(p1, "hi"),
                List.of(new GameUpdate.CoupleMessage(1, p1, p2, "hi")));
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.PlayerKilled(p2, null, DeathCause.LOVE),
                new GameUpdate.CoupleLeft(1, cupid, Team.VILLAGER)));

        assertEquals(List.of(new CoupleFormedMessage("g1", 1, "p1", "p2"),
                new CoupleJoinedMessage("g1", 1, "cupid", List.of("p1", "p2")),
                new CoupleChatMessage("g1", 1, "p1", "p2", "hi"), new PlayerKilledMessage("g1", "p2", null, "LOVE"),
                new CoupleLeftMessage("g1", 1, "cupid", "VILLAGER")), sent);
    }

    @Test
    void reportsTheUpdatesOfKiraTheWhiteWerewolfAndTheInfectFather() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.RoleGuessed(PlayerId.of("k"), PlayerId.of("p1"), "seer"),
                new GameUpdate.PreyChosen(PlayerId.of("w"), PlayerId.of("p2")), new GameUpdate.InfectionArmed(PlayerId.of("f")),
                new GameUpdate.PlayerInfected(PlayerId.of("p3")), new GameUpdate.InfectionAnnounced(),
                new GameUpdate.PlayerKilled(PlayerId.of("p1"), PlayerId.of("k"), DeathCause.KIRA),
                new GameUpdate.PlayerKilled(PlayerId.of("p2"), PlayerId.of("w"), DeathCause.WHITE_WEREWOLF)));

        assertEquals(List.of(new RoleGuessedMessage("g1", "k", "p1", "seer"), new PreyChosenMessage("g1", "w", "p2"),
                new InfectionArmedMessage("g1", "f"), new PlayerInfectedMessage("g1", "p3"), new InfectionAnnouncedMessage("g1"),
                new PlayerKilledMessage("g1", "p1", "k", "KIRA"), new PlayerKilledMessage("g1", "p2", "w", "WHITE_WEREWOLF")),
                sent);
    }

    @Test
    void reportsTheDeathOfAnInfectedPlayer() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.PlayerKilled(PlayerId.of("p1"), null, DeathCause.VOTE, true)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p1", null, "VOTE", true)), sent);
    }

    @Test
    void reportsACoupleVictoryAndADraw() {
        notifier.onGameEnded(new GameResult(GAME_ID, Team.COUPLE, List.of(PlayerId.of("p1"), PlayerId.of("p2"))));
        notifier.onGameEnded(new GameResult(GameId.of("g2"), null, List.of()));

        assertEquals(List.of(new GameEndedMessage("g1", "COUPLE", List.of("p1", "p2")),
                new GameEndedMessage("g2", null, List.of())), sent);
    }
}
