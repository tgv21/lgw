package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.ability.AbilityRules;
import com.lgw.core.game.ability.ActiveAbility;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.map.MapState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Deaths and what follows them: the corpse, the abilities usable once dead, the grief of a lover, the end of a
 * couple, and the return to life. Owns the corpses and the times of death; shares the rest of the state with
 * its game, and is confined to the same thread.
 */
final class DeathResolver {

    private final Map<PlayerId, Player> players;
    private final MapState mapState;
    private final DayVote dayVote;
    private final NightState night;
    /** Corpses lying on the map, in order of death. */
    private final Map<PlayerId, Corpse> corpses = new LinkedHashMap<>();
    /** When each dead player died. */
    private final Map<PlayerId, GameTime> deathTimes = new HashMap<>();

    /**
     * @param players  the players of the game
     * @param mapState the dead leave it, the revived come back on it
     * @param dayVote  forgets the dead
     * @param night    forgets the dead
     */
    DeathResolver(Map<PlayerId, Player> players, MapState mapState, DayVote dayVote, NightState night) {
        this.players = Objects.requireNonNull(players, "players");
        this.mapState = Objects.requireNonNull(mapState, "mapState");
        this.dayVote = Objects.requireNonNull(dayVote, "dayVote");
        this.night = Objects.requireNonNull(night, "night");
    }

    /**
     * Kills a player: they leave the map, their ballot, marks, protection, scheduled death and infection
     * (and those against them) are dropped, so that nothing of it counts again if they come back to life,
     * and they leave a corpse on their place if the cause leaves one. They are told about the abilities
     * they may still use once dead. If they were a lover, their couple breaks: the other lover dies too
     * and every member, dead or alive, goes back to their own team.
     *
     * @param killer {@code null} if no player in particular killed them
     * @param now    the current moment of the game
     */
    List<GameUpdate> die(Player victim, PlayerId killer, DeathCause cause, GameTime now) {
        Optional<String> place = mapState.positionOf(victim.id());
        victim.kill();
        mapState.remove(victim.id());
        dayVote.forget(victim.id());
        night.forget(victim.id());
        deathTimes.put(victim.id(), now);
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.PlayerKilled(victim.id(), killer, cause, victim.isInfected()));
        if (cause.leavesCorpse() && place.isPresent()) {
            corpses.put(victim.id(), new Corpse(victim.id(), place.get(), now));
            updates.add(new GameUpdate.CorpseAppeared(victim.id(), place.get()));
        }
        updates.addAll(deathAbilities(victim, now));
        victim.couple()
                .filter(couple -> !couple.isBroken() && couple.isLover(victim.id()))
                .ifPresent(couple -> updates.addAll(breakUp(couple, victim.id(), now)));
        return updates;
    }

    /**
     * @return the abilities usable when dead that the dead player holds (not revoked) and may still use
     */
    private static List<GameUpdate> deathAbilities(Player dead, GameTime now) {
        return dead.abilities().stream()
                .filter(grant -> dead.hasAbility(grant.ability()))
                .filter(grant -> AbilityRules.active(grant.ability())
                        .filter(ActiveAbility::usableWhenDead).isPresent())
                .filter(grant -> grant.limit().allows(dead.usesOf(grant.ability()), now))
                .<GameUpdate>map(grant -> new GameUpdate.DeathAbilityAvailable(dead.id(), grant.ability()))
                .toList();
    }

    /**
     * A lover died: the couple breaks, the other lover dies of grief, then every member, the lovers
     * included, dead or alive, goes back to their own team: none of them is in the couple any more (a
     * lover brought back to life later is not in it either).
     */
    private List<GameUpdate> breakUp(Couple couple, PlayerId deadLover, GameTime now) {
        List<PlayerId> members = couple.members();
        couple.breakUp();
        List<GameUpdate> updates = new ArrayList<>();
        Player partner = players.get(couple.partnerOf(deadLover));
        if (partner.isAlive()) {
            updates.addAll(die(partner, null, DeathCause.LOVE, now));
        }
        for (PlayerId memberId : members) {
            Player member = players.get(memberId);
            member.leaveCouple();
            updates.add(new GameUpdate.CoupleLeft(couple.number(), memberId, member.team()));
        }
        return updates;
    }

    /**
     * Brings a dead player back to life on the place of their corpse, which disappears.
     *
     * @throws IllegalArgumentException if the player has no corpse
     */
    GameUpdate revive(PlayerId reviver, PlayerId playerId) {
        Corpse corpse = corpses.get(playerId);
        if (corpse == null) {
            throw new IllegalArgumentException("player " + playerId + " has no corpse");
        }
        mapState.add(playerId, corpse.place());
        players.get(playerId).revive();
        corpses.remove(playerId);
        deathTimes.remove(playerId);
        return new GameUpdate.PlayerRevived(reviver, playerId, corpse.place());
    }

    /**
     * Removes the corpses that lay on the map for one day.
     */
    List<GameUpdate> removeExpiredCorpses(GameTime now) {
        List<GameUpdate> updates = new ArrayList<>();
        corpses.values().removeIf(corpse -> {
            if (!corpse.expiredAt(now)) {
                return false;
            }
            updates.add(new GameUpdate.CorpseRemoved(corpse.player(), corpse.place()));
            return true;
        });
        return updates;
    }

    /**
     * Takes a corpse away before its time.
     *
     * @throws IllegalArgumentException if the player has no corpse
     */
    GameUpdate removeCorpse(PlayerId playerId) {
        Corpse corpse = corpses.remove(playerId);
        if (corpse == null) {
            throw new IllegalArgumentException("player " + playerId + " has no corpse");
        }
        return new GameUpdate.CorpseRemoved(playerId, corpse.place());
    }

    /**
     * @return the corpses lying on the map, in order of death
     */
    List<Corpse> corpses() {
        return List.copyOf(corpses.values());
    }

    Optional<Corpse> corpseOf(PlayerId player) {
        return Optional.ofNullable(corpses.get(player));
    }

    /**
     * @return when a dead player died, empty for a living (or unknown) player
     */
    Optional<GameTime> deathTimeOf(PlayerId player) {
        return Optional.ofNullable(deathTimes.get(player));
    }
}
