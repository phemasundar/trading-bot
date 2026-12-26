package com.hemasundar.config;

import com.hemasundar.config.StrategiesConfig.BollingerConfigParams;
import com.hemasundar.config.StrategiesConfig.BollingerFilterEntry;
import com.hemasundar.config.StrategiesConfig.MovingAverageFilterEntry;
import com.hemasundar.config.StrategiesConfig.RSIConfigParams;
import com.hemasundar.config.StrategiesConfig.RSIFilterConditionParams;
import com.hemasundar.config.StrategiesConfig.RSIFilterEntry;
import com.hemasundar.technical.BollingerBandsFilter;
import com.hemasundar.technical.ExponentialMovingAverageFilter;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.MovingAverageFilter;
import com.hemasundar.technical.RSICondition;
import com.hemasundar.technical.RSIFilter;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.MathExpressionParser;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds RSI, Bollinger Band, and SMA/EMA indicator filter instances and math expression
 * rules from raw YAML/API configuration blocks, validating periods via {@link IndicatorPeriodValidator}.
 */
@Slf4j
final class TechnicalRuleBuilder {

    private final IndicatorPeriodValidator periodValidator;

    /**
     * Creates a rule builder.
     *
     * @param periodValidator validator used to check indicator periods against the configured whitelist
     */
    TechnicalRuleBuilder(IndicatorPeriodValidator periodValidator) {
        this.periodValidator = periodValidator;
    }

    /**
     * Parses and validates an RSI filter entry, appending generated expressions to {@code filterExpressions}.
     */
    void applyRsiFilter(
            Object rawEntry,
            Map<String, Object> indicatorConfigs,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        RSIFilterEntry entry = JavaUtils.convertValue(rawEntry, RSIFilterEntry.class);
        RSIConfigParams cfg = periodValidator.resolveIndicatorConfig(
                entry.getConfig(), indicatorConfigs, "RSI", RSIConfigParams.class, new RSIConfigParams());

        SecuritiesFilterConfig filterCfg = periodValidator.getFilterConfig();
        if (filterCfg != null) {
            periodValidator.validateAllowedPeriod("RSI", cfg.getPeriod(), filterCfg.getAllowedRsiPeriods());
        }

        indicators.rsiFilter(RSIFilter.builder()
                .period(cfg.getPeriod())
                .oversoldThreshold(cfg.getOversoldThreshold())
                .overboughtThreshold(cfg.getOverboughtThreshold())
                .build());

        Object conditionObj = entry.getCondition();
        if (conditionObj == null) {
            return;
        }

        RSICondition rsiCondition = null;
        Double minRsi = null;
        Double maxRsi = null;

        if (conditionObj instanceof String strCond) {
            rsiCondition = RSICondition.valueOf(strCond);
        } else {
            RSIFilterConditionParams params = JavaUtils.convertValue(conditionObj, RSIFilterConditionParams.class);
            if (params != null) {
                rsiCondition = params.getType();
                minRsi = params.getMin();
                maxRsi = params.getMax();
            }
        }

        if (rsiCondition == null) {
            return;
        }

        conditions.rsiCondition(rsiCondition);
        if (minRsi != null) {
            conditions.minRsi(minRsi);
        }
        if (maxRsi != null) {
            conditions.maxRsi(maxRsi);
        }

        addRsiExpressions(filterExpressions, rsiCondition, cfg.getOversoldThreshold(), cfg.getOverboughtThreshold(), minRsi, maxRsi);
    }

    /**
     * Parses and validates a Bollinger Band filter entry, appending boundary rules to {@code filterExpressions}.
     */
    void applyBollingerFilter(
            Object rawEntry,
            Map<String, Object> indicatorConfigs,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        BollingerFilterEntry entry = JavaUtils.convertValue(rawEntry, BollingerFilterEntry.class);
        BollingerConfigParams cfg = periodValidator.resolveIndicatorConfig(
                entry.getConfig(), indicatorConfigs, "BOLLINGER_BAND",
                BollingerConfigParams.class, new BollingerConfigParams());

        SecuritiesFilterConfig filterCfg = periodValidator.getFilterConfig();
        if (filterCfg != null) {
            periodValidator.validateAllowedPeriod("Bollinger Bands", cfg.getBollingerPeriod(), filterCfg.getAllowedBollingerPeriods());
        }

        indicators.bollingerFilter(BollingerBandsFilter.builder()
                .period(cfg.getBollingerPeriod())
                .standardDeviations(cfg.getBollingerStdDev())
                .build());

        if (entry.getCondition() == null) {
            return;
        }
        conditions.bollingerCondition(entry.getCondition());

        switch (entry.getCondition()) {
            case LOWER_BAND -> filterExpressions.add(MathExpression.builder()
                    .leftVariable("PRICE")
                    .operator(RelationalOperator.LESS_THAN_OR_EQUAL)
                    .rightVariable("BB_LOWER")
                    .build());
            case UPPER_BAND -> filterExpressions.add(MathExpression.builder()
                    .leftVariable("PRICE")
                    .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                    .rightVariable("BB_UPPER")
                    .build());
        }
    }

