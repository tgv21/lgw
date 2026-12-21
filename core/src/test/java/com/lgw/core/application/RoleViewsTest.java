package com.lgw.core.application;

import com.lgw.core.domain.Team;
import com.lgw.core.protocol.RoleListMessage;
import com.lgw.core.protocol.RoleListMessage.AbilitySummary;
import com.lgw.core.protocol.RoleListMessage.RoleSummary;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;
import com.lgw.core.role.RoleCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleViewsTest {

    @Test
    void describesEveryRoleWithItsBaseTeamAndAbilities() {
        RoleListMessage list = RoleViews.list(RoleCatalog.standard());

        AbilitySummary vote = new AbilitySummary("VOTE", Ability.VOTE.description(), "unlimited");
        assertEquals(new RoleListMessage(List.of(
                new RoleSummary("idiot", "VILLAGER", List.of()),
                new RoleSummary("villager", "VILLAGER", List.of(vote)),
                new RoleSummary("werewolf", "WEREWOLF",
                        List.of(new AbilitySummary("NIGHT_KILL", Ability.NIGHT_KILL.description(),
                                "1 per phase"), vote)))), list);
    }

    @Test
    void describesTheUsageLimitOfEachAbility() {
        RoleCatalog catalog = RoleCatalog.of(List.of(new Role("hunter", Team.VILLAGER,
                List.of(AbilityGrant.unlimited(Ability.NIGHT_KILL)))));

        assertEquals("unlimited", RoleViews.list(catalog).roles().getFirst().abilities().getFirst().limit());
    }

    @Test
    void followsTheOrderOfTheCatalog() {
        RoleCatalog catalog = RoleCatalog.of(List.of(
                new Role("zealot", Team.WEREWOLF, List.of()), new Role("baker", Team.VILLAGER, List.of())));

        assertEquals(List.of("baker", "zealot"), RoleViews.list(catalog).roles().stream().map(RoleSummary::name).toList());
    }

    @Test
    void describesAnEmptyCatalog() {
        assertEquals(new RoleListMessage(List.of()), RoleViews.list(RoleCatalog.of(List.of())));
    }
}
