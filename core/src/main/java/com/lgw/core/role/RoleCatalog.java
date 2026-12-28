package com.lgw.core.role;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Every role known by the core, by name. Immutable, thread-safe.
 */
public final class RoleCatalog {

    private final Map<String, Role> roles;

    private RoleCatalog(Map<String, Role> roles) {
        this.roles = roles;
    }

    /**
     * @throws IllegalArgumentException if two roles share a name
     */
    public static RoleCatalog of(List<Role> definitions) {
        Map<String, Role> roles = new TreeMap<>();
        for (Role role : definitions) {
            if (roles.putIfAbsent(role.name(), role) != null) {
                throw new IllegalArgumentException("duplicate role name: " + role.name());
            }
        }
        return new RoleCatalog(Collections.unmodifiableMap(roles));
    }

    /**
     * @return the roles shipped with the core
     */
    public static RoleCatalog standard() {
        return of(StandardRoles.ALL);
    }

    public Optional<Role> find(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(roles.get(name));
    }

    /**
     * @return every role, sorted by name
     */
    public Collection<Role> all() {
        return roles.values();
    }

    public int size() {
        return roles.size();
    }
}
