package com.lgw.core.config;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Role;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConfigurationValidatorTest {

    private static final GameId G1 = GameId.of("g1");
    private static final int PHASE = 120;

    private final ConfigurationValidator validator =
            new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard());

    private static List<PlayerId> players(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> PlayerId.of("p" + i)).toList();
    }

    private static Map<String, Integer> roles(int villagers, int werewolves) {
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put("villager", villagers);
        roles.put("werewolf", werewolves);
        return roles;
    }

    private static GameConfiguration config(List<PlayerId> players, Map<String, Integer> roles) {
        return new GameConfiguration(G1, "line", players, roles, PHASE);
    }

    private void assertRejected(GameConfiguration configuration, String expectedReason) {
        InvalidConfigurationException error =
                assertThrows(InvalidConfigurationException.class, () -> validator.validate(configuration));
        assertEquals(expectedReason, error.getMessage());
    }

    @Test
    void acceptsTheReferenceConfiguration() {
        assertDoesNotThrow(() -> validator.validate(config(players(5), roles(3, 2))));
    }

    @Test
    void acceptsTheSmallestPossibleGame() {
        assertDoesNotThrow(() -> validator.validate(config(players(2), roles(1, 1))));
    }

    @Test
    void acceptsAOneMinutePhase() {
        assertEquals(60, ConfigurationValidator.MIN_PHASE_DURATION_SECONDS);
        assertDoesNotThrow(() -> validator.validate(new GameConfiguration(G1, "line", players(2), roles(1, 1), 60)));
    }

    @Test
    void rejectsMissingConfiguration() {
        assertRejected(null, "configuration is missing");
    }

    @Test
    void rejectsMissingGameId() {
        assertRejected(new GameConfiguration(null, "line", players(5), roles(3, 2), PHASE), "game id is missing");
    }

    @Test
    void rejectsMissingOrEmptyPlayerList() {
        assertRejected(config(null, roles(3, 2)), "player list is empty");
        assertRejected(config(List.of(), roles(3, 2)), "player list is empty");
    }

    @Test
    void rejectsMissingPlayerId() {
        assertRejected(config(Arrays.asList(PlayerId.of("p1"), null), roles(1, 1)), "player list contains a missing id");
    }

    @Test
    void rejectsDuplicatePlayers() {
        assertRejected(config(List.of(PlayerId.of("p1"), PlayerId.of("p2"), PlayerId.of("p1")), roles(2, 1)),
                "duplicate player id: p1");
    }

    @Test
    void aRandomCoupleNeedsThreePlayersAndNoCupid() {
        assertDoesNotThrow(() -> validator.validate(
                new GameConfiguration(G1, "line", players(5), roles(3, 2), PHASE, null, true)));
        assertRejected(new GameConfiguration(G1, "line", players(2), roles(1, 1), PHASE, null, true),
                "a random couple needs at least 3 players");
        assertRejected(new GameConfiguration(G1, "line", players(5), Map.of("villager", 3, "werewolf", 1, "cupid", 1),
                PHASE, null, true), "a random couple cannot be drawn with the role cupid");
    }

    @Test
    void rejectsMissingOrEmptyComposition() {
        assertRejected(config(players(2), null), "role composition is empty");
        assertRejected(config(players(2), Map.of()), "role composition is empty");
    }

    @Test
    void rejectsMissingRoleName() {
        Map<String, Integer> roles = new HashMap<>();
        roles.put(null, 1);
        roles.put("werewolf", 1);
        assertRejected(config(players(2), roles), "role composition contains a missing role");
    }

    @Test
    void rejectsUnknownRoles() {
        assertRejected(config(players(2), Map.of("villager", 1, "necromancer", 1)), "unknown role: necromancer");
        assertRejected(config(players(2), Map.of("VILLAGER", 1, "werewolf", 1)), "unknown role: VILLAGER");
    }

    @Test
    void rejectsNonPositiveOrMissingCounts() {
        assertRejected(config(players(2), roles(2, 0)), "role werewolf must have a positive player count");
        assertRejected(config(players(2), roles(-1, 3)), "role villager must have a positive player count");
        Map<String, Integer> roles = new HashMap<>();
        roles.put("villager", null);
        roles.put("werewolf", 1);
        assertRejected(config(players(2), roles), "role villager must have a positive player count");
    }

    @Test
    void rejectsACompositionWithASingleBaseTeam() {
        assertRejected(config(players(3), Map.of("villager", 3)), "at least 2 teams are required");
    }

    @Test
    void countsTeamsFromTheBaseTeamsOfTheRoles() {
        // Two different roles of the same base team still make a single team.
        Role seer = new Role("seer", Team.VILLAGER, 1, List.of());
        ConfigurationValidator withSeer = new ConfigurationValidator(TestMaps.catalog(),
                RoleCatalog.of(List.of(StandardRoles.VILLAGER, StandardRoles.WEREWOLF, seer)));

        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> withSeer.validate(config(players(3), Map.of("villager", 2, "seer", 1))));
        assertEquals("at least 2 teams are required", error.getMessage());
        assertDoesNotThrow(() -> withSeer.validate(config(players(3), Map.of("seer", 1, "werewolf", 2))));
    }

    @Test
    void rejectsCompositionsThatDoNotMatchThePlayers() {
        assertRejected(config(players(5), roles(2, 2)),
                "role composition accounts for 4 players but 5 players were provided");
        assertRejected(config(players(5), roles(4, 2)),
                "role composition accounts for 6 players but 5 players were provided");
    }

    @Test
    void rejectsMissingPhaseDuration() {
        assertRejected(new GameConfiguration(G1, "line", players(2), roles(1, 1), null), "phase duration is missing");
    }

    @Test
    void rejectsPhasesShorterThanOneMinute() {
        for (int seconds : new int[] {59, 30, 1, 0, -5}) {
            assertRejected(new GameConfiguration(G1, "line", players(2), roles(1, 1), seconds),
                    "phase duration must be at least 60 seconds");
        }
    }

    @Test
    void theShortestPhaseDurationMayBeChanged() throws InvalidConfigurationException {
        ConfigurationValidator lenient = new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard(), 1);
        lenient.validate(new GameConfiguration(G1, "line", players(2), roles(1, 1), 1));

        ConfigurationValidator strict = new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard(), 300);
        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> strict.validate(new GameConfiguration(G1, "line", players(2), roles(1, 1), 299)));
        assertEquals("phase duration must be at least 300 seconds", error.getMessage());
    }

    @Test
    void theShortestPhaseDurationMustBePositive() {
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard(), 0));
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard(), -1));
    }

    private static GameConfiguration withCooldown(int phase, Integer cooldown) {
        return new GameConfiguration(G1, "line", players(2), roles(1, 1), phase, cooldown);
    }

    @Test
    void acceptsAMoveCooldownFromOneSecondToThePhaseDuration() {
        for (Integer seconds : new Integer[] {null, 1, 20, 119, 120}) {
            assertDoesNotThrow(() -> validator.validate(withCooldown(120, seconds)));
        }
    }

    @Test
    void rejectsAMoveCooldownOutOfBounds() {
        for (int seconds : new int[] {-5, 0, 121, Integer.MAX_VALUE}) {
            assertRejected(withCooldown(120, seconds),
                    "move cooldown must be between 1 and 120 seconds (the phase duration)");
        }
        assertRejected(withCooldown(60, 61), "move cooldown must be between 1 and 60 seconds (the phase duration)");
    }

    @Test
    void rejectsMissingMap() {
        assertRejected(new GameConfiguration(G1, null, players(5), roles(3, 2), PHASE), "map is missing");
        assertRejected(new GameConfiguration(G1, " ", players(5), roles(3, 2), PHASE), "map is missing");
    }

    @Test
    void rejectsUnknownMap() {
        assertRejected(new GameConfiguration(G1, "atlantis", players(5), roles(3, 2), PHASE), "unknown map: atlantis");
    }

    @Test
    void rejectsAPlayerCountTheMapDoesNotSupport() {
        assertRejected(config(players(11), roles(6, 5)),
                "map line does not support 11 players (supported: [2, 3, 4, 5, 6, 7, 8, 9, 10])");
    }

    @Test
    void checksTheRolesBeforeThePhaseAndTheMap() {
        assertRejected(new GameConfiguration(G1, "atlantis", players(5), roles(2, 2), null),
                "role composition accounts for 4 players but 5 players were provided");
        assertRejected(new GameConfiguration(G1, "atlantis", players(5), roles(3, 2), null),
                "phase duration is missing");
    }

    @Test
    void requiresCatalogs() {
        assertThrows(NullPointerException.class, () -> new ConfigurationValidator(null, RoleCatalog.standard()));
        assertThrows(NullPointerException.class, () -> new ConfigurationValidator(TestMaps.catalog(), null));
    }

    @Test
    void everySoloPlayerCountsAsATeamOfTheirOwn() {
        ConfigurationValidator standard = new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard());

        assertDoesNotThrow(() -> standard.validate(config(players(2), Map.of("assassin", 2))),
                "two assassins are two sides");
        assertDoesNotThrow(() -> standard.validate(config(players(3), Map.of("assassin", 1, "villager", 2))));
        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> standard.validate(config(players(1), Map.of("assassin", 1))));
        assertEquals("at least 2 teams are required", error.getMessage());
    }
}
