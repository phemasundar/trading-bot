package com.hemasundar.config;

import com.hemasundar.config.StrategiesConfig.ScreenerEntry;
import com.hemasundar.config.StrategiesConfig.StrategyEntry;
import com.hemasundar.options.models.FilterType;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.strategies.AbstractTradingStrategy;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.technical.FundamentalFilterConditions;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.WikipediaSecuritiesFetcher;
import jakarta.annotation.PostConstruct;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads options strategy and technical screener definitions from {@code strategies-config.yml}
 * and static Greek polarities from {@code strategy-greeks.yml}, delegating filter parsing
 * and whitelist validation to {@link TechnicalFilterChainParser} and symbol resolution to
 * {@link SecuritiesResolver}.
 */
@Log4j2
@Component
public class StrategiesConfigLoader {

    private final List<AbstractTradingStrategy> availableStrategies;
    private final WikipediaSecuritiesFetcher wikipediaFetcher;
    private final SecuritiesResolver securitiesResolver;
    private final TechnicalFilterChainParser filterChainParser;

    private final Map<StrategyType, AbstractTradingStrategy> strategyMap = new HashMap<>();
    private final Map<StrategyType, Map<String, String>> strategyGreeksMap = new EnumMap<>(StrategyType.class);

    /**
     * Full Spring constructor injecting strategy implementations, Wikipedia fetcher,
     * securities resolver, and technical filter chain parser.
     *
     * @param availableStrategies Spring-registered options strategy beans
     * @param wikipediaFetcher    dynamic index constituent fetcher
     * @param securitiesResolver  static and dynamic symbol resolver
     * @param filterChainParser   technical and fundamental filter parser/validator
     */
    @Autowired
    public StrategiesConfigLoader(
            List<AbstractTradingStrategy> availableStrategies,
            WikipediaSecuritiesFetcher wikipediaFetcher,
            SecuritiesResolver securitiesResolver,
            TechnicalFilterChainParser filterChainParser) {
        this.availableStrategies = availableStrategies != null ? availableStrategies : Collections.emptyList();
        this.wikipediaFetcher = wikipediaFetcher;
        this.securitiesResolver = securitiesResolver != null ? securitiesResolver : new SecuritiesResolver(wikipediaFetcher);
        this.filterChainParser = filterChainParser != null ? filterChainParser : new TechnicalFilterChainParser(this.securitiesResolver);
    }

    /**
     * Convenience constructor accepting three dependencies with a default {@link TechnicalFilterChainParser}.
     *
     * @param availableStrategies Spring-registered options strategy beans
     * @param wikipediaFetcher    dynamic index constituent fetcher
     * @param securitiesResolver  static and dynamic symbol resolver
     */
    public StrategiesConfigLoader(
            List<AbstractTradingStrategy> availableStrategies,
            WikipediaSecuritiesFetcher wikipediaFetcher,
            SecuritiesResolver securitiesResolver) {
        this(availableStrategies, wikipediaFetcher, securitiesResolver, new TechnicalFilterChainParser(securitiesResolver));
    }

    /**
     * Convenience constructor retained for unit tests constructing the loader without Spring.
     *
     * @param availableStrategies list of strategy implementations
     * @param wikipediaFetcher    fetcher for SPY/QQQ dynamic constituents
     */
    public StrategiesConfigLoader(
            List<AbstractTradingStrategy> availableStrategies,
            WikipediaSecuritiesFetcher wikipediaFetcher) {
        this(availableStrategies, wikipediaFetcher, new SecuritiesResolver(wikipediaFetcher));
    }

    /**
     * Sets the indicator whitelist configuration on the underlying filter parser.
     *
     * @param filterConfig whitelist configuration loaded from {@code securities-filters.yml}
     */
    public void setFilterConfig(SecuritiesFilterConfig filterConfig) {
        filterChainParser.setFilterConfig(filterConfig);
    }

    /**
     * Returns the current indicator whitelist configuration, loading it lazily if needed.
     *
     * @return whitelist configuration or {@code null}
     */
    public SecuritiesFilterConfig getFilterConfig() {
        return filterChainParser.getFilterConfig();
    }

    /**
     * Initializes strategy lookup tables, loads {@code strategy-greeks.yml}, and runs
     * startup fail-fast validation against {@code strategies-config.yml}.
     */
    @PostConstruct
    public void init() {
        for (AbstractTradingStrategy strategy : availableStrategies) {
            strategyMap.put(strategy.getStrategyType(), strategy);
        }
        loadStrategyGreeks(FilePaths.strategyGreeksConfig);
        validateStrategiesConfig();
        log.info("Initialized StrategiesConfigLoader with {} strategies and {} strategy greeks",
                strategyMap.size(), strategyGreeksMap.size());
    }

