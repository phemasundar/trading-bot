package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.MathExpressionEvaluator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable filter for any single option leg.
 * All fields are optional - null values mean no restriction.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LegFilter {
    private Double minDelta;
    private Double maxDelta;
    private Double minPremium;
    private Double maxPremium;
    private Integer minOpenInterest;
    private Integer minVolume;
    private Double minVolatility;
    private Double maxVolatility;

    /**
     * Canonical YAML leg property name (e.g. "shortLeg", "longLeg", "putShortLeg", "callShortLeg", "longCall", etc.)
     */
    private String legName;

    /**
     * Checks if any legacy fields (min/max delta, premium, volume, OI, volatility) are configured.
     */
    public boolean hasLegacyFilters() {
        return minDelta != null || maxDelta != null || minPremium != null || maxPremium != null
                || minOpenInterest != null || minVolume != null || minVolatility != null || maxVolatility != null;
    }

    /**
     * Mathematical expression conditions for this leg.
     */
    private List<String> conditions;

    @JsonIgnore
    @Builder.Default
    private List<MathExpression> filterExpressions = new ArrayList<>();

    /**
     * Returns true if delta passes the minDelta filter.
     * If minDelta is null, returns true (no restriction).
     */
    public boolean passesMinDelta(double absDelta) {
        return minDelta == null || absDelta >= minDelta;
    }

    /**
     * Returns true if delta passes the maxDelta filter.
     * If maxDelta is null, returns true (no restriction).
     */
    public boolean passesMaxDelta(double absDelta) {
        return maxDelta == null || absDelta <= maxDelta;
    }

    /**
     * Returns true if delta passes both min and max delta filters.
     */
    public boolean passesDeltaFilter(double absDelta) {
        return passesMinDelta(absDelta) && passesMaxDelta(absDelta);
    }

    /** Returns {@code true} if the leg passes configured min/max delta bounds. */
    public boolean passesDelta(OptionChainResponse.OptionData leg) {
        if (leg == null) return false;
        if (minDelta != null && leg.getAbsDelta() < minDelta) return false;
        if (maxDelta != null && leg.getAbsDelta() > maxDelta) return false;
        return true;
    }

    /** Returns {@code true} if the leg mark price passes configured min/max premium bounds. */
    public boolean passesPremium(OptionChainResponse.OptionData leg) {
        if (leg == null) return false;
        if (minPremium != null && leg.getMark() < minPremium) return false;
        if (maxPremium != null && leg.getMark() > maxPremium) return false;
        return true;
    }

    /** Returns {@code true} if the leg meets the configured minimum daily volume. */
    public boolean passesVolume(OptionChainResponse.OptionData leg) {
        if (leg == null) return false;
        if (minVolume != null && leg.getTotalVolume() < minVolume) return false;
        return true;
    }

    /** Returns {@code true} if the leg meets the configured minimum open interest. */
    public boolean passesOpenInterest(OptionChainResponse.OptionData leg) {
        if (leg == null) return false;
        if (minOpenInterest != null && leg.getOpenInterest() < minOpenInterest) return false;
        return true;
    }

    /** Returns {@code true} if the leg implied volatility passes configured min/max bounds. */
    public boolean passesVolatility(OptionChainResponse.OptionData leg) {
        if (leg == null) return false;
        if (minVolatility != null && leg.getVolatility() < minVolatility) return false;
        if (maxVolatility != null && leg.getVolatility() > maxVolatility) return false;
        return true;
    }

    /**
     * Comprehensive filter check - validates ALL fields and math expressions in this filter.
     * Returns true if the option leg passes all defined filter criteria.
     *
     * @param leg The option leg to validate
     * @return true if leg passes all filters (or if all filters are null/empty)
     */
    public boolean passes(OptionChainResponse.OptionData leg) {
        return passesExpressions(leg) &&
               passesDelta(leg) &&
               passesPremium(leg) &&
               passesVolume(leg) &&
               passesOpenInterest(leg) &&
               passesVolatility(leg);
    }

    /**
     * Evaluates configured math expression conditions against this leg.
     *
     * @param leg The option leg to validate
     * @return true if leg passes all expressions (or if no expressions are configured)
     */
    public boolean passesExpressions(OptionChainResponse.OptionData leg) {
        if (leg == null) {
            return false;
        }
        if (CollectionUtils.isEmpty(filterExpressions)) {
            return true;
        }
        return MathExpressionEvaluator.evaluateAll(
                filterExpressions,
                var -> OptionFilterValueResolver.resolveLegValue(leg, var));
    }

    // ========== NULL-SAFE STATIC HELPERS ==========

    public static boolean passesDelta(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passesDelta(leg);
    }

    public static boolean passesPremium(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passesPremium(leg);
    }

    public static boolean passesVolume(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passesVolume(leg);
    }

    public static boolean passesOpenInterest(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passesOpenInterest(leg);
    }

    public static boolean passesVolatility(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passesVolatility(leg);
    }

    /**
     * Comprehensive null-safe filter - checks ALL filter fields.
     * Returns true if filter is null (no restriction) or leg passes all criteria.
     *
     * @param filter The LegFilter to apply (can be null)
     * @param leg    The option leg to validate
     * @return true if passes all filters or filter is null
     */
    public static boolean passes(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passes(leg);
    }
}
