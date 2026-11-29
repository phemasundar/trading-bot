package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.function.BiConsumer;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * Filter for Long Call LEAP strategy.
 * Extends OptionsStrategyFilter with leg-specific filter for the long call.
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LongCallLeapFilter extends OptionsStrategyFilter {
    @JsonAlias("longLeg")
    private LegFilter longCall; // The long call option (optional)

    /**
     * Minimum cost savings percentage required for the option route compared to
     * buying stock.
     * Example: If set to 10.0, the option must be at least 10% cheaper than buying
     * stock.
     */
    private Double minCostSavingsPercent;


    /**
     * Controls the order in which filters are relaxed when fewer than N trades are
     * found.
     * List field names in order of relaxation (first = relax first, last = relax
     * last).
     * 
     * Valid values: "maxCAGRForBreakEven", "maxOptionPricePercent",
     * "minCostSavingsPercent"
     * 
     * Example: ["maxCAGRForBreakEven", "maxOptionPricePercent",
     * "minCostSavingsPercent"]
     * 
     * If null or not set, defaults to the order above.
     * Filters NOT in this list are considered hard filters and never relaxed.
     */
    private List<String> relaxationPriority;

    /**
     * Controls the order in which trades are sorted (most important first).
     * List field names in priority order.
     * 
     * Valid values: "daysToExpiration", "costSavingsPercent", "optionPricePercent",
     * "breakevenCAGR"
     * 
     * Example: ["daysToExpiration", "costSavingsPercent", "optionPricePercent",
     * "breakevenCAGR"]
     * 
     * If null or not set, defaults to the order above.
     */
    private List<String> sortPriority;

    @Override
    public void initLegs(BiConsumer<LegFilter, String> legInitializer) {
        legInitializer.accept(longCall, "longCall");
    }

    @Override
    public LegFilter getOrCreateLegByPrefix(String cleanPrefix) {
        if ("LONGLEG".equals(cleanPrefix) || "CALLLONG".equals(cleanPrefix)) {
            if (longCall == null) longCall = new LegFilter();
            return longCall;
        }
        return null;
    }
}