    /**
     * Validates all strategies and screeners in {@code strategies-config.yml} at startup,
     * failing fast when an unconfigured indicator period or invalid condition is detected.
     */
    public void validateStrategiesConfig() {
        try {
            Map<String, List<String>> securitiesMap = securitiesResolver != null
                    ? securitiesResolver.loadSecuritiesMaps() : Collections.emptyMap();
            load(FilePaths.strategiesConfig, securitiesMap);
            loadScreeners(FilePaths.strategiesConfig, securitiesMap);
            log.info("Validated all strategy and screener technical filters against securities-filters.yml");
        } catch (IllegalArgumentException e) {
            log.error("Startup validation failed for strategies-config.yml: {}", e.getMessage());
            throw new IllegalStateException("Startup configuration validation failed: " + e.getMessage(), e);
        } catch (Exception e) {
            log.warn("Could not validate strategies-config.yml during startup: {}", e.getMessage());
        }
    }

    /**
     * Loads static Greek polarities for each strategy type from the specified classpath YAML resource.
     *
     * @param resourcePath classpath resource path to the Greeks configuration YAML
     */
    @SuppressWarnings("unchecked")
    public void loadStrategyGreeks(String resourcePath) {
        try {
            String yaml = FilePaths.readResource(resourcePath);
            Map<String, Map<String, String>> rawMap = JavaUtils.convertYamlToPojo(yaml, Map.class);
            if (rawMap != null) {
                strategyGreeksMap.clear();
                for (Map.Entry<String, Map<String, String>> entry : rawMap.entrySet()) {
                    try {
                        StrategyType type = StrategyType.valueOf(entry.getKey());
                        strategyGreeksMap.put(type, entry.getValue());
                    } catch (IllegalArgumentException e) {
                        log.warn("Unknown strategy type in {}: {}", resourcePath, entry.getKey());
                    }
                }
            }
            log.info("Loaded {} strategy greeks from {}", strategyGreeksMap.size(), resourcePath);
        } catch (IOException e) {
            log.warn("Could not load strategy greeks from {}: {}", resourcePath, e.getMessage());
        } catch (Exception e) {
            log.error("Failed to parse strategy greeks from {}", resourcePath, e);
        }
    }

    /**
     * Returns the static Greek exposures configured for a given {@link StrategyType}.
     *
     * @param type strategy type to look up
     * @return map of Greek name to polarity, or empty map if none configured
     */
    public Map<String, String> getGreeks(StrategyType type) {
        if (strategyGreeksMap.isEmpty()) {
            loadStrategyGreeks(FilePaths.strategyGreeksConfig);
        }
        return strategyGreeksMap.getOrDefault(type, Collections.emptyMap());
    }

    /**
     * Retrieves the registered {@link AbstractTradingStrategy} bean for a given type.
     *
     * @param type strategy type to look up
     * @return matching strategy implementation
     * @throws NullPointerException if no strategy is registered for {@code type}
     */
    public AbstractTradingStrategy getStrategy(StrategyType type) {
        AbstractTradingStrategy strategy = strategyMap.get(type);
        Validate.notNull(strategy, "No strategy found for type: %s", type);
        return strategy;
    }

    /**
     * Loads all enabled options strategy configurations from the specified YAML resource.
     *
     * @param configResource classpath resource path to {@code strategies-config.yml}
     * @param securitiesMap  pre-loaded static securities map
     * @return list of enabled {@link OptionsConfig} definitions ready for execution
     */
    public List<OptionsConfig> load(String configResource, Map<String, List<String>> securitiesMap) {
        List<OptionsConfig> configs = new ArrayList<>();
        try {
            String yaml = FilePaths.readResource(configResource);
            StrategiesConfig rootConfig = JavaUtils.convertYamlToPojo(yaml, StrategiesConfig.class);
            Map<String, Map<String, Object>> presetFilters = rootConfig.getTechnicalFilters();
            Map<String, Object> indicatorConfigs = rootConfig.getTechnicalIndicatorConfigs();

            for (StrategyEntry entry : rootConfig.getEnabledStrategies()) {
                OptionsConfig config = convertToOptionsConfig(entry, securitiesMap, presetFilters, indicatorConfigs);
                if (config != null) {
                    configs.add(config);
                }
            }
            log.info("Loaded {} strategy configurations from {}", configs.size(), configResource);
        } catch (IOException e) {
            log.warn("Classpath resource not found: {}", configResource);
            return Collections.emptyList();
        } catch (Exception e) {
            throw new RuntimeException("Error loading strategies config from " + configResource, e);
        }
        return configs;
    }

