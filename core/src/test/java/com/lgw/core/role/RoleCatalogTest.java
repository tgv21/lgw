package com.lgw.core.role;

import com.lgw.core.domain.Team;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoleCatalogTest {

    @Test
    void findsRolesByName() {
        RoleCatalog catalog = RoleCatalog.of(List.of(StandardRoles.VILLAGER));

        assertEquals(Optional.of(StandardRoles.VILLAGER), catalog.find("villager"));
        assertEquals(Optional.empty(), catalog.find("necromancer"));
        assertEquals(Optional.empty(), catalog.find(null));
        assertEquals(1, catalog.size());
    }

    @Test
    void listsRolesSortedByName() {
        Role seer = new Role("seer", Team.VILLAGER, 1, List.of());
        RoleCatalog catalog = RoleCatalog.of(List.of(StandardRoles.WEREWOLF, seer, StandardRoles.VILLAGER));

        assertEquals(List.of("seer", "villager", "werewolf"), catalog.all().stream().map(Role::name).toList());
    }

    @Test
    void rejectsDuplicateNames() {
        Role other = new Role("villager", Team.WEREWOLF, 1, List.of());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> RoleCatalog.of(List.of(StandardRoles.VILLAGER, other)));
        assertEquals("duplicate role name: villager", error.getMessage());
    }

    @Test
    void isImmutable() {
        RoleCatalog catalog = RoleCatalog.standard();

        assertThrows(UnsupportedOperationException.class, () -> catalog.all().clear());
    }

    @Test
    void theStandardCatalogHoldsTheStandardRoles() {
        RoleCatalog catalog = RoleCatalog.standard();

        assertEquals(List.of(StandardRoles.ASSASSIN, StandardRoles.BEAR_TAMER, StandardRoles.BODYGUARD,
                StandardRoles.CHATTY_SEER, StandardRoles.CUPID, StandardRoles.HUNTER, StandardRoles.IDIOT,
                StandardRoles.INFECT_FATHER, StandardRoles.KIRA, StandardRoles.LITTLE_GIRL, StandardRoles.SEER, StandardRoles.TRICKSTER_WEREWOLF, StandardRoles.VILLAGER,
                StandardRoles.WARWICK, StandardRoles.WEREWOLF, StandardRoles.WHITE_WEREWOLF, StandardRoles.WITCH),
                List.copyOf(catalog.all()));
    }
}
