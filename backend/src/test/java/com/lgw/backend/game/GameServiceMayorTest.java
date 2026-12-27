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
import com.lgw.backend.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The mayor (election, ties, succession), and the voice of the dead hunter. */
class GameServiceMayorTest {

    private final FakeCore core = new FakeCore();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-20T12:00:00Z"));
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService service = new GameService(core, maps, Duration.ofMillis(500), clock, () -> "g1");

    @BeforeEach
    void startGame() {
        core.listen(List.<CoreEventListener>of(maps, service));
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), "village",
                    Map.of("a", "villager", "h", "hunter", "w", "werewolf"),
                    Map.of("a", "VILLAGER", "h", "VILLAGER", "w", "WEREWOLF"),
                    Map.of("a", "mill", "h", "mill", "w", "square"), "DAY", 1, 60));
            case CoreCommand.BreakTie choice -> List.of(
                    new CoreEvent.VoteResult(choice.gameId(), 2, Map.of("a", 1, "w", 1), choice.target()),
                    new CoreEvent.PlayerKilled(choice.gameId(), choice.target(), null, "VOTE"));
            case CoreCommand.NameSuccessor choice ->
                    List.of(new CoreEvent.MayorNamed(choice.gameId(), choice.playerId(), choice.target(), false));
            case CoreCommand.UseAbility use when "SHOOT".equals(use.ability()) ->
                    List.of(new CoreEvent.PlayerKilled(use.gameId(), use.target(), use.playerId(), "HUNTER"));
            default -> List.of();
        };
        service.createGame("village", List.of("a", "h", "w"), Map.of("villager", 1, "hunter", 1, "werewolf", 1), 60,
                null);
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    private GameView.Mayor seenBy(String viewer) {
        return service.getGame("g1").visibleTo(viewer).mayor();
    }

    private void elect(String mayor) throws Exception {
        core.push(new CoreEvent.MayorElected("g1", mayor == null ? Map.of() : Map.of(mayor, 2), mayor),
                new CoreEvent.PhaseChanged("g1", "NIGHT", 1));
    }

    @Test
    void everybodyKnowsTheElectedMayor() throws Exception {
        assertThat(seenBy("a")).isNull();
        elect("h");

        assertThat(seenBy("a")).isEqualTo(new GameView.Mayor("h", List.of(), null));
        assertThat(service.getGame("g1").visibleTo("w").log())
                .anyMatch(entry -> "MAYOR_ELECTED".equals(entry.type()) && "h".equals(entry.playerId()));
    }

    @Test
    void thereIsNoMayorWithoutVotes() throws Exception {
        elect(null);

        assertThat(seenBy("a")).isNull();
        assertThat(service.getGame("g1").log())
                .anyMatch(entry -> "MAYOR_ELECTED".equals(entry.type()) && entry.playerId() == null);
    }

    @Test
    void theMayorBreaksATie() throws Exception {
        elect("h");
        core.push(new CoreEvent.PhaseChanged("g1", "DAY", 2),
                new CoreEvent.TieBreakStarted("g1", "h", List.of("a", "w"), 30));

        assertThat(seenBy("a").tied()).containsExactly("a", "w");
        assertThat(service.getGame("g1").phaseEndsAt()).isEqualTo(clock.instant().plusSeconds(30));

        GameView broken = service.breakTie("g1", "h", "a");

        assertThat(core.commands).contains(new CoreCommand.BreakTie("g1", "h", "a"));
        assertThat(broken.mayor().tied()).isEmpty();
        assertThat(broken.voteResults().getLast().eliminatedId()).isEqualTo("a");
        assertThatThrownBy(() -> service.breakTie("g1", "stranger", "a")).isInstanceOf(NotAllowedException.class);
    }

    @Test
    void reportsTheRefusalOfTheCore() {
        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "BREAK_TIE", "there is no tie to break"));

        assertThatThrownBy(() -> service.breakTie("g1", "a", "w"))
                .isInstanceOf(EventRejectedException.class).hasMessageContaining("no tie");
    }

    @Test
    void theDeadMayorNamesTheirSuccessorAndOnlyTheyAreTold() throws Exception {
        elect("a");
        core.push(new CoreEvent.PlayerKilled("g1", "a", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared("g1", "a", "mill"), new CoreEvent.PhaseChanged("g1", "DAY", 2));
        assertThat(seenBy("a").successionEndsAt()).isNull();
        assertThat(seenBy("w")).as("the secret death does not show").isEqualTo(new GameView.Mayor("a", List.of(), null));

        clock.advance(Game.REPORT_DELAY);
        service.reportCorpse("g1", "h", "a");
        assertThat(core.commands).contains(new CoreCommand.RemoveCorpse("g1", "a"));
        core.push(new CoreEvent.CorpseRemoved("g1", "a", "mill"), new CoreEvent.SuccessionOpened("g1", "a", 30));
        assertThat(seenBy("a").successionEndsAt()).isEqualTo(clock.instant().plusSeconds(30));
        assertThat(seenBy("w").successionEndsAt()).isNull();

        assertThat(service.nameSuccessor("g1", "a", "w").mayor()).isEqualTo(new GameView.Mayor("w", List.of(), null));
        assertThat(service.getGame("g1").visibleTo("h").log().getLast())
                .satisfies(entry -> {
                    assertThat(entry.type()).isEqualTo("MAYOR_NAMED");
                    assertThat(entry.playerId()).isEqualTo("w");
                    assertThat(entry.players()).containsExactly("a");
                    assertThat(entry.reason()).isNull();
                });
    }

    @Test
    void tellsThatTheNewMayorWasDrawnAtRandom() throws Exception {
        elect("a");
        core.push(new CoreEvent.PlayerKilled("g1", "a", null, "VOTE"), new CoreEvent.SuccessionOpened("g1", "a", 30),
                new CoreEvent.MayorNamed("g1", "a", "w", true));

        assertThat(seenBy("a")).isEqualTo(new GameView.Mayor("w", List.of(), null));
        assertThat(service.getGame("g1").visibleTo("h").log().getLast().reason()).isEqualTo("RANDOM");
    }

    @Test
    void theDeadHunterOnlyJoinsTheVoiceOfTheDeadOnceTheyShot() throws Exception {
        // Even before the core says they may shoot: the voice may be updated in between.
        core.push(new CoreEvent.PlayerKilled("g1", "h", null, "VOTE"));
        assertThat(service.voiceGroups().getFirst().inPlay()).containsEntry("alone:h", Set.of("h"));
        core.push(new CoreEvent.DeathAbilityAvailable("g1", "h", "SHOOT"));
        assertThat(service.voiceGroups().getFirst().dead()).isEmpty();

        service.useAbility("g1", "h", "SHOOT", "a");

        assertThat(service.voiceGroups().getFirst().dead()).containsExactlyInAnyOrder("h", "a");
    }

    @Test
    void theDeadHunterWhoDoesNotShootInTimeJoinsTheVoiceOfTheDead() throws Exception {
        core.push(new CoreEvent.PlayerKilled("g1", "h", null, "VOTE"),
                new CoreEvent.DeathAbilityAvailable("g1", "h", "SHOOT"), new CoreEvent.PhaseChanged("g1", "NIGHT", 1));
        assertThat(service.voiceGroups().getFirst().dead()).isEmpty();

        core.push(new CoreEvent.PhaseChanged("g1", "DAY", 2));
        assertThat(service.voiceGroups().getFirst().dead()).containsExactly("h");
    }
}
