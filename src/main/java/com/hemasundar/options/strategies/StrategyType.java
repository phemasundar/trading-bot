package com.hemasundar.options.strategies;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.hemasundar.options.models.BrokenWingButterflyFilter;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.IronCondorFilter;
import com.hemasundar.options.models.LongCallLeapFilter;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.ShortStrangleFilter;
import com.hemasundar.options.models.ZebraFilter;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Enum defining available trading strategy types with their display names and filter factories.
 */
@Getter
@RequiredArgsConstructor
public enum StrategyType {

    // Credit Spread Strategies
    /** Bull put vertical spread (short put + lower long put). */
    PUT_CREDIT_SPREAD("Put Credit Spread", CreditSpreadFilter::new),
    /** Bear call vertical spread (short call + higher long call). */
    CALL_CREDIT_SPREAD("Call Credit Spread", CreditSpreadFilter::new),

    // Delta-Neutral & Spread Strategies
    /** Combined put and call credit spreads around the current price. */
    IRON_CONDOR("Iron Condor", IronCondorFilter::new),
    /** Long-dated deep ITM call used as a stock substitute. */
    LONG_CALL_LEAP("Long Call LEAP", LongCallLeapFilter::new),
    /** Call butterfly with asymmetric wings, structured for a bullish bias and low/no debit. */
    BULLISH_BROKEN_WING_BUTTERFLY("Bullish Broken Wing Butterfly", BrokenWingButterflyFilter::new),
    /** Zero Extrinsic Back Ratio: ITM long calls financed by short calls for stock-like exposure. */
    BULLISH_ZEBRA("Bullish ZEBRA", ZebraFilter::new),

    // Short (Naked) Strategies
    /** Naked cash-secured short put. */
    SHORT_PUT("Short Put", CreditSpreadFilter::new),
    SHORT_STRANGLE("Short Strangle", ShortStrangleFilter::new);

    private final String displayName;
    private final Supplier<? extends OptionsStrategyFilter> filterFactory;

    /**
     * Instantiates the concrete {@link OptionsStrategyFilter} subclass for this strategy type.
     */
    public OptionsStrategyFilter createFilter() {
        return filterFactory.get();
    }

    /**
     * Jackson deserializer - allows parsing from enum name (e.g.,
     * "PUT_CREDIT_SPREAD").
     */
    @JsonCreator
    public static StrategyType fromString(String value) {
        return StrategyType.valueOf(value);
    }

    @Override
    public String toString() {
        return displayName;
    }
}
