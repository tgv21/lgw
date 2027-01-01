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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The couples, the hunter, the bear tamer, Kira, the infect father and the white werewolf, as the backend follows them;
 * and the dead player who waits for their corpse to be gone before watching the whole map.
 */
class GameServiceCouplesTest {

    private static final String MAP = "village";
    private static final List<String> PLAYERS = List.of("cupid", "romeo", "juliet", "hunter", "wolf", "white", "kira",
            "father", "bear");
    private static final Map<String, String> ROLE_OF = Map.of("cupid", "cupid", "romeo", "villager", "juliet",
            "villager", "hunter", "hunter", "wolf", "werewolf", "white", "white_werewolf", "kira", "kira", "father",
            "infect_father", "bear", "bear_tamer");
    private static final Map<String, String> TEAM_OF = Map.of("cupid", "VILLAGER", "romeo", "VILLAGER", "juliet",
            "VILLAGER", "hunter", "VILLAGER", "wolf", "WEREWOLF", "white", "SOLO", "kira", "SOLO", "father",
            "WEREWOLF", "bear", "VILLAGER");
    private static final Map<String, String> POSITIONS = Map.of("cupid", "mill", "romeo", "square", "juliet", "well",
            "hunter", "square", "wolf", "square", "white", "well", "kira", "mill", "father", "church", "bear",
            "church");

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

