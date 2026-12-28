package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.map.MapService;
import com.lgw.backend.testsupport.FakeCore;
import com.lgw.backend.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Corpses, the solo team, the assassin and the witch, as the backend follows them. */
class GameServiceCorpsesAndSoloTest {

    private static final String MAP = "village";
    private static final List<String> PLAYERS = List.of("ana", "wendy", "wolf", "vic", "val");
    private static final Map<String, String> ROLE_OF = Map.of("ana", "assassin", "wendy", "witch", "wolf", "werewolf",
            "vic", "villager", "val", "villager");
    private static final Map<String, String> TEAM_OF = Map.of("ana", "SOLO", "wendy", "VILLAGER", "wolf", "WEREWOLF",
            "vic", "VILLAGER", "val", "VILLAGER");
    private static final Map<String, String> POSITIONS = Map.of("ana", "mill", "wendy", "square", "wolf", "well",
            "vic", "mill", "val", "square");

    private final FakeCore core = new FakeCore();
    private final AtomicInteger ids = new AtomicInteger();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-20T12:00:00Z"));
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService service = new GameService(core, maps, Duration.ofMillis(500), clock,
            () -> "g" + ids.incrementAndGet());

    {
        core.listen(List.<CoreEventListener>of(maps, service));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    /** Core answering the assassin and the witch as the real core does when it accepts them. */
    private GameView startGame() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF,
                    TEAM_OF, POSITIONS, "DAY", 1, 60));
            case CoreCommand.UseAbility use when "ASSASSINATE".equals(use.ability()) ->
                    List.of(new CoreEvent.PlayerKilled(use.gameId(), use.target(), use.playerId(), "ASSASSIN"));
            case CoreCommand.UseAbility use when "RESURRECT".equals(use.ability()) ->
                    List.of(new CoreEvent.PlayerRevived(use.gameId(), use.playerId(), use.target(), "square"));
            case CoreCommand.KillPlayer kill -> List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target(), null,
                    "ADMIN"), new CoreEvent.CorpseAppeared(kill.gameId(), kill.target(), POSITIONS.get(kill.target())));
            default -> List.of();
        };
        return service.createGame(MAP, PLAYERS, Map.of("assassin", 1, "witch", 1, "werewolf", 1, "villager", 2), 60,
                null);
    }

    private static GameView.PlayerView player(GameView game, String id) {
        return game.players().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    // --- Voice ---

    @Test
    void thePlayersOfAPlaceHearEachOtherAndTheDeadWaitForTheirCorpseToBeReported() throws Exception {
        GameView game = startGame();
        assertThat(service.voiceGroups()).singleElement().satisfies(groups -> {
            assertThat(groups.inPlay()).containsOnly(Map.entry("place:mill", Set.of("ana", "vic")),
                    Map.entry("place:square", Set.of("wendy", "val")), Map.entry("place:well", Set.of("wolf")));
            assertThat(groups.dead()).isEmpty();
        });

        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        assertThat(service.voiceGroups().getFirst().inPlay()).containsOnly(
                Map.entry("place:mill", Set.of("ana", "vic")), Map.entry("place:square", Set.of("wendy")),
                Map.entry("place:well", Set.of("wolf")), Map.entry("alone:val", Set.of("val")));

        clock.advance(Game.REPORT_DELAY);
        service.reportCorpse(game.id(), "wendy", "val");
        assertThat(service.voiceGroups().getFirst().inPlay()).doesNotContainValue(Set.of("val"));
        assertThat(service.voiceGroups().getFirst().dead()).containsExactly("val");
    }

    // --- Corpses and secret deaths ---

    @Test
    void aDeathByTheWerewolvesIsSecretUntilSomeoneReportsTheCorpse() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        GameView now = service.getGame(game.id());

        // Ana, elsewhere, sees neither the corpse nor the death, nor the entry of the log.
        GameView ana = now.visibleTo("ana");
        assertThat(ana.corpses()).isEmpty();
        assertThat(player(ana, "val").alive()).isTrue();
        assertThat(player(ana, "val").role()).isNull();
        assertThat(player(ana, "val").deathCause()).isNull();
        assertThat(ana.log()).noneMatch(entry -> GameView.LogEntry.PLAYER_DIED.equals(entry.type()));
        assertThat(ana.rolesInPlay()).containsEntry("villager", 2);
        // The pack knows, without the role; Wendy, on the place of the corpse, found it.
        assertThat(player(now.visibleTo("wolf"), "val").alive()).isFalse();
        assertThat(now.visibleTo("wolf").log()).anyMatch(entry -> "val".equals(entry.playerId())
                && Boolean.TRUE.equals(entry.secret()) && entry.role() == null);
        GameView wendy = now.visibleTo("wendy");
        assertThat(wendy.corpses()).containsExactly(new GameView.Corpse("val", "square",
                clock.instant().plus(Game.REPORT_DELAY)));
        assertThat(player(wendy, "val").alive()).isFalse();
        assertThat(player(wendy, "val").role()).isNull();

        clock.advance(Game.REPORT_DELAY);
        GameView reported = service.reportCorpse(game.id(), "wendy", "val");

        assertThat(reported.corpses()).isEmpty();
        GameView.PlayerView val = player(reported.visibleTo("ana"), "val");
        assertThat(val.alive()).isFalse();
        assertThat(val.role()).isEqualTo("villager");
        GameView.LogEntry announced = reported.visibleTo("ana").log().getLast();
        assertThat(announced).isEqualTo(GameView.LogEntry.reported(clock.instant(), Phase.DAY, 2, "val", "WEREWOLVES",
                "villager", "VILLAGER", "wendy"));
        assertThat(announced.secret()).isNull();
        // Reported, it can no longer be brought back.
        assertThatThrownBy(() -> service.useAbility(game.id(), "wendy", "RESURRECT", "val"))
                .isInstanceOf(GameExceptions.EventRejectedException.class);
    }

    @Test
    void onlyAPlayerOnThePlaceOfTheCorpseCanReportIt() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"));

        assertThatThrownBy(() -> service.reportCorpse(game.id(), "ana", "val"))
                .isInstanceOf(GameExceptions.EventRejectedException.class);
        assertThatThrownBy(() -> service.reportCorpse(game.id(), "wendy", "vic"))
                .isInstanceOf(GameExceptions.EventRejectedException.class);
        assertThatThrownBy(() -> service.reportCorpse(game.id(), "nobody", "val"))
                .isInstanceOf(GameExceptions.NotAllowedException.class);

        // Reaching the place, Ana finds the corpse.
        core.push(new CoreEvent.PlayerMoved(game.id(), "ana", "mill", "square"));
        assertThat(player(service.getGame(game.id()).visibleTo("ana"), "val").alive()).isFalse();
        core.push(new CoreEvent.CorpseRemoved(game.id(), "val", "square"));
        assertThat(service.getGame(game.id()).corpses()).isEmpty();
    }

    @Test
    void aCorpseCannotBeReportedAtOnceButTheWitchMayAlreadyBringThePlayerBack() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"));
        clock.advance(Duration.ofSeconds(1));
        // The same corpse, told by the core a little later: the delay still runs from the death.
        core.push(new CoreEvent.CorpseAppeared(game.id(), "val", "square"));
        clock.advance(Game.REPORT_DELAY.minusSeconds(1).minusMillis(1));

        assertThatThrownBy(() -> service.reportCorpse(game.id(), "wendy", "val"))
                .isInstanceOf(GameExceptions.EventRejectedException.class).hasMessageContaining("yet");
        assertThat(service.getGame(game.id()).corpses()).hasSize(1);
        assertThat(core.commands).noneMatch(CoreCommand.RemoveCorpse.class::isInstance);

        GameView revived = service.useAbility(game.id(), "wendy", "RESURRECT", "val");
        assertThat(player(revived, "val").alive()).isTrue();

        // Dead again: a new corpse, a new delay.
        core.push(new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"));
        clock.advance(Duration.ofMillis(1));
        assertThatThrownBy(() -> service.reportCorpse(game.id(), "wendy", "val"))
                .isInstanceOf(GameExceptions.EventRejectedException.class);
        clock.advance(Game.REPORT_DELAY);
        assertThat(service.reportCorpse(game.id(), "wendy", "val").corpses()).isEmpty();
    }

    @Test
    void anAnnouncedDeathLeavesNothingToReport() throws Exception {
        GameView game = startGame();
        service.killPlayer(game.id(), "val");

        GameView after = service.getGame(game.id());
        assertThat(after.corpses()).isEmpty();
        assertThat(player(after.visibleTo("ana"), "val").alive()).isFalse();
        assertThat(after.visibleTo("ana").log().getLast().secret()).isNull();
    }

    // --- Assassin ---

    @Test
    void anAssassinationIsOnlyKnownByTheAssassinAndTheVictim() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView after = service.useAbility(game.id(), "ana", "ASSASSINATE", "vic");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.UseAbility("g1", "ana", "ASSASSINATE", "vic"));
        GameView.PlayerView vic = player(after, "vic");
        assertThat(vic.alive()).isFalse();
        assertThat(vic.deathCause()).isEqualTo("ASSASSIN");
        GameView ana = after.visibleTo("ana");
        assertThat(player(ana, "vic").alive()).isFalse();
        assertThat(player(ana, "vic").killedBy()).isEqualTo("ana");
        assertThat(ana.log().getLast().secret()).isTrue();
        assertThat(ana.secrets().get("ana").kills()).containsExactly(new GameView.AbilityUse(1, "vic"));
        assertThat(after.visibleTo("vic").log().getLast().cause()).isEqualTo("ASSASSIN");
        // Nobody else knows: no announcement, still alive for them.
        GameView wendy = after.visibleTo("wendy");
        assertThat(player(wendy, "vic").alive()).isTrue();
        assertThat(player(wendy, "vic").killedBy()).isNull();
        assertThat(wendy.log()).noneMatch(entry -> GameView.LogEntry.PLAYER_DIED.equals(entry.type()));
        assertThat(wendy.secrets()).isEmpty();
        assertThat(after.corpses()).isEmpty();
    }

    @Test
    void aSoloPlayerWinsAlone() throws Exception {
        GameView game = startGame();

        core.push(new CoreEvent.GameEnded(game.id(), "SOLO", List.of("ana")));

        GameView ended = service.getGame(game.id());
        assertThat(ended.winningTeam()).isEqualTo("SOLO");
        assertThat(ended.winners()).containsExactly("ana");
    }

    // --- Witch ---

    @Test
    void theWitchBringsAPlayerBackSilently() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"));

        GameView after = service.useAbility(game.id(), "wendy", "RESURRECT", "val");

        GameView.PlayerView val = player(after.visibleTo("ana"), "val");
        assertThat(val.alive()).isTrue();
        assertThat(val.deathCause()).isNull();
        assertThat(val.roleRevealed()).isFalse();
        assertThat(val.role()).isNull();
        assertThat(player(after, "val").position()).isEqualTo("square");
        assertThat(after.corpses()).isEmpty();
        // Only the witch and the revived player are told.
        assertThat(after.visibleTo("ana").log()).noneMatch(entry -> "val".equals(entry.playerId()));
        assertThat(after.visibleTo("val").log().getLast())
                .isEqualTo(GameView.LogEntry.revived(clock.instant(), Phase.NIGHT, 1, "val", Set.of("val", "wendy")));
        assertThat(after.visibleTo("wendy").log().getLast().secret()).isTrue();
        assertThat(after.visibleTo("wendy").secrets().get("wendy").revivals())
                .containsExactly(new GameView.AbilityUse(1, "val"));
        assertThat(after.visibleTo("ana").secrets()).isEmpty();
    }

    @Test
    void theRevisionGrowsWithEveryChange() throws Exception {
        GameView game = startGame();
        long before = service.getGame(game.id()).revision();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));
        assertThat(service.getGame(game.id()).revision()).isGreaterThan(before);
        assertThat(service.getGame(game.id()).visibleTo("ana").revision())
                .isEqualTo(service.getGame(game.id()).revision());
    }
}
