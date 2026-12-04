package com.hemasundar.services;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.ExecutionLogEntry;
import com.hemasundar.dto.ExecutionResult;
import com.hemasundar.events.StrategyExecutionCompletedEvent;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.options.strategies.AbstractTradingStrategy;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.pojos.Securities;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TelegramUtils;
import com.hemasundar.utils.VolatilityCalculator;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.context.ApplicationEventPublisher;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class StrategyExecutionServiceTest {

    @Mock
    private SupabaseService supabaseService;

    @Mock
    private SecuritiesResolver securitiesResolver;

    @Mock
    private com.hemasundar.utils.VolatilityCalculator volatilityCalculator;

    @Mock
    private StrategiesConfigLoader strategiesConfigLoader;

    @Mock
    private TechnicalScreener technicalScreener;

    @Mock
    private com.hemasundar.utils.SchwabApiExecutor schwabApiExecutor;

    @InjectMocks
    private StrategyExecutionService strategyExecutionService;

    @Mock
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;

    @Mock
    private FinnHubAPIs finnHubAPIs;

    @Mock
    private TelegramUtils telegramUtils;

    @Mock
    private TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService;

    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    private MockedStatic<FilePaths> mockedFilePaths;
    private MockedStatic<JavaUtils> mockedJavaUtils;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(supabaseService.getMinIVRecords()).thenReturn(20);
        // Explicit initialization to ensure all mocks are correctly injected into final fields
        strategyExecutionService = new StrategyExecutionService(
                supabaseService,
                securitiesResolver,
                ThinkOrSwimAPIs,
                finnHubAPIs,
                telegramUtils,
                technicalScreener,
                volatilityCalculator,
                strategiesConfigLoader,
                schwabApiExecutor,
                technicalIndicatorPreCalculationService,
                eventPublisher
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

        mockedFilePaths = Mockito.mockStatic(FilePaths.class);
        mockedJavaUtils = Mockito.mockStatic(JavaUtils.class);

        // Global dummy API response
        when(ThinkOrSwimAPIs.getOptionChain(anyString()))
                .thenReturn(new OptionChainResponse());

        // Global dummy securities response
        mockedFilePaths.when(() -> FilePaths.readResource(anyString())).thenReturn("securities: []");
        mockedJavaUtils.when(() -> JavaUtils.convertYamlToPojo(anyString(), eq(Securities.class)))
                .thenReturn(new Securities(Collections.emptyList()));

        try {
            when(securitiesResolver.loadSecuritiesMaps()).thenReturn(new HashMap<>());
        } catch (IOException e) {
            // ignore
        }
    }

    @AfterMethod
    public void tearDown() {
        if (mockedFilePaths != null) mockedFilePaths.close();
        if (mockedJavaUtils != null) mockedJavaUtils.close();
    }

    @Test
    public void testGetEnabledStrategies() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(strategiesConfigLoader.load(anyString(), anyMap()))
                .thenReturn(List.of(config));

        List<OptionsConfig> strategies = strategyExecutionService.getEnabledStrategies();
        assertNotNull(strategies);
        assertEquals(strategies.size(), 1);
    }

    @Test
    public void testExecuteStrategiesSuccess() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Test Strategy");
        when(config.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(strategy.getStrategyName()).thenReturn("Test Strategy");
        when(strategy.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.TradeSetup setupSuccess = mock(com.hemasundar.options.models.TradeSetup.class);
        when(setupSuccess.getLegs()).thenReturn(Collections.emptyList());
        when(setupSuccess.getNetCredit()).thenReturn(100.0);
        when(setupSuccess.getMaxLoss()).thenReturn(500.0);
        when(setupSuccess.getReturnOnRisk()).thenReturn(1.0);
        when(setupSuccess.getBreakEvenPrice()).thenReturn(145.0);
        when(setupSuccess.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy.findTrades(any(), any()))
                .thenReturn(List.of(setupSuccess));
        when(config.getStrategy()).thenReturn(strategy);

        when(strategiesConfigLoader.load(anyString(), anyMap()))
                .thenReturn(List.of(config));

        strategyExecutionService.startGlobalExecution("Test");
        ExecutionResult result = strategyExecutionService.executeStrategies(Set.of(0));

        assertNotNull(result);
        assertEquals(result.getResults().size(), 1);
        verify(supabaseService).clearIVStatsCache();
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
    }

    @Test
    public void testExecuteStrategiesNoSelection() throws IOException {
        when(strategiesConfigLoader.load(anyString(), anyMap()))
                .thenReturn(Collections.emptyList());

        strategyExecutionService.startGlobalExecution("Test");
        ExecutionResult result = strategyExecutionService.executeStrategies(Collections.emptySet());

        assertNotNull(result);
        assertEquals(result.getResults().size(), 0);
        assertEquals(result.getTotalTradesFound(), 0);
    }

    @Test
    public void testExecuteStrategiesCancellation() throws IOException {
        OptionsConfig config1 = mock(OptionsConfig.class);
        when(config1.getName()).thenReturn("Strategy 1");
        when(config1.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strategy1 = mock(AbstractTradingStrategy.class);
        when(config1.getStrategy()).thenReturn(strategy1);
        when(strategy1.getStrategyName()).thenReturn("S1");
        when(strategy1.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.TradeSetup setup1 = mock(com.hemasundar.options.models.TradeSetup.class);
        when(setup1.getLegs()).thenReturn(Collections.emptyList());
        when(setup1.getNetCredit()).thenReturn(100.0);
        when(setup1.getMaxLoss()).thenReturn(500.0);
        when(setup1.getReturnOnRisk()).thenReturn(20.0);
        when(setup1.getBreakEvenPrice()).thenReturn(145.0);
        when(setup1.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy1.findTrades(any(), any())).thenAnswer(inv -> {
            strategyExecutionService.cancelExecution();
            return List.of(setup1);
        });

        OptionsConfig config2 = mock(OptionsConfig.class);
        when(config2.getName()).thenReturn("Strategy 2");
        when(config2.getSecurities()).thenReturn(Collections.emptyList());
        AbstractTradingStrategy strategy2 = mock(AbstractTradingStrategy.class);
        when(config2.getStrategy()).thenReturn(strategy2);
        when(strategy2.getStrategyName()).thenReturn("S2");
        when(strategy2.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);

        when(strategiesConfigLoader.load(anyString(), anyMap()))
                .thenReturn(List.of(config1, config2));

        Set<Integer> indices = new LinkedHashSet<>(List.of(0, 1));
        strategyExecutionService.startGlobalExecution("Test");
        ExecutionResult result = strategyExecutionService.executeStrategies(indices);

        // Strategy 1 should finish, but Strategy 2 should be skipped due to
        // cancellation
        assertEquals(result.getResults().size(), 1, "Should have cancelled after first strategy");
        assertTrue(strategyExecutionService.isCancellationRequested());
    }

    @Test
    public void testExecuteCustomStrategy() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Custom");
        when(config.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(config.getStrategy()).thenReturn(strategy);
        when(strategy.getStrategyName()).thenReturn("Custom");
        when(strategy.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.TradeSetup setupCustom = mock(com.hemasundar.options.models.TradeSetup.class);
        when(setupCustom.getLegs()).thenReturn(Collections.emptyList());
        when(setupCustom.getNetCredit()).thenReturn(100.0);
        when(setupCustom.getMaxLoss()).thenReturn(500.0);
        when(setupCustom.getReturnOnRisk()).thenReturn(1.0);
        when(setupCustom.getBreakEvenPrice()).thenReturn(145.0);
        when(setupCustom.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy.findTrades(any(), any()))
                .thenReturn(List.of(setupCustom));

        ExecutionResult result = strategyExecutionService.executeCustomStrategy(config);

        assertNotNull(result);
        assertEquals(result.getResults().size(), 1);
        verify(supabaseService).saveCustomExecutionResult(any(), anyList());
    }

    @Test
    public void testExecuteCustomStrategy_WithCustomResultId_UpdatesExisting() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Custom Update");
        when(config.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(config.getStrategy()).thenReturn(strategy);
        when(strategy.getStrategyName()).thenReturn("Custom Update");
        when(strategy.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.TradeSetup setupCustom = mock(com.hemasundar.options.models.TradeSetup.class);
        when(setupCustom.getLegs()).thenReturn(Collections.emptyList());
        when(setupCustom.getNetCredit()).thenReturn(100.0);
        when(setupCustom.getMaxLoss()).thenReturn(500.0);
        when(setupCustom.getReturnOnRisk()).thenReturn(1.0);
        when(setupCustom.getBreakEvenPrice()).thenReturn(145.0);
        when(setupCustom.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy.findTrades(any(), any())).thenReturn(List.of(setupCustom));

        ExecutionResult result = strategyExecutionService.executeCustomStrategy(config, 77L);

        assertNotNull(result);
        assertEquals(result.getResults().size(), 1);
        verify(supabaseService).updateCustomExecutionResult(eq(77L), any(), anyList());
    }

    @Test
    public void testExecuteCustomStrategies_MultipleConfigs() throws IOException {
        OptionsConfig config1 = mock(OptionsConfig.class);
        when(config1.getName()).thenReturn("Strategy 1");
        when(config1.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strat1 = mock(AbstractTradingStrategy.class);
        when(config1.getStrategy()).thenReturn(strat1);
        when(strat1.getStrategyName()).thenReturn("Strategy 1");
        when(strat1.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        when(strat1.findTrades(any(), any())).thenReturn(Collections.emptyList());

        OptionsConfig config2 = mock(OptionsConfig.class);
        when(config2.getName()).thenReturn("Strategy 2");
        when(config2.getSecurities()).thenReturn(List.of("MSFT"));
        AbstractTradingStrategy strat2 = mock(AbstractTradingStrategy.class);
        when(config2.getStrategy()).thenReturn(strat2);
        when(strat2.getStrategyName()).thenReturn("Strategy 2");
        when(strat2.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.LONG_CALL_LEAP);
        when(strat2.findTrades(any(), any())).thenReturn(Collections.emptyList());

        ExecutionResult result = strategyExecutionService.executeCustomStrategies(
                List.of(config1, config2),
                List.of(101L, 102L)
        );

        assertNotNull(result);
        assertEquals(result.getResults().size(), 2);
        verify(supabaseService).updateCustomExecutionResult(eq(101L), any(), anyList());
        verify(supabaseService).updateCustomExecutionResult(eq(102L), any(), anyList());
        assertFalse(strategyExecutionService.isExecutionRunning());
    }

    @Test
    public void testExecuteCustomStrategies_Cancellation() throws IOException {
        OptionsConfig config1 = mock(OptionsConfig.class);
        when(config1.getName()).thenReturn("Strategy 1");
        when(config1.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strat1 = mock(AbstractTradingStrategy.class);
        when(config1.getStrategy()).thenReturn(strat1);
        when(strat1.getStrategyName()).thenReturn("Strategy 1");
        when(strat1.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        when(strat1.findTrades(any(), any())).thenAnswer(inv -> {
            strategyExecutionService.cancelExecution();
            return Collections.emptyList();
        });

        OptionsConfig config2 = mock(OptionsConfig.class);
        when(config2.getName()).thenReturn("Strategy 2");
        when(config2.getSecurities()).thenReturn(List.of("MSFT"));

        ExecutionResult result = strategyExecutionService.executeCustomStrategies(
                List.of(config1, config2),
                Arrays.asList(101L, 102L)
        );

        assertNotNull(result);
        assertEquals(result.getResults().size(), 1);
        verify(supabaseService).updateCustomExecutionResult(eq(101L), any(), anyList());
        verify(supabaseService, never()).updateCustomExecutionResult(eq(102L), any(), anyList());
        assertFalse(strategyExecutionService.isExecutionRunning());
    }

    @Test
    public void testExecuteCustomStrategies_EmptyList() {
        ExecutionResult result = strategyExecutionService.executeCustomStrategies(Collections.emptyList(), Collections.emptyList());
        assertNull(result);
    }

    @Test
    public void testTechnicalScreeningIntegration() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Tech Strategy");
        when(config.getStrategyId()).thenReturn("Tech Strategy");
        when(config.getSecurities()).thenReturn(List.of("AAPL", "MSFT"));
        when(config.hasTechnicalFilter()).thenReturn(true);

        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(config.getStrategy()).thenReturn(strategy);
        when(strategy.getStrategyName()).thenReturn("Tech");
        when(strategy.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.TradeSetup setupTech = mock(com.hemasundar.options.models.TradeSetup.class);
        when(setupTech.getLegs()).thenReturn(Collections.emptyList());
        when(setupTech.getNetCredit()).thenReturn(100.0);
        when(setupTech.getMaxLoss()).thenReturn(500.0);
        when(setupTech.getReturnOnRisk()).thenReturn(1.0);
        when(setupTech.getBreakEvenPrice()).thenReturn(145.0);
        when(setupTech.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy.findTrades(any(), any()))
                .thenReturn(List.of(setupTech));

        TechnicalScreener.ScreeningResult res = mock(TechnicalScreener.ScreeningResult.class);
        when(res.getSymbol()).thenReturn("AAPL");
        when(technicalScreener.screenStocks(anyList(), any(), any(), anyString()))
                .thenReturn(List.of(res));

        ExecutionResult result = strategyExecutionService.executeCustomStrategy(config);

        assertNotNull(result);
        verify(technicalScreener).screenStocks(eq(List.of("AAPL", "MSFT")), any(), any(), eq("Tech Strategy"));
        // Earnings pull happens upfront for BOTH AAPL and MSFT before technical filter
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
        verify(finnHubAPIs).getEarningsByTicker(eq("MSFT"), any(LocalDate.class));
    }

    @Test
    public void testPullEarningsForSymbols_ForceRefresh() {
        strategyExecutionService.pullEarningsForSymbols(List.of("AAPL", "MSFT", "NVDA"), true);

        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class), eq(true));
        verify(finnHubAPIs).getEarningsByTicker(eq("MSFT"), any(LocalDate.class), eq(true));
        verify(finnHubAPIs).getEarningsByTicker(eq("NVDA"), any(LocalDate.class), eq(true));
    }

    @Test
    public void testExecutionStateGetters() {
        strategyExecutionService.startGlobalExecution("Testing Task");
        assertTrue(strategyExecutionService.isExecutionRunning());
        assertTrue(strategyExecutionService.getExecutionStartTimeMs() > 0);
        assertEquals(strategyExecutionService.getCurrentExecutionTask(), "Testing Task");

        strategyExecutionService.setCurrentExecutionTask("New Task");
        assertEquals(strategyExecutionService.getCurrentExecutionTask(), "New Task");

        strategyExecutionService.finishGlobalExecution();
        assertFalse(strategyExecutionService.isExecutionRunning());
        assertEquals(strategyExecutionService.getCurrentExecutionTask(), "");
    }

    @Test
    public void testCancelExecution() {
        assertFalse(strategyExecutionService.isCancellationRequested());
        strategyExecutionService.startGlobalExecution("Test");
        strategyExecutionService.cancelExecution();
        assertTrue(strategyExecutionService.isCancellationRequested());

        strategyExecutionService.finishGlobalExecution();
        assertFalse(strategyExecutionService.isCancellationRequested());
    }

    @Test
    public void testResultRetrievalMethods() throws IOException {
        when(supabaseService.getRecentCustomExecutions(anyInt())).thenReturn(Collections.emptyList());
        List<?> customResults = strategyExecutionService.getRecentCustomExecutions(5);
        assertNotNull(customResults);
        verify(supabaseService).getRecentCustomExecutions(5);

        when(supabaseService.getAllLatestStrategyResults()).thenReturn(Collections.emptyList());
        List<?> allResults = strategyExecutionService.getAllLatestStrategyResults();
        assertNotNull(allResults);
        verify(supabaseService).getAllLatestStrategyResults();
    }

    @Test
    public void testExecuteStrategies_SharesOptionChainAcrossStrategiesInMicroBatches() throws IOException {
        List<String> twentySymbols = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            twentySymbols.add("SYM" + i);
        }

        OptionsConfig config1 = mock(OptionsConfig.class);
        when(config1.getName()).thenReturn("Strategy 1");
        when(config1.getSecurities()).thenReturn(twentySymbols);
        AbstractTradingStrategy strat1 = mock(AbstractTradingStrategy.class);
        when(config1.getStrategy()).thenReturn(strat1);
        when(strat1.getStrategyName()).thenReturn("Strategy 1");
        when(strat1.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        when(strat1.findTrades(any(), any())).thenReturn(Collections.emptyList());

        OptionsConfig config2 = mock(OptionsConfig.class);
        when(config2.getName()).thenReturn("Strategy 2");
        when(config2.getSecurities()).thenReturn(twentySymbols);
        AbstractTradingStrategy strat2 = mock(AbstractTradingStrategy.class);
        when(config2.getStrategy()).thenReturn(strat2);
        when(strat2.getStrategyName()).thenReturn("Strategy 2");
        when(strat2.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.IRON_CONDOR);
        when(strat2.findTrades(any(), any())).thenReturn(Collections.emptyList());

        when(strategiesConfigLoader.load(anyString(), anyMap()))
                .thenReturn(List.of(config1, config2));

        strategyExecutionService.startGlobalExecution("Test MicroBatch");
        ExecutionResult result = strategyExecutionService.executeStrategies(new LinkedHashSet<>(List.of(0, 1)));

        assertNotNull(result);
        assertEquals(result.getResults().size(), 2);
        // Each of the 20 symbols should have its option chain fetched from Schwab API only ONCE across both strategies
        for (String sym : twentySymbols) {
            verify(ThinkOrSwimAPIs, times(1)).getOptionChain(sym);
        }
    }

    @Test
    public void testStatusSnapshotAlertsAndCrudHelpers() throws IOException {
        strategyExecutionService.clearAlerts();
        Map<String, Object> idle = strategyExecutionService.buildStatusSnapshot();
        assertEquals(idle.get("running"), false);
        assertNull(idle.get("alerts"));

        strategyExecutionService.startGlobalExecution("Batch Task");
        strategyExecutionService.addAlert(ExecutionAlert.Severity.ERROR, "AAPL", "Bad chain");
        strategyExecutionService.addAlert(ExecutionAlert.Severity.ERROR, "MSFT", "Bad chain");
        strategyExecutionService.addAlert(ExecutionAlert.Severity.ERROR, "NVDA", "Bad chain");
        strategyExecutionService.addAlert(ExecutionAlert.Severity.ERROR, "TSLA", "Bad chain");
        strategyExecutionService.addAlert(ExecutionAlert.Severity.WARNING, "FINNHUB", "Rate limited");

        Map<String, Object> running = strategyExecutionService.buildStatusSnapshot();
        assertEquals(running.get("running"), true);
        assertEquals(running.get("currentTask"), "Batch Task");
        List<?> alerts = (List<?>) running.get("alerts");
        assertEquals(alerts.size(), 2);
        ExecutionAlert grouped = (ExecutionAlert) alerts.get(0);
        assertTrue(grouped.getSource().contains("(+1 more)"));

        strategyExecutionService.finishGlobalExecution();
        strategyExecutionService.clearAlerts();
        assertTrue(strategyExecutionService.getAlerts().isEmpty());

        strategyExecutionService.deleteCustomExecution("99");
        verify(supabaseService).deleteCustomExecution("99");

        strategyExecutionService.clearFilterLogs();
        assertNotNull(strategyExecutionService.getFilterLogs());

        when(supabaseService.getAllLatestStrategyResults()).thenThrow(new IOException("db down"));
        assertTrue(strategyExecutionService.getAllLatestStrategyResults().isEmpty());

        strategyExecutionService.pullEarningsForSymbols(Collections.emptyList(), false);
        verify(finnHubAPIs, never()).getEarningsByTicker(anyString(), any(), anyBoolean());

        when(finnHubAPIs.getEarningsByTicker(eq("ERR"), any())).thenThrow(new RuntimeException("finnhub err"));
        strategyExecutionService.pullEarningsForSymbols(List.of("ERR"), false);
    }

    @Test
    public void testExecuteStrategies_PersistenceAndAlertErrorBranches() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Faulty Strategy");
        when(config.getStrategyId()).thenReturn("Faulty Strategy");
        when(config.getSecurities()).thenReturn(List.of("AAPL"));
        when(config.getMaxTradesToSend()).thenReturn(5);
        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(config.getStrategy()).thenReturn(strategy);
        when(strategy.getStrategyName()).thenReturn("Faulty Strategy");
        when(strategy.getStrategyType()).thenReturn(StrategyType.PUT_CREDIT_SPREAD);

        TradeSetup setup = mock(TradeSetup.class);
        when(setup.getLegs()).thenReturn(Collections.emptyList());
        when(setup.getExpiryDate()).thenReturn("2026-06-19");
        when(setup.getNetCredit()).thenReturn(100.0);
        when(setup.getMaxLoss()).thenReturn(500.0);
        when(setup.getReturnOnRisk()).thenReturn(20.0);
        when(setup.getBreakEvenPrice()).thenReturn(145.0);
        when(setup.getBreakEvenPercentage()).thenReturn(3.0);
        when(strategy.findTrades(any(), any())).thenReturn(List.of(setup));

        when(strategiesConfigLoader.load(anyString(), anyMap())).thenReturn(List.of(config));
        doThrow(new RuntimeException("tg err")).when(telegramUtils).sendTradeAlerts(any());
        doThrow(new IOException("supabase err")).when(supabaseService).saveStrategyResult(any());
        doThrow(new RuntimeException("event err")).when(eventPublisher).publishEvent(any(StrategyExecutionCompletedEvent.class));

        strategyExecutionService.startGlobalExecution("Faulty Run");
        ExecutionResult res = strategyExecutionService.executeStrategies(Set.of(0));
        strategyExecutionService.finishGlobalExecution();

        assertEquals(res.getTotalTradesFound(), 1);
        List<ExecutionAlert> alerts = strategyExecutionService.getAlerts();
        assertTrue(alerts.size() >= 3);
    }

    @Test
    public void testExecuteCustomStrategy_PersistenceErrorBranch() throws IOException {
        OptionsConfig config = mock(OptionsConfig.class);
        when(config.getName()).thenReturn("Custom Error");
        when(config.getStrategyId()).thenReturn("Custom Error");
        when(config.getSecurities()).thenReturn(List.of("AAPL"));
        AbstractTradingStrategy strategy = mock(AbstractTradingStrategy.class);
        when(config.getStrategy()).thenReturn(strategy);
        when(strategy.getStrategyName()).thenReturn("Custom Error");
        when(strategy.getStrategyType()).thenReturn(StrategyType.PUT_CREDIT_SPREAD);
        when(strategy.findTrades(any(), any())).thenReturn(Collections.emptyList());

        doThrow(new IOException("update err")).when(supabaseService)
                .updateCustomExecutionResult(eq(77L), any(), anyList());

        ExecutionResult res = strategyExecutionService.executeCustomStrategy(config, 77L);
        assertNotNull(res);
        assertFalse(strategyExecutionService.getAlerts().isEmpty());
    }

    @Test
    public void testTryStartGlobalExecution_AtomicAcquireAndReject() {
        assertTrue(strategyExecutionService.tryStartGlobalExecution("First Task"));
        assertTrue(strategyExecutionService.isExecutionRunning());
        assertFalse(strategyExecutionService.tryStartGlobalExecution("Concurrent Task"));

        strategyExecutionService.finishGlobalExecution();
        assertFalse(strategyExecutionService.isExecutionRunning());
        assertTrue(strategyExecutionService.tryStartGlobalExecution("Second Task"));
    }
}
