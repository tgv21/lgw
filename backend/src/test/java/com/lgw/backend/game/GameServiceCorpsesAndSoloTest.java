package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.map.MapService;
import com.lgw.backend.testsupport.FakeCore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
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
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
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

    // --- Corpses ---

    @Test
    void aCorpseLiesWhereThePlayerDiedForEverybodyUntilItIsRemoved() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "val", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "val", "square"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));

        // Public: even a player on another place sees it.
        assertThat(service.getGame(game.id()).visibleTo("ana").corpses())
                .containsExactly(new GameView.Corpse("val", "square"));

        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 2),
                new CoreEvent.CorpseRemoved(game.id(), "val", "square"));
        assertThat(service.getGame(game.id()).corpses()).isEmpty();
    }

    // --- Assassin ---

    @Test
    void anAssassinationAnswersTheAssassinAndOnlyTheyKnowWhoKilled() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView after = service.useAbility(game.id(), "ana", "ASSASSINATE", "vic");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.UseAbility("g1", "ana", "ASSASSINATE", "vic"));
        GameView.PlayerView vic = player(after, "vic");
        assertThat(vic.alive()).isFalse();
        assertThat(vic.deathCause()).isEqualTo("ASSASSIN");
        assertThat(player(after.visibleTo("ana"), "vic").killedBy()).isEqualTo("ana");
        assertThat(player(after.visibleTo("wendy"), "vic").killedBy()).isNull();
        assertThat(after.visibleTo("ana").secrets().get("ana").kills())
                .containsExactly(new GameView.AbilityUse(1, "vic"));
        assertThat(after.visibleTo("wendy").secrets()).isEmpty();
        // No corpse after an assassination.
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
    void theWitchBringsAPlayerBackOnTheirCorpseAndOnlySheKnowsItWasHer() throws Exception {
        GameView game = startGame();
        service.killPlayer(game.id(), "val");
        assertThat(service.getGame(game.id()).corpses()).containsExactly(new GameView.Corpse("val", "square"));

        GameView after = service.useAbility(game.id(), "wendy", "RESURRECT", "val");

        GameView.PlayerView val = player(after.visibleTo("ana"), "val");
        assertThat(val.alive()).isTrue();
        assertThat(val.deathCause()).isNull();
        // Her role was announced by her death: it stays known.
        assertThat(val.roleRevealed()).isTrue();
        assertThat(val.role()).isEqualTo("villager");
        assertThat(player(after, "val").position()).isEqualTo("square");
        assertThat(after.corpses()).isEmpty();
        GameView.LogEntry revived = after.log().getLast();
        assertThat(revived).isEqualTo(GameView.LogEntry.revived(clock.instant(), Phase.DAY, 1, "val", "villager",
                "VILLAGER"));
        assertThat(after.visibleTo("wendy").secrets().get("wendy").revivals())
                .containsExactly(new GameView.AbilityUse(1, "val"));
        assertThat(after.visibleTo("ana").secrets()).isEmpty();
    }
}
