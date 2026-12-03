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
 * Base filter class containing common strategy-level filters.
 * Strategy-specific filters should extend this class.
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OptionsStrategyFilter {
    // Global filter constraints
    private String strategyType;
    /** Unique identifier for the strategy execution (e.g. Alias - TermType - SecuritiesFile) */
    private String strategyId;
    private String securitiesFile;
    private String securities;
    /**
     * Optional term classification: "Long Term", "Short Term", "Medium Term", or "Daily".
     * Serialized into filterConfig JSON so the UI can include it in the display name.
     */
    private String termType;

    /**
     * Optional Greek exposure map for this strategy.
     * Keys: "delta", "gamma", "theta", "vega".
     * Values: "positive", "negative", or "neutral".
     * Serialized into the filterConfig JSON blob for UI rendering.
     */
    private Map<String, String> greeks;

    // Time-based filters
    private Integer targetDTE; // If > 0, uses single nearest expiry (backward compatible)
    private Integer minDTE; // Used with maxDTE when targetDTE == null or 0
    private Integer maxDTE; // Used with minDTE when targetDTE == null or 0

    // Risk/Return filters
    /**
     * Legacy maximum loss limit per trade (in dollars).
     * <p>
     * <b>Important for Iron Condor strategies:</b> Configuring a maximum loss bound (either via
     * {@code MAX_LOSS <= ...} in {@link #conditions} or via {@code maxLossLimit}) is strongly
     * recommended / practically mandatory on deep option chains (e.g., {@code SPY}, {@code QQQ},
     * {@code NVDA} with 200+ strikes per expiry) so {@code IronCondorStrategy} can mathematically
     * pre-prune wide single-wing credit spreads before evaluating the 4-leg Cartesian product.
     */
    private Double maxLossLimit;
    private Integer minReturnOnRisk;
    /**
     * Minimum annualized Return-on-Risk (CAGR) as a percentage.
     * Applies the compound annual growth rate formula to the raw Return-on-Risk,
     * scaling it to a full year based on the trade's DTE:
     * {@code CAGR = ((profit / maxLoss + 1)^(365.0 / dte) - 1) * 100}
     * Example: 10 means only trades with an annualized RoR of at least 10%.
     */
    private Integer minReturnOnRiskCAGR;
    private Double maxTotalDebit;
    private Double maxTotalCredit;
    private Double minTotalCredit;
    private Double maxCAGRForBreakEven;

    // Advanced Filters
    private Double maxUpperBreakevenDelta;
    private Double maxBreakEvenPercentage;

    // Extrinsic Value Constraint (Relative to underlying price)
    private Double maxNetExtrinsicValueToPricePercentage;
    private Double minNetExtrinsicValueToPricePercentage;

    /**
     * Mathematical expression conditions for filtering trades, expiries, and options metrics.
     * Example: ["DTE >= 25", "DTE <= 50", "MAX_LOSS <= 1000", "ROR >= 12", "SHORT_LEG.DELTA <= 0.2"]
     * <p>
     * For {@code IRON_CONDOR} strategies, including a {@code MAX_LOSS <= <limit>} condition is
     * strongly recommended / practically mandatory to bound the 4-leg combinatorial search space.
     */
    private List<String> conditions;

    @JsonIgnore
    @Builder.Default
    private List<MathExpression> filterExpressions = new ArrayList<>();

    // Behavior flags
    @JsonIgnore
    @Builder.Default
    private List<MathExpression> earningsFilterExpressions = new ArrayList<>();

    private Map<String, Object> earningsFilters;

    private List<String> includeOnly;
    private List<String> excludeIf;

    /**
     * Number of top trades to return per stock. If null, returns all matching
     * results.
     * Ranks trades by priority criteria (DTE, Cost Savings, etc.).
     */
    private Integer topTradesCount;

    private Double priceVsMaxDebitRatio;

    // Interest rates (for LEAP calculations)
    private Double marginInterestRate;
    private Double savingsInterestRate;

    private Double maxOptionPricePercent; // No default - must be explicitly set or left null

    // Volatility filters

    /**
     * Minimum IV Rank threshold (0–100) for the symbol.
     * Symbol is skipped if its current IV Rank is below this value.
     * Example: 30.0 means only trade symbols whose current IV is in the top 70% of
     * their 52-week (or available) range.
     * If null, the IV Rank filter is not applied.
     */
    private Double minIVRank;

    /**
     * Maximum IV Rank threshold (0–100) for the symbol.
     * Symbol is skipped if its current IV Rank is above this value.
     * Example: 80.0 means avoid symbols with extremely elevated IV.
     * If null, no upper bound is enforced.
     */
    private Double maxIVRank;

    /**
     * Minimum IV Percentile threshold (0–100) for the symbol.
     * IV Percentile = percentage of historical days (1Y) where IV was lower than today's IV.
     * More robust than IV Rank against one-off outlier spikes.
     * Example: 50.0 means only trade when today's IV is higher than at least 50% of past days.
     * If null, the IV Percentile filter is not applied.
     */
    private Double minIVPercentile;

    /**
     * Maximum IV Percentile threshold (0–100) for the symbol.
     * Symbol is skipped if its current IV Percentile is above this value.
     * If null, no upper bound is enforced.
     */
    private Double maxIVPercentile;

    /**
     * Human-readable summary of the technical filter conditions applied during execution.
     * Serialized into the filterConfig JSON blob so the UI can display it in Filter Details.
     * Populated by StrategyExecutionService when a TechnicalFilterChain is active.
     * Example: "RSI: BULLISH_CROSSOVER | BB: LOWER_BAND | Volume >= 1,000,000"
     */
    private String technicalFilterSummary;

    /**
     * Structured technical filter configuration used during execution.
     * Serialized into the filterConfig JSON blob so the UI can restore
     * technical filter form fields when "Load Filters" is clicked.
     * Keys: "RSI", "BOLLINGER_BAND", "VOLUME", "HISTORICAL_VOLATILITY", "PRICE_DROP", "SIMPLE_MOVING_AVERAGE", "EXP_MOVING_AVERAGE".
     */
    private Map<String, Object> technicalFilters;

    // ========== VALIDATION METHODS ==========

    /**
     * Checks if a max loss value passes the maxLossLimit filter.
     *
     * @param maxLoss the calculated max loss for a trade
     * @return true if maxLoss is within the limit or limit is null
     */
    public boolean passesMaxLoss(double maxLoss) {
        return this.maxLossLimit == null || maxLoss <= this.maxLossLimit;
    }

    /**
     * Resolves the tightest constant upper bound on {@code MAX_LOSS} configured either via the
     * legacy {@link #maxLossLimit} field or via unified {@link #filterExpressions}
     * (e.g., {@code MAX_LOSS <= 1000}).
     * <p>
     * Used by {@code IronCondorStrategy} to mathematically pre-prune single-leg put/call credit
     * spreads before evaluating the 4-leg Cartesian product. Without a configured {@code MAX_LOSS}
     * upper bound, deep option chains (200+ strikes) can produce millions of 4-leg combinations.
     *
     * @return the effective maximum loss limit in dollars, or {@code null} if unconstrained
     */
    @JsonIgnore
    public Double getEffectiveMaxLossLimit() {
        Double effective = this.maxLossLimit;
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
     * Resolves the highest constant lower bound on {@code RETURN_ON_RISK} configured either via the
     * legacy {@link #minReturnOnRisk} field or via unified {@link #filterExpressions}
     * (e.g., {@code RETURN_ON_RISK >= 20}).
     *
     * @return the effective minimum Return on Risk percentage, or {@code null} if unconstrained
     */
    @JsonIgnore
    public Double getEffectiveMinReturnOnRisk() {
        Double effective = this.minReturnOnRisk != null ? this.minReturnOnRisk.doubleValue() : null;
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
     * Checks if a total debit passes the maxTotalDebit filter.
     *
     * @param debit the calculated total debit for a trade
     * @return true if debit is within limit or no limit is set
     */
    public boolean passesDebitLimit(double debit) {
        return this.maxTotalDebit == null || debit <= this.maxTotalDebit;
    }

    /**
     * Checks if a total credit passes the maxTotalCredit filter.
     *
     * @param credit the calculated total credit for a trade
     * @return true if credit is within limit or no limit is set
     */
    public boolean passesCreditLimit(double credit) {
        return this.maxTotalCredit == null || (this.maxTotalCredit > 0 && credit <= this.maxTotalCredit);
    }

    /**
     * Checks if a total credit passes the minTotalCredit filter.
     *
     * @param credit the calculated total credit for a trade
     * @return true if credit is greater than or equal to limit or no limit is set
     */
    public boolean passesMinCredit(double credit) {
        return this.minTotalCredit == null || credit >= this.minTotalCredit;
    }

    /**
     * Checks if profit meets the minimum return on risk requirement.
     *
     * @param profit  the net profit (credit) for the trade
     * @param maxLoss the maximum loss for the trade
     * @return true if return on risk meets the minimum threshold
     */
    public boolean passesMinReturnOnRisk(double profit, double maxLoss) {
        if (this.minReturnOnRisk == null || this.minReturnOnRisk <= 0) return true;
        if (maxLoss <= 0)
            return true; // Avoid division by zero
        double requiredProfit = maxLoss * (this.minReturnOnRisk / 100.0);
        return profit >= requiredProfit;
    }

    /**
     * Checks if profit meets the minimum annualized return on risk (CAGR) requirement.
     * Uses the compound annual growth rate formula to scale the raw RoR to a full year:
     * {@code CAGR = ((profit / maxLoss + 1)^(365.0 / dte) - 1) * 100}
     *
     * @param profit  the net profit (credit) for the trade
     * @param maxLoss the maximum loss for the trade
     * @param dte     the days to expiration for the trade (must be > 0)
     * @return true if annualized return on risk meets the minimum threshold
     */
    public boolean passesMinReturnOnRiskCAGR(double profit, double maxLoss, int dte) {
        if (this.minReturnOnRiskCAGR == null || this.minReturnOnRiskCAGR <= 0) return true;
        if (maxLoss <= 0) return true; // Avoid division by zero
        if (dte <= 0) return true;     // Avoid invalid exponent
        double rawRoR = profit / maxLoss; // e.g. 0.12 for 12%
        double cagrPct = (Math.pow(1.0 + rawRoR, 365.0 / dte) - 1.0) * 100.0;
        return cagrPct >= this.minReturnOnRiskCAGR;
    }

    /**
     * Checks if a break-even percentage passes the maxBreakEvenPercentage filter.
     *
     * @param breakEvenPercentage the calculated break-even percentage for a trade
     * @return true if percentage is within limit or no limit is set
     */
    public boolean passesMaxBreakEvenPercentage(double breakEvenPercentage) {
        return this.maxBreakEvenPercentage == null || breakEvenPercentage <= this.maxBreakEvenPercentage;
    }

    /**
     * Checks if a net extrinsic value percentage passes the
     * {@code maxNetExtrinsicValueToPricePercentage} ceiling.
     *
     * @param netExtrinsicValueToPricePercentage calculated annualized net extrinsic value percentage
     * @return {@code true} if within ceiling or unconfigured
     */
    public boolean passesMaxNetExtrinsicValueToPricePercentage(double netExtrinsicValueToPricePercentage) {
        return this.maxNetExtrinsicValueToPricePercentage == null ||
                netExtrinsicValueToPricePercentage <= this.maxNetExtrinsicValueToPricePercentage;
    }

    /**
     * Checks if a net extrinsic value percentage passes the
     * minNetExtrinsicValueToPricePercentage filter.
     *
     * @param netExtrinsicValueToPricePercentage the calculated net extrinsic value
     *                                           relative to underlying price
     * @return true if percentage is within limit or no limit is set
     */
    public boolean passesMinNetExtrinsicValueToPricePercentage(double netExtrinsicValueToPricePercentage) {
        return this.minNetExtrinsicValueToPricePercentage == null ||
                netExtrinsicValueToPricePercentage >= this.minNetExtrinsicValueToPricePercentage;
    }

    /**
     * Checks if the symbol's IV Rank passes the configured min/max thresholds.
     *
     * <p>Fail-open: if {@code ivRank} is {@code null} (insufficient historical data),
     * the filter is skipped and the symbol is allowed through.
     *
     * @param ivRank computed IV Rank (0–100), or {@code null} if unavailable
     * @return true if IV Rank is within bounds, or if no bounds are set, or if ivRank is null
     */
    public boolean passesIVRank(Double ivRank) {
        if (this.minIVRank == null && this.maxIVRank == null) return true;
        if (ivRank == null) return true; // fail-open: no data → allow trade
        if (this.minIVRank != null && ivRank < this.minIVRank) return false;
        if (this.maxIVRank != null && ivRank > this.maxIVRank) return false;
        return true;
    }

    /**
     * Checks if the symbol's IV Percentile passes the configured min/max thresholds.
     *
     * <p>Fail-open: if {@code ivPercentile} is {@code null} (insufficient historical data),
     * the filter is skipped and the symbol is allowed through.
     *
     * @param ivPercentile computed IV Percentile (0–100), or {@code null} if unavailable
     * @return true if IV Percentile is within bounds, or if no bounds are set, or if ivPercentile is null
     */
    public boolean passesIVPercentile(Double ivPercentile) {
        if (this.minIVPercentile == null && this.maxIVPercentile == null) return true;
        if (ivPercentile == null) return true; // fail-open: no data → allow trade
        if (this.minIVPercentile != null && ivPercentile < this.minIVPercentile) return false;
        if (this.maxIVPercentile != null && ivPercentile > this.maxIVPercentile) return false;
        return true;
    }

    /**
     * Returns math expressions targeting DTE.
     */
    @JsonIgnore
    public List<MathExpression> getDteExpressions() {
        if (filterExpressions == null) return Collections.emptyList();
        return filterExpressions.stream()
                .filter(e -> "DTE".equalsIgnoreCase(e.getLeftVariable()))
                .toList();
    }

    /**
     * Returns math expressions targeting IV/HV volatility metrics.
     * Includes IV_RANK, IV_PERCENTILE, HV_RANK, and CURRENT_IV as these are
     * all stock-level volatility metrics evaluated in a unified context.
     */
    @JsonIgnore
    public List<MathExpression> getIvExpressions() {
        if (filterExpressions == null) return Collections.emptyList();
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
