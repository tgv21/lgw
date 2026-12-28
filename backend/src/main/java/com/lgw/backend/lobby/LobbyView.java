package com.lgw.backend.lobby;

import com.lgw.backend.live.VoicePresence;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * State of a lobby, as returned by the REST API.
 *
 * @param id                   lobby id
 * @param status               waiting for players, starting, or started
 * @param hostId               id of the member who chooses the settings and starts the game
 * @param map                  name of the map set to play on
 * @param roles                number of players per role ({@code villager}, {@code werewolf}); the default
 *                             composition unless {@code customRoles}
 * @param customRoles          {@code true} if the host chose the roles, {@code false} if they follow the number
 *                             of players
 * @param phaseDurationSeconds duration of a day and of a night in the game
 * @param moveCooldownSeconds  minimum time between two moves of a player in the game
 * @param compositionVisible   whether the players see the roles still in play during the game
 * @param members             players in the lobby, in order of arrival
 * @param problems             what prevents the game from starting (wrong number of players for the map…);
 *                             empty when the host can start it
 * @param gameId               the game, once started
 * @param createdAt            creation time
 * @param inVoice              ids of the members in the voice channels of the game; {@code null} if unknown (no
 *                             voice), and in the list of the lobbies
 * @param teamsVisible         whether the players see how many of them each team has, even if the composition is hidden
 * @param teams                number of players per team, by the team of the roles; {@code null} unless
 *                             {@code teamsVisible}
 * @param randomRoles          whether the roles are drawn when the game starts, from {@code teams}: {@code roles} is
 *                             then {@code null} for everybody, the host included
 * @param balancedRoles        whether a balanced composition is drawn when the game starts: {@code roles} and
 *                             {@code teams} are then {@code null} for everybody, the host included
 * @param randomCouple         whether two players drawn at random are lovers from the start of the game
 * @param chattySeer           whether the seers of the game, if any, will be chatty seers
 */
public record LobbyView(
        String id,
        LobbyStatus status,
        String hostId,
        String map,
        Map<String, Integer> roles,
        boolean customRoles,
        int phaseDurationSeconds,
        int moveCooldownSeconds,
        boolean compositionVisible,
        List<Member> members,
        List<String> problems,
        String gameId,
        Instant createdAt,
        List<String> inVoice,
        boolean teamsVisible,
        Map<String, Integer> teams,
        boolean randomRoles,
        boolean balancedRoles,
        boolean randomCouple,
        boolean chattySeer) {

    /** A lobby whose members in voice are unknown, and whose teams are not shown. */
    public LobbyView(String id, LobbyStatus status, String hostId, String map, Map<String, Integer> roles,
                     boolean customRoles, int phaseDurationSeconds, int moveCooldownSeconds,
                     boolean compositionVisible, List<Member> members, List<String> problems, String gameId, Instant createdAt) {
        this(id, status, hostId, map, roles, customRoles, phaseDurationSeconds, moveCooldownSeconds,
                compositionVisible, members, problems, gameId, createdAt, null, false, null, false, false, false, false);
    }

    LobbyView withVoice(VoicePresence voice) {
        return new LobbyView(id, status, hostId, map, roles, customRoles, phaseDurationSeconds, moveCooldownSeconds,
                compositionVisible, members, problems, gameId, createdAt, voice.among(members.stream().map(Member::id).toList()),
                teamsVisible, teams, randomRoles, balancedRoles, randomCouple, chattySeer);
    }

    /**
     * The lobby as a player sees it: when the composition is hidden, only the host sees the roles ({@code roles}
     * is {@code null} for the others, members or not); {@code teams} still tells the size of the teams, if the host
     * chose to show it.
     *
     * @param viewerId id of the player looking at the lobby
     */
    public LobbyView visibleTo(String viewerId) {
        if (compositionVisible || hostId.equals(viewerId) || roles == null) {
            return this;
        }
        return new LobbyView(id, status, hostId, map, null, customRoles, phaseDurationSeconds, moveCooldownSeconds,
                compositionVisible, members, problems, gameId, createdAt, inVoice, teamsVisible, teams, randomRoles,
                balancedRoles, randomCouple, chattySeer);
    }

    /**
     * @param id        Discord id
     * @param name      Discord display name
     * @param avatarUrl Discord avatar, or {@code null}
     */
    public record Member(String id, String name, String avatarUrl) {
    }
}
