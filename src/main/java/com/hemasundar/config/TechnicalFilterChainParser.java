package com.hemasundar.config;

import com.hemasundar.config.StrategiesConfig.ATRFilterEntry;
import com.hemasundar.config.StrategiesConfig.FundamentalFilterEntry;
import com.hemasundar.config.StrategiesConfig.HistoricalVolatilityFilterEntry;
import com.hemasundar.config.StrategiesConfig.PriceDropFilterEntry;
import com.hemasundar.technical.AverageTrueRangeFilter;
import com.hemasundar.technical.FundamentalFilterConditions;
import com.hemasundar.technical.MathExpression;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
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
    private final TechnicalRuleBuilder ruleBuilder;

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
        this.ruleBuilder = new TechnicalRuleBuilder(this.periodValidator);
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
                    case "RSI" -> ruleBuilder.applyRsiFilter(rawEntry, indicatorConfigs, indicatorsBuilder, conditionsBuilder, filterExpressions);
                    case "BOLLINGER_BAND" -> ruleBuilder.applyBollingerFilter(rawEntry, indicatorConfigs, indicatorsBuilder, conditionsBuilder, filterExpressions);
                    case "DOLLAR_VOLUME", "VOLUME_SMA" -> applyRulesAndValidate(ruleBuilder.extractStringRules(rawEntry), filterExpressions);
                    case "SIMPLE_MOVING_AVERAGE" -> ruleBuilder.applyMovingAverageRuleSet(rawEntry, indicatorsBuilder, filterExpressions, "SIMPLE_MOVING_AVERAGE");
                    case "EXP_MOVING_AVERAGE" -> ruleBuilder.applyMovingAverageRuleSet(rawEntry, indicatorsBuilder, filterExpressions, "EXP_MOVING_AVERAGE");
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
        ruleBuilder.applyMovingAverageRuleSet(rawEntry, indicators, filterExpressions, "SIMPLE_MOVING_AVERAGE");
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
        ruleBuilder.applyMovingAverageRuleSet(rawEntry, indicators, filterExpressions, "EXP_MOVING_AVERAGE");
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

    /** Applies the price-drop filter entry: sets the lookback days and adds its validated rule expressions. */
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

    /**
     * Applies the historical-volatility filter entry: validates the configured period against the whitelist,
     * sets the HV period and adds its validated rule expressions.
     */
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

    /**
     * Applies the ATR filter entry: validates the configured period against the whitelist, sets the ATR
     * filter (warns and skips it when the period is missing) and adds its validated rule expressions.
     */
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
