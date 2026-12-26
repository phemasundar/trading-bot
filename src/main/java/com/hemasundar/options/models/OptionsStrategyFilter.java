package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.RelationalOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Base filter class containing strategy metadata, scalar runtime parameters,
 * and unified mathematical expression conditions for option strategies.
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OptionsStrategyFilter {

    private String strategyType;
    /** Unique identifier for the strategy execution (e.g. Alias - TermType). */
    private String strategyId;
    private String securitiesFile;
    private String securities;
    /** Optional term classification ("Long Term", "Short Term", "Medium Term", or "Daily"). */
    private String termType;
    /** Static Greek exposure map ("delta", "gamma", "theta", "vega" -> polarity). */
    private Map<String, String> greeks;

    /** If > 0, selects the single nearest expiration to targetDTE. */
    private Integer targetDTE;

    /**
     * Mathematical expression conditions for filtering trades, expiries, volatility, and legs.
     * Example: {@code ["DTE >= 25", "DTE <= 50", "MAX_LOSS <= 1000", "RETURN_ON_RISK >= 12"]}.
     * <p>
     * For {@code IRON_CONDOR} strategies, configuring a {@code MAX_LOSS <= <limit>} condition is
     * strongly recommended to pre-prune the 4-leg combinatorial search space.
     */
    private List<String> conditions;

    @JsonIgnore
    @Builder.Default
    private List<MathExpression> filterExpressions = new ArrayList<>();

    @JsonIgnore
    @Builder.Default
    private List<MathExpression> earningsFilterExpressions = new ArrayList<>();

    private Map<String, Object> earningsFilters;

    private List<String> includeOnly;
    private List<String> excludeIf;

    /** Number of top trades to return per stock (if null, returns all matching trades). */
    private Integer topTradesCount;

    /** Optional ratio capping Broken Wing Butterfly debit relative to underlying price. */
    private Double priceVsMaxDebitRatio;

    /** Interest rates (percentage) used for Long Call LEAP cost-of-carry comparison. */
    private Double marginInterestRate;
    private Double savingsInterestRate;

    /** Human-readable summary of active technical filter conditions persisted into filterConfig. */
    private String technicalFilterSummary;

    /** Structured technical filter configuration persisted into filterConfig for UI restoration. */
    private Map<String, Object> technicalFilters;

    /**
     * Resolves the tightest constant upper bound on {@code MAX_LOSS} configured via
     * {@link #filterExpressions} (e.g., {@code MAX_LOSS <= 1000}).
     * <p>
     * Used by {@code IronCondorStrategy} to mathematically pre-prune single-wing put/call credit
     * spreads before evaluating the 4-leg Cartesian product.
     *
     * @return effective maximum loss limit in dollars, or {@code null} if unconstrained
     */
    @JsonIgnore
    public Double getEffectiveMaxLossLimit() {
        Double effective = null;
        if (filterExpressions != null) {
            for (MathExpression expr : filterExpressions) {
                if ("MAX_LOSS".equalsIgnoreCase(expr.getLeftVariable())
                        && (expr.getOperator() == RelationalOperator.LESS_THAN_OR_EQUAL
                                || expr.getOperator() == RelationalOperator.LESS_THAN
                                || expr.getOperator() == RelationalOperator.EQUAL)) {
                    Double bound = resolveConstantRightValue(expr);
                    if (bound != null) {
                        effective = (effective == null) ? bound : Math.min(effective, bound);
                    }
                }
            }
        }
        return effective;
    }

    /**
     * Resolves the highest constant lower bound on {@code RETURN_ON_RISK} configured via
     * {@link #filterExpressions} (e.g., {@code RETURN_ON_RISK >= 20}).
     *
     * @return effective minimum Return on Risk percentage, or {@code null} if unconstrained
     */
    @JsonIgnore
    public Double getEffectiveMinReturnOnRisk() {
        Double effective = null;
        if (filterExpressions != null) {
            for (MathExpression expr : filterExpressions) {
                String var = expr.getLeftVariable();
                if (("RETURN_ON_RISK".equalsIgnoreCase(var) || "ROR".equalsIgnoreCase(var))
                        && (expr.getOperator() == RelationalOperator.GREATER_THAN_OR_EQUAL
                                || expr.getOperator() == RelationalOperator.GREATER_THAN
                                || expr.getOperator() == RelationalOperator.EQUAL)) {
                    Double bound = resolveConstantRightValue(expr);
                    if (bound != null) {
                        effective = (effective == null) ? bound : Math.max(effective, bound);
                    }
                }
            }
        }
        return effective;
    }

    /**
     * Evaluates the right side of an expression as {@code number * scale + offset}.
     *
     * @return the constant value, or {@code null} if the right side is blank or not numeric (a variable)
     */
    private Double resolveConstantRightValue(MathExpression expr) {
        if (StringUtils.isBlank(expr.getRightVariable())) {
            return null;
        }
        try {
            double base = Double.parseDouble(expr.getRightVariable().trim());
            double scale = expr.getRightScale() != null ? expr.getRightScale() : 1.0;
            double offset = expr.getRightOffset() != null ? expr.getRightOffset() : 0.0;
            return (base * scale) + offset;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Returns math expressions targeting {@code DTE}.
     */
    @JsonIgnore
    public List<MathExpression> getDteExpressions() {
        if (filterExpressions == null) {
            return Collections.emptyList();
        }
        return filterExpressions.stream()
                .filter(e -> "DTE".equalsIgnoreCase(e.getLeftVariable()))
                .toList();
    }

    /**
     * Returns math expressions targeting symbol-level IV/HV volatility metrics
     * ({@code IV_RANK}, {@code IV_PERCENTILE}, {@code HV_RANK}, {@code CURRENT_IV}).
     */
    @JsonIgnore
    public List<MathExpression> getIvExpressions() {
        if (filterExpressions == null) {
            return Collections.emptyList();
        }
        Set<String> volatilityVars = Set.of("IV_RANK", "IV_PERCENTILE", "HV_RANK", "CURRENT_IV");
        return filterExpressions.stream()
                .filter(e -> volatilityVars.contains(e.getLeftVariable().toUpperCase()))
                .toList();
    }

    /**
     * Initializes strategy-specific legs by invoking the given consumer with each leg and its canonical name.
     */
    public void initLegs(BiConsumer<LegFilter, String> legInitializer) {
        // Default no-op for base filter
    }

    /**
     * Resolves (creating if absent) the strategy-specific leg matching the normalized dotted-expression prefix.
     */
    public LegFilter getOrCreateLegByPrefix(String cleanPrefix) {
        return null;
    }
}
