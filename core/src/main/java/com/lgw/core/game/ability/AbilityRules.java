package com.lgw.core.game.ability;

import com.lgw.core.role.Ability;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The rule of every ability. Rules are stateless (the state lives in the game), so one instance of
 * each is shared by every game. Adding an ability without a rule does not compile.
 */
public final class AbilityRules {

    private static final Map<Ability, AbilityRule> RULES = new EnumMap<>(Ability.class);

    static {
        for (Ability ability : Ability.values()) {
            AbilityRule rule = switch (ability) {
                case MARK -> new MarkAbility();
                case VOTE -> new VoteAbility();
                case SEE -> new SeeAbility();
                case PROTECT -> new ProtectAbility();
                case ASSASSINATE -> new AssassinateAbility();
                case RESURRECT -> new ResurrectAbility();
                case SPOT_LONERS -> new SpotLonersAbility();
                case COUNT_PLAYERS -> new CountPlayersAbility();
                case NIGHT_SPEED -> new NightSpeedAbility();
                case GOSSIP -> new GossipAbility();
                case VILLAGE_IDIOT -> new VillageIdiotAbility();
                case SHOOT -> new ShootAbility();
                case PAIR -> new PairAbility();
                case GUESS -> new GuessAbility();
                case INFECT -> new InfectAbility();
                case DEVOUR -> new DevourAbility();
                case TELEPORT -> new TeleportAbility();
                case SENSE_MARKS -> new SenseMarksAbility();
                case GROWL -> new GrowlAbility();
            };
            if (rule.ability() != ability || (rule instanceof PassiveAbility) != ability.passive()) {
                throw new IllegalStateException("wrong rule for ability " + ability);
            }
            RULES.put(ability, rule);
        }
    }

    private AbilityRules() {
    }

    public static AbilityRule of(Ability ability) {
        return RULES.get(Objects.requireNonNull(ability, "ability"));
    }

    /**
     * @return the rule of an active ability, empty for a passive one
     */
    public static Optional<ActiveAbility> active(Ability ability) {
        return of(ability) instanceof ActiveAbility active ? Optional.of(active) : Optional.empty();
    }

    /**
     * @return the rule of a passive ability, empty for an active one
     */
    public static Optional<PassiveAbility> passive(Ability ability) {
        return of(ability) instanceof PassiveAbility passive ? Optional.of(passive) : Optional.empty();
    }
}
