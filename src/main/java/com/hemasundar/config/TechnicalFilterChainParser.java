package com.hemasundar.config;

import com.hemasundar.config.StrategiesConfig.ATRFilterEntry;
import com.hemasundar.config.StrategiesConfig.BollingerConfigParams;
import com.hemasundar.config.StrategiesConfig.BollingerFilterEntry;
import com.hemasundar.config.StrategiesConfig.FundamentalFilterEntry;
import com.hemasundar.config.StrategiesConfig.HistoricalVolatilityFilterEntry;
import com.hemasundar.config.StrategiesConfig.MovingAverageFilterEntry;
import com.hemasundar.config.StrategiesConfig.PriceDropFilterEntry;
import com.hemasundar.config.StrategiesConfig.RSIConfigParams;
import com.hemasundar.config.StrategiesConfig.RSIFilterConditionParams;
import com.hemasundar.config.StrategiesConfig.RSIFilterEntry;
import com.hemasundar.technical.AverageTrueRangeFilter;
import com.hemasundar.technical.BollingerBandsFilter;
import com.hemasundar.technical.ExponentialMovingAverageFilter;
import com.hemasundar.technical.FundamentalFilterConditions;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.MovingAverageFilter;
import com.hemasundar.technical.RSICondition;
import com.hemasundar.technical.RSIFilter;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses technical and fundamental filter blocks into strongly-typed filter
 * chains and delegates indicator period validation to {@link IndicatorPeriodValidator}.
 */
@Slf4j
@Component
public class TechnicalFilterChainParser {

    private final IndicatorPeriodValidator periodValidator;

    /**
     * Creates a parser with no {@link SecuritiesResolver}; whitelist loading is
     * deferred unless explicitly provided via {@link #setFilterConfig(SecuritiesFilterConfig)}.
     */
    public TechnicalFilterChainParser() {
        this((SecuritiesResolver) null);
    }

    /**
     * Creates a parser backed by the supplied {@link SecuritiesResolver} to load
     * {@code securities-filters.yml} on demand.
     *
     * @param securitiesResolver resolver used to load indicator whitelist settings
     */
    public TechnicalFilterChainParser(SecuritiesResolver securitiesResolver) {
        this(new IndicatorPeriodValidator(securitiesResolver));
    }

    /**
     * Spring-injected constructor accepting the shared {@link IndicatorPeriodValidator}.
     *
     * @param periodValidator validator enforcing {@code securities-filters.yml} indicator whitelists
     */
    @Autowired
    public TechnicalFilterChainParser(IndicatorPeriodValidator periodValidator) {
        this.periodValidator = periodValidator != null ? periodValidator : new IndicatorPeriodValidator();
    }

    /**
     * Overrides the cached {@link SecuritiesFilterConfig} used for period validation.
     *
     * @param filterConfig whitelist configuration, or {@code null} to clear
     */
    public void setFilterConfig(SecuritiesFilterConfig filterConfig) {
        periodValidator.setFilterConfig(filterConfig);
    }

    /**
     * Returns the {@link SecuritiesFilterConfig}, lazily loading it from
     * {@code securities-filters.yml} if not already cached.
     *
     * @return loaded filter whitelist configuration, or {@code null} if unavailable
     */
    public SecuritiesFilterConfig getFilterConfig() {
        return periodValidator.getFilterConfig();
    }

    /**
     * Builds a {@link TechnicalFilterChain} from a {@code technicalFilters} map using
     * an empty named indicator-config lookup.
     *
     * @param filtersMap raw technical filter map from YAML or API payload
     * @return populated {@link TechnicalFilterChain}
     */
    public TechnicalFilterChain parseTechnicalFilters(Map<String, Object> filtersMap) {
        return buildFilterChainFromMap(filtersMap, Collections.emptyMap());
    }