    /**
     * Loads enabled technical screener configurations from the default {@code strategies-config.yml}.
     *
     * @param securitiesMap pre-loaded static securities map
     * @return list of enabled {@link ScreenerConfig} definitions
     */
    public List<ScreenerConfig> loadScreeners(Map<String, List<String>> securitiesMap) {
        return loadScreeners(FilePaths.strategiesConfig, securitiesMap);
    }

    /**
     * Loads enabled technical screener configurations from the specified YAML resource.
     *
     * @param configResource classpath resource path to {@code strategies-config.yml}
     * @param securitiesMap  pre-loaded static securities map
     * @return list of enabled {@link ScreenerConfig} definitions
     */
    public List<ScreenerConfig> loadScreeners(String configResource, Map<String, List<String>> securitiesMap) {
        List<ScreenerConfig> configs = new ArrayList<>();
        try {
            String yaml = FilePaths.readResource(configResource);
            StrategiesConfig rootConfig = JavaUtils.convertYamlToPojo(yaml, StrategiesConfig.class);
            Map<String, Object> indicatorConfigs = rootConfig.getTechnicalIndicatorConfigs();

            for (ScreenerEntry entry : rootConfig.getEnabledScreeners()) {
                ScreenerConfig config = convertToScreenerConfig(entry, securitiesMap, indicatorConfigs);
                if (config != null) {
                    configs.add(config);
                }
            }
            log.info("Loaded {} screener configurations from {}", configs.size(), configResource);
        } catch (Exception e) {
            throw new RuntimeException("Error loading screeners config from " + configResource, e);
        }
        return configs;
    }

    /**
     * Parses a raw {@code technicalFilters} map into a {@link TechnicalFilterChain}.
     *
     * @param filtersMap technical filter map
     * @return populated {@link TechnicalFilterChain}
     */
    public TechnicalFilterChain parseTechnicalFilters(Map<String, Object> filtersMap) {
        return filterChainParser.parseTechnicalFilters(filtersMap);
    }

    /**
     * Parses a raw {@code fundamentalFilters} map into {@link FundamentalFilterConditions}.
     *
     * @param filtersMap fundamental filter map
     * @return populated {@link FundamentalFilterConditions}
     */
    public FundamentalFilterConditions parseFundamentalFilters(Map<String, Object> filtersMap) {
        return filterChainParser.parseFundamentalFilters(filtersMap);
    }

    /**
     * Validates a {@link MathExpression} against the indicator whitelist.
     *
     * @param expr expression to validate
     * @param cfg  whitelist configuration
     */
    public void validateExpression(MathExpression expr, SecuritiesFilterConfig cfg) {
        filterChainParser.validateExpression(expr, cfg);
    }

    /**
     * Parses, validates, and appends volume rules.
     *
     * @param rules             expression strings
     * @param filterExpressions target list receiving parsed expressions
     */
    public void applyVolumeRules(List<String> rules, List<MathExpression> filterExpressions) {
        filterChainParser.applyRulesAndValidate(rules, filterExpressions);
    }

    /**
     * Parses, validates, and appends moving-average filter rules.
     *
     * @param rawEntry          raw SMA config entry
     * @param indicators        indicators builder
     * @param filterExpressions target expression list
     */
    public void applyMovingAverageFilters(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions) {
        filterChainParser.applyMovingAverageFilters(rawEntry, indicators, filterExpressions);
    }

    /**
     * Parses, validates, and appends exponential moving-average filter rules.
     *
     * @param rawEntry          raw EMA config entry
     * @param indicators        indicators builder
     * @param filterExpressions target expression list
     */
    public void applyExponentialMovingAverageFilters(
            Object rawEntry,
            TechnicalIndicators.TechnicalIndicatorsBuilder indicators,
            List<MathExpression> filterExpressions) {
        filterChainParser.applyExponentialMovingAverageFilters(rawEntry, indicators, filterExpressions);
    }

    /**
     * Parses, validates, and appends price-drop rules.
     *
     * @param rules             expression strings
     * @param filterExpressions target expression list
     */
    public void applyPriceDropRules(List<String> rules, List<MathExpression> filterExpressions) {
        filterChainParser.applyRulesAndValidate(rules, filterExpressions);
    }

    /**
     * Parses, validates, and appends historical-volatility rules.
     *
     * @param rules             expression strings
     * @param filterExpressions target expression list
     */
    public void applyHistoricalVolatilityRules(List<String> rules, List<MathExpression> filterExpressions) {
        filterChainParser.applyRulesAndValidate(rules, filterExpressions);
    }

