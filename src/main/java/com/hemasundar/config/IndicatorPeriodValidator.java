package com.hemasundar.config;

import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechnicalIndicatorUtils;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Validates technical filter expressions and indicator periods against the master
 * whitelist defined in {@code securities-filters.yml}.
 */
@Slf4j
@Component
public class IndicatorPeriodValidator {

    private final SecuritiesResolver securitiesResolver;
    private SecuritiesFilterConfig filterConfig;

    /**
     * Creates a validator with no {@link SecuritiesResolver}; whitelist loading is
     * deferred unless explicitly provided via {@link #setFilterConfig(SecuritiesFilterConfig)}.
     */
    public IndicatorPeriodValidator() {
        this(null);
    }

    /**
     * Creates a validator backed by the supplied {@link SecuritiesResolver} to load
     * {@code securities-filters.yml} on demand.
     *
     * @param securitiesResolver resolver used to load indicator whitelist settings
     */
    @Autowired
    public IndicatorPeriodValidator(SecuritiesResolver securitiesResolver) {
        this.securitiesResolver = securitiesResolver;
    }

    /**
     * Overrides the cached {@link SecuritiesFilterConfig} used for period validation.
     *
     * @param filterConfig whitelist configuration, or {@code null} to clear
     */
    public void setFilterConfig(SecuritiesFilterConfig filterConfig) {
        this.filterConfig = filterConfig;
    }

    /**
     * Returns the {@link SecuritiesFilterConfig}, lazily loading it from
     * {@code securities-filters.yml} if not already cached.
     *
     * @return loaded filter whitelist configuration, or {@code null} if unavailable
     */
    public SecuritiesFilterConfig getFilterConfig() {
        if (filterConfig != null) {
            return filterConfig;
        }
        if (securitiesResolver != null) {
            try {
                filterConfig = securitiesResolver.loadSecuritiesFiltersConfig();
            } catch (Exception e) {
                log.warn("Could not load securities-filters.yml for indicator validation: {}", e.getMessage());
            }
        }
        return filterConfig;
    }

    /**
     * Validates both operands of a {@link MathExpression} against the allowed indicators
     * and periods in {@link SecuritiesFilterConfig}.
     *
     * @param expr the expression to validate
     * @param cfg  the master securities filter whitelist configuration
     * @throws IllegalArgumentException if an indicator period is not configured in the whitelist
     */
    public void validateExpression(MathExpression expr, SecuritiesFilterConfig cfg) {
        if (expr == null || cfg == null) {
            return;
        }
        validateVariable(expr.getLeftVariable(), cfg);
        validateVariable(expr.getRightVariable(), cfg);
    }

    /**
     * Checks that a single period appears in the allowed whitelist when non-empty.
     *
     * @param label   human-readable indicator name for error reporting
     * @param period  requested lookback period
     * @param allowed whitelist of supported periods
     * @throws IllegalArgumentException if {@code period} is not permitted
     */
    public void validateAllowedPeriod(String label, int period, List<Integer> allowed) {
        if (CollectionUtils.isNotEmpty(allowed) && !allowed.contains(period)) {
            throw new IllegalArgumentException(String.format(
                    "%s period %d is not configured in securities-filters.yml. Allowed: %s",
                    label, period, allowed));
        }
    }

