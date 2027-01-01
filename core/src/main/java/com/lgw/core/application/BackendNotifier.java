package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.protocol.BearGrowledMessage;
import com.lgw.core.protocol.CorpseAppearedMessage;
import com.lgw.core.protocol.CoupleChatMessage;
import com.lgw.core.protocol.CoupleFormedMessage;
import com.lgw.core.protocol.CoupleJoinedMessage;
import com.lgw.core.protocol.CoupleLeftMessage;
import com.lgw.core.protocol.DeathAbilityAvailableMessage;
import com.lgw.core.protocol.InfectionAnnouncedMessage;
import com.lgw.core.protocol.InfectionArmedMessage;
import com.lgw.core.protocol.MarksCountedMessage;
import com.lgw.core.protocol.MayorElectedMessage;
import com.lgw.core.protocol.MayorNamedMessage;
import com.lgw.core.protocol.PlayerInfectedMessage;
import com.lgw.core.protocol.PreyChosenMessage;
import com.lgw.core.protocol.RoleGuessedMessage;
import com.lgw.core.protocol.CorpseRemovedMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.MarksMessage;
import com.lgw.core.protocol.PhaseChangedMessage;
import com.lgw.core.protocol.PhaseSkipVotedMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.protocol.IdiotRevealedMessage;
import com.lgw.core.protocol.LonersSpottedMessage;
import com.lgw.core.protocol.PlayerMarkedMessage;
import com.lgw.core.protocol.PlaceScatteredMessage;
import com.lgw.core.protocol.PlacesEnlargedMessage;
import com.lgw.core.protocol.PlayerProtectedMessage;
import com.lgw.core.protocol.PlayerTeleportedMessage;
import com.lgw.core.protocol.PlayersCountedMessage;
import com.lgw.core.protocol.PlayerRevivedMessage;
import com.lgw.core.protocol.RoleAnnouncedMessage;
import com.lgw.core.protocol.RoleSeenMessage;
import com.lgw.core.protocol.PlayerMovedMessage;
import com.lgw.core.protocol.SuccessionOpenedMessage;
import com.lgw.core.protocol.TieBreakStartedMessage;
import com.lgw.core.protocol.VoteCastMessage;
import com.lgw.core.protocol.VoteResultMessage;
import com.lgw.core.session.GameListener;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reports what happens in the games to the backend, as protocol messages.
 */
public final class BackendNotifier implements GameListener {

    private final MessageSender sender;

