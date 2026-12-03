package com.hemasundar.services;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.PriceDropScreener;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.ScreenerType;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TelegramUtils;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class ScreenerExecutionServiceTest {

    @Mock
    private TechnicalScreener technicalScreener;

    @Mock
    private PriceDropScreener priceDropScreener;

    private ScreenerExecutionService screenerExecutionService;

    @Mock
    private TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService;

    @Mock
    private SupabaseService supabaseService;

    @Mock
    private com.hemasundar.utils.SecuritiesResolver securitiesResolver;

    @Mock
    private StrategyExecutionService strategyExecutionService;

    @Mock
    private com.hemasundar.apis.ThinkOrSwimAPIs ThinkOrSwimAPIs;

    @Mock
    private com.hemasundar.utils.TelegramUtils telegramUtils;

    @Mock
    private com.hemasundar.config.StrategiesConfigLoader strategiesConfigLoader;

    @Mock
    private com.hemasundar.utils.SchwabApiExecutor schwabApiExecutor;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        // Explicit initialization to ensure all mocks are correctly injected into final fields
        screenerExecutionService = new ScreenerExecutionService(
                supabaseService,
                securitiesResolver,
                strategyExecutionService,
                ThinkOrSwimAPIs,
                telegramUtils,
                technicalScreener,
                priceDropScreener,
                strategiesConfigLoader,
                schwabApiExecutor,
                technicalIndicatorPreCalculationService
        );
        
        when(schwabApiExecutor.executeParallel(anyList(), any(), any())).thenAnswer(inv -> {
            List<String> symbols = inv.getArgument(0);
            java.util.function.Function<String, Object> func = inv.getArgument(1);
            List<Object> res = new ArrayList<>();
            for (String s : symbols) {
                res.add(func.apply(s));
            }
            return res;
        });
    }

    @AfterMethod
    public void tearDown() {
    }

    @Test
    public void testExecuteScreeners_PriceDrop() throws IOException {
        ScreenerConfig config = ScreenerConfig.builder()
                .alias("Price Drop Test")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("AAPL"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();

        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), anyInt(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build()));

        screenerExecutionService.executeScreeners(Set.of(0), List.of(config));

        verify(supabaseService, times(1)).saveScreenerResult(any(ScreenerExecutionResult.class));
        verify(telegramUtils, times(1)).sendTechnicalScreenerAlert(anyString(), anyList());
    }

    @Test
    public void testExecuteScreeners_High52WDrop() throws IOException {
        ScreenerConfig config = ScreenerConfig.builder()
                .alias("52W High Drop Test")
                .screenerType(ScreenerType.HIGH_52W_DROP)
                .securities(List.of("TSLA"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();

        when(priceDropScreener.screen52WeekHighDrop(anyList(), anyList(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("TSLA").build()));

        screenerExecutionService.executeScreeners(Set.of(0), List.of(config));

        verify(supabaseService, times(1)).saveScreenerResult(any(ScreenerExecutionResult.class));
    }

    @Test
    public void testExecuteScreeners_EmptySelection() throws IOException {
        screenerExecutionService.executeScreeners(Collections.emptySet(), List.of(ScreenerConfig.builder().screenerType(ScreenerType.PRICE_DROP).build()));
        verify(supabaseService, never()).saveScreenerResult(any());
    }

    @Test
    public void testGetLatestScreenerResults() throws IOException {
        when(supabaseService.getAllLatestScreenerResults()).thenReturn(Collections.emptyList());
        List<ScreenerExecutionResult> results = screenerExecutionService.getLatestScreenerResults();
        assertNotNull(results);
        verify(supabaseService).getAllLatestScreenerResults();
    }

    @Test
    public void testExecuteCustomScreener_Success() throws IOException {
        ScreenerConfig config = ScreenerConfig.builder()
                .alias("Custom Screener Test")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("AAPL"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();
        Map<String, Object> requestParams = Map.of("alias", "Custom Screener Test");

        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), anyInt(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build()));

        screenerExecutionService.executeCustomScreener(config, requestParams);

        verify(supabaseService, times(1)).saveCustomScreenerResult(any(ScreenerExecutionResult.class), anyList(), eq(requestParams));
    }

    @Test
    public void testExecuteCustomScreener_WithCustomResultId() throws IOException {
        ScreenerConfig config = ScreenerConfig.builder()
                .alias("Custom Screener Test")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("AAPL"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();
        Map<String, Object> requestParams = Map.of("alias", "Custom Screener Test");

        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), anyInt(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build()));

        screenerExecutionService.executeCustomScreener(config, requestParams, 42L);

        verify(supabaseService, times(1)).updateCustomScreenerResult(eq(42L), any(ScreenerExecutionResult.class), anyList(), eq(requestParams));
    }

    @Test
    public void testExecuteCustomScreeners_MultipleConfigs() throws IOException {
        ScreenerConfig config1 = ScreenerConfig.builder()
                .alias("Custom Screener 1")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("AAPL"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();
        ScreenerConfig config2 = ScreenerConfig.builder()
                .alias("Custom Screener 2")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("MSFT"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();

        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), anyInt(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build()));

        screenerExecutionService.executeCustomScreeners(
                List.of(config1, config2),
                List.of(Map.of("alias", "Custom Screener 1"), Map.of("alias", "Custom Screener 2")),
                List.of(51L, 52L)
        );

        verify(supabaseService).updateCustomScreenerResult(eq(51L), any(), anyList(), anyMap());
        verify(supabaseService).updateCustomScreenerResult(eq(52L), any(), anyList(), anyMap());
    }

    @Test
    public void testExecuteCustomScreeners_Cancellation() throws IOException {
        ScreenerConfig config1 = ScreenerConfig.builder()
                .alias("Custom Screener 1")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("AAPL"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();
        ScreenerConfig config2 = ScreenerConfig.builder()
                .alias("Custom Screener 2")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("MSFT"))
                .filterChain(com.hemasundar.technical.TechnicalFilterChain.of(com.hemasundar.technical.TechnicalIndicators.builder().build(), com.hemasundar.technical.TechFilterConditions.builder().build()))
                .build();

        when(strategyExecutionService.isCancellationRequested()).thenReturn(false, true);
        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), anyInt(), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build()));

        screenerExecutionService.executeCustomScreeners(
                List.of(config1, config2),
                List.of(Map.of("alias", "Custom Screener 1"), Map.of("alias", "Custom Screener 2")),
                Arrays.asList(51L, 52L)
        );

        verify(supabaseService).updateCustomScreenerResult(eq(51L), any(), anyList(), anyMap());
        verify(supabaseService, never()).updateCustomScreenerResult(eq(52L), any(), anyList(), anyMap());
    }

    @Test
    public void testExecuteCustomScreeners_EmptyList() throws IOException {
        screenerExecutionService.executeCustomScreeners(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        verify(supabaseService, never()).updateCustomScreenerResult(anyLong(), any(), anyList(), anyMap());
    }

    @Test
    public void testGetLatestScreenerResults_EnrichesFilterConfigAndHandlesErrors() throws IOException {
        ScreenerExecutionResult unenriched = ScreenerExecutionResult.builder()
                .screenerName("RSI Screener")
                .screenerId("RSI_OVERSOLD")
                .build();
        ScreenerExecutionResult preEnriched = ScreenerExecutionResult.builder()
                .screenerName("Other")
                .filterConfig(Map.of("existing", true))
                .build();

        ScreenerConfig cfg = ScreenerConfig.builder()
                .alias("RSI Screener")
                .screenerType(ScreenerType.RSI_OVERSOLD)
                .filterConfig(Map.of("rsi", "OVERSOLD"))
                .build();

        when(supabaseService.getAllLatestScreenerResults()).thenReturn(List.of(unenriched, preEnriched));
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL")));
        when(strategiesConfigLoader.loadScreeners(anyMap())).thenReturn(List.of(cfg));

        List<ScreenerExecutionResult> results = screenerExecutionService.getLatestScreenerResults();
        assertEquals(results.size(), 2);
        assertEquals(results.get(0).getFilterConfig(), Map.of("rsi", "OVERSOLD"));
        assertEquals(results.get(1).getFilterConfig(), Map.of("existing", true));

        when(strategiesConfigLoader.loadScreeners(anyMap())).thenThrow(new RuntimeException("load failed"));
        List<ScreenerExecutionResult> fallback = screenerExecutionService.getLatestScreenerResults();
        assertEquals(fallback.size(), 2);
        assertNull(fallback.get(0).getFilterConfig());
    }

    @Test
    public void testExecuteScreeners_TechnicalTypeAndErrorBranches() throws IOException {
        ScreenerConfig emptySecConfig = ScreenerConfig.builder()
                .alias("Empty Sec")
                .screenerType(ScreenerType.RSI_OVERSOLD)
                .securities(Collections.emptyList())
                .build();

        ScreenerConfig failingTechConfig = ScreenerConfig.builder()
                .alias("Failing Tech")
                .screenerType(ScreenerType.RSI_OVERSOLD)
                .securities(List.of("AAPL"))
                .filterChain(TechnicalFilterChain.of(TechnicalIndicators.builder().build(), TechFilterConditions.builder().build()))
                .build();

        TechFilterConditions customDropCond = TechFilterConditions.builder()
                .lookbackDays(5)
                .filterExpressions(List.of(MathExpression.builder()
                        .leftVariable("DROP_PCT")
                        .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                        .rightVariable("8.0")
                        .build()))
                .build();
        ScreenerConfig customDropConfig = ScreenerConfig.builder()
                .alias("Custom Drop")
                .screenerType(ScreenerType.PRICE_DROP)
                .securities(List.of("MSFT"))
                .filterChain(TechnicalFilterChain.of(TechnicalIndicators.builder().build(), customDropCond))
                .build();

        when(technicalScreener.screenStocks(anyList(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("API down"));
        when(priceDropScreener.screenPriceDrop(anyList(), anyList(), eq(5), any(), any()))
                .thenReturn(List.of(TechnicalScreener.ScreeningResult.builder().symbol("MSFT").build()));
        doThrow(new RuntimeException("tg fail")).when(telegramUtils).sendTechnicalScreenerAlert(anyString(), anyList());
        doThrow(new RuntimeException("db fail")).when(supabaseService).saveScreenerResult(any());

        screenerExecutionService.executeScreeners(
                Set.of(0, 1, 2),
                List.of(emptySecConfig, failingTechConfig, customDropConfig));

        verify(strategyExecutionService, times(3))
                .addAlert(eq(ExecutionAlert.Severity.WARNING), anyString(), anyString());
        verify(strategyExecutionService, times(1))
                .addAlert(eq(ExecutionAlert.Severity.ERROR), anyString(), anyString());

        when(strategyExecutionService.isCancellationRequested()).thenReturn(true);
        screenerExecutionService.executeScreeners(Set.of(0), List.of(customDropConfig));
        verify(priceDropScreener, times(1)).screenPriceDrop(anyList(), anyList(), eq(5), any(), any());
    }
}

