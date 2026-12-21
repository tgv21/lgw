package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code ROLE_LIST}: every role known by the core, sorted by name.
 *
 * @param roles the roles
 */
public record RoleListMessage(List<RoleSummary> roles) implements OutgoingMessage {

    /**
     * @param name      name to use in the {@code roles} of {@code CREATE_GAME}
     * @param baseTeam  team of the player at the start of the game
     * @param abilities capabilities of the role
     */
    public record RoleSummary(String name, String baseTeam, List<AbilitySummary> abilities) {
    }

    /**
     * @param name        name to use in {@code USE_ABILITY}
     * @param description what the ability does
     * @param limit       how often the role may use it (e.g. {@code 1 per phase}, {@code unlimited})
     */
    public record AbilitySummary(String name, String description, String limit) {
    }
}