    /**
     * Validates that an indicator variable's period (SMA, EMA, Volume SMA, High/Drop) is whitelisted.
     * Numeric literals, known static variables and unrecognized names are accepted silently.
     *
     * @param variable variable name from a filter expression (ignored if blank)
     * @param cfg      allowed-period configuration (ignored if null)
     * @throws IllegalArgumentException if the period is not configured
     */
    private void validateVariable(String variable, SecuritiesFilterConfig cfg) {
        if (StringUtils.isBlank(variable) || cfg == null) {
            return;
        }
        String key = variable.trim().toUpperCase();

        try {
            Double.parseDouble(key);
            return;
        } catch (NumberFormatException ignored) {
            // Proceed to indicator variable validation
        }

        if (isKnownStaticVariable(key)) {
            return;
        }

        if (key.startsWith("SMA")) {
            Integer period = parsePeriod(key.substring(3));
            if (period != null) {
                validateAllowedPeriod("SMA", period, cfg.getAllowedSmaPeriods());
                return;
            }
        }

        if (key.startsWith("EMA")) {
            Integer period = parsePeriod(key.substring(3));
            if (period != null) {
                validateAllowedPeriod("EMA", period, cfg.getAllowedEmaPeriods());
                return;
            }
        }

        if (key.startsWith("VOLUME_SMA")) {
            Integer period = parsePeriod(key.substring(10));
            if (period != null) {
                validateAllowedPeriod("Volume SMA", period, cfg.getAllowedVolumeSmaPeriods());
                return;
            }
        }

        Integer highPeriod = TechnicalIndicatorUtils.extractHighPeriod(key);
        if (highPeriod != null) {
            validateAllowedPeriod("High/Drop", highPeriod, cfg.getAllowedHighPeriods());
            return;
        }

        log.debug("Unrecognized indicator or variable name in filter expression: {}", variable);
    }

    /**
     * Parses a period suffix such as {@code "200"}.
     *
     * @return the period, or null if the suffix is not an integer
     */
    Integer parsePeriod(String suffix) {
        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Resolves an indicator configuration object either directly or by referencing a named preset
     * in {@code technicalIndicatorConfigs}.
     */
    <T> T resolveIndicatorConfig(
            Object configValue,
            Map<String, Object> indicatorConfigs,
            String blockKey,
            Class<T> targetClass,
            T defaultInstance) {

        if (configValue == null) {
            return defaultInstance;
        }
        if (configValue instanceof String refName) {
            Object named = indicatorConfigs != null ? indicatorConfigs.get(refName) : null;
            if (named == null) {
                log.warn("technicalIndicatorConfigs reference '{}' not found for {} — using defaults", refName, blockKey);
                return defaultInstance;
            }
            if (!(named instanceof Map<?, ?> namedMap)) {
                throw new IllegalArgumentException(
                        "Named config '" + refName + "' is invalid. It must be a JSON object containing configuration blocks.");
            }
            if (!namedMap.containsKey(blockKey)) {
                throw new IllegalArgumentException(
                        "Named config '" + refName + "' does not contain a '" + blockKey + "' configuration block.");
            }
            T resolved = JavaUtils.convertValue(namedMap.get(blockKey), targetClass);
            return resolved != null ? resolved : defaultInstance;
        }
        T inline = JavaUtils.convertValue(configValue, targetClass);
        return inline != null ? inline : defaultInstance;
    }

    /** Builds a {@link MathExpression} comparing a variable against a numeric constant. */
    static MathExpression buildExpr(String leftVar, RelationalOperator op, double rightConst) {
        return MathExpression.builder()
                .leftVariable(leftVar)
                .operator(op)
                .rightVariable(String.valueOf(rightConst))
                .build();
    }

    /** Returns true for non-period-based variables (price, RSI, BB, IV/HV, earnings, expected-move, breakeven, etc.). */
    private boolean isKnownStaticVariable(String key) {
        return switch (key) {
            case "PRICE", "CURRENT_PRICE", "DOLLAR_VOLUME",
                 "RSI", "PREVIOUS_RSI",
                 "BB_LOWER", "BB_MIDDLE", "BB_UPPER",
                 "HV_RANK", "IV_RANK", "IV_PERCENTILE", "CURRENT_IV",
                 "DROP_PCT", "MARKET_CAP_B", "ATR", "NATR",
                 "DAYS_TO_NEXT_EARNINGS", "DTE",
                 "UPPER_EXPECTED_MOVE_PRICE", "LOWER_EXPECTED_MOVE_PRICE",
                 "UPSIDE_EXPECTED_MOVE_DOLLARS", "DOWNSIDE_EXPECTED_MOVE_DOLLARS",
                 "UPSIDE_EXPECTED_MOVE_PCT", "DOWNSIDE_EXPECTED_MOVE_PCT",
                 "LOWER_BREAKEVEN_PRICE", "UPPER_BREAKEVEN_PRICE" -> true;
            default -> false;
        };
    }
}