    /**
     * Builds a {@link TechnicalFilterChain} from a {@code technicalFilters} map,
     * resolving any string references against {@code indicatorConfigs}.
     *
     * @param filtersMap       raw technical filter map
     * @param indicatorConfigs map of named indicator configurations from YAML
     * @return populated {@link TechnicalFilterChain}
     */
    public TechnicalFilterChain buildFilterChainFromMap(
            Map<String, Object> filtersMap,
            Map<String, Object> indicatorConfigs) {

        TechnicalIndicators.TechnicalIndicatorsBuilder indicatorsBuilder =
                TechnicalIndicators.createDefaults().toBuilder();
        TechFilterConditions.TechFilterConditionsBuilder conditionsBuilder = TechFilterConditions.builder();
        List<MathExpression> filterExpressions = new ArrayList<>();

        if (MapUtils.isNotEmpty(filtersMap)) {
            for (Map.Entry<String, Object> entry : filtersMap.entrySet()) {
                String key = entry.getKey().toUpperCase();
                Object rawEntry = entry.getValue();

                switch (key) {
                    case "RSI" -> applyRsiFilter(rawEntry, indicatorConfigs, indicatorsBuilder, conditionsBuilder, filterExpressions);
                    case "BOLLINGER_BAND" -> applyBollingerFilter(rawEntry, indicatorConfigs, indicatorsBuilder, conditionsBuilder, filterExpressions);
                    case "DOLLAR_VOLUME", "VOLUME_SMA" -> applyRulesAndValidate(extractStringRules(rawEntry), filterExpressions);
                    case "SIMPLE_MOVING_AVERAGE" -> applyMovingAverageRuleSet(rawEntry, indicatorsBuilder, filterExpressions, "SIMPLE_MOVING_AVERAGE");
                    case "EXP_MOVING_AVERAGE" -> applyMovingAverageRuleSet(rawEntry, indicatorsBuilder, filterExpressions, "EXP_MOVING_AVERAGE");
                    case "PRICE_DROP" -> applyPriceDropFilter(rawEntry, conditionsBuilder, filterExpressions);
                    case "AVERAGE_TRUE_RANGE" -> applyAverageTrueRangeFilter(rawEntry, indicatorsBuilder, filterExpressions);
                    case "HISTORICAL_VOLATILITY", "IMPLIED_VOLATILITY", "VOLATILITY" ->
                            applyHistoricalVolatilityFilter(rawEntry, conditionsBuilder, filterExpressions);
                    default -> log.warn("Unknown technicalFilters key '{}' — skipping", key);
                }
            }
        }

        conditionsBuilder.filterExpressions(filterExpressions);
        return TechnicalFilterChain.of(indicatorsBuilder.build(), conditionsBuilder.build());
    }

    /**
     * Builds a {@link FundamentalFilterConditions} instance from a
     * {@code fundamentalFilters} map.
     *
     * @param filtersMap raw fundamental filter map
     * @return parsed {@link FundamentalFilterConditions}
     */
    public FundamentalFilterConditions parseFundamentalFilters(Map<String, Object> filtersMap) {
        FundamentalFilterConditions.FundamentalFilterConditionsBuilder builder = FundamentalFilterConditions.builder();
        List<MathExpression> expressions = new ArrayList<>();

        if (MapUtils.isNotEmpty(filtersMap)) {
            for (Map.Entry<String, Object> entry : filtersMap.entrySet()) {
                String key = entry.getKey().toUpperCase();
                if ("MARKET_CAP".equals(key)) {
                    FundamentalFilterEntry fe = JavaUtils.convertValue(entry.getValue(), FundamentalFilterEntry.class);
                    if (fe != null && CollectionUtils.isNotEmpty(fe.getConditions())) {
                        expressions.addAll(MathExpressionParser.parseRules(fe.getConditions()));
                    }
                } else {
                    log.warn("Unknown fundamentalFilters key '{}' — skipping", key);
                }
            }
        }

        builder.filterExpressions(expressions);
        return builder.build();
    }

    /**
     * Parses, validates, and appends a list of moving-average rules (supporting SMA and EMA
     * variables) to {@code indicators} and {@code filterExpressions}.
     *
     * @param rawEntry          raw config entry (Map, List, or String)
     * @param indicators        indicators builder to register MA/EMA periods into
     * @param filterExpressions target list receiving parsed expressions
     */
    public void applyMovingAverageFilters(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions) {
        applyMovingAverageRuleSet(rawEntry, indicators, filterExpressions, "SIMPLE_MOVING_AVERAGE");
    }

    /**
     * Parses, validates, and appends exponential moving-average rules to {@code indicators}
     * and {@code filterExpressions}.
     *
     * @param rawEntry          raw config entry (Map, List, or String)
     * @param indicators        indicators builder to register MA/EMA periods into
     * @param filterExpressions target list receiving parsed expressions
     */
    public void applyExponentialMovingAverageFilters(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions) {
        applyMovingAverageRuleSet(rawEntry, indicators, filterExpressions, "EXP_MOVING_AVERAGE");
    }

