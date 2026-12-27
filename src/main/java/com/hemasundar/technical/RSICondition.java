package com.hemasundar.technical;

/**
 * RSI condition identifier configured in YAML/UI and compiled into math expressions.
 */
public enum RSICondition {
    /**
     * RSI is below the oversold threshold (e.g., RSI &lt; 30).
     */
    OVERSOLD,

    /**
     * RSI is above the overbought threshold (e.g., RSI &gt; 70).
     */
    OVERBOUGHT,

    /**
     * Bullish Crossover: RSI was below oversold threshold and crossed above.
     */
    BULLISH_CROSSOVER,

    /**
     * Bearish Crossover: RSI was above overbought threshold and crossed below.
     */
    BEARISH_CROSSOVER,

    /**
     * Custom Range: RSI is between a specified min and max stored in {@link TechFilterConditions}.
     */
    CUSTOM_RANGE
}
