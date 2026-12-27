package com.hemasundar.technical;

/**
 * Bollinger Band condition identifier configured in YAML/UI and compiled into math expressions.
 */
public enum BollingerCondition {
    /**
     * Price is touching or below the lower Bollinger Band.
     */
    LOWER_BAND,

    /**
     * Price is touching or above the upper Bollinger Band.
     */
    UPPER_BAND
}
