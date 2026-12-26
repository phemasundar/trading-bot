package com.hemasundar.options.expectedmove;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Waterfall tiers used by {@link ExpectedMoveCalculator} to compute the 1-standard-deviation
 * Expected Move for an underlying symbol and expiration date.
 */
@Getter
@RequiredArgsConstructor
public enum ExpectedMoveTier {

    /** Lognormal model from saved implied volatility, used for expirations beyond 365 DTE. */
    LEAPS_LOGNORMAL("LEAPS"),
    /** Institutional symmetric blend of five strikes around the money for 1-365 DTE. */
    TIER_1_FIVE_STRIKE_BLEND("Tier 1"),
    /** 0.85 times the ATM straddle mid; primary for 0DTE and fallback for other regimes. */
    TIER_2_ATM_STRADDLE("Tier 2"),
    /** Annualized implied volatility linear model used when quotes are degraded. */
    TIER_3_IV_LINEAR("Tier 3"),
    /** Terminal state when every tier fails; the result is invalid. */
    CIRCUIT_BREAKER("Unavailable");

    private final String shortLabel;
}
