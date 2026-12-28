package com.lgw.core.role;

import java.util.List;

/**
 * What a player <em>is</em>: a named set of abilities that always go together. A role may grant a package,
 * and a player may gain one during the game (e.g. infected).
 *
 * <p>Being something and playing for a team are two different questions: a player <em>is</em> a werewolf when
 * they hold {@link #WEREWOLF}, whatever their team. The white werewolf (solo), a werewolf in a couple and an
 * infected player all are werewolves; only the {@linkplain com.lgw.core.domain.Team team} says who wins with whom.
 */
public enum AbilityPackage {

    /** Is a werewolf: marks players with the pack, and moves one more time during the night. */
    WEREWOLF(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED));

    private final List<AbilityGrant> abilities;

    AbilityPackage(AbilityGrant... abilities) {
        this.abilities = List.of(abilities);
    }

    /**
     * @return the abilities of the package, each with its usage limit
     */
    public List<AbilityGrant> abilities() {
        return abilities;
    }
}
