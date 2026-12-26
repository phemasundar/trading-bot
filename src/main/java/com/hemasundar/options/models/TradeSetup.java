package com.hemasundar.options.models;

import com.hemasundar.options.expectedmove.ExpectedMoveResult;

import java.util.List;

/**
 * Common contract implemented by all strategy trade setup models, exposing uniform
 * risk/return metrics, leg breakdowns, breakeven levels, and Expected Move data.
 */
public interface TradeSetup {
    /** Returns net option credit in dollars (negative for net debit strategies). */
    double getNetCredit();

    /** Returns maximum possible loss in dollars per contract. */
    double getMaxLoss();

    /** Returns raw Return on Risk percentage. */
    double getReturnOnRisk();

    /** Returns primary breakeven price in dollars. */
    double getBreakEvenPrice();

    /** Returns percentage distance from current price to primary breakeven. */
    double getBreakEvenPercentage();

    /** Returns the primary option expiration date string ({@code YYYY-MM-DD}). */
    String getExpiryDate();

    /** Returns current underlying stock price. */
    double getCurrentPrice();

    /** Returns calendar days until primary option expiration. */
    int getDaysToExpiration();

    /** Returns ordered list of option legs comprising this trade. */
    List<TradeLeg> getLegs();

    /** Returns net extrinsic value in dollars (long legs minus short legs). */
    double getNetExtrinsicValue();

    /** Returns annualized net extrinsic value as a percentage of max loss capital. */
    default double getAnnualizedNetExtrinsicValueToCapitalPercentage() {
        if (getMaxLoss() <= 0 || getDaysToExpiration() <= 0)
            return 0;
        return (getNetExtrinsicValue() / getMaxLoss()) * (365.0 / getDaysToExpiration()) * 100;
    }

    /** Returns secondary/upper breakeven price in dollars, or {@code 0} if single-sided. */
    default double getUpperBreakEvenPrice() {
        return 0;
    }

    /** Returns percentage move to upper breakeven, or {@code 0} if single-sided. */
    default double getUpperBreakEvenPercentage() {
        return 0;
    }

    /**
     * Upper breakeven delta (delta of option nearest to upper breakeven price).
     */
    default double getUpperBreakEvenDelta() {
        return 0;
    }

    /**
     * Strategy-aware lower breakeven price in dollars, or {@code null} for upside-only strategies.
     */
    default Double getEffectiveLowerBreakEvenPrice() {
        return getBreakEvenPrice() > 0 ? getBreakEvenPrice() : null;
    }

    /**
     * Strategy-aware upper breakeven price in dollars, or {@code null} for downside-only strategies.
     */
    default Double getEffectiveUpperBreakEvenPrice() {
        return getUpperBreakEvenPrice() > 0 ? getUpperBreakEvenPrice() : null;
    }

    /**
     * Expected Move result computed for this trade's underlying and expiration date.
     */
    default ExpectedMoveResult getExpectedMove() {
        return null;
    }

    /**
     * Attaches the computed Expected Move result to this trade setup.
     */
    default void setExpectedMove(ExpectedMoveResult expectedMove) {
    }

    // Optional metric for strategies like LEAPs
    /** Annualized break-even growth required (%); {@code null} when the strategy does not compute it. */
    default Double getBreakevenCAGR() {
        return null;
    }

    /**
     * Return on risk annualized to a 365-day basis, in percent.
     *
     * @return annualized return on risk, or {@code null} if max loss or DTE is non-positive
     */
    default Double getReturnOnRiskCAGR() {
        if (getMaxLoss() <= 0 || getDaysToExpiration() <= 0) return null;
        double rawRoR = getReturnOnRisk() / 100.0;
        return (Math.pow(1.0 + rawRoR, 365.0 / getDaysToExpiration()) - 1.0) * 100.0;
    }

    /**
     * Strategy type name (e.g., "LONG_CALL_LEAP").
     */
    default String getStrategyType() {
        return null;
    }

    /**
     * Cost savings percentage comparing option route vs buying stock.
     */
    default Double getCostSavingsPercent() {
        return null;
    }
}
