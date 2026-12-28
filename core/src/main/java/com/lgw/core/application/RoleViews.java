package com.lgw.core.application;

import com.lgw.core.protocol.RoleListMessage;
import com.lgw.core.role.RoleCatalog;

/**
 * Converts roles to their protocol form.
 */
public final class RoleViews {

    /** Limit shown for a passive ability, which is never used. */
    static final String PASSIVE_LIMIT = "passive";

    private RoleViews() {
    }

    public static RoleListMessage list(RoleCatalog catalog) {
        return new RoleListMessage(catalog.all().stream()
                .map(role -> new RoleListMessage.RoleSummary(role.name(), role.baseTeam().name(),
                        role.defaultSpeed(),
                        role.abilities().stream()
                                .map(grant -> new RoleListMessage.AbilitySummary(grant.ability().name(),
                                        grant.ability().description(),
                                        grant.ability().passive() ? PASSIVE_LIMIT : grant.limit().description(),
                                        grant.ability().passive()))
                                .toList()))
                .toList());
    }
}