    /**
     * Parses, validates, and appends string mathematical rules to {@code filterExpressions}.
     *
     * @param rules             list of expression strings
     * @param filterExpressions target list receiving validated expressions
     */
    public void applyRulesAndValidate(List<String> rules, List<MathExpression> filterExpressions) {
        if (CollectionUtils.isEmpty(rules)) {
            return;
        }
        List<MathExpression> parsed = MathExpressionParser.parseRules(rules);
        SecuritiesFilterConfig cfg = getFilterConfig();
        for (MathExpression expr : parsed) {
            validateExpression(expr, cfg);
        }
        filterExpressions.addAll(parsed);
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
        periodValidator.validateExpression(expr, cfg);
    }

    private void applyRsiFilter(
            Object rawEntry,
            Map<String, Object> indicatorConfigs,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        RSIFilterEntry entry = JavaUtils.convertValue(rawEntry, RSIFilterEntry.class);
        RSIConfigParams cfg = periodValidator.resolveIndicatorConfig(
                entry.getConfig(), indicatorConfigs, "RSI", RSIConfigParams.class, new RSIConfigParams());

        SecuritiesFilterConfig filterCfg = getFilterConfig();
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

    private void applyBollingerFilter(
            Object rawEntry,
            Map<String, Object> indicatorConfigs,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        BollingerFilterEntry entry = JavaUtils.convertValue(rawEntry, BollingerFilterEntry.class);
        BollingerConfigParams cfg = periodValidator.resolveIndicatorConfig(
                entry.getConfig(), indicatorConfigs, "BOLLINGER_BAND",
                BollingerConfigParams.class, new BollingerConfigParams());

        SecuritiesFilterConfig filterCfg = getFilterConfig();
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

    private void applyMovingAverageRuleSet(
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

        SecuritiesFilterConfig cfg = getFilterConfig();
        for (String rule : splitRules) {
            MathExpression expression = MathExpressionParser.parseExpression(rule);
            if (expression == null) {
                log.warn("Unrecognized {} rule: {}", configLabel, rule);
                continue;
            }
            validateExpression(expression, cfg);
            filterExpressions.add(expression);
            registerPeriodFilters(expression.getLeftVariable(), maFilters, emaFilters);
            registerPeriodFilters(expression.getRightVariable(), maFilters, emaFilters);
        }

        indicators.maFilters(maFilters);
        indicators.emaFilters(emaFilters);
    }

    private List<String> extractStringRules(Object rawEntry) {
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

    private void applyPriceDropFilter(
            Object rawEntry,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        PriceDropFilterEntry entry = JavaUtils.convertValue(rawEntry, PriceDropFilterEntry.class);
        if (entry == null) {
            return;
        }
        if (entry.getConfig() != null) {
            conditions.lookbackDays(entry.getConfig().getLookbackDays());
        }
        applyRulesAndValidate(entry.getConditions(), filterExpressions);
    }

    private void applyHistoricalVolatilityFilter(
            Object rawEntry,
            TechFilterConditions.TechFilterConditionsBuilder conditions,
            List<MathExpression> filterExpressions) {

        HistoricalVolatilityFilterEntry entry = JavaUtils.convertValue(rawEntry, HistoricalVolatilityFilterEntry.class);
        if (entry == null) {
            return;
        }
        if (entry.getConfig() != null && entry.getConfig().getPeriod() != null) {
            int period = entry.getConfig().getPeriod();
            SecuritiesFilterConfig filterCfg = getFilterConfig();
            if (filterCfg != null) {
                periodValidator.validateAllowedPeriod("Historical Volatility", period, filterCfg.getAllowedHvPeriods());
            }
            conditions.hvPeriod(period);
        }
        applyRulesAndValidate(entry.getConditions(), filterExpressions);
    }

    private void applyAverageTrueRangeFilter(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions) {

        ATRFilterEntry entry = JavaUtils.convertValue(rawEntry, ATRFilterEntry.class);
        if (entry == null) {
            return;
        }
        if (entry.getConfig() != null) {
            if (entry.getConfig().getPeriod() != null) {
                int period = entry.getConfig().getPeriod();
                SecuritiesFilterConfig filterCfg = getFilterConfig();
                if (filterCfg != null) {
                    periodValidator.validateAllowedPeriod("Average True Range", period, filterCfg.getAllowedAtrPeriods());
                }
                indicators.atrFilter(AverageTrueRangeFilter.builder().period(period).build());
            } else {
                log.warn("AVERAGE_TRUE_RANGE config is missing 'period'. ATR filter will not be applied.");
            }
        }
        applyRulesAndValidate(entry.getConditions(), filterExpressions);
    }
}
