package com.lgw.core.application;

import com.lgw.core.domain.Team;
import com.lgw.core.protocol.RoleListMessage;
import com.lgw.core.protocol.RoleListMessage.AbilitySummary;
import com.lgw.core.protocol.RoleListMessage.RoleSummary;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleViewsTest {

    @Test
    void describesEveryRoleWithItsBaseTeamDefaultSpeedAndAbilities() {
        RoleCatalog catalog = RoleCatalog.of(List.of(StandardRoles.IDIOT, StandardRoles.SEER, StandardRoles.WEREWOLF));

        RoleListMessage list = RoleViews.list(catalog);

        AbilitySummary vote = new AbilitySummary("VOTE", Ability.VOTE.description(), "unlimited", false);
        assertEquals(new RoleListMessage(List.of(
                new RoleSummary("idiot", "VILLAGER", 2, List.of(vote,
                        new AbilitySummary("VILLAGE_IDIOT", Ability.VILLAGE_IDIOT.description(), "passive", true))),
                new RoleSummary("seer", "VILLAGER", 2,
                        List.of(new AbilitySummary("SEE", Ability.SEE.description(), "1 per phase", false), vote)),
                new RoleSummary("werewolf", "WEREWOLF", 2,
                        List.of(new AbilitySummary("MARK", Ability.MARK.description(), "unlimited", false),
                                new AbilitySummary("NIGHT_SPEED", Ability.NIGHT_SPEED.description(), "passive",
                                        true), vote)))), list);
    }

    @Test
    void describesEveryStandardRole() {
        assertEquals(StandardRoles.ALL.size(), RoleViews.list(RoleCatalog.standard()).roles().size());
    }

    @Test
    void describesTheDefaultSpeedOfEachRole() {
        RoleCatalog catalog = RoleCatalog.of(List.of(new Role("snail", Team.VILLAGER, 0, List.of()),
                new Role("hare", Team.WEREWOLF, 5, List.of())));

        assertEquals(List.of(5, 0), RoleViews.list(catalog).roles().stream().map(RoleSummary::defaultSpeed).toList());
    }

    @Test
    void marksPassiveAbilitiesAsSuch() {
        RoleCatalog catalog = RoleCatalog.of(List.of(new Role("owl", Team.VILLAGER, 1,
                List.of(AbilityGrant.passive(Ability.NIGHT_SPEED), AbilityGrant.unlimited(Ability.VOTE)))));

        List<AbilitySummary> abilities = RoleViews.list(catalog).roles().getFirst().abilities();
        assertEquals(new AbilitySummary("NIGHT_SPEED", Ability.NIGHT_SPEED.description(), "passive", true),
                abilities.get(0));
        assertEquals(false, abilities.get(1).passive());
    }

    @Test
    void describesTheUsageLimitOfEachAbility() {
        RoleCatalog catalog = RoleCatalog.of(List.of(new Role("hunter", Team.VILLAGER, 1,
                List.of(AbilityGrant.unlimited(Ability.MARK)))));

        assertEquals("unlimited", RoleViews.list(catalog).roles().getFirst().abilities().getFirst().limit());
    }

    @Test
    void followsTheOrderOfTheCatalog() {
        RoleCatalog catalog = RoleCatalog.of(List.of(
                new Role("zealot", Team.WEREWOLF, 1, List.of()), new Role("baker", Team.VILLAGER, 1, List.of())));

        assertEquals(List.of("baker", "zealot"), RoleViews.list(catalog).roles().stream().map(RoleSummary::name).toList());
    }

    @Test
    void describesAnEmptyCatalog() {
        assertEquals(new RoleListMessage(List.of()), RoleViews.list(RoleCatalog.of(List.of())));
    }
}