    private ScreenerConfig convertToScreenerConfig(
            ScreenerEntry entry,
            Map<String, List<String>> securitiesMap,
            Map<String, Object> indicatorConfigs) {

        TechnicalFilterChain filterChain = filterChainParser.buildFilterChainFromMap(
                entry.getTechnicalFilters(), indicatorConfigs);
        FundamentalFilterConditions fundamentalConditions =
                filterChainParser.parseFundamentalFilters(entry.getFundamentalFilters());

        List<String> securities = securitiesResolver.resolveTargetSymbols(
                entry.getSecuritiesFile(), entry.getSecurities(), securitiesMap, wikipediaFetcher);

        Map<String, Object> filterConfig = new LinkedHashMap<>();
        if (entry.getScreenerType() != null) {
            filterConfig.put("screenerType", entry.getScreenerType().name());
        }
        if (StringUtils.isNotBlank(entry.getAlias())) {
            filterConfig.put("alias", entry.getAlias());
        }
        if (StringUtils.isNotBlank(entry.getSecuritiesFile())) {
            filterConfig.put("securitiesFile", entry.getSecuritiesFile());
        }
        if (StringUtils.isNotBlank(entry.getSecurities())) {
            filterConfig.put("securities", entry.getSecurities());
        }
        if (MapUtils.isNotEmpty(entry.getTechnicalFilters())) {
            filterConfig.put("technicalFilters", entry.getTechnicalFilters());
        }
        if (MapUtils.isNotEmpty(entry.getFundamentalFilters())) {
            filterConfig.put("fundamentalFilters", entry.getFundamentalFilters());
        }

        return ScreenerConfig.builder()
                .screenerType(entry.getScreenerType())
                .alias(entry.getAlias())
                .descriptionFile(entry.getDescriptionFile())
                .securities(securities)
                .filterChain(filterChain)
                .fundamentalConditions(fundamentalConditions)
                .filterConfig(filterConfig)
                .build();
    }

    private OptionsConfig convertToOptionsConfig(
            StrategyEntry entry,
            Map<String, List<String>> securitiesMap,
            Map<String, Map<String, Object>> presetFilters,
            Map<String, Object> indicatorConfigs) {

        AbstractTradingStrategy strategy = strategyMap.get(entry.getStrategyType());
        Validate.notNull(strategy, "Strategy not found for type: %s", entry.getStrategyType());

        FilterType filterType = FilterType.fromJsonName(entry.getFilterType());
        OptionsStrategyFilter filter = filterType.parseFilter(entry.getFilter());
        Map<String, String> greeks = getGreeks(entry.getStrategyType());
        if (filter != null) {
            filter.setStrategyType(entry.getStrategyType().name());
            filter.setSecuritiesFile(entry.getSecuritiesFile());
            if (entry.getTermType() != null) {
                filter.setTermType(entry.getTermType());
            }
            if (StringUtils.isNotBlank(entry.getSecurities())) {
                filter.setSecurities(entry.getSecurities());
            }
            if (MapUtils.isNotEmpty(greeks)) {
                filter.setGreeks(greeks);
            }
        }

        List<String> securities = securitiesResolver.resolveTargetSymbols(
                entry.getSecuritiesFile(), entry.getSecurities(), securitiesMap, wikipediaFetcher);

        TechnicalFilterChain technicalFilterChain = null;
        if (entry.hasTechnicalFilter()) {
            Map<String, Object> filtersMap = resolveTechnicalFiltersMap(entry.getTechnicalFilters(), presetFilters);
            if (filtersMap != null) {
                technicalFilterChain = filterChainParser.buildFilterChainFromMap(filtersMap, indicatorConfigs);
                if (filter != null) {
                    filter.setTechnicalFilters(filtersMap);
                }
            }
        }

        return OptionsConfig.builder()
                .strategy(strategy)
                .filter(filter)
                .securities(securities)
                .technicalFilterChain(technicalFilterChain)
                .alias(entry.getAlias())
                .termType(entry.getTermType())
                .descriptionFile(entry.getDescriptionFile())
                .maxTradesToSend(entry.getMaxTradesToSend())
                .greeks(greeks)
                .build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveTechnicalFiltersMap(
            Object technicalFilters,
            Map<String, Map<String, Object>> presetFilters) {

        if (technicalFilters instanceof String presetName) {
            Map<String, Object> filtersMap = presetFilters.get(presetName);
            if (filtersMap == null) {
                log.warn("technicalFilters preset '{}' not found in root technicalFilters map", presetName);
                return null;
            }
            return filtersMap;
        }
        return (Map<String, Object>) technicalFilters;
    }
}
