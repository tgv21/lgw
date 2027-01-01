package com.lgw.core.network;

import com.fasterxml.jackson.databind.JsonNode;
import com.lgw.core.application.BackendNotifier;
import com.lgw.core.application.CommandHandler;
import com.lgw.core.game.MovementRules;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.protocol.CoreShutdownMessage;
import com.lgw.core.protocol.MessageCodec;
import com.lgw.core.session.GameManager;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.testsupport.Await;
import com.lgw.core.testsupport.ManualPhaseScheduler;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestEngine;
import com.lgw.core.testsupport.TestMaps;
import com.lgw.core.testsupport.TestBackendClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real sockets, real engine: the server as the backend sees it.
 */
class CoreServerIntegrationTest {

    private static final List<String> PLAYERS = List.of("p1", "p2", "p3", "p4", "p5");
    private static final Map<String, Integer> ROLES = Map.of("villager", 3, "werewolf", 2);
    private static final MapCatalog MAPS = TestMaps.bundled();

    private GameManager manager;
    private BackendLink link;
    private CoreServer server;
    private MutableClock clock;
    private ManualPhaseScheduler scheduler;
    private final List<TestBackendClient> clients = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        link = new BackendLink();
        clock = new MutableClock();
        scheduler = new ManualPhaseScheduler();
        manager = TestEngine.gameManager(MAPS, 11, clock, new BackendNotifier(link), scheduler);
        server = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS, RoleCatalog.standard()), link);
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        clients.forEach(TestBackendClient::close);
        server.close();
        manager.shutdown(Duration.ofSeconds(5));
    }

    private TestBackendClient connect() throws IOException {
        TestBackendClient client = TestBackendClient.connect(server.port());
        clients.add(client);
        return client;
    }

    private TestBackendClient connectBackend() throws IOException {
        TestBackendClient client = connect();
        Await.until("backend attached", () -> server.hasBackend() && link.isAttached());
        return client;
    }

    private static List<String> playersOf(JsonNode gameCreated, String team) {
        List<String> players = new ArrayList<>();
        gameCreated.get("teams").properties().forEach(entry -> {
            if (entry.getValue().asText().equals(team)) {
                players.add(entry.getKey());
            }
        });
        return players;
    }

    private static List<String> playersWithRole(JsonNode gameCreated, String role) {
        List<String> players = new ArrayList<>();
        gameCreated.get("roles").properties().forEach(entry -> {
            if (entry.getValue().asText().equals(role)) {
                players.add(entry.getKey());
            }
        });
        return players;
    }

    @Test
    void reportsRolesTeamsSpeedsAndTheDayCycleOnCreation() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, ROLES, 75);
        JsonNode created = backend.receive("GAME_CREATED");

        assertEquals(3, playersWithRole(created, "villager").size());
        assertEquals(playersWithRole(created, "werewolf"), playersOf(created, "WEREWOLF"));
        assertEquals("DAY", created.get("phase").asText());
        assertEquals(1, created.get("day").asInt());
        assertEquals(75, created.get("phaseDurationSeconds").asLong());
        assertEquals(20, created.get("moveCooldownSeconds").asLong(), "the default one");
        assertEquals(5, created.get("speeds").size());
        PLAYERS.forEach(player -> assertEquals(2, created.get("speeds").get(player).asInt()));
        scheduler.awaitScheduled(1);
        assertEquals(List.of(Duration.ofSeconds(75)), scheduler.periods());
    }

    @Test
    void werewolvesWinByMarkingAtNight() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"), Map.of("villager", 2, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        List<String> villagers = playersWithRole(created, "villager");
        scheduler.awaitScheduled(1);

        // The 3 spawn points of the hamlet are distinct: gather everyone at the well, next to all of them.
        for (String player : List.of("p1", "p2", "p3")) {
            backend.movePlayer("g1", player, "well");
            assertEquals("well", backend.receive("PLAYER_MOVED").get("to").asText());
        }

        backend.useAbility("g1", werewolf, "MARK", villagers.get(0));
        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("USE_ABILITY", rejected.get("eventType").asText());
        assertEquals("MARK can only be used during the night", rejected.get("reason").asText());

        scheduler.fire();
        JsonNode night = backend.receiveFirstNight();
        assertEquals("g1", night.get("gameId").asText());
        assertEquals("NIGHT", night.get("phase").asText());
        assertEquals(1, night.get("day").asInt());

        backend.useAbility("g1", villagers.get(0), "MARK", werewolf);
        assertEquals("role villager cannot use MARK", backend.receive("EVENT_REJECTED").get("reason").asText());

        backend.useAbility("g1", werewolf, "MARK", villagers.get(0));
        JsonNode marked = backend.receive("PLAYER_MARKED");
        assertEquals(werewolf, marked.get("playerId").asText());
        assertEquals(villagers.get(0), marked.get("target").asText());
        backend.useAbility("g1", werewolf, "MARK", villagers.get(0));
        assertEquals("player " + villagers.get(0) + " is already marked by " + werewolf,
                backend.receive("EVENT_REJECTED").get("reason").asText());

        backend.getMarks("g1");
        JsonNode marks = backend.receive("MARKS");
        assertEquals("NIGHT", marks.get("phase").asText());
        assertEquals(1, marks.get("day").asInt());
        assertEquals(1, marks.get("marks").size());
        assertEquals(werewolf, marks.get("marks").get(villagers.get(0)).get(0).asText());

        scheduler.fire();
        JsonNode firstKill = backend.receive("PLAYER_KILLED");
        assertEquals(villagers.get(0), firstKill.get("playerId").asText());
        assertTrue(firstKill.get("killerId").isNull());
        assertEquals("WEREWOLVES", firstKill.get("cause").asText());
        JsonNode corpse = backend.receive("CORPSE_APPEARED");
        assertEquals(villagers.get(0), corpse.get("playerId").asText());
        assertEquals("well", corpse.get("place").asText());
        assertEquals("DAY", backend.receive("PHASE_CHANGED").get("phase").asText());
        backend.getMarks("g1");
        assertEquals(0, backend.receive("MARKS").get("marks").size(), "marks are cleared with the night");

        scheduler.fire();
        assertTrue(backend.receive("VOTE_RESULT").get("eliminatedId").isNull(), "nobody voted");
        JsonNode secondNight = backend.receive("PHASE_CHANGED");
        assertEquals("NIGHT", secondNight.get("phase").asText());
        assertEquals(2, secondNight.get("day").asInt());
        JsonNode removed = backend.receive("CORPSE_REMOVED");
        assertEquals(villagers.get(0), removed.get("playerId").asText(), "the corpse lay for one day");
        assertEquals("well", removed.get("place").asText());
        backend.useAbility("g1", werewolf, "MARK", villagers.get(1));
        backend.receive("PLAYER_MARKED");

        scheduler.fire();
        assertEquals(villagers.get(1), backend.receive("PLAYER_KILLED").get("playerId").asText());
        backend.receive("CORPSE_APPEARED");

        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("WEREWOLF", ended.get("winningTeam").asText());
        Await.until("phase cycle cancelled", () -> scheduler.activeCount() == 0);
    }

    @Test
    void theVillageEliminatesTheWerewolfByVote() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", List.of("p1", "p2", "p3", "p4"),
                Map.of("villager", 2, "idiot", 1, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        String idiot = playersWithRole(created, "idiot").getFirst();
        List<String> villagers = playersWithRole(created, "villager");
        assertEquals("VILLAGER", created.get("teams").get(idiot).asText());
        scheduler.awaitScheduled(1);

        backend.useAbility("g1", werewolf, "VOTE", idiot);
        backend.receive("VOTE_CAST");
        scheduler.fire();
        JsonNode elected = backend.receive("MAYOR_ELECTED");
        assertEquals(idiot, elected.get("playerId").asText());
        assertEquals(1, elected.get("votes").get(idiot).asInt());
        assertEquals("NIGHT", backend.receive("PHASE_CHANGED").get("phase").asText(), "no VOTE_RESULT on day 1");
        scheduler.fire();
        assertEquals(2, backend.receive("PHASE_CHANGED").get("day").asInt());

        // Votes are secret: VOTE_CAST only names the voter.
        for (String villager : villagers) {
            backend.useAbility("g1", villager, "VOTE", werewolf);
            JsonNode cast = backend.receive("VOTE_CAST");
            assertEquals(villager, cast.get("playerId").asText());
            assertFalse(cast.has("target"));
        }
        backend.useAbility("g1", werewolf, "VOTE", villagers.getFirst());
        assertEquals(werewolf, backend.receive("VOTE_CAST").get("playerId").asText());

        scheduler.fire();
        JsonNode result = backend.receive("VOTE_RESULT");
        assertEquals(2, result.get("day").asInt());
        assertEquals(2, result.get("votes").get(werewolf).asInt());
        assertEquals(1, result.get("votes").get(villagers.getFirst()).asInt());
        assertEquals(werewolf, result.get("eliminatedId").asText());
        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertEquals(werewolf, killed.get("playerId").asText());
        assertTrue(killed.get("killerId").isNull());
        assertEquals("VOTE", killed.get("cause").asText());

        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("VILLAGER", ended.get("winningTeam").asText());
        assertEquals(3, ended.get("winners").size(), "the idiot wins with the village");
        Await.until("phase cycle cancelled", () -> scheduler.activeCount() == 0);
    }

    @Test
    void theSeersSeeRolesAndTheChattyOneAnnouncesThem() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"),
                Map.of("seer", 1, "chatty_seer", 1, "warwick", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String seer = playersWithRole(created, "seer").getFirst();
        String chatty = playersWithRole(created, "chatty_seer").getFirst();
        String warwick = playersWithRole(created, "warwick").getFirst();
        assertEquals(3, created.get("speeds").get(warwick).asInt());

        for (String player : List.of("p1", "p2", "p3")) {
            backend.movePlayer("g1", player, "well");
            backend.receive("PLAYER_MOVED");
        }
        backend.useAbility("g1", seer, "SEE", warwick);
        JsonNode seen = backend.receive("ROLE_SEEN");
        assertEquals(seer, seen.get("playerId").asText());
        assertEquals(warwick, seen.get("target").asText());
        assertEquals("warwick", seen.get("role").asText());

        backend.useAbility("g1", chatty, "SEE", seer);
        JsonNode chattySeen = backend.receive("ROLE_SEEN");
        assertEquals(chatty, chattySeen.get("playerId").asText());
        assertEquals("seer", chattySeen.get("role").asText());
        JsonNode announced = backend.receive("ROLE_ANNOUNCED");
        assertEquals("seer", announced.get("role").asText());
        assertFalse(announced.has("playerId"));
        assertFalse(announced.has("target"));

        backend.useAbility("g1", seer, "SEE", chatty);
        assertEquals("SEE already used (limit: 1 per phase)", backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void theBodyguardSavesTheVictimOfTheWerewolves() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"),
                Map.of("bodyguard", 1, "villager", 1, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String bodyguard = playersWithRole(created, "bodyguard").getFirst();
        String villager = playersWithRole(created, "villager").getFirst();
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        scheduler.awaitScheduled(1);

        for (String player : List.of("p1", "p2", "p3")) {
            backend.movePlayer("g1", player, "well");
            backend.receive("PLAYER_MOVED");
        }
        backend.useAbility("g1", bodyguard, "PROTECT", villager);
        JsonNode protection = backend.receive("PLAYER_PROTECTED");
        assertEquals(bodyguard, protection.get("playerId").asText());
        assertEquals(villager, protection.get("target").asText());
        scheduler.fire();
        assertEquals("NIGHT", backend.receiveFirstNight().get("phase").asText());
        backend.useAbility("g1", werewolf, "MARK", villager);
        backend.receive("PLAYER_MARKED");

        scheduler.fire();

        JsonNode day = backend.receive("PHASE_CHANGED");
        assertEquals("DAY", day.get("phase").asText(), "nobody died during the night");
        assertEquals(2, day.get("day").asInt());

        backend.useAbility("g1", bodyguard, "PROTECT", villager);
        assertEquals("player " + villager + " cannot be protected two days in a row",
                backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void theTricksterTeleportsAndThePlacesGrow() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"), Map.of("trickster_werewolf", 1, "villager", 2));
        JsonNode created = backend.receive("GAME_CREATED");
        String trickster = playersWithRole(created, "trickster_werewolf").getFirst();
        String villager = playersWithRole(created, "villager").getFirst();
        scheduler.awaitScheduled(1);
        scheduler.fire();
        backend.receiveFirstNight();

        String place = created.get("positions").get(villager).asText();
        backend.useAbilityOnPlace("g1", trickster, "TELEPORT", place);

        JsonNode teleported = backend.receive("PLAYER_TELEPORTED");
        assertEquals(trickster, teleported.get("playerId").asText());
        assertEquals(villager, teleported.get("target").asText());
        assertEquals(place, teleported.get("from").asText());
        assertFalse(teleported.get("from").equals(teleported.get("to")));
        JsonNode scattered = backend.receive("PLACE_SCATTERED");
        assertEquals(trickster, scattered.get("playerId").asText());
        assertEquals(place, scattered.get("place").asText());

        scheduler.fire();
        assertEquals(2, backend.receive("PHASE_CHANGED").get("day").asInt());
        scheduler.fire();
        backend.receive("VOTE_RESULT");
        backend.receive("PHASE_CHANGED");
        scheduler.fire();
        assertEquals(3, backend.receive("PHASE_CHANGED").get("day").asInt());
        assertEquals(1, backend.receive("PLACES_ENLARGED").get("extraCapacity").asInt());
    }

    @Test
    void theVillageIdiotSurvivesTheVoteButLosesTheVote() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", List.of("p1", "p2", "p3", "p4"),
                Map.of("idiot", 1, "villager", 2, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String idiot = playersWithRole(created, "idiot").getFirst();
        List<String> villagers = playersWithRole(created, "villager");
        scheduler.awaitScheduled(1);
        scheduler.fire();
        backend.receiveFirstNight();
        scheduler.fire();
        backend.receive("PHASE_CHANGED");

        for (String villager : villagers) {
            backend.useAbility("g1", villager, "VOTE", idiot);
            backend.receive("VOTE_CAST");
        }
        scheduler.fire();

        assertEquals(idiot, backend.receive("VOTE_RESULT").get("eliminatedId").asText());
        assertEquals(idiot, backend.receive("IDIOT_REVEALED").get("playerId").asText());
        assertEquals("NIGHT", backend.receive("PHASE_CHANGED").get("phase").asText(), "the idiot did not die");
        scheduler.fire();
        backend.receive("PHASE_CHANGED");
        backend.receive("PLACES_ENLARGED");
        backend.useAbility("g1", idiot, "VOTE", villagers.getFirst());
        assertEquals("player " + idiot + " can no longer use VOTE",
                backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void warwickSpotsThePlacesWithASinglePlayerAtNight() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"), Map.of("villager", 2, "warwick", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String warwick = playersWithRole(created, "warwick").getFirst();
        scheduler.awaitScheduled(1);

        backend.useAbility("g1", warwick, "SPOT_LONERS", null);
        assertEquals("SPOT_LONERS can only be used during the night",
                backend.receive("EVENT_REJECTED").get("reason").asText());
        scheduler.fire();
        backend.receiveFirstNight();

        // The 3 spawn points of the hamlet are distinct: everyone is alone, listed in map order.
        backend.useAbility("g1", warwick, "SPOT_LONERS", null);
        JsonNode spotted = backend.receive("LONERS_SPOTTED");
        assertEquals(warwick, spotted.get("playerId").asText());
        List<String> places = new ArrayList<>();
        spotted.get("places").forEach(place -> places.add(place.asText()));
        assertEquals(List.of("barn", "orchard", "chapel"), places);

        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        backend.movePlayer("g1", warwick, "well");
        backend.receive("PLAYER_MOVED");
        backend.useAbility("g1", warwick, "SPOT_LONERS", null);
        assertEquals(3, backend.receive("LONERS_SPOTTED").get("places").size(), "Warwick is now alone at the well");
    }

    /** Moves every player of a hamlet game who is not there yet to the well, next to every other place. */
    private static void gatherAtTheWell(TestBackendClient backend, JsonNode created) throws IOException {
        for (Map.Entry<String, JsonNode> position : created.get("positions").properties()) {
            if (!position.getValue().asText().equals("well")) {
                backend.movePlayer("g1", position.getKey(), "well");
                assertEquals("well", backend.receive("PLAYER_MOVED").get("to").asText());
            }
        }
    }

    @Test
    void theAssassinKillsWithoutCorpseAndWinsAlone() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"),
                Map.of("assassin", 1, "villager", 1, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String assassin = playersWithRole(created, "assassin").getFirst();
        String villager = playersWithRole(created, "villager").getFirst();
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        assertEquals("SOLO", created.get("teams").get(assassin).asText());
        assertEquals(3, created.get("speeds").get(assassin).asInt());
        scheduler.awaitScheduled(1);
        gatherAtTheWell(backend, created);

        backend.useAbility("g1", assassin, "ASSASSINATE", villager);
        assertEquals("ASSASSINATE can only be used during the night",
                backend.receive("EVENT_REJECTED").get("reason").asText());
        scheduler.fire();
        backend.receiveFirstNight();

        backend.useAbility("g1", assassin, "ASSASSINATE", villager);
        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertEquals(villager, killed.get("playerId").asText());
        assertEquals(assassin, killed.get("killerId").asText());
        assertEquals("ASSASSIN", killed.get("cause").asText());
        backend.useAbility("g1", assassin, "ASSASSINATE", werewolf);
        assertEquals("ASSASSINATE already used (limit: 1 per phase, not two days in a row)",
                backend.receive().get("reason").asText(), "no corpse message before the rejection");

        backend.killPlayer("g1", werewolf);
        backend.receive("PLAYER_KILLED");
        assertEquals("well", backend.receive("CORPSE_APPEARED").get("place").asText());
        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("SOLO", ended.get("winningTeam").asText());
        assertEquals(assassin, ended.get("winners").get(0).asText());
        assertEquals(1, ended.get("winners").size());
    }

    @Test
    void theWitchBringsBackTheVictimOfTheWerewolves() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3", "p4"),
                Map.of("witch", 1, "villager", 2, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String witch = playersWithRole(created, "witch").getFirst();
        String victim = playersWithRole(created, "villager").getFirst();
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        assertEquals("VILLAGER", created.get("teams").get(witch).asText());
        scheduler.awaitScheduled(1);
        gatherAtTheWell(backend, created);

        scheduler.fire();
        backend.receiveFirstNight();
        backend.useAbility("g1", werewolf, "MARK", victim);
        backend.receive("PLAYER_MARKED");
        scheduler.fire();
        assertEquals(victim, backend.receive("PLAYER_KILLED").get("playerId").asText());
        JsonNode corpse = backend.receive("CORPSE_APPEARED");
        assertEquals(victim, corpse.get("playerId").asText());
        assertEquals("well", corpse.get("place").asText());
        backend.receive("PHASE_CHANGED");

        backend.useAbility("g1", witch, "RESURRECT", victim);
        JsonNode revived = backend.receive("PLAYER_REVIVED");
        assertEquals(witch, revived.get("reviverId").asText());
        assertEquals(victim, revived.get("playerId").asText());
        assertEquals("well", revived.get("place").asText());

        backend.killPlayer("g1", victim);
        backend.receive("PLAYER_KILLED");
        backend.receive("CORPSE_APPEARED");
        backend.useAbility("g1", witch, "RESURRECT", victim);
        assertEquals("RESURRECT already used (limit: 1 per game)",
                backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void rejectsMarksRequestsForUnknownGames() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.getMarks("ghost");

        JsonNode rejected = backend.receive("QUERY_REJECTED");
        assertEquals("ghost", rejected.get("gameId").asText());
        assertEquals("GET_MARKS", rejected.get("query").asText());
        assertEquals("unknown game: ghost", rejected.get("reason").asText());
    }

    @Test
    void anAdministrativeKillHasNoKiller() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, ROLES);
        backend.receive("GAME_CREATED");

        backend.killPlayer("g1", "p1");

        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertTrue(killed.get("killerId").isNull());
        assertEquals("ADMIN", killed.get("cause").asText());
    }

    @Test
    void rejectsAnUnknownAbility() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.useAbility("g1", "p1", "FLY", "p2");

        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("USE_ABILITY", rejected.get("eventType").asText());
        assertEquals("unknown ability: FLY", rejected.get("reason").asText());
    }

    @Test
    void listsTheRoles() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.listRoles();

        JsonNode roles = backend.receive("ROLE_LIST").get("roles");
        Map<String, JsonNode> byName = new LinkedHashMap<>();
        roles.forEach(role -> byName.put(role.get("name").asText(), role));
        assertEquals(List.of("assassin", "bear_tamer", "bodyguard", "chatty_seer", "cupid", "hunter", "idiot",
                "infect_father", "kira", "little_girl", "seer", "trickster_werewolf", "villager", "warwick", "werewolf", "white_werewolf", "witch"),
                List.copyOf(byName.keySet()));
        byName.forEach((name, role) -> {
            String team = switch (name) {
                case "warwick", "werewolf", "infect_father", "trickster_werewolf" -> "WEREWOLF";
                case "assassin", "kira", "white_werewolf", "cupid" -> "SOLO";
                default -> "VILLAGER";
            };
            assertEquals(team, role.get("baseTeam").asText(), name);
            assertEquals(Set.of("warwick", "assassin", "kira").contains(name) ? 3 : 2,
                    role.get("defaultSpeed").asInt(), name);
            assertTrue(abilityNames(role).contains("VOTE"), name + " votes");
        });
        assertEquals(List.of("MARK", "NIGHT_SPEED", "VOTE"), abilityNames(byName.get("werewolf")));
        assertEquals(List.of("MARK", "NIGHT_SPEED", "SPOT_LONERS", "VOTE"), abilityNames(byName.get("warwick")));
        assertEquals(List.of("SEE", "VOTE"), abilityNames(byName.get("seer")));
        assertEquals(List.of("SEE", "VOTE", "GOSSIP"), abilityNames(byName.get("chatty_seer")));
        assertEquals(List.of("PROTECT", "VOTE"), abilityNames(byName.get("bodyguard")));
        assertEquals(List.of("VOTE", "VILLAGE_IDIOT"), abilityNames(byName.get("idiot")));
        assertEquals(List.of("VOTE"), abilityNames(byName.get("villager")));
        assertEquals(List.of("ASSASSINATE", "VOTE"), abilityNames(byName.get("assassin")));
        assertEquals(List.of("RESURRECT", "VOTE"), abilityNames(byName.get("witch")));
        assertEquals(List.of("VOTE", "GROWL"), abilityNames(byName.get("bear_tamer")));
        assertEquals(List.of("SHOOT", "VOTE", "SENSE_MARKS"), abilityNames(byName.get("hunter")));
        assertEquals(List.of("COUNT_PLAYERS", "VOTE"), abilityNames(byName.get("little_girl")));
        assertEquals(List.of("PAIR", "VOTE"), abilityNames(byName.get("cupid")));
        assertEquals(List.of("GUESS", "VOTE"), abilityNames(byName.get("kira")));
        assertEquals(List.of("MARK", "NIGHT_SPEED", "INFECT", "VOTE"), abilityNames(byName.get("infect_father")));
        assertEquals(List.of("MARK", "NIGHT_SPEED", "TELEPORT", "VOTE"),
                abilityNames(byName.get("trickster_werewolf")));
        assertEquals(List.of("MARK", "NIGHT_SPEED", "DEVOUR", "VOTE"), abilityNames(byName.get("white_werewolf")));
        assertEquals("1 per phase, not two days in a row",
                byName.get("assassin").get("abilities").get(0).get("limit").asText());
        assertEquals("1 per game", byName.get("witch").get("abilities").get(0).get("limit").asText());

        JsonNode see = byName.get("seer").get("abilities").get(0);
        assertEquals("1 per phase", see.get("limit").asText());
        assertFalse(see.get("passive").asBoolean());
        assertFalse(see.get("description").asText().isBlank());
        JsonNode nightSpeed = byName.get("werewolf").get("abilities").get(1);
        assertTrue(nightSpeed.get("passive").asBoolean());
        assertEquals("passive", nightSpeed.get("limit").asText());
    }

    private static List<String> abilityNames(JsonNode role) {
        List<String> names = new ArrayList<>();
        role.get("abilities").forEach(ability -> names.add(ability.get("name").asText()));
        return names;
    }

    @Test
    void rejectsAGameWithAnUnknownRoleOrNoPhaseDuration() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, Map.of("villager", 3, "vampire", 2));
        assertEquals("unknown role: vampire", backend.receive("GAME_REJECTED").get("reason").asText());

        backend.createGame("g1", "village", PLAYERS, ROLES, 0);
        assertEquals("phase duration must be at least 60 seconds",
                backend.receive("GAME_REJECTED").get("reason").asText());
        backend.createGame("g1", "village", PLAYERS, ROLES, 59);
        assertEquals("phase duration must be at least 60 seconds",
                backend.receive("GAME_REJECTED").get("reason").asText());

        backend.sendLine("{\"type\":\"CREATE_GAME\",\"gameId\":\"g1\",\"map\":\"village\","
                + "\"players\":[\"p1\",\"p2\"],\"roles\":{\"villager\":1,\"werewolf\":1}}");
        assertEquals("phase duration is missing", backend.receive("GAME_REJECTED").get("reason").asText());
    }

    @Test
    void listensOnTheRequestedPort() {
        assertTrue(server.port() > 0);
    }

    @Test
    void playsAWholeGame() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, ROLES);
        JsonNode created = backend.receive("GAME_CREATED");
        assertEquals("g1", created.get("gameId").asText());
        assertEquals(5, created.get("teams").size());
        List<String> villagers = playersOf(created, "VILLAGER");
        List<String> werewolves = playersOf(created, "WEREWOLF");
        assertEquals(3, villagers.size());
        assertEquals(2, werewolves.size());

        backend.killPlayer("g1", villagers.get(0));
        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertEquals("g1", killed.get("gameId").asText());
        assertEquals(villagers.get(0), killed.get("playerId").asText());
        JsonNode corpse = backend.receive("CORPSE_APPEARED");
        assertEquals(villagers.get(0), corpse.get("playerId").asText());
        assertEquals(created.get("positions").get(villagers.get(0)).asText(), corpse.get("place").asText());

        backend.killPlayer("g1", villagers.get(0));
        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("KILL_PLAYER", rejected.get("eventType").asText());
        assertEquals("player " + villagers.get(0) + " is already dead", rejected.get("reason").asText());

        backend.killPlayer("g1", werewolves.get(0));
        backend.receive("PLAYER_KILLED");
        backend.receive("CORPSE_APPEARED");
        backend.killPlayer("g1", werewolves.get(1));
        backend.receive("PLAYER_KILLED");
        backend.receive("CORPSE_APPEARED");

        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("g1", ended.get("gameId").asText());
        assertEquals("VILLAGER", ended.get("winningTeam").asText());
        List<String> winners = new ArrayList<>();
        ended.get("winners").forEach(node -> winners.add(node.asText()));
        assertEquals(villagers, winners);

        Await.until("game thread destroyed", () -> !manager.isRunning(com.lgw.core.domain.GameId.of("g1")));
        assertFalse(Await.threadAlive("game-g1"));
        backend.killPlayer("g1", villagers.get(1));
        assertEquals("unknown game: g1", backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void movesAPlayerOnTheMap() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, ROLES);
        JsonNode created = backend.receive("GAME_CREATED");
        assertEquals("village", created.get("map").asText());
        assertEquals(5, created.get("positions").size());
        String player = "p1";
        String from = created.get("positions").get(player).asText();
        String to = MAPS.find("village").orElseThrow().graph().neighbours(from).iterator().next();

        backend.movePlayer("g1", player, to);

        JsonNode moved = backend.receive("PLAYER_MOVED");
        assertEquals("g1", moved.get("gameId").asText());
        assertEquals(player, moved.get("playerId").asText());
        assertEquals(from, moved.get("from").asText());
        assertEquals(to, moved.get("to").asText());

        backend.movePlayer("g1", player, from);
        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("MOVE_PLAYER", rejected.get("eventType").asText());
        assertEquals("player p1 can move again in 20000 ms", rejected.get("reason").asText());

        clock.advance(java.time.Duration.ofSeconds(20));
        backend.movePlayer("g1", player, from);
        assertEquals(from, backend.receive("PLAYER_MOVED").get("to").asText());

        clock.advance(java.time.Duration.ofSeconds(20));
        backend.movePlayer("g1", player, to);
        assertEquals("player p1 has no move left this phase (speed: 2)",
                backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void theMoveCooldownIsChosenWithTheGame() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, ROLES, 60, 61);
        assertEquals("move cooldown must be between 1 and 60 seconds (the phase duration)",
                backend.receive("GAME_REJECTED").get("reason").asText());
        backend.createGame("g1", "village", PLAYERS, ROLES, 60, 0);
        assertEquals("move cooldown must be between 1 and 60 seconds (the phase duration)",
                backend.receive("GAME_REJECTED").get("reason").asText());

        backend.createGame("g1", "village", PLAYERS, ROLES, 60, 3);
        JsonNode created = backend.receive("GAME_CREATED");
        assertEquals(3, created.get("moveCooldownSeconds").asLong());
        String from = created.get("positions").get("p1").asText();
        String to = MAPS.find("village").orElseThrow().graph().neighbours(from).iterator().next();
        backend.movePlayer("g1", "p1", to);
        backend.receive("PLAYER_MOVED");

        backend.movePlayer("g1", "p1", from);
        assertEquals("player p1 can move again in 3000 ms",
                backend.receive("EVENT_REJECTED").get("reason").asText());
        clock.advance(Duration.ofSeconds(3));
        backend.movePlayer("g1", "p1", from);
        assertEquals(from, backend.receive("PLAYER_MOVED").get("to").asText());
    }

    @Test
    void theWerewolfMovesOneMoreTimeAtNight() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "hamlet", List.of("p1", "p2", "p3"), Map.of("villager", 2, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        String start = created.get("positions").get(werewolf).asText();
        scheduler.awaitScheduled(1);
        scheduler.fire();
        assertEquals("NIGHT", backend.receiveFirstNight().get("phase").asText());

        // On the hamlet, the well is next to every spawn point: go back and forth.
        List<String> path = List.of("well", start, "well", start);
        for (String place : path.subList(0, 3)) {
            clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
            backend.movePlayer("g1", werewolf, place);
            assertEquals(place, backend.receive("PLAYER_MOVED").get("to").asText());
        }
        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        backend.movePlayer("g1", werewolf, path.get(3));
        assertEquals("player " + werewolf + " has no move left this phase (speed: 3)",
                backend.receive("EVENT_REJECTED").get("reason").asText());

        backend.useAbility("g1", werewolf, "NIGHT_SPEED", null);
        assertEquals("NIGHT_SPEED is passive and cannot be used",
                backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void answersMapQueries() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.listMaps();
        JsonNode list = backend.receive("MAP_LIST");
        List<String> names = new ArrayList<>();
        list.get("maps").forEach(map -> names.add(map.get("name").asText()));
        assertEquals(List.of("hamlet", "village"), names);

        backend.getMap("village");
        JsonNode details = backend.receive("MAP_DETAILS");
        assertEquals("village", details.get("name").asText());
        assertEquals(8, details.get("nodes").size());
        assertEquals(8, details.get("spawns").get("8").size());

        backend.getMap("atlantis");
        assertEquals("unknown map: atlantis", backend.receive("MAP_NOT_FOUND").get("reason").asText());
    }

    @Test
    void refusesAnIllegalConfiguration() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, Map.of("villager", 3, "werewolf", 1));

        JsonNode rejected = backend.receive("GAME_REJECTED");
        assertEquals("g1", rejected.get("gameId").asText());
        assertEquals("role composition accounts for 4 players but 5 players were provided",
                rejected.get("reason").asText());
        assertEquals(0, manager.runningGameCount());
    }

    @Test
    void answersMalformedMessagesWithAnErrorAndKeepsTheConnection() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.sendLine("this is not json");
        assertTrue(backend.receive("ERROR").get("reason").asText().startsWith("malformed message"));

        backend.sendLine("{\"type\":\"TELEPORT\"}");
        backend.receive("ERROR");

        backend.createGame("g1", "village", PLAYERS, ROLES);
        backend.receive("GAME_CREATED");
    }

    @Test
    void ignoresBlankLines() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.sendLine("");
        backend.sendLine("   ");
        backend.createGame("g1", "village", PLAYERS, ROLES);

        backend.receive("GAME_CREATED");
    }

    @Test
    void acceptsASingleBackend() throws Exception {
        TestBackendClient backend = connectBackend();

        TestBackendClient intruder = connect();

        assertEquals(CoreServer.ALREADY_CONNECTED, intruder.receive("ERROR").get("reason").asText());
        assertTrue(intruder.isClosedByPeer());
        // The legitimate backend is unaffected.
        backend.createGame("g1", "village", PLAYERS, ROLES);
        backend.receive("GAME_CREATED");
    }

    @Test
    void acceptsANewBackendAfterADisconnection() throws Exception {
        TestBackendClient first = connectBackend();
        first.close();
        Await.until("backend detached", () -> !server.hasBackend() && !link.isAttached());

        TestBackendClient second = connectBackend();

        second.createGame("g1", "village", PLAYERS, ROLES);
        second.receive("GAME_CREATED");
    }

    @Test
    void gamesKeepRunningWhileNoBackendIsConnected() throws Exception {
        TestBackendClient first = connectBackend();
        first.createGame("g1", "village", PLAYERS, ROLES);
        first.receive("GAME_CREATED");
        first.close();
        Await.until("backend detached", () -> !server.hasBackend());

        assertTrue(manager.isRunning(com.lgw.core.domain.GameId.of("g1")));

        TestBackendClient second = connectBackend();
        second.killPlayer("g1", "p1");
        second.receive("PLAYER_KILLED");
    }

    @Test
    void routesMessagesOfConcurrentGames() throws Exception {
        TestBackendClient backend = connectBackend();
        int gameCount = 10;
        for (int i = 0; i < gameCount; i++) {
            backend.createGame("game" + i, "village", List.of("a" + i, "b" + i), Map.of("villager", 1, "werewolf", 1));
        }
        List<String> created = new ArrayList<>();
        for (int i = 0; i < gameCount; i++) {
            created.add(backend.receive("GAME_CREATED").get("gameId").asText());
        }
        assertEquals(gameCount, created.stream().distinct().count());
        assertEquals(gameCount, manager.runningGameCount());

        for (int i = 0; i < gameCount; i++) {
            backend.killPlayer("game" + i, "a" + i);
        }
        int ended = 0;
        for (int i = 0; i < gameCount * 3; i++) { // PLAYER_KILLED, CORPSE_APPEARED, GAME_ENDED
            if (backend.receive().get("type").asText().equals("GAME_ENDED")) {
                ended++;
            }
        }
        assertEquals(gameCount, ended);
        Await.until("every game finished", () -> manager.runningGameCount() == 0);
    }

    @Test
    void closingTheServerNotifiesThenDisconnectsTheBackend() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close();

        JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
        assertEquals(CoreServer.SHUTDOWN_REASON, shutdown.get("reason").asText());
        assertEquals(0, shutdown.get("interruptedGames").size());
        assertTrue(backend.isClosedByPeer());
        assertThrows(IOException.class, () -> TestBackendClient.connect(server.port()).close());
    }

    @Test
    void sendsTheGivenFarewellAsLastMessage() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close(new CoreShutdownMessage("maintenance", List.of("g1", "g2")));

        JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
        assertEquals("maintenance", shutdown.get("reason").asText());
        assertEquals("g1", shutdown.get("interruptedGames").get(0).asText());
        assertEquals("g2", shutdown.get("interruptedGames").get(1).asText());
        assertTrue(backend.isClosedByPeer());
    }

    @Test
    void closingWithoutBackendDoesNotFail() throws Exception {
        server.close();

        assertFalse(server.hasBackend());
    }

    @Test
    void refusesANullFarewell() {
        assertThrows(NullPointerException.class, () -> server.close(null));
    }

    @Test
    void failsToStartOnABusyPort() throws Exception {
        try (ServerSocket busy = new ServerSocket(0);
             CoreServer other = new CoreServer(busy.getLocalPort(), new MessageCodec(),
                     new CommandHandler(manager, MAPS, RoleCatalog.standard()), new BackendLink())) {
            assertThrows(IOException.class, other::start);
        }
    }

    @Test
    void closeIsIdempotent() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close();
        server.close();

        // A single farewell, then end of stream.
        backend.receive("CORE_SHUTDOWN");
        assertTrue(backend.isClosedByPeer());
    }

    @Test
    void awaitTerminationReturnsOnceClosed() throws Exception {
        Thread waiter = Thread.ofPlatform().start(() -> {
            try {
                server.awaitTermination();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        waiter.join(Duration.ofMillis(100));
        assertTrue(waiter.isAlive(), "must block while the server runs");

        server.close();

        waiter.join(Duration.ofSeconds(5));
        assertFalse(waiter.isAlive());
    }

    @Test
    void cannotAwaitANeverStartedServer() throws IOException {
        try (CoreServer notStarted = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS, RoleCatalog.standard()),
                new BackendLink())) {
            assertThrows(IllegalStateException.class, notStarted::awaitTermination);
        }
    }

    @Test
    void cannotBeStartedTwice() {
        assertThrows(IllegalStateException.class, server::start);
    }

    @Test
    void rejectsInvalidSettings() {
        MessageCodec codec = new MessageCodec();
        CommandHandler handler = new CommandHandler(manager, MAPS, RoleCatalog.standard());
        assertThrows(IllegalArgumentException.class, () -> new CoreServer(-1, codec, handler, link));
        assertThrows(IllegalArgumentException.class, () -> new CoreServer(65536, codec, handler, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, null, handler, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, codec, null, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, codec, handler, null));
    }

    @Test
    void reportsNoPortBeforeStart() throws IOException {
        try (CoreServer notStarted = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS, RoleCatalog.standard()),
                new BackendLink())) {
            assertThrows(IllegalStateException.class, notStarted::port);
        }
    }

    @Test
    void aCoupleChatsAndDiesTogetherThenTheDeadHunterShootsTheLastWerewolf() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, Map.of("cupid", 1, "villager", 2, "hunter", 1, "werewolf", 1));
        JsonNode created = backend.receive("GAME_CREATED");
        String cupid = playersWithRole(created, "cupid").getFirst();
        List<String> villagers = playersWithRole(created, "villager");
        String hunter = playersWithRole(created, "hunter").getFirst();
        String werewolf = playersWithRole(created, "werewolf").getFirst();
        scheduler.awaitScheduled(1);
        scheduler.fire();
        assertEquals("NIGHT", backend.receiveFirstNight().get("phase").asText());

        backend.useAbility("g1", cupid, "PAIR", villagers.get(0), villagers.get(1), null);
        JsonNode formed = backend.receive("COUPLE_FORMED");
        assertEquals(1, formed.get("couple").asInt());
        assertEquals(villagers.get(0), formed.get("playerId").asText());
        assertEquals(villagers.get(1), formed.get("partnerId").asText());
        assertEquals(villagers.get(0), backend.receive("COUPLE_FORMED").get("partnerId").asText());
        JsonNode joined = backend.receive("COUPLE_JOINED");
        assertEquals(cupid, joined.get("playerId").asText());
        assertEquals(2, joined.get("lovers").size());

        backend.sendCoupleMessage("g1", villagers.get(0), "I love you");
        JsonNode chat = backend.receive("COUPLE_MESSAGE");
        assertEquals(villagers.get(0), chat.get("playerId").asText());
        assertEquals(villagers.get(1), chat.get("recipientId").asText());
        assertEquals("I love you", chat.get("text").asText());
        backend.sendCoupleMessage("g1", cupid, "me too");
        JsonNode refused = backend.receive("EVENT_REJECTED");
        assertEquals("SEND_COUPLE_MESSAGE", refused.get("eventType").asText());
        assertEquals("player " + cupid + " is not a lover of a couple", refused.get("reason").asText());

        backend.killPlayer("g1", villagers.get(0));
        backend.receive("PLAYER_KILLED");
        backend.receive("CORPSE_APPEARED");
        JsonNode grief = backend.receive("PLAYER_KILLED");
        assertEquals(villagers.get(1), grief.get("playerId").asText());
        assertEquals("LOVE", grief.get("cause").asText());
        backend.receive("CORPSE_APPEARED");
        assertEquals(villagers.get(0), backend.receive("COUPLE_LEFT").get("playerId").asText());
        assertEquals(villagers.get(1), backend.receive("COUPLE_LEFT").get("playerId").asText());
        JsonNode left = backend.receive("COUPLE_LEFT");
        assertEquals(cupid, left.get("playerId").asText());
        assertEquals("VILLAGER", left.get("team").asText());

        backend.killPlayer("g1", hunter);
        backend.receive("PLAYER_KILLED");
        backend.receive("CORPSE_APPEARED");
        JsonNode available = backend.receive("DEATH_ABILITY_AVAILABLE");
        assertEquals(hunter, available.get("playerId").asText());
        assertEquals("SHOOT", available.get("ability").asText());

        backend.useAbility("g1", hunter, "SHOOT", werewolf);
        JsonNode shot = backend.receive("PLAYER_KILLED");
        assertEquals(werewolf, shot.get("playerId").asText());
        assertEquals(hunter, shot.get("killerId").asText());
        assertEquals("HUNTER", shot.get("cause").asText());
        backend.receive("CORPSE_APPEARED");
        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("VILLAGER", ended.get("winningTeam").asText());
        List<String> winners = new ArrayList<>();
        ended.get("winners").forEach(winner -> winners.add(winner.asText()));
        assertEquals(PLAYERS.stream().filter(player -> !player.equals(werewolf)).toList(), winners,
                "every member of the broken couple is back in the village, dead or alive");
        assertFalse(shot.get("infected").asBoolean());
    }

    @Test
    void kiraGuessesARoleThatKillsAtDawn() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, Map.of("kira", 1, "seer", 1, "villager", 1, "werewolf", 2));
        JsonNode created = backend.receive("GAME_CREATED");
        String kira = playersWithRole(created, "kira").getFirst();
        String seer = playersWithRole(created, "seer").getFirst();
        assertEquals("SOLO", created.get("teams").get(kira).asText());
        assertEquals(3, created.get("speeds").get(kira).asInt());
        scheduler.awaitScheduled(1);
        scheduler.fire();
        backend.receiveFirstNight();

        backend.useAbility("g1", kira, "GUESS", seer, null, null);
        assertEquals("GUESS needs a role", backend.receive("EVENT_REJECTED").get("reason").asText());
        backend.useAbility("g1", kira, "GUESS", seer, null, "seer");
        JsonNode guessed = backend.receive("ROLE_GUESSED");
        assertEquals(kira, guessed.get("playerId").asText());
        assertEquals(seer, guessed.get("target").asText());
        assertEquals("seer", guessed.get("role").asText());

        scheduler.fire();
        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertEquals(seer, killed.get("playerId").asText());
        assertEquals(kira, killed.get("killerId").asText());
        assertEquals("KIRA", killed.get("cause").asText());
        backend.receive("CORPSE_APPEARED");
        assertEquals("DAY", backend.receive("PHASE_CHANGED").get("phase").asText());
    }
}