    public BackendNotifier(MessageSender sender) {
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    @Override
    public void onGameStarted(GameStart start) {
        Map<String, String> roles = new LinkedHashMap<>();
        start.roles().forEach((player, role) -> roles.put(player.value(), role.name()));
        Map<String, String> teams = new LinkedHashMap<>();
        start.teams().forEach((player, team) -> teams.put(player.value(), team.name()));
        Map<String, Integer> speeds = new LinkedHashMap<>();
        start.speeds().forEach((player, speed) -> speeds.put(player.value(), speed));
        Map<String, String> positions = new LinkedHashMap<>();
        start.positions().forEach((player, place) -> positions.put(player.value(), place));
        sender.send(new GameCreatedMessage(start.gameId().value(), start.mapName(), roles, teams, speeds, positions,
                start.phase().name(), start.day(), start.phaseDuration().toSeconds(),
                start.moveCooldown().toSeconds()));
    }

    @Override
    public void onEventAccepted(GameId gameId, GameEvent event, List<GameUpdate> updates) {
        send(gameId, updates);
    }

    @Override
    public void onGameUpdated(GameId gameId, List<GameUpdate> updates) {
        send(gameId, updates);
    }

    private void send(GameId gameId, List<GameUpdate> updates) {
        for (GameUpdate update : updates) {
            sender.send(switch (update) {
                case GameUpdate.PlayerKilled killed -> new PlayerKilledMessage(gameId.value(),
                        killed.player().value(), killed.killer() == null ? null : killed.killer().value(),
                        killed.cause().name(), killed.infected());
                case GameUpdate.PlayerMoved moved ->
                        new PlayerMovedMessage(gameId.value(), moved.player().value(), moved.from(), moved.to());
                case GameUpdate.PhaseChanged changed ->
                        new PhaseChangedMessage(gameId.value(), changed.phase().name(), changed.day());
                case GameUpdate.PhaseSkipVoted voted ->
                        new PhaseSkipVotedMessage(gameId.value(), voted.player().value(), voted.skip());
                case GameUpdate.PlayerMarked marked ->
                        new PlayerMarkedMessage(gameId.value(), marked.marker().value(), marked.target().value());
                case GameUpdate.VoteCast cast -> new VoteCastMessage(gameId.value(), cast.voter().value());
                case GameUpdate.VoteResult result -> voteResult(gameId, result);
                case GameUpdate.RoleSeen seen -> new RoleSeenMessage(gameId.value(), seen.seer().value(),
                        seen.target().value(), seen.role());
                case GameUpdate.RoleAnnounced announced -> new RoleAnnouncedMessage(gameId.value(), announced.role());
                case GameUpdate.PlayerProtected protection -> new PlayerProtectedMessage(gameId.value(),
                        protection.protector().value(), protection.target().value());
                case GameUpdate.IdiotRevealed revealed ->
                        new IdiotRevealedMessage(gameId.value(), revealed.player().value());
                case GameUpdate.LonersSpotted spotted ->
                        new LonersSpottedMessage(gameId.value(), spotted.player().value(), spotted.places());
                case GameUpdate.PlayersCounted counted ->
                        new PlayersCountedMessage(gameId.value(), counted.player().value(), counted.counts());
                case GameUpdate.CorpseAppeared corpse ->
                        new CorpseAppearedMessage(gameId.value(), corpse.player().value(), corpse.place());
                case GameUpdate.CorpseRemoved corpse ->
                        new CorpseRemovedMessage(gameId.value(), corpse.player().value(), corpse.place());
                case GameUpdate.PlayerRevived revived -> new PlayerRevivedMessage(gameId.value(),
                        revived.reviver().value(), revived.player().value(), revived.place());
                case GameUpdate.DeathAbilityAvailable available -> new DeathAbilityAvailableMessage(gameId.value(),
                        available.player().value(), available.ability().name());
                case GameUpdate.MarksCounted counted ->
                        new MarksCountedMessage(gameId.value(), counted.player().value(), counted.marks());
                case GameUpdate.BearGrowled growl -> new BearGrowledMessage(gameId.value(), growl.tamer().value(),
                        growl.place(), growl.werewolves());
                case GameUpdate.CoupleFormed formed -> new CoupleFormedMessage(gameId.value(), formed.couple(),
                        formed.lover().value(), formed.partner().value());
                case GameUpdate.CoupleJoined joined -> new CoupleJoinedMessage(gameId.value(), joined.couple(),
                        joined.member().value(), joined.lovers().stream().map(PlayerId::value).toList());
                case GameUpdate.CoupleLeft left -> new CoupleLeftMessage(gameId.value(), left.couple(),
                        left.member().value(), left.team().name());
                case GameUpdate.CoupleMessage message -> new CoupleChatMessage(gameId.value(), message.couple(),
                        message.sender().value(), message.recipient().value(), message.text());
                case GameUpdate.RoleGuessed guess -> new RoleGuessedMessage(gameId.value(), guess.guesser().value(),
                        guess.target().value(), guess.role());
                case GameUpdate.PreyChosen prey ->
                        new PreyChosenMessage(gameId.value(), prey.hunter().value(), prey.prey().value());
                case GameUpdate.InfectionArmed armed ->
                        new InfectionArmedMessage(gameId.value(), armed.infector().value());
                case GameUpdate.PlayerInfected infected ->
                        new PlayerInfectedMessage(gameId.value(), infected.player().value());
                case GameUpdate.PlayerTeleported teleported -> new PlayerTeleportedMessage(gameId.value(),
                        teleported.trickster().value(), teleported.player().value(), teleported.from(),
                        teleported.to());
                case GameUpdate.PlaceScattered scattered -> new PlaceScatteredMessage(gameId.value(),
                        scattered.trickster().value(), scattered.place());
                case GameUpdate.PlacesEnlarged enlarged ->
                        new PlacesEnlargedMessage(gameId.value(), enlarged.extraCapacity());
                case GameUpdate.MayorElected elected -> new MayorElectedMessage(gameId.value(),
                        votesByName(elected.votes()), elected.mayor() == null ? null : elected.mayor().value());
                case GameUpdate.TieBreakStarted started -> new TieBreakStartedMessage(gameId.value(),
                        started.mayor().value(), started.tied().stream().map(PlayerId::value).toList(),
                        started.duration().toSeconds());
                case GameUpdate.SuccessionOpened opened ->
                        new SuccessionOpenedMessage(gameId.value(), opened.mayor().value(),
                                opened.duration().toSeconds());
                case GameUpdate.MayorNamed named -> new MayorNamedMessage(gameId.value(),
                        named.previous().value(), named.mayor().value(), named.random());
                case GameUpdate.InfectionAnnounced ignored -> new InfectionAnnouncedMessage(gameId.value());
            });
        }
    }

    private static VoteResultMessage voteResult(GameId gameId, GameUpdate.VoteResult result) {
        return new VoteResultMessage(gameId.value(), result.day(), votesByName(result.votes()),
                result.eliminated() == null ? null : result.eliminated().value());
    }

    private static Map<String, Integer> votesByName(Map<PlayerId, Integer> counts) {
        Map<String, Integer> votes = new LinkedHashMap<>();
        counts.forEach((player, count) -> votes.put(player.value(), count));
        return votes;
    }

    @Override
    public void onMarksReported(MarksReport report) {
        Map<String, List<String>> marks = new LinkedHashMap<>();
        report.marks().forEach((target, markers) ->
                marks.put(target.value(), markers.stream().map(PlayerId::value).toList()));
        sender.send(new MarksMessage(report.gameId().value(), report.time().phase().name(), report.time().day(),
                marks));
    }

    @Override
    public void onEventRejected(GameId gameId, GameEvent event, String reason) {
        sender.send(new EventRejectedMessage(gameId.value(), EventTypes.of(event), reason));
    }

    @Override
    public void onGameEnded(GameResult result) {
        sender.send(new GameEndedMessage(
                result.gameId().value(),
                result.winningTeam() == null ? null : result.winningTeam().name(),
                result.winners().stream().map(PlayerId::value).toList()));
    }
}
