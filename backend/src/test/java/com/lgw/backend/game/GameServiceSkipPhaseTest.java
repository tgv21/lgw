package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.map.MapService;
import com.lgw.backend.testsupport.FakeCore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The anonymous votes to skip the phase. */
class GameServiceSkipPhaseTest {

    private final FakeCore core = new FakeCore();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService service = new GameService(core, maps, Duration.ofMillis(500), clock, () -> "g1");

    @BeforeEach
    void startGame() {
        core.listen(List.<CoreEventListener>of(maps, service));
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), "village",
                    Map.of("a", "villager", "b", "villager", "w", "werewolf"),
                    Map.of("a", "VILLAGER", "b", "VILLAGER", "w", "WEREWOLF"),
                    Map.of("a", "mill", "b", "well", "w", "square"), "DAY", 1, 60));
            case CoreCommand.SkipPhase vote ->
                    List.of(new CoreEvent.PhaseSkipVoted(vote.gameId(), vote.playerId(), vote.skip()));
            default -> List.of();
        };
        service.createGame("village", List.of("a", "b", "w"), Map.of("villager", 2, "werewolf", 1), 60, null);
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    private GameView.PhaseSkip seenBy(String viewer) {
        return service.getGame("g1").visibleTo(viewer).phaseSkip();
    }

    @Test
    void thePlayersOnlySeeHowManyVotedAndTheirOwnVote() {
        assertThat(seenBy("a")).isEqualTo(new GameView.PhaseSkip(0, false));

        GameView answer = service.voteToSkipPhase("g1", "a", true);

        assertThat(core.commands).contains(new CoreCommand.SkipPhase("g1", "a", true));
        assertThat(answer.visibleTo("a").phaseSkip()).isEqualTo(new GameView.PhaseSkip(1, true));
        assertThat(seenBy("b")).isEqualTo(new GameView.PhaseSkip(1, false));
        assertThat(service.getGame("g1").visibleTo("b").secrecy().skipVoters()).isEmpty();
        assertThat(service.getGame("g1").log()).hasSize(1);

        service.voteToSkipPhase("g1", "a", false);
        assertThat(seenBy("a")).isEqualTo(new GameView.PhaseSkip(0, false));
    }

    @Test
    void theVotesAreForgottenWhenThePhaseChanges() throws Exception {
        service.voteToSkipPhase("g1", "a", true);
        core.push(new CoreEvent.PhaseChanged("g1", "NIGHT", 1));

        assertThat(seenBy("a")).isEqualTo(new GameView.PhaseSkip(0, false));
        assertThat(service.getGame("g1").phaseEndsAt()).isEqualTo(clock.instant().plusSeconds(60));
    }

    @Test
    void aSecretDeathDoesNotChangeTheCountUntilItIsAnnounced() throws Exception {
        service.voteToSkipPhase("g1", "a", true);
        service.voteToSkipPhase("g1", "b", true);

        core.push(new CoreEvent.PlayerKilled("g1", "a", null, "WEREWOLVES"));
        assertThat(seenBy("b").votes()).isEqualTo(2);

        core.push(new CoreEvent.PlayerKilled("g1", "b", null, "VOTE"));
        assertThat(seenBy("w").votes()).isEqualTo(1);
    }

    @Test
    void refusesTheOthersAndReportsTheRefusalOfTheCore() {
        assertThatThrownBy(() -> service.voteToSkipPhase("g1", "stranger", true))
                .isInstanceOf(NotAllowedException.class);

        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "SKIP_PHASE", "player a is dead"));
        assertThatThrownBy(() -> service.voteToSkipPhase("g1", "a", true))
                .isInstanceOf(EventRejectedException.class).hasMessageContaining("dead");
    }
}
