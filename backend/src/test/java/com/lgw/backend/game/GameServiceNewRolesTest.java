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

/** The seers, the bodyguard, the village idiot and Warwick, as the backend follows them. */
class GameServiceNewRolesTest {

    private static final String MAP = "village";
    private static final List<String> PLAYERS = List.of("sam", "chloe", "bea", "ivan", "wolf", "vic");
    private static final Map<String, String> ROLE_OF = Map.of("sam", "seer", "chloe", "chatty_seer",
            "bea", "bodyguard", "ivan", "idiot", "wolf", "warwick", "vic", "villager");
    private static final Map<String, String> TEAM_OF = Map.of("sam", "VILLAGER", "chloe", "VILLAGER",
            "bea", "VILLAGER", "ivan", "VILLAGER", "wolf", "WEREWOLF", "vic", "VILLAGER");
    private static final Map<String, String> POSITIONS = Map.of("sam", "square", "chloe", "square",
            "bea", "church", "ivan", "church", "wolf", "mill", "vic", "well");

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

    /** Core answering every ability as the real core does when it accepts it. */
    private GameView startGame() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF,
                    TEAM_OF, POSITIONS, "DAY", 1, 60));
            case CoreCommand.UseAbility use when "SEE".equals(use.ability()) -> {
                CoreEvent seen = new CoreEvent.RoleSeen(use.gameId(), use.playerId(), use.target(),
                        ROLE_OF.get(use.target()));
                yield "chloe".equals(use.playerId())
                        ? List.of(seen, new CoreEvent.RoleAnnounced(use.gameId(), ROLE_OF.get(use.target())))
                        : List.of(seen);
            }
            case CoreCommand.UseAbility use when "PROTECT".equals(use.ability()) ->
                    List.of(new CoreEvent.PlayerProtected(use.gameId(), use.playerId(), use.target()));
            case CoreCommand.UseAbility use when "SPOT_LONERS".equals(use.ability()) ->
                    List.of(new CoreEvent.LonersSpotted(use.gameId(), use.playerId(), List.of("mill", "well")));
            case CoreCommand.UseAbility use when "VOTE".equals(use.ability()) ->
                    List.of(new CoreEvent.VoteCast(use.gameId(), use.playerId()));
            default -> List.of();
        };
        return service.createGame(MAP, PLAYERS, Map.of("seer", 1, "chatty_seer", 1, "bodyguard", 1, "idiot", 1,
                "warwick", 1, "villager", 1), 60, null);
    }

    private static GameView.PlayerView player(GameView game, String id) {
        return game.players().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    // --- Seers ---

    @Test
    void aSeerLearnsTheRoleOfThePlayerAndOnlyTheySeeIt() {
        GameView game = startGame();

        GameView after = service.useAbility(game.id(), "sam", "SEE", "wolf");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.UseAbility("g1", "sam", "SEE", "wolf"));
        GameView bySam = after.visibleTo("sam");
        assertThat(bySam.secrets()).containsOnlyKeys("sam");
        assertThat(bySam.secrets().get("sam").seenRoles())
                .containsExactly(new GameView.RoleSight(1, "wolf", "warwick"));
        assertThat(player(bySam, "wolf").role()).isEqualTo("warwick");
        assertThat(player(bySam, "wolf").team()).isEqualTo("WEREWOLF");
        // Nobody else learns it.
        GameView byVic = after.visibleTo("vic");
        assertThat(byVic.secrets()).isEmpty();
        assertThat(player(byVic, "wolf").role()).isNull();
        // A plain seer announces nothing.
        assertThat(after.log()).noneMatch(entry -> entry.type().equals(GameView.LogEntry.ROLE_ANNOUNCED));
    }

    @Test
    void aChattySeerAnnouncesTheRoleToEverybodyWithoutThePlayer() throws Exception {
        GameView game = startGame();

        service.useAbility(game.id(), "chloe", "SEE", "ivan");
        // The announcement follows the ROLE_SEEN which answered the request.
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView byVic = service.getGame(game.id()).visibleTo("vic");
        assertThat(byVic.log()).contains(GameView.LogEntry.roleAnnounced(clock.instant(), Phase.DAY, 1, "idiot"));
        assertThat(byVic.log()).filteredOn(entry -> entry.type().equals(GameView.LogEntry.ROLE_ANNOUNCED))
                .allMatch(entry -> entry.playerId() == null);
        assertThat(player(byVic, "ivan").role()).isNull();
        assertThat(player(service.getGame(game.id()).visibleTo("chloe"), "ivan").role()).isEqualTo("idiot");
    }

    // --- Bodyguard ---

    @Test
    void theBodyguardSeesWhomTheyProtectedEachDay() throws Exception {
        GameView game = startGame();

        GameView after = service.useAbility(game.id(), "bea", "PROTECT", "bea");
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1), new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        service.useAbility(game.id(), "bea", "PROTECT", "vic");

        assertThat(after.visibleTo("bea").secrets().get("bea").protections())
                .containsExactly(new GameView.Protection(1, "bea"));
        GameView byBea = service.getGame(game.id()).visibleTo("bea");
        assertThat(byBea.secrets().get("bea").protections())
                .containsExactly(new GameView.Protection(1, "bea"), new GameView.Protection(2, "vic"));
        assertThat(service.getGame(game.id()).visibleTo("wolf").secrets()).isEmpty();
    }

    // --- Warwick ---

    @Test
    void warwickSeesTheLonersOfTheNightUntilDaybreak() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView after = service.useAbility(game.id(), "wolf", "SPOT_LONERS", null);

        GameView.Loners loners = after.visibleTo("wolf").secrets().get("wolf").loners();
        assertThat(loners.places()).containsExactly("mill", "well");
        assertThat(loners.day()).isEqualTo(1);
        assertThat(after.visibleTo("vic").secrets()).isEmpty();

        core.push(new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        assertThat(service.getGame(game.id()).visibleTo("wolf").secrets()).isEmpty();
    }

    // --- Village idiot ---

    @Test
    void theIdiotSparedByTheVoteIsRevealedToEverybodyAndLosesTheVote() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1), new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        service.useAbility(game.id(), "ivan", "VOTE", "wolf");
        service.useAbility(game.id(), "vic", "VOTE", "ivan");
        service.useAbility(game.id(), "sam", "VOTE", "ivan");

        core.push(new CoreEvent.VoteResult(game.id(), 2, Map.of("ivan", 2, "wolf", 1), "ivan"),
                new CoreEvent.IdiotRevealed(game.id(), "ivan"),
                new CoreEvent.PhaseChanged(game.id(), "NIGHT", 2));

        GameView byWolf = service.getGame(game.id()).visibleTo("wolf");
        GameView.PlayerView ivan = player(byWolf, "ivan");
        assertThat(ivan.alive()).isTrue();
        assertThat(ivan.roleRevealed()).isTrue();
        assertThat(ivan.role()).isEqualTo("idiot");
        assertThat(ivan.team()).isEqualTo("VILLAGER");
        assertThat(ivan.lostAbilities()).containsExactly("VOTE");
        assertThat(byWolf.log()).contains(GameView.LogEntry.idiotRevealed(clock.instant(), Phase.DAY, 2, "ivan",
                "idiot", "VILLAGER"));
        // A second elimination kills them.
        core.push(new CoreEvent.PhaseChanged(game.id(), "DAY", 3),
                new CoreEvent.VoteResult(game.id(), 3, Map.of("ivan", 3), "ivan"),
                new CoreEvent.PlayerKilled(game.id(), "ivan", null, "VOTE"));
        GameView.PlayerView dead = player(service.getGame(game.id()).visibleTo("wolf"), "ivan");
        assertThat(dead.alive()).isFalse();
        assertThat(dead.roleRevealed()).isFalse();
        assertThat(dead.role()).isEqualTo("idiot");
    }
}
