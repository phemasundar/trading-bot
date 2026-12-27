package com.hemasundar.config;

import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.options.models.OptionsConfig;
import org.testng.annotations.Test;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import static org.testng.Assert.*;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import static org.mockito.Mockito.*;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.options.strategies.PutCreditSpreadStrategy;
import com.hemasundar.options.strategies.CallCreditSpreadStrategy;
import org.testng.annotations.BeforeMethod;

public class StrategiesConfigLoaderTest {
    private StrategiesConfigLoader configLoader;
    
    @Mock
    private PutCreditSpreadStrategy putStrategy;
    
    @Mock
    private CallCreditSpreadStrategy callStrategy;

    @Mock
    private com.hemasundar.utils.WikipediaSecuritiesFetcher wikipediaFetcher;

    private TechnicalFilterChainParser filterChainParser;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(putStrategy.getStrategyType()).thenReturn(StrategyType.PUT_CREDIT_SPREAD);
        when(callStrategy.getStrategyType()).thenReturn(StrategyType.CALL_CREDIT_SPREAD);

        com.hemasundar.utils.SecuritiesResolver resolver = new com.hemasundar.utils.SecuritiesResolver(wikipediaFetcher);
        filterChainParser = new TechnicalFilterChainParser(new IndicatorPeriodValidator(resolver));
        configLoader = new StrategiesConfigLoader(Arrays.asList(putStrategy, callStrategy), wikipediaFetcher, resolver, filterChainParser);
        configLoader.init(); // Initialize strategyMap
    }

    @Test
    public void testLoad_Success() {
        Map<String, List<String>> securitiesMap = new HashMap<>();
        securitiesMap.put("portfolio", List.of("AAPL", "MSFT"));

        List<OptionsConfig> configs = configLoader.load("test-strategies-config.yml", securitiesMap);

        assertNotNull(configs);
        assertEquals(configs.get(0).getAlias(), "Bullish Puts");
        assertTrue(configs.get(0).getSecurities().contains("AAPL"));
    }

    @Test
    public void testLoad_NotFound() {
        List<OptionsConfig> configs = configLoader.load("non-existent.yml", new HashMap<>());
        assertTrue(configs.isEmpty());
    }

    @Test
    public void testLoad_MalformedJson() {
        List<OptionsConfig> configs = configLoader.load("malformed-strategies-config.yml", new HashMap<>());
        assertNotNull(configs);
    }

    @Test
    public void testLoadScreeners_Success() {
        Map<String, List<String>> securitiesMap = new HashMap<>();
        securitiesMap.put("top100.yaml", List.of("GOOG", "TSLA"));
        
        List<com.hemasundar.technical.ScreenerConfig> screeners = configLoader
                .loadScreeners("test-strategies-config.yml", securitiesMap);
        
        assertNotNull(screeners);
        assertEquals(screeners.get(0).getAlias(), "Bullish Screener");
        assertEquals(screeners.get(0).getSecurities().size(), 2);
    }

    @Test
    public void testLoad_GreeksFromStrategyGreeksConfig() {
        Map<String, List<String>> securitiesMap = new HashMap<>();
        securitiesMap.put("portfolio", List.of("AAPL", "MSFT"));

        List<OptionsConfig> configs = configLoader.load("test-strategies-config.yml", securitiesMap);

        assertNotNull(configs);
        OptionsConfig config = configs.get(0);
        assertNotNull(config.getGreeks());
        assertEquals(config.getGreeks().get("delta"), "positive");
        assertEquals(config.getGreeks().get("gamma"), "negative");
        assertEquals(config.getGreeks().get("theta"), "positive");
        assertEquals(config.getGreeks().get("vega"), "negative");

        assertNotNull(config.getFilter());
        assertEquals(config.getFilter().getGreeks(), config.getGreeks());
    }

    @Test
    public void testLoad_AppliesIncludeOnlyAndExcludeIf() {
        Map<String, List<String>> securitiesMap = new HashMap<>();
        securitiesMap.put("top100", List.of("AAPL", "MSFT", "TSLA", "NVDA"));

        List<OptionsConfig> configs = configLoader.load("test-strategies-symbol-filters.yml", securitiesMap);
        assertEquals(configs.size(), 2);
        assertEquals(configs.get(0).getSecurities(), List.of("AAPL", "MSFT"));
        assertEquals(configs.get(1).getSecurities(), List.of("MSFT"));
    }

    @Test
    public void testGetGreeks_AllStrategyTypesConfigured() {
        Map<String, String> pcsGreeks = configLoader.getGreeks(StrategyType.PUT_CREDIT_SPREAD);
        assertNotNull(pcsGreeks);
        assertEquals(pcsGreeks.get("delta"), "positive");
        assertEquals(pcsGreeks.get("gamma"), "negative");
        assertEquals(pcsGreeks.get("theta"), "positive");
        assertEquals(pcsGreeks.get("vega"), "negative");

        Map<String, String> ccsGreeks = configLoader.getGreeks(StrategyType.CALL_CREDIT_SPREAD);
        assertNotNull(ccsGreeks);
        assertEquals(ccsGreeks.get("delta"), "negative");

        Map<String, String> icGreeks = configLoader.getGreeks(StrategyType.IRON_CONDOR);
        assertNotNull(icGreeks);
        assertEquals(icGreeks.get("delta"), "neutral");
    }

    @Test
    public void testTechnicalFilterValidation_AllowedSma_Success() {
        Map<String, Object> filters = Map.of(
                "SIMPLE_MOVING_AVERAGE", Map.of("conditions", List.of("SMA20 >= SMA50"))
        );
        com.hemasundar.technical.TechnicalFilterChain chain = filterChainParser.parseTechnicalFilters(filters);
        assertNotNull(chain);
        assertNotNull(chain.getIndicators().getMaFilters().get(20));
        assertNotNull(chain.getIndicators().getMaFilters().get(50));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*SMA period 17 is not configured.*")
    public void testTechnicalFilterValidation_UnconfiguredSma_ThrowsException() {
        Map<String, Object> filters = Map.of(
                "SIMPLE_MOVING_AVERAGE", Map.of("conditions", List.of("SMA17 >= SMA50"))
        );
        filterChainParser.parseTechnicalFilters(filters);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*EMA period 15 is not configured.*")
    public void testTechnicalFilterValidation_UnconfiguredEma_ThrowsException() {
        Map<String, Object> filters = Map.of(
                "EXP_MOVING_AVERAGE", Map.of("conditions", List.of("EMA15 >= EMA21"))
        );
        filterChainParser.parseTechnicalFilters(filters);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Volume SMA period 30 is not configured.*")
    public void testTechnicalFilterValidation_UnconfiguredVolumeSma_ThrowsException() {
        Map<String, Object> filters = Map.of(
                "DOLLAR_VOLUME", Map.of("conditions", List.of("DOLLAR_VOLUME >= VOLUME_SMA30"))
        );
        filterChainParser.parseTechnicalFilters(filters);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*High/Drop period 10 is not configured.*")
    public void testTechnicalFilterValidation_UnconfiguredHighPeriod_ThrowsException() {
        Map<String, Object> filters = Map.of(
                "PRICE_DROP", Map.of("conditions", List.of("HIGH_10D >= PRICE"))
        );
        filterChainParser.parseTechnicalFilters(filters);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*RSI period 7 is not configured.*")
    public void testTechnicalFilterValidation_UnconfiguredRsiPeriod_ThrowsException() {
        Map<String, Object> filters = Map.of(
                "RSI", Map.of("config", Map.of("period", 7), "condition", "OVERSOLD")
        );
        filterChainParser.parseTechnicalFilters(filters);
    }

    @Test
    public void testProductionStrategiesConfig_AllStrategiesLoadAndFiltersParseProperly() {
        List<com.hemasundar.options.strategies.AbstractTradingStrategy> allStrategies = Arrays.stream(StrategyType.values())
                .map(type -> {
                    com.hemasundar.options.strategies.AbstractTradingStrategy mockStrategy = mock(com.hemasundar.options.strategies.AbstractTradingStrategy.class);
                    when(mockStrategy.getStrategyType()).thenReturn(type);
                    return mockStrategy;
                })
                .collect(java.util.stream.Collectors.toList());

        com.hemasundar.utils.SecuritiesResolver fullResolver = new com.hemasundar.utils.SecuritiesResolver(wikipediaFetcher);
        StrategiesConfigLoader fullLoader = new StrategiesConfigLoader(
                allStrategies, wikipediaFetcher, fullResolver, new TechnicalFilterChainParser(new IndicatorPeriodValidator(fullResolver)));
        fullLoader.init();

        Map<String, List<String>> securitiesMap = Map.of(
                "portfolio", List.of("AAPL"),
                "top100", List.of("MSFT"),
                "tracking", List.of("GOOG"),
                "2026", List.of("TSLA")
        );

        List<OptionsConfig> configs = fullLoader.load(com.hemasundar.utils.FilePaths.strategiesConfig, securitiesMap);
        assertNotNull(configs);
        assertFalse(configs.isEmpty(), "Production strategies-config.yml must load enabled strategies");

        for (OptionsConfig config : configs) {
            com.hemasundar.options.models.OptionsStrategyFilter filter = config.getFilter();
            assertNotNull(filter, "Filter should not be null for " + config.getName());
            if (org.apache.commons.collections4.CollectionUtils.isNotEmpty(filter.getConditions())) {
                assertNotNull(filter.getFilterExpressions(), "filterExpressions should not be null for " + config.getName());
                assertFalse(filter.getFilterExpressions().isEmpty(),
                        "filterExpressions must be parsed for " + config.getName());
                assertEquals(filter.getFilterExpressions().size(), filter.getConditions().size(),
                        "All conditions must be parsed for " + config.getName());
            }
        }

        List<com.hemasundar.technical.ScreenerConfig> screeners = fullLoader.loadScreeners(com.hemasundar.utils.FilePaths.strategiesConfig, securitiesMap);
        assertNotNull(screeners);
        assertFalse(screeners.isEmpty(), "Production screeners must load");
        boolean foundDollarVolume = screeners.stream()
                .filter(s -> s.getFilterChain() != null && s.getFilterChain().getConditions() != null)
                .flatMap(s -> s.getFilterChain().getConditions().getFilterExpressions().stream())
                .anyMatch(e -> "DOLLAR_VOLUME".equals(e.getLeftVariable()) && "50000000".equals(e.getRightVariable()));
        assertTrue(foundDollarVolume, "Production screeners must contain parsed DOLLAR_VOLUME >= 50000000 expression");
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unknown filter variable.*")
    public void testFilterParser_UnknownVariable_ThrowsException() {
        com.hemasundar.options.models.CreditSpreadFilter filter = new com.hemasundar.options.models.CreditSpreadFilter();
        filter.setConditions(List.of("INVALID_METRIC >= 10"));
        com.hemasundar.utils.FilterParser.initFilterExpressions(filter);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unknown leg filter variable.*")
    public void testFilterParser_UnknownLegVariable_ThrowsException() {
        com.hemasundar.options.models.CreditSpreadFilter filter = new com.hemasundar.options.models.CreditSpreadFilter();
        com.hemasundar.options.models.LegFilter leg = new com.hemasundar.options.models.LegFilter();
        leg.setConditions(List.of("MAX_LOSS <= 100"));
        filter.setShortLeg(leg);
        com.hemasundar.utils.FilterParser.initFilterExpressions(filter);
    }
}
