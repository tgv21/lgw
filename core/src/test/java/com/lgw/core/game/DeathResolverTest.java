package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.map.MapState;
import com.lgw.core.role.Ability;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeathResolverTest {

    private static final PlayerId V = PlayerId.of("v");
    private static final PlayerId W = PlayerId.of("w");
    private static final PlayerId HUNTER = PlayerId.of("hunter");
    private static final GameTime NIGHT_1 = new GameTime(1, Phase.NIGHT);

    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private final DayVote dayVote = new DayVote();
    private final NightState night = new NightState();
    private MapState map;
    private DeathResolver deaths;

    @BeforeEach
    void setUp() {
        players.put(V, new Player(V, StandardRoles.VILLAGER));
        players.put(W, new Player(W, StandardRoles.WEREWOLF));
        players.put(HUNTER, new Player(HUNTER, StandardRoles.HUNTER));
        map = new MapState(TestMaps.line().graph(), Map.of(V, "a", W, "a", HUNTER, "b"));
        deaths = new DeathResolver(players, map, dayVote, night);
    }

    private List<GameUpdate> die(PlayerId victim, DeathCause cause) {
        return deaths.die(players.get(victim), null, cause, NIGHT_1);
    }

    @Test
    void theDeadLeaveTheMapAndACorpse() {
        assertEquals(List.of(new GameUpdate.PlayerKilled(V, null, DeathCause.ADMIN, false),
                new GameUpdate.CorpseAppeared(V, "a")), die(V, DeathCause.ADMIN));

        assertFalse(players.get(V).isAlive());
        assertEquals(Optional.empty(), map.positionOf(V));
        assertEquals(List.of(new Corpse(V, "a", NIGHT_1)), deaths.corpses());
        assertEquals(Optional.of(new Corpse(V, "a", NIGHT_1)), deaths.corpseOf(V));
        assertEquals(Optional.of(NIGHT_1), deaths.deathTimeOf(V));
        assertEquals(Optional.empty(), deaths.deathTimeOf(W));
    }

    @Test
    void someCausesLeaveNoCorpse() {
        assertEquals(1, die(V, DeathCause.VOTE).size());

        assertEquals(List.of(), deaths.corpses());
        assertThrows(IllegalArgumentException.class, () -> deaths.revive(W, V));
    }

    @Test
    void theVoteAndTheNightForgetTheDead() {
        dayVote.cast(V, W);
        night.mark(W, V);

        die(V, DeathCause.ADMIN);

        assertEquals(Optional.empty(), dayVote.ballotOf(V));
        assertEquals(Map.of(), night.marksByTarget(player -> true, List.copyOf(players.keySet())));
    }

    @Test
    void aDeadHunterIsToldTheyMayShootUnlessTheyDid() {
        assertEquals(new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT),
                die(HUNTER, DeathCause.ADMIN).getLast());
        deaths.revive(W, HUNTER);
        players.get(HUNTER).recordUse(Ability.SHOOT, NIGHT_1);

        assertEquals(new GameUpdate.CorpseAppeared(HUNTER, "b"), die(HUNTER, DeathCause.ADMIN).getLast());
    }

    @Test
    void theOtherLoverDiesOfGriefThenEveryoneLeavesTheCouple() {
        Couple couple = new Couple(1, V, W);
        couple.join(HUNTER);
        players.values().forEach(member -> member.enterCouple(couple));

        assertEquals(List.of(new GameUpdate.PlayerKilled(V, null, DeathCause.ADMIN, false),
                new GameUpdate.CorpseAppeared(V, "a"), new GameUpdate.PlayerKilled(W, null, DeathCause.LOVE, false),
                new GameUpdate.CorpseAppeared(W, "a"), new GameUpdate.CoupleLeft(1, V, Team.VILLAGER),
                new GameUpdate.CoupleLeft(1, W, Team.WEREWOLF), new GameUpdate.CoupleLeft(1, HUNTER, Team.VILLAGER)),
                die(V, DeathCause.ADMIN));
        assertTrue(players.get(HUNTER).isAlive());
        assertEquals(Optional.empty(), players.get(HUNTER).couple());
    }

    @Test
    void theRevivedStandUpWhereTheirCorpseLay() {
        die(V, DeathCause.WEREWOLVES);

        assertEquals(new GameUpdate.PlayerRevived(HUNTER, V, "a"), deaths.revive(HUNTER, V));

        assertTrue(players.get(V).isAlive());
        assertEquals(Optional.of("a"), map.positionOf(V));
        assertEquals(List.of(), deaths.corpses());
        assertEquals(Optional.empty(), deaths.deathTimeOf(V));
    }

    @Test
    void aCorpseLiesForOneDay() {
        die(V, DeathCause.ADMIN);

        assertEquals(List.of(), deaths.removeExpiredCorpses(new GameTime(2, Phase.DAY)));
        assertEquals(List.of(new GameUpdate.CorpseRemoved(V, "a")),
                deaths.removeExpiredCorpses(new GameTime(2, Phase.NIGHT)));
        assertEquals(List.of(), deaths.corpses());
        assertEquals(Optional.of(NIGHT_1), deaths.deathTimeOf(V), "still dead");
    }
}
