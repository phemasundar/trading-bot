package com.hemasundar.options.strategies;


import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.dto.ExecutionLogEntry;
import com.hemasundar.options.expectedmove.ExpectedMoveCalculator;
import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import com.hemasundar.options.expectedmove.ExpectedMoveTier;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeLeg;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.SupabaseService;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.StrategyTestUtils;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class AbstractTradingStrategyTest {

    private DummyStrategy strategy;

    @Mock
    private FinnHubAPIs finnHubAPIs;

    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    private AutoCloseable mocks;

    private static class DummyStrategy extends AbstractTradingStrategy {

        DummyStrategy(FinnHubAPIs finnHubAPIs, ThinkOrSwimAPIs thinkOrSwimAPIs) {
            super(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
            setTechnicalIndicatorCache(new TechnicalIndicatorCache());
        }

        DummyStrategy(FinnHubAPIs finnHubAPIs, ThinkOrSwimAPIs thinkOrSwimAPIs, SupabaseService supabaseService) {
            super(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, Optional.ofNullable(supabaseService));
            setTechnicalIndicatorCache(new TechnicalIndicatorCache());
        }

        @Override
        protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                                   OptionsStrategyFilter filter) {
            return Collections.singletonList(new DummyTrade());
        }
    }

    private static class DummyTrade implements TradeSetup {
        private ExpectedMoveResult expectedMove;

        @Override
        public ExpectedMoveResult getExpectedMove() {
            return expectedMove;
        }

        @Override
        public void setExpectedMove(ExpectedMoveResult expectedMove) {
            this.expectedMove = expectedMove;
        }

        @Override
        public double getNetCredit() {
            return 0;
        }

        @Override
        public double getMaxLoss() {
            return 0;
        }

        @Override
        public double getReturnOnRisk() {
            return 0;
        }

        @Override
        public double getBreakEvenPrice() {
            return 0;
        }

        @Override
        public double getBreakEvenPercentage() {
            return 0;
        }

        @Override
        public String getExpiryDate() {
            return null;
        }

        @Override
        public double getCurrentPrice() {
            return 0;
        }

        @Override
        public int getDaysToExpiration() {
            return 0;
        }

        @Override
        public List<TradeLeg> getLegs() {
            return null;
        }

        @Override
        public double getNetExtrinsicValue() {
            return 0;
        }
    }

    @BeforeMethod
    public void setup() {
        mocks = MockitoAnnotations.openMocks(this);
        strategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs);
    }

    @AfterMethod
    public void teardown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    public void testGetStrategyName() {
        assertEquals(StrategyType.PUT_CREDIT_SPREAD.getDisplayName(), strategy.getStrategyName());
        assertEquals(StrategyType.PUT_CREDIT_SPREAD.getDisplayName(), strategy.getStrategyName(null));
    }

    @Test
    public void testFindTrades_NoVolatilityThreshold() {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size());
    }

    @Test
    public void testFindTrades_NoExpiryDates() {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(Collections.emptyList());

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testFindTrades_PullsEarningsEvenWithoutEarningsFilter() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(Collections.emptyList());

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size());
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
    }

    @Test
    public void testFindTrades_PullsEarningsBeforeIVRankExpressionRejects() throws Exception {
        SupabaseService supabaseService = mock(SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(20.0);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs, supabaseService);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("IV_RANK >= 80")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
    }

    @Test
    public void testFindTrades_EarningsFound_SkipsExpiry() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        LocalDate expiry = LocalDate.now().plusDays(30);
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of(expiry.toString()));

        EarningsCalendarResponse earningsResponse = new EarningsCalendarResponse();
        EarningsCalendarResponse.EarningCalendar entry = new EarningsCalendarResponse.EarningCalendar();
        entry.setDate(LocalDate.now().plusDays(15));
        earningsResponse.setEarningsCalendar(List.of(entry));

        when(finnHubAPIs.getEarningsByTicker(eq("AAPL"), any(LocalDate.class)))
                .thenReturn(earningsResponse);

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(MathExpressionParser.parseRules(List.of("DAYS_TO_NEXT_EARNINGS >= DTE")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testFindTrades_EarningsError_AllowsExpiry() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        LocalDate expiry = LocalDate.now().plusDays(30);
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of(expiry.toString()));

        when(finnHubAPIs.getEarningsByTicker(eq("AAPL"), any(LocalDate.class)))
                .thenThrow(new RuntimeException("FinnHub Error"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(MathExpressionParser.parseRules(List.of("DAYS_TO_NEXT_EARNINGS >= DTE")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size());
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_Passes() throws Exception {
        SupabaseService supabaseService = mock(SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(60.0);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(75.0);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs, supabaseService);
        customStrategy.getTechnicalIndicatorCache().clear();
        customStrategy.getFilterLogStore().clear();

        ScreeningResult screeningResult = ScreeningResult.builder()
                .symbol("AAPL")
                .historicalVolatilityRank(40.0)
                .build();
        customStrategy.getTechnicalIndicatorCache().put("AAPL", screeningResult);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(MathExpressionParser.parseRules(
                Arrays.asList("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);

        List<ExecutionLogEntry> logEntries = customStrategy.getFilterLogStore().getEntries();
        assertFalse(logEntries.isEmpty());
        ExecutionLogEntry lastEntry = logEntries.get(logEntries.size() - 1);
        assertTrue(lastEntry.getFilterStage().contains("IV_PERCENTILE >= HV_RANK"));
        assertNotNull(lastEntry.getDetails());
        assertTrue(lastEntry.getDetails().contains("IV_PERCENTILE: 75.0%"));
        assertTrue(lastEntry.getDetails().contains("HV_RANK: 40.0%"));
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_Fails() throws Exception {
        SupabaseService supabaseService = mock(SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(60.0);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(50.0);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs, supabaseService);
        customStrategy.getTechnicalIndicatorCache().clear();

        ScreeningResult screeningResult = ScreeningResult.builder()
                .symbol("AAPL")
                .historicalVolatilityRank(40.0)
                .build();
        customStrategy.getTechnicalIndicatorCache().put("AAPL", screeningResult);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(MathExpressionParser.parseRules(
                List.of("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 0);
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_FailOpenWhenDataUnavailable() throws Exception {
        SupabaseService supabaseService = mock(SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(null);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(null);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs, supabaseService);
        customStrategy.getTechnicalIndicatorCache().clear();

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesMatching(anyInt(), anyList())).thenReturn(List.of("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(MathExpressionParser.parseRules(
                List.of("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);
    }

    @Test
    public void testIvAndDteAndExpectedMoveAndStrategyNameBranches() throws Exception {
        SupabaseService supabase = mock(SupabaseService.class);
        when(supabase.getIVRank("AAPL")).thenReturn(55.0);
        when(supabase.getIVPercentile("AAPL")).thenReturn(85.0);
        when(supabase.getCurrentIV("AAPL")).thenReturn(30.0);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, thinkOrSwimAPIs, supabase);
        customStrategy.getFilterLogStore().clear();
        customStrategy.getTechnicalIndicatorCache().clear();

        customStrategy.getTechnicalIndicatorCache().put("AAPL", ScreeningResult.builder()
                .symbol("AAPL")
                .historicalVolatilityRank(40.0)
                .currentIV(30.0)
                .build());
        ExpectedMoveCalculator mockEmCalc = mock(ExpectedMoveCalculator.class);
        when(mockEmCalc.calculateExpectedMoveWaterfall(any(), any(), any(), any(), any()))
                .thenReturn(ExpectedMoveResult.builder()
                        .valid(true)
                        .lowerBound(140.0)
                        .upperBound(160.0)
                        .tierUsed(ExpectedMoveTier.TIER_2_ATM_STRADDLE)
                        .reason("ok")
                        .build());
        customStrategy.setExpectedMoveCalculator(mockEmCalc);

        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 4.9, 5.0, 0.5, false);

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setStrategyId("Custom Strategy ID");
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of(
                "DTE >= 20",
                "IV_RANK >= 50",
                "IV_PERCENTILE >= HV_RANK",
                "CURRENT_IV >= 20",
                "MAX_LOSS <= 1000")));

        assertEquals(customStrategy.getStrategyName(filter), "Custom Strategy ID");
        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);
        assertNotNull(trades.get(0).getExpectedMove());

        // Test targetDTE without DTE expressions
        OptionsStrategyFilter targetOnly = new OptionsStrategyFilter();
        targetOnly.setTargetDTE(30);
        assertEquals(customStrategy.findTrades(chain, targetOnly).size(), 1);

        // Test DTE expressions without targetDTE
        OptionsStrategyFilter dteExprOnly = new OptionsStrategyFilter();
        dteExprOnly.setFilterExpressions(MathExpressionParser.parseRules(List.of("DTE >= 20", "DTE <= 40")));
        assertEquals(customStrategy.findTrades(chain, dteExprOnly).size(), 1);

        when(supabase.getIVRank("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveIVRank("AAPL"));
        when(supabase.getIVPercentile("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveIVPercentile("AAPL"));
        when(supabase.getCurrentIV("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveCurrentIV("AAPL"));

        doThrow(new RuntimeException("transient")).when(supabase).getIVRank("AAPL");
        assertNull(customStrategy.resolveIVRank("AAPL"));
        doThrow(new RuntimeException("transient")).when(supabase).getIVPercentile("AAPL");
        assertNull(customStrategy.resolveIVPercentile("AAPL"));
        doThrow(new RuntimeException("transient")).when(supabase).getCurrentIV("AAPL");
        assertNull(customStrategy.resolveCurrentIV("AAPL"));

        assertNull(customStrategy.resolveExpectedMove(null, "2026-01-02"));
        assertNull(customStrategy.resolveExpectedMove(chain, ""));
        assertNull(strategy.resolveCurrentIV("AAPL"));
        assertNull(strategy.resolveIVRank("AAPL"));
        assertNull(strategy.resolveIVPercentile("AAPL"));
    }
}
