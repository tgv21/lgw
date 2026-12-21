package com.lgw.core.application;

import com.lgw.core.protocol.RoleListMessage;
import com.lgw.core.role.RoleCatalog;

/**
 * Converts roles to their protocol form.
 */
public final class RoleViews {

    private RoleViews() {
    }

    public static RoleListMessage list(RoleCatalog catalog) {
        return new RoleListMessage(catalog.all().stream()
                .map(role -> new RoleListMessage.RoleSummary(role.name(), role.baseTeam().name(),
                        role.abilities().stream()
                                .map(grant -> new RoleListMessage.AbilitySummary(grant.ability().name(),
                                        grant.ability().description(), grant.limit().description()))
                                .toList()))
                .toList());
    }
}
