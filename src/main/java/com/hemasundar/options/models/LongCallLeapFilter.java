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
 * Filter for Long Call LEAP strategy with leg-specific conditions, relaxation order, and sort priority.
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LongCallLeapFilter extends OptionsStrategyFilter {

    @JsonAlias("longLeg")
    private LegFilter longCall;

    /**
     * Controls the order in which expression filters are relaxed when fewer than {@code topTradesCount}
     * trades pass strict filtering (e.g. {@code ["BREAKEVEN_CAGR", "OPTION_PRICE_PCT", "COST_SAVINGS_PCT"]}).
     */
    private List<String> relaxationPriority;

    /**
     * Controls the order in which candidate trades are ranked
     * (e.g. {@code ["daysToExpiration", "costSavingsPercent", "optionPricePercent", "breakevenCAGR"]}).
     */
    private List<String> sortPriority;

    @Override
    public void initLegs(BiConsumer<LegFilter, String> legInitializer) {
        legInitializer.accept(longCall, "longCall");
    }

    @Override
    public LegFilter getOrCreateLegByPrefix(String cleanPrefix) {
        if ("LONGLEG".equals(cleanPrefix) || "CALLLONG".equals(cleanPrefix)) {
            if (longCall == null) {
                longCall = new LegFilter();
            }
            return longCall;
        }
        return null;
    }
}
