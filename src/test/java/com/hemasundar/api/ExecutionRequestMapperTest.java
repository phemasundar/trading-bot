package com.hemasundar.api;

import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.config.TechnicalFilterChainParser;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.CustomScreenerRequest;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.strategies.PutCreditSpreadStrategy;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.ScreenerType;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;

public class ExecutionRequestMapperTest {

    @Mock
    private StrategiesConfigLoader strategiesConfigLoader;
    @Mock
    private SecuritiesResolver securitiesResolver;
    @Mock
    private TechnicalFilterChainParser technicalFilterChainParser;

    private ExecutionRequestMapper mapper;

    @BeforeMethod
    public void setUp() throws IOException {
        MockitoAnnotations.openMocks(this);
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class));
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class), anyMap());
        mapper = new ExecutionRequestMapper(strategiesConfigLoader, securitiesResolver, technicalFilterChainParser);
    }

    @Test
    public void testBuildOptionsConfig_InlineAndTechnicalFilters() throws IOException {
        PutCreditSpreadStrategy strategy = mock(PutCreditSpreadStrategy.class);
        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().build(), TechFilterConditions.builder().build());
        when(strategiesConfigLoader.getStrategy(StrategyType.PUT_CREDIT_SPREAD)).thenReturn(strategy);
        when(technicalFilterChainParser.parseTechnicalFilters(anyMap())).thenReturn(chain);

        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .alias("Custom PCS")
                .securities("AAPL, MSFT")
                .maxTradesToSend(15)
                .filter(Map.of("targetDTE", 30))
                .technicalFilters(Map.of("rsi", Map.of("period", 14, "max", 35)))
                .build();

        OptionsConfig config = mapper.buildOptionsConfig(req);
        assertEquals(config.getAlias(), "Custom PCS");
        assertEquals(config.getSecurities(), List.of("AAPL", "MSFT"));
        assertEquals(config.getMaxTradesToSend(), 15);
        assertEquals(config.getTechnicalFilterChain(), chain);
        assertEquals(config.getFilter().getStrategyType(), "PUT_CREDIT_SPREAD");
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testBuildOptionsConfig_InvalidStrategyType() throws IOException {
        mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("NOT_A_STRATEGY")
                .securities("AAPL")
                .build());
    }

    @Test
    public void testBuildOptionsConfig_IncludeOnlyAndExcludeIf() throws IOException {
        PutCreditSpreadStrategy strategy = mock(PutCreditSpreadStrategy.class);
        when(strategiesConfigLoader.getStrategy(StrategyType.PUT_CREDIT_SPREAD)).thenReturn(strategy);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("top100", List.of("AAPL", "MSFT", "TSLA", "NVDA")));

        OptionsConfig excluded = mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securitiesFile("top100")
                .filter(Map.of("excludeIf", List.of("TSLA", "nvda")))
                .build());
        assertEquals(excluded.getSecurities(), List.of("AAPL", "MSFT"));

        OptionsConfig included = mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securitiesFile("top100")
                .filter(Map.of("includeOnly", "MSFT, AAPL, GOOG", "excludeIf", "MSFT"))
                .build());
        assertEquals(included.getSecurities(), List.of("AAPL"));

        OptionsConfig standaloneInclude = mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .filter(Map.of("includeOnly", List.of("AMD", "NVDA")))
                .build());
        assertEquals(standaloneInclude.getSecurities(), List.of("AMD", "NVDA"));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*No target securities remain.*")
    public void testBuildOptionsConfig_AllSymbolsExcluded() throws IOException {
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("top100", List.of("TSLA", "NVDA")));
        mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securitiesFile("top100")
                .filter(Map.of("excludeIf", List.of("TSLA", "NVDA")))
                .build());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testBuildOptionsConfig_EmptySymbols() throws IOException {
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Collections.emptyMap());
        mapper.buildOptionsConfig(CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .build());
    }

    @Test
    public void testLoadStoredCustomStrategyBatchRequests() {
        StrategyResult valid = StrategyResult.builder()
                .strategyId("42")
                .strategyName("Saved PCS")
                .filterConfig(Map.of(
                        "strategyType", "PUT_CREDIT_SPREAD",
                        "securities", "AAPL",
                        "technicalFilters", Map.of("rsi", Map.of("period", 14))))
                .build();
        StrategyResult invalidStrategy = StrategyResult.builder()
                .strategyId("abc")
                .filterConfig(Collections.emptyMap())
                .build();
        StrategyResult nullConfig = StrategyResult.builder()
                .strategyId("99")
                .filterConfig(null)
                .build();

        List<CustomExecuteRequest> requests = mapper.loadStoredCustomStrategyBatchRequests(
                List.of(valid, invalidStrategy, nullConfig));
        assertEquals(requests.size(), 1);
        assertEquals(requests.get(0).getCustomResultId(), Long.valueOf(42L));
        assertEquals(requests.get(0).getStrategyType(), "PUT_CREDIT_SPREAD");
        assertEquals(requests.get(0).getSecurities(), "AAPL");
        assertNotNull(requests.get(0).getTechnicalFilters());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testLoadStoredCustomStrategyBatchRequests_Empty() {
        mapper.loadStoredCustomStrategyBatchRequests(Collections.emptyList());
    }

    @Test
    public void testBuildScreenerConfigAndParams() throws IOException {
        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().build(), TechFilterConditions.builder().build());
        when(technicalFilterChainParser.parseTechnicalFilters(anyMap())).thenReturn(chain);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("top100", List.of("NVDA")));

        CustomScreenerRequest req = new CustomScreenerRequest();
        req.setScreenerType("RSI_OVERSOLD");
        req.setSecuritiesFile("top100");
        req.setTechnicalFilters(Map.of("rsi", Map.of("period", 14, "max", 30)));

        ScreenerConfig config = mapper.buildScreenerConfig(req);
        assertEquals(config.getScreenerType(), ScreenerType.RSI_OVERSOLD);
        assertEquals(config.getAlias(), ScreenerType.RSI_OVERSOLD.getDisplayName());
        assertEquals(config.getSecurities(), List.of("NVDA"));
        assertEquals(config.getFilterChain(), chain);
        assertEquals(config.getFilterConfig().get("securitiesFile"), "top100");
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testBuildScreenerConfig_InvalidType() throws IOException {
        CustomScreenerRequest req = new CustomScreenerRequest();
        req.setScreenerType("INVALID_SCREENER");
        mapper.buildScreenerConfig(req);
    }

    @Test
    public void testLoadStoredScreenerBatchRequests() {
        ScreenerExecutionResult valid = ScreenerExecutionResult.builder()
                .screenerId("77")
                .filterConfig(Map.of(
                        "screenerType", "RSI_OVERSOLD",
                        "alias", "Oversold Scan",
                        "securities", "QQQ",
                        "technicalFilters", Map.of("rsi", Map.of("period", 14))))
                .build();
        ScreenerExecutionResult nonNumeric = ScreenerExecutionResult.builder()
                .screenerId("default")
                .filterConfig(Map.of("screenerType", "PRICE_DROP", "securities", "SPY"))
                .build();
        ScreenerExecutionResult emptyParams = ScreenerExecutionResult.builder()
                .screenerId("10")
                .filterConfig(Collections.emptyMap())
                .build();

        List<CustomScreenerRequest> result = mapper.loadStoredScreenerBatchRequests(
                List.of(valid, nonNumeric, emptyParams));
        assertEquals(result.size(), 2);
        assertEquals(result.get(0).getCustomResultId(), Long.valueOf(77L));
        assertNotNull(result.get(0).getTechnicalFilters());
        assertNull(result.get(1).getCustomResultId());
    }
}
