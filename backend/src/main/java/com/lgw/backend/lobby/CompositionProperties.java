package com.lgw.backend.lobby;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How the balanced compositions are drawn (see {@link BalancedDraw}): {@code composition.yml}.
 *
 * <p>All but {@code playersPerSolo} may be decimal; {@link BigDecimal}, so that their sums are exact.
 *
 * @param weights            weight per role: above 0 if it helps the village, below 0 if it helps the werewolves, about 0
 *                           if it is against both (solo); a role without a weight is never drawn
 * @param tolerance          how far from 0 the sum of the weights may be
 * @param playersPerWerewolf at most one werewolf per this many players (always at least one)
 * @param soloChance         chance of each player to have a solo role, from 0 to 1
 * @param playersPerSolo     at most one solo player per this many players
 */
@Validated
@ConfigurationProperties(prefix = "lgw.composition")
public record CompositionProperties(
        @DefaultValue Map<String, @NotNull BigDecimal> weights,
        @DefaultValue("1") @NotNull @DecimalMin("0") BigDecimal tolerance,
        @DefaultValue("2.6") @NotNull @DecimalMin("2") BigDecimal playersPerWerewolf,
        @DefaultValue("0.1") @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal soloChance,
        @DefaultValue("4") @Min(2) int playersPerSolo) {

    public CompositionProperties {
        weights = weights == null ? Map.of() : Map.copyOf(weights);
    }
}