    /**
     * Parses and validates SMA/EMA rule sets, registering referenced moving-average periods on {@code indicators}.
     */
    void applyMovingAverageRuleSet(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions,
            String configLabel) {

        List<String> rules = extractStringRules(rawEntry);
        if (rules.isEmpty()) {
            log.warn("Invalid {} config format.", configLabel);
            return;
        }

        List<String> splitRules = new ArrayList<>();
        for (String rule : rules) {
            for (String part : rule.split(",")) {
                if (StringUtils.isNotBlank(part)) {
                    splitRules.add(part.trim());
                }
            }
        }

        TechnicalIndicators snapshot = indicators.build();
        Map<Integer, MovingAverageFilter> maFilters = new HashMap<>(
                snapshot.getMaFilters() != null ? snapshot.getMaFilters() : Map.of());
        Map<Integer, ExponentialMovingAverageFilter> emaFilters = new HashMap<>(
                snapshot.getEmaFilters() != null ? snapshot.getEmaFilters() : Map.of());

        SecuritiesFilterConfig cfg = periodValidator.getFilterConfig();
        for (String rule : splitRules) {
            MathExpression expression = MathExpressionParser.parseExpression(rule);
            if (expression == null) {
                log.warn("Unrecognized {} rule: {}", configLabel, rule);
                continue;
            }
            periodValidator.validateExpression(expression, cfg);
            filterExpressions.add(expression);
            registerPeriodFilters(expression.getLeftVariable(), maFilters, emaFilters);
            registerPeriodFilters(expression.getRightVariable(), maFilters, emaFilters);
        }

        indicators.maFilters(maFilters);
        indicators.emaFilters(emaFilters);
    }

    /**
     * Extracts raw expression strings from a Map, List, or String filter config node.
     */
    List<String> extractStringRules(Object rawEntry) {
        List<String> rules = new ArrayList<>();
        if (rawEntry instanceof Map) {
            MovingAverageFilterEntry entry = JavaUtils.convertValue(rawEntry, MovingAverageFilterEntry.class);
            if (entry != null) {
                Object conds = entry.getConditions();
                if (conds instanceof List<?> list) {
                    list.forEach(obj -> rules.add(String.valueOf(obj)));
                } else if (conds instanceof String str) {
                    rules.add(str);
                }
            }
        } else if (rawEntry instanceof List<?> list) {
            list.forEach(obj -> rules.add(String.valueOf(obj)));
        } else if (rawEntry instanceof String str) {
            rules.add(str);
        }
        return rules;
    }

    /**
     * Appends the RSI math expressions for the given condition type (oversold, overbought,
     * bullish/bearish crossover, or custom range using the optional min/max bounds).
     */
    private void addRsiExpressions(
            List<MathExpression> expressions,
            RSICondition condition,
            double oversoldThreshold,
            double overboughtThreshold,
            Double minRsi,
            Double maxRsi) {

        switch (condition) {
            case OVERSOLD -> expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.LESS_THAN, oversoldThreshold));
            case OVERBOUGHT -> expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.GREATER_THAN, overboughtThreshold));
            case BULLISH_CROSSOVER -> {
                expressions.add(IndicatorPeriodValidator.buildExpr("PREVIOUS_RSI", RelationalOperator.LESS_THAN, oversoldThreshold));
                expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.GREATER_THAN_OR_EQUAL, oversoldThreshold));
            }
            case BEARISH_CROSSOVER -> {
                expressions.add(IndicatorPeriodValidator.buildExpr("PREVIOUS_RSI", RelationalOperator.GREATER_THAN, overboughtThreshold));
                expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.LESS_THAN_OR_EQUAL, overboughtThreshold));
            }
            case CUSTOM_RANGE -> {
                if (minRsi != null) {
                    expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.GREATER_THAN_OR_EQUAL, minRsi));
                }
                if (maxRsi != null) {
                    expressions.add(IndicatorPeriodValidator.buildExpr("RSI", RelationalOperator.LESS_THAN_OR_EQUAL, maxRsi));
                }
            }
        }
    }

    /**
     * Ensures a default SMA or EMA filter exists for the period referenced by a variable such as
     * {@code SMA200} or {@code EMA20}; other variables are ignored.
     */
    private void registerPeriodFilters(
            String variable,
            Map<Integer, MovingAverageFilter> maFilters,
            Map<Integer, ExponentialMovingAverageFilter> emaFilters) {
        if (StringUtils.isBlank(variable)) {
            return;
        }
        String upper = variable.toUpperCase();
        if (upper.startsWith("SMA")) {
            Integer period = periodValidator.parsePeriod(upper.substring(3));
            if (period != null) {
                maFilters.putIfAbsent(period, MovingAverageFilter.builder().period(period).build());
            }
        } else if (upper.startsWith("EMA")) {
            Integer period = periodValidator.parsePeriod(upper.substring(3));
            if (period != null) {
                emaFilters.putIfAbsent(period, ExponentialMovingAverageFilter.builder().period(period).build());
            }
        }
    }
}
