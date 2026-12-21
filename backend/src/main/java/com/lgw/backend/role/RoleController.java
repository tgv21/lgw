package com.lgw.backend.role;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Roles of the games, served from the backend's copy.
 *
 * <ul>
 *   <li>{@code GET /api/roles}: every role (name, base team, abilities with their usage limit)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/roles")
public class RoleController {

    private final RoleService roles;

    public RoleController(RoleService roles) {
        this.roles = roles;
    }

    @GetMapping
    public List<GameRole> list() {
        return roles.listRoles();
    }
}
