package com.hemasundar.technical;

import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Enum defining available technical screener types with their display names.
 * Used for consistent screener naming across the application.
 */
@Getter
@RequiredArgsConstructor
public enum ScreenerType {

    /** RSI and Bollinger Band bullish crossover screener. */
    RSI_BB_BULLISH_CROSSOVER("RSI BB Bullish Crossover"),
    /** RSI and Bollinger Band bearish crossover screener. */
    RSI_BB_BEARISH_CROSSOVER("RSI BB Bearish Crossover"),
    /** RSI oversold screener. */
    RSI_OVERSOLD("RSI Oversold"),
    /** Price at or below the lower Bollinger Band screener. */
    BB_LOWER("Bollinger Band Lower"),
    /** Price below the 200-day SMA screener. */
    BELOW_200_DAY_SMA("Below 200 Day SMA"),
    /** Recent price drop screener. */
    PRICE_DROP("Price Drop"),
    /** Drop from the 52-week high screener. */
    HIGH_52W_DROP("52-Week High Drop"),
    /** Average True Range screener. */
    ATR("Average True Range"),
    /** Volatility screener. */
    VOLATILITY("Volatility");

    private final String displayName;

    /**
     * Jackson deserializer - allows parsing from enum name (e.g.,
     * "RSI_BB_BULLISH_CROSSOVER").
     */
    @JsonCreator
    public static ScreenerType fromString(String value) {
        return ScreenerType.valueOf(value);
    }

    @Override
    public String toString() {
        return displayName;
    }
}