    /** Core answering the new abilities as the real core does when it accepts them. */
    private GameView startGame() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF,
                    TEAM_OF, POSITIONS, "DAY", 1, 60));
            case CoreCommand.UseAbility use when "PAIR".equals(use.ability()) -> List.of(
                    new CoreEvent.CoupleFormed(use.gameId(), 1, use.target(), use.secondTarget()),
                    new CoreEvent.CoupleFormed(use.gameId(), 1, use.secondTarget(), use.target()),
                    new CoreEvent.CoupleJoined(use.gameId(), 1, use.playerId(),
                            List.of(use.target(), use.secondTarget())));
            case CoreCommand.UseAbility use when "SHOOT".equals(use.ability()) -> List.of(
                    new CoreEvent.PlayerKilled(use.gameId(), use.target(), use.playerId(), "HUNTER"),
                    new CoreEvent.CorpseAppeared(use.gameId(), use.target(), POSITIONS.get(use.target())));
            case CoreCommand.UseAbility use when "GUESS".equals(use.ability()) ->
                    List.of(new CoreEvent.RoleGuessed(use.gameId(), use.playerId(), use.target(), use.role()));
            case CoreCommand.UseAbility use when "DEVOUR".equals(use.ability()) ->
                    List.of(new CoreEvent.PreyChosen(use.gameId(), use.playerId(), use.target()));
            case CoreCommand.UseAbility use when "INFECT".equals(use.ability()) ->
                    List.of(new CoreEvent.InfectionArmed(use.gameId(), use.playerId()));
            case CoreCommand.SendCoupleMessage message -> List.of(new CoreEvent.CoupleMessage(message.gameId(), 1,
                    message.playerId(), "romeo".equals(message.playerId()) ? "juliet" : "romeo", message.text()));
            default -> List.of();
        };
        return service.createGame(MAP, PLAYERS, Map.of("cupid", 1, "villager", 2, "hunter", 1, "werewolf", 1,
                "white_werewolf", 1, "kira", 1, "infect_father", 1, "bear_tamer", 1), 60, null);
    }

    private static GameView.PlayerView player(GameView game, String id) {
        return game.players().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    private GameView pairRomeoAndJuliet(GameView game) throws Exception {
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));
        service.useAbility(game.id(), "cupid", "PAIR", "romeo", "juliet", null, null);
        // The PAIR is answered once both lovers are told, just before the cupid joins them: waits for that too.
        core.push();
        return service.getGame(game.id());
    }

    // --- Couples ---

    @Test
    void theCupidPairsTwoLoversWhoKnowEachOtherButNotTheCupid() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());

        assertThat(core.commands).contains(new CoreCommand.UseAbility(game.id(), "cupid", "PAIR", "romeo", "juliet",
                null));
        GameView now = service.getGame(game.id());
        GameView romeo = now.visibleTo("romeo");
        assertThat(player(romeo, "romeo").team()).isEqualTo("COUPLE");
        assertThat(player(romeo, "juliet").team()).isEqualTo("COUPLE");
        assertThat(player(romeo, "juliet").role()).isNull();
        assertThat(player(romeo, "cupid").team()).isNull();
        GameView.CoupleSecrets couple = romeo.secrets().get("romeo").couple();
        assertThat(couple.partnerId()).isEqualTo("juliet");
        assertThat(couple.broken()).isFalse();
        assertThat(romeo.log()).anyMatch(entry -> GameView.LogEntry.COUPLE_FORMED.equals(entry.type())
                && entry.players().equals(List.of("romeo", "juliet")));
        // The cupid joined the couple: they see the lovers, and know what they did.
        GameView cupid = now.visibleTo("cupid");
        assertThat(player(cupid, "cupid").team()).isEqualTo("COUPLE");
        assertThat(player(cupid, "romeo").team()).isEqualTo("COUPLE");
        assertThat(cupid.secrets().get("cupid").pairing()).isEqualTo(new GameView.Pairing(1, List.of("romeo", "juliet")));
        assertThat(cupid.secrets().get("cupid").couple().partnerId()).isNull();
        // The others know nothing.
        assertThat(player(now.visibleTo("wolf"), "romeo").team()).isNull();
        assertThat(now.visibleTo("wolf").secrets()).isEmpty();
    }

    @Test
    void theDeadAreNotToldAboutTheCouple() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());
        // Voted out: no corpse to wait for, they watch the whole map.
        core.push(new CoreEvent.PlayerKilled(game.id(), "bear", null, "VOTE"));

        GameView now = service.getGame(game.id());
        assertThat(player(now, "bear").alive()).isFalse();
        assertThat(now.visibleTo("bear").log()).isNotEmpty().noneMatch(entry -> entry.type().startsWith("COUPLE_"));
        assertThat(now.visibleTo("spectator").log()).noneMatch(entry -> entry.type().startsWith("COUPLE_"));
        // The lovers and the cupid still are.
        assertThat(now.visibleTo("romeo").log()).anyMatch(entry -> GameView.LogEntry.COUPLE_FORMED.equals(entry.type()));
        assertThat(now.visibleTo("cupid").log()).anyMatch(entry -> GameView.LogEntry.COUPLE_JOINED.equals(entry.type()));
    }

    @Test
    void theLoversWriteToEachOtherAndOnlyThemReadIt() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());

        GameView answer = service.sendCoupleMessage(game.id(), "romeo", "see you at the mill");

        assertThat(core.commands).contains(new CoreCommand.SendCoupleMessage(game.id(), "romeo", "see you at the mill"));
        assertThat(answer.visibleTo("juliet").secrets().get("juliet").couple().messages())
                .containsExactly(new GameView.CoupleChatMessage(clock.instant(), "romeo", "see you at the mill"));
        assertThat(answer.visibleTo("cupid").secrets().get("cupid").couple().messages()).isEmpty();
        assertThatThrownBy(() -> service.sendCoupleMessage(game.id(), "cupid", "hi"))
                .isInstanceOf(NotAllowedException.class);
        assertThatThrownBy(() -> service.sendCoupleMessage(game.id(), "romeo", "x".repeat(501)))
                .isInstanceOf(EventRejectedException.class);
        assertThatThrownBy(() -> service.sendCoupleMessage(game.id(), "romeo", "  "))
                .isInstanceOf(EventRejectedException.class);
    }

    @Test
    void aLoverKilledInSecretTakesTheOtherOneSecretlyAndTheCupidGoesBack() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());
        core.push(new CoreEvent.PlayerKilled(game.id(), "romeo", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "romeo", "square"),
                new CoreEvent.PlayerKilled(game.id(), "juliet", null, "LOVE"),
                new CoreEvent.CorpseAppeared(game.id(), "juliet", "well"),
                new CoreEvent.CoupleLeft(game.id(), 1, "romeo", "VILLAGER"),
                new CoreEvent.CoupleLeft(game.id(), 1, "juliet", "VILLAGER"),
                new CoreEvent.CoupleLeft(game.id(), 1, "cupid", "VILLAGER"));
        GameView now = service.getGame(game.id());

        // Juliet's grief is as secret as Romeo's death: the pack, who knew, learns both.
        assertThat(player(now.visibleTo("wolf"), "juliet").alive()).isFalse();
        assertThat(player(now.visibleTo("kira"), "juliet").alive()).isTrue();
        assertThat(now.visibleTo("juliet").log()).anyMatch(entry -> "juliet".equals(entry.playerId())
                && "LOVE".equals(entry.cause()) && Boolean.TRUE.equals(entry.secret()));
        GameView cupid = now.visibleTo("cupid");
        assertThat(player(cupid, "cupid").team()).isEqualTo("VILLAGER");
        assertThat(cupid.secrets().get("cupid").couple().broken()).isTrue();
        assertThat(cupid.log()).anyMatch(entry -> GameView.LogEntry.COUPLE_LEFT.equals(entry.type())
                && "VILLAGER".equals(entry.team()));
    }

    // --- Dead players and their corpse ---

    @Test
    void aDeadPlayerOnlyWatchesTheWholeMapOnceTheirCorpseIsGone() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "romeo", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "romeo", "square"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));

        GameView romeo = service.getGame(game.id()).visibleTo("romeo");
        // No place, no role, no secret death of the others: only their own corpse.
        assertThat(romeo.players()).filteredOn(p -> !p.id().equals("romeo")).allMatch(p -> p.position() == null);
        assertThat(player(romeo, "wolf").role()).isNull();
        assertThat(romeo.corpses()).containsExactly(new GameView.Corpse("romeo", "square",
                clock.instant().plus(Game.REPORT_DELAY)));
        assertThat(romeo.fullPlaces()).isEmpty();

        core.push(new CoreEvent.CorpseRemoved(game.id(), "romeo", "square"));
        GameView later = service.getGame(game.id()).visibleTo("romeo");
        assertThat(player(later, "wolf").position()).isEqualTo("square");
        assertThat(later.corpses()).isEmpty();
    }

    @Test
    void theDeadPlayerSeesNothingEvenBeforeTheCoreReportsTheCorpse() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "romeo", null, "WEREWOLVES"));

        GameView romeo = service.getGame(game.id()).visibleTo("romeo");
        assertThat(player(romeo, "wolf").position()).isNull();
        assertThat(romeo.corpses()).containsExactly(new GameView.Corpse("romeo", "square",
                clock.instant().plus(Game.REPORT_DELAY)));
    }

    // --- Hunter ---

    @Test
    void aDeadHunterShootsDuringThePhaseOfTheirDeathAndTheNextOne() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PlayerKilled(game.id(), "hunter", null, "ADMIN"),
                new CoreEvent.DeathAbilityAvailable(game.id(), "hunter", "SHOOT"));
        GameView hunter = service.getGame(game.id()).visibleTo("hunter");
        assertThat(hunter.secrets().get("hunter").deathAbility())
                .isEqualTo(new GameView.DeathAbility("SHOOT", clock.instant().plusSeconds(120)));
        assertThat(hunter.log()).anyMatch(entry -> GameView.LogEntry.DEATH_ABILITY.equals(entry.type())
                && "SHOOT".equals(entry.ability()));
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView shot = service.useAbility(game.id(), "hunter", "SHOOT", "wolf");

        // Shot in front of everybody: the role is announced.
        assertThat(player(shot.visibleTo("kira"), "wolf").alive()).isFalse();
        assertThat(player(shot.visibleTo("kira"), "wolf").role()).isEqualTo("werewolf");
        assertThat(shot.visibleTo("hunter").secrets().get("hunter").shots())
                .containsExactly(new GameView.AbilityUse(1, "wolf"));
        assertThat(shot.visibleTo("hunter").secrets().get("hunter").deathAbility()).isNull();
        assertThatThrownBy(() -> service.useAbility(game.id(), "hunter", "SHOOT", "kira"))
                .isInstanceOf(NotAllowedException.class);
    }

    @Test
    void tooLateForTheHunterTwoPhasesAfterTheirDeath() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PlayerKilled(game.id(), "hunter", null, "ADMIN"),
                new CoreEvent.DeathAbilityAvailable(game.id(), "hunter", "SHOOT"),
                new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));

        assertThat(service.getGame(game.id()).visibleTo("hunter").secrets()).doesNotContainKey("hunter");
        assertThatThrownBy(() -> service.useAbility(game.id(), "hunter", "SHOOT", "wolf"))
                .isInstanceOf(NotAllowedException.class).hasMessageContaining("too late");
    }

    @Test
    void theHunterSensesTheMarksInSecret() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.MarksCounted(game.id(), "hunter", 2));

        GameView now = service.getGame(game.id());
        assertThat(now.visibleTo("hunter").secrets().get("hunter").sensedMarks())
                .containsExactly(new GameView.MarkSense(1, 2));
        assertThat(now.visibleTo("hunter").log()).anyMatch(entry -> GameView.LogEntry.MARKS_SENSED.equals(entry.type())
                && Integer.valueOf(2).equals(entry.count()));
        assertThat(now.visibleTo("wolf").log()).noneMatch(entry -> GameView.LogEntry.MARKS_SENSED.equals(entry.type()));
    }

    // --- Bear tamer ---

    @Test
    void theBearGrowlIsAnnouncedToEverybodyWithoutItsTamer() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "DAY", 2),
                new CoreEvent.BearGrowled(game.id(), "bear", "church", 1));

        for (String viewer : List.of("kira", "a spectator")) {
            GameView.LogEntry growl = service.getGame(game.id()).visibleTo(viewer).log().getLast();
            assertThat(growl.type()).isEqualTo(GameView.LogEntry.BEAR_GROWLED);
            assertThat(growl.playerId()).isNull();
            assertThat(growl.place()).isNull();
            assertThat(growl.count()).isEqualTo(1);
            assertThat(growl.secret()).isNull();
        }
        GameView.LogEntry own = service.getGame(game.id()).visibleTo("bear").log().getLast();
        assertThat(own.playerId()).isEqualTo("bear");
        assertThat(own.place()).isEqualTo("church");
        assertThat(own.count()).isEqualTo(1);
    }

    // --- Infect father ---

    @Test
    void anInfectedPlayerJoinsThePackInSecret() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));
        service.useAbility(game.id(), "father", "INFECT", null);
        core.push(new CoreEvent.PlayerInfected(game.id(), "bear"), new CoreEvent.InfectionAnnounced(game.id()),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        GameView now = service.getGame(game.id());

        assertThat(now.visibleTo("father").secrets().get("father").infection()).isEqualTo(1);
        GameView bear = now.visibleTo("bear");
        assertThat(player(bear, "bear").team()).isEqualTo("WEREWOLF");
        assertThat(player(bear, "bear").gainedAbilities()).containsExactly("MARK", "NIGHT_SPEED");
        assertThat(bear.secrets().get("bear").infected()).isEqualTo(1);
        assertThat(player(bear, "wolf").team()).isEqualTo("WEREWOLF");
        assertThat(now.showsMarksTo("bear")).isTrue();
        // The pack sees a new werewolf; the others are only told that somebody was infected.
        assertThat(player(now.visibleTo("wolf"), "bear").team()).isEqualTo("WEREWOLF");
        assertThat(player(now.visibleTo("wolf"), "bear").gainedAbilities()).isEmpty();
        GameView kira = now.visibleTo("kira");
        assertThat(player(kira, "bear").team()).isNull();
        assertThat(kira.log()).anyMatch(entry -> GameView.LogEntry.INFECTION_ANNOUNCED.equals(entry.type())
                && entry.secret() == null);
        assertThat(kira.log()).noneMatch(entry -> GameView.LogEntry.PLAYER_INFECTED.equals(entry.type()));
    }

    @Test
    void anInfectedLoverStaysInTheCoupleButMarksWithThePack() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());
        core.push(new CoreEvent.PlayerInfected(game.id(), "romeo"));
        GameView now = service.getGame(game.id());

        assertThat(player(now.visibleTo("romeo"), "romeo").team()).isEqualTo("COUPLE");
        assertThat(now.showsMarksTo("romeo")).isTrue();
        // The pack sees a werewolf, not a lover.
        assertThat(player(now.visibleTo("wolf"), "romeo").team()).isEqualTo("WEREWOLF");
    }

    @Test
    void anInfectedLoverIsAWerewolfOnceTheCoupleBreaksAndTheirDeathSaysItDeadOrAlive() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());
        core.push(new CoreEvent.PlayerInfected(game.id(), "romeo"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2),
                new CoreEvent.PlayerKilled(game.id(), "juliet", null, "VOTE"),
                new CoreEvent.PlayerKilled(game.id(), "romeo", null, "LOVE", true),
                new CoreEvent.CoupleLeft(game.id(), 1, "romeo", "WEREWOLF"),
                new CoreEvent.CoupleLeft(game.id(), 1, "juliet", "VILLAGER"),
                new CoreEvent.CoupleLeft(game.id(), 1, "cupid", "VILLAGER"));
        GameView now = service.getGame(game.id());

        GameView romeo = now.visibleTo("romeo");
        assertThat(player(romeo, "romeo").team()).isEqualTo("WEREWOLF");
        assertThat(romeo.log()).anyMatch(entry -> GameView.LogEntry.COUPLE_LEFT.equals(entry.type())
                && "WEREWOLF".equals(entry.team()));
        // Grief after a vote is public: everybody learns the role, and that Romeo had been infected.
        GameView kira = now.visibleTo("kira");
        assertThat(kira.log()).anyMatch(entry -> GameView.LogEntry.PLAYER_DIED.equals(entry.type())
                && "romeo".equals(entry.playerId()) && Boolean.TRUE.equals(entry.infected()));
        assertThat(kira.log()).anyMatch(entry -> GameView.LogEntry.PLAYER_DIED.equals(entry.type())
                && "juliet".equals(entry.playerId()) && entry.infected() == null);
    }

    @Test
    void theInfectionIsSaidWhenTheCorpseIsReported() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "romeo", "white", "WHITE_WEREWOLF", true),
                new CoreEvent.CorpseAppeared(game.id(), "romeo", "square"));
        assertThat(service.getGame(game.id()).visibleTo("romeo").log()).anyMatch(entry ->
                "romeo".equals(entry.playerId()) && Boolean.TRUE.equals(entry.secret()) && entry.infected() == null);
        core.push(new CoreEvent.PhaseChanged(game.id(), "DAY", 2),
                new CoreEvent.PlayerMoved(game.id(), "kira", "mill", "square"));

        clock.advance(Game.REPORT_DELAY);
        GameView reported = service.reportCorpse(game.id(), "kira", "romeo");

        assertThat(reported.visibleTo("wolf").log()).anyMatch(entry -> "romeo".equals(entry.playerId())
                && "kira".equals(entry.reporterId()) && Boolean.TRUE.equals(entry.infected()));
    }

    @Test
    void aRevivedLoverIsNoLongerInTheCoupleAndMayBePairedAgain() throws Exception {
        GameView game = pairRomeoAndJuliet(startGame());
        core.push(new CoreEvent.PlayerKilled(game.id(), "romeo", null, "WEREWOLVES"),
                new CoreEvent.CorpseAppeared(game.id(), "romeo", "square"),
                new CoreEvent.PlayerKilled(game.id(), "juliet", null, "LOVE"),
                new CoreEvent.CorpseAppeared(game.id(), "juliet", "well"),
                new CoreEvent.CoupleLeft(game.id(), 1, "romeo", "VILLAGER"),
                new CoreEvent.CoupleLeft(game.id(), 1, "juliet", "VILLAGER"),
                new CoreEvent.CoupleLeft(game.id(), 1, "cupid", "VILLAGER"),
                new CoreEvent.PlayerRevived(game.id(), "kira", "romeo", "square"));
        GameView revived = service.getGame(game.id()).visibleTo("romeo");
        assertThat(player(revived, "romeo").team()).isEqualTo("VILLAGER");
        assertThat(revived.secrets().get("romeo").couple().broken()).isTrue();
        assertThatThrownBy(() -> service.sendCoupleMessage(game.id(), "romeo", "juliet?"))
                .isInstanceOf(NotAllowedException.class);

        core.push(new CoreEvent.CoupleFormed(game.id(), 2, "romeo", "bear"),
                new CoreEvent.CoupleFormed(game.id(), 2, "bear", "romeo"));

        GameView again = service.getGame(game.id()).visibleTo("romeo");
        assertThat(player(again, "romeo").team()).isEqualTo("COUPLE");
        assertThat(again.secrets().get("romeo").couple().number()).isEqualTo(2);
        assertThat(again.secrets().get("romeo").couple().partnerId()).isEqualTo("bear");
        assertThat(again.secrets().get("romeo").couple().broken()).isFalse();
    }

    // --- White werewolf and Kira ---

    @Test
    void theWhiteWerewolfLooksLikeAWerewolfToThePackAndKillsInSecret() throws Exception {
        GameView game = startGame();
        assertThat(player(game.visibleTo("wolf"), "white").team()).isEqualTo("WEREWOLF");
        assertThat(player(game.visibleTo("white"), "white").team()).isEqualTo("SOLO");
        assertThat(player(game.visibleTo("white"), "wolf").team()).isEqualTo("WEREWOLF");
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        service.useAbility(game.id(), "white", "DEVOUR", "juliet");
        core.push(new CoreEvent.PlayerKilled(game.id(), "juliet", "white", "WHITE_WEREWOLF"),
                new CoreEvent.CorpseAppeared(game.id(), "juliet", "well"));
        GameView now = service.getGame(game.id());

        assertThat(now.visibleTo("white").secrets().get("white").preys())
                .containsExactly(new GameView.AbilityUse(1, "juliet"));
        assertThat(player(now.visibleTo("white"), "juliet").alive()).isFalse();
        assertThat(player(now.visibleTo("kira"), "juliet").alive()).isTrue();
    }

    @Test
    void kiraNamesARoleAndTheGuessStaysSecret() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView answer = service.useAbility(game.id(), "kira", "GUESS", "bear", null, "bear_tamer", null);

        assertThat(core.commands).contains(new CoreCommand.UseAbility(game.id(), "kira", "GUESS", "bear", null,
                "bear_tamer"));
        assertThat(answer.visibleTo("kira").secrets().get("kira").guesses())
                .containsExactly(new GameView.RoleSight(1, "bear", "bear_tamer"));
        assertThat(answer.visibleTo("bear").secrets()).doesNotContainKey("kira");
    }

    // --- Draw ---

    @Test
    void aDrawEndsTheGameWithoutWinner() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.GameEnded(game.id(), null, List.of()));

        GameView ended = service.getGame(game.id());
        assertThat(ended.status()).isEqualTo(GameStatus.ENDED);
        assertThat(ended.winningTeam()).isNull();
        assertThat(ended.winners()).isEmpty();
    }
}
