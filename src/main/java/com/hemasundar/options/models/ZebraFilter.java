package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.function.BiConsumer;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * Filter for Bullish ZEBRA strategy.
 * Extends OptionsStrategyFilter with leg-specific filters.
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ZebraFilter extends OptionsStrategyFilter {
    @JsonAlias("shortLeg")
    private LegFilter shortCall; // The option being sold (usually ~0.5 Delta)
    @JsonAlias("longLeg")
    private LegFilter longCall; // The options being bought (usually 2 at ~0.7 Delta)

    @Override
    public void initLegs(BiConsumer<LegFilter, String> legInitializer) {
        legInitializer.accept(shortCall, "shortCall");
        legInitializer.accept(longCall, "longCall");
    }

    @Override
    public LegFilter getOrCreateLegByPrefix(String cleanPrefix) {
        if ("SHORTLEG".equals(cleanPrefix) || "CALLSHORT".equals(cleanPrefix)) {
            if (shortCall == null) shortCall = new LegFilter();
            return shortCall;
        }
        if ("LONGLEG".equals(cleanPrefix) || "CALLLONG".equals(cleanPrefix)) {
            if (longCall == null) longCall = new LegFilter();
            return longCall;
        }
        return null;
    }
}
