package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.PriceHistoryCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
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
import com.hemasundar.technical.TechnicalScreener;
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
import java.util.function.Function;
import java.util.function.Predicate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class AbstractTradingStrategyTest {

    private DummyStrategy strategy;

    @Mock
    private FinnHubAPIs finnHubAPIs;

    @Mock
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;

    private AutoCloseable mocks;

    // A concrete subclass strictly for testing AbstractTradingStrategy logic
    private static class DummyStrategy extends AbstractTradingStrategy {

        public DummyStrategy(FinnHubAPIs finnHubAPIs, ThinkOrSwimAPIs ThinkOrSwimAPIs) {
            super(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, ThinkOrSwimAPIs, java.util.Optional.empty());
        }

        public DummyStrategy(FinnHubAPIs finnHubAPIs, ThinkOrSwimAPIs ThinkOrSwimAPIs, com.hemasundar.services.SupabaseService supabaseService) {
            super(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, ThinkOrSwimAPIs, java.util.Optional.ofNullable(supabaseService));
        }

        @Override
        protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                OptionsStrategyFilter filter) {
            // Simulated dummy trade for successful paths
            return Collections.singletonList(new DummyTrade());
        }

        // Public wrappers to access protected filter methods
        public <T> Predicate<T> callCommonMaxLossFilter(OptionsStrategyFilter filter, Function<T, Double> extractor) {
            return commonMaxLossFilter(filter, extractor);
        }

        public <T> Predicate<T> callCommonMinReturnOnRiskFilter(OptionsStrategyFilter filter, Function<T, Double> pExt,
                Function<T, Double> lExt) {
            return commonMinReturnOnRiskFilter(filter, pExt, lExt);
        }

        public Predicate<TradeSetup> callCommonMaxNetExtrinsicValueToPricePercentageFilter(
                OptionsStrategyFilter filter) {
            return commonMaxNetExtrinsicValueToPricePercentageFilter(filter);
        }

        public Predicate<TradeSetup> callCommonMinNetExtrinsicValueToPricePercentageFilter(
                OptionsStrategyFilter filter) {
            return commonMinNetExtrinsicValueToPricePercentageFilter(filter);
        }

        public <T> Predicate<T> callCommonMaxTotalDebitFilter(OptionsStrategyFilter filter,
                Function<T, Double> extractor) {
            return commonMaxTotalDebitFilter(filter, extractor);
        }

        public <T> Predicate<T> callCommonMaxTotalCreditFilter(OptionsStrategyFilter filter,
                Function<T, Double> extractor) {
            return commonMaxTotalCreditFilter(filter, extractor);
        }

        public <T> Predicate<T> callCommonMinTotalCreditFilter(OptionsStrategyFilter filter,
                Function<T, Double> extractor) {
            return commonMinTotalCreditFilter(filter, extractor);
        }
    }

    // Dummy concrete core model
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
        public List<com.hemasundar.options.models.TradeLeg> getLegs() {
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
        strategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs);
        PriceHistoryCache.getInstance().clear();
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
    }

    @Test
    public void testCommonMaxLossFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMaxLossLimit(100.0);

        Predicate<String> predicate = strategy.callCommonMaxLossFilter(filter, str -> Double.parseDouble(str));

        assertTrue(predicate.test("50.0"));
        assertTrue(predicate.test("100.0"));
        assertFalse(predicate.test("150.0"));
    }

    @Test
    public void testCommonMinReturnOnRiskFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMinReturnOnRisk(10); // 10% min return

        // Return on Risk = profit / maxLoss
        Predicate<Double[]> predicate = strategy.callCommonMinReturnOnRiskFilter(
                filter,
                arr -> arr[0], // profit
                arr -> arr[1] // maxLoss
        );

        assertTrue(predicate.test(new Double[] { 15.0, 100.0 })); // 15% > 10%
        assertTrue(predicate.test(new Double[] { 10.0, 100.0 })); // 10% == 10%
        assertFalse(predicate.test(new Double[] { 5.0, 100.0 })); // 5% < 10%
    }

    @Test
    public void testCommonMaxTotalDebitFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMaxTotalDebit(50.0);
        Predicate<Double> predicate = strategy.callCommonMaxTotalDebitFilter(filter, val -> val);
        assertTrue(predicate.test(20.0));
        assertFalse(predicate.test(60.0));
    }

    @Test
    public void testCommonMaxTotalCreditFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMaxTotalCredit(50.0);
        Predicate<Double> predicate = strategy.callCommonMaxTotalCreditFilter(filter, val -> val);
        assertTrue(predicate.test(20.0));
        assertFalse(predicate.test(60.0));
    }

    @Test
    public void testCommonMinTotalCreditFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMinTotalCredit(50.0);
        Predicate<Double> predicate = strategy.callCommonMinTotalCreditFilter(filter, val -> val);
        assertFalse(predicate.test(20.0));
        assertTrue(predicate.test(60.0));
    }

    @Test
    public void testCommonMaxNetExtrinsicValueToPricePercentageFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMaxNetExtrinsicValueToPricePercentage(5.0);

        Predicate<TradeSetup> predicate = strategy.callCommonMaxNetExtrinsicValueToPricePercentageFilter(filter);

        TradeSetup t1 = mock(TradeSetup.class);
        when(t1.getAnnualizedNetExtrinsicValueToCapitalPercentage()).thenReturn(4.0);
        assertTrue(predicate.test(t1));

        TradeSetup t2 = mock(TradeSetup.class);
        when(t2.getAnnualizedNetExtrinsicValueToCapitalPercentage()).thenReturn(6.0);
        assertFalse(predicate.test(t2));
    }

    @Test
    public void testCommonMinNetExtrinsicValueToPricePercentageFilter() {
        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMinNetExtrinsicValueToPricePercentage(5.0);

        Predicate<TradeSetup> predicate = strategy.callCommonMinNetExtrinsicValueToPricePercentageFilter(filter);

        TradeSetup t1 = mock(TradeSetup.class);
        when(t1.getAnnualizedNetExtrinsicValueToCapitalPercentage()).thenReturn(6.0);
        assertTrue(predicate.test(t1));

        TradeSetup t2 = mock(TradeSetup.class);
        when(t2.getAnnualizedNetExtrinsicValueToCapitalPercentage()).thenReturn(4.0);
        assertFalse(predicate.test(t2));
    }

    @Test
    public void testFindTrades_NoVolatilityThreshold() {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        // minHistoricalVolatility is null by default

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size());
    }

    @Test
    public void testFindTrades_NoExpiryDates() {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Collections.emptyList());

        OptionsStrategyFilter filter = new OptionsStrategyFilter();

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testFindTrades_PullsEarningsEvenWithoutEarningsFilter() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(java.util.Collections.emptyList()); // No earnings filter

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size());
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
    }

    @Test
    public void testFindTrades_PullsEarningsBeforeIVRankFilterRejects() throws Exception {
        com.hemasundar.services.SupabaseService supabaseService = mock(com.hemasundar.services.SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(20.0);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs, supabaseService);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setMinIVRank(80.0); // Rejects AAPL (20.0 < 80.0)

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
        // Earnings pull happens before IV Rank filter
        verify(finnHubAPIs).getEarningsByTicker(eq("AAPL"), any(LocalDate.class));
    }

    @Test
    public void testFindTrades_EarningsFound_SkipsExpiry() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        LocalDate expiry = LocalDate.now().plusDays(30);
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList(expiry.toString()));

        EarningsCalendarResponse earningsResponse = new EarningsCalendarResponse();
        EarningsCalendarResponse.EarningCalendar entry = new EarningsCalendarResponse.EarningCalendar();
        entry.setDate(LocalDate.now().plusDays(15));
        earningsResponse.setEarningsCalendar(Arrays.asList(entry));

        when(finnHubAPIs.getEarningsByTicker(eq("AAPL"), any(LocalDate.class)))
                .thenReturn(earningsResponse);

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(com.hemasundar.utils.MathExpressionParser.parseRules(Arrays.asList("DAYS_TO_NEXT_EARNINGS >= DTE")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty()); // Should skip this expiry
    }

    @Test
    public void testFindTrades_EarningsError_AllowsExpiry() throws Exception {
        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        LocalDate expiry = LocalDate.now().plusDays(30);
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList(expiry.toString()));

        when(finnHubAPIs.getEarningsByTicker(eq("AAPL"), any(LocalDate.class)))
                .thenThrow(new RuntimeException("FinnHub Error"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setEarningsFilterExpressions(com.hemasundar.utils.MathExpressionParser.parseRules(Arrays.asList("DAYS_TO_NEXT_EARNINGS >= DTE")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(1, trades.size()); // Exception should be caught and expiry processed
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_Passes() throws Exception {
        com.hemasundar.cache.TechnicalIndicatorCache.getInstance().clear();

        com.hemasundar.services.SupabaseService supabaseService = mock(com.hemasundar.services.SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(60.0);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(75.0);

        // Put cached technical indicators with HV_RANK = 40.0
        // 75.0 >= 40.0 * 1.5 (60.0) -> true
        com.hemasundar.technical.TechnicalScreener.ScreeningResult screeningResult =
                com.hemasundar.technical.TechnicalScreener.ScreeningResult.builder()
                        .symbol("AAPL")
                        .historicalVolatilityRank(40.0)
                        .build();
        com.hemasundar.cache.TechnicalIndicatorCache.getInstance().put("AAPL", screeningResult);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs, supabaseService);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(com.hemasundar.utils.MathExpressionParser.parseRules(
                Arrays.asList("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);

        List<com.hemasundar.dto.ExecutionLogEntry> logEntries = com.hemasundar.services.FilterLogStore.getInstance().getEntries();
        assertFalse(logEntries.isEmpty());
        com.hemasundar.dto.ExecutionLogEntry lastEntry = logEntries.get(logEntries.size() - 1);
        assertTrue(lastEntry.getFilterStage().contains("IV_PERCENTILE >= HV_RANK"));
        assertNotNull(lastEntry.getDetails());
        assertTrue(lastEntry.getDetails().contains("IV_PERCENTILE: 75.0%"));
        assertTrue(lastEntry.getDetails().contains("HV_RANK: 40.0%"));
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_Fails() throws Exception {
        com.hemasundar.cache.TechnicalIndicatorCache.getInstance().clear();

        com.hemasundar.services.SupabaseService supabaseService = mock(com.hemasundar.services.SupabaseService.class);
        when(supabaseService.getIVRank("AAPL")).thenReturn(60.0);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(50.0);

        // Put cached technical indicators with HV_RANK = 40.0
        // 50.0 >= 40.0 * 1.5 (60.0) -> false
        com.hemasundar.technical.TechnicalScreener.ScreeningResult screeningResult =
                com.hemasundar.technical.TechnicalScreener.ScreeningResult.builder()
                        .symbol("AAPL")
                        .historicalVolatilityRank(40.0)
                        .build();
        com.hemasundar.cache.TechnicalIndicatorCache.getInstance().put("AAPL", screeningResult);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs, supabaseService);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(com.hemasundar.utils.MathExpressionParser.parseRules(
                Arrays.asList("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 0);
    }

    @Test
    public void testFindTrades_CrossVolatilityExpression_FailOpenWhenDataUnavailable() throws Exception {
        com.hemasundar.cache.TechnicalIndicatorCache.getInstance().clear();

        com.hemasundar.services.SupabaseService supabaseService = mock(com.hemasundar.services.SupabaseService.class);
        // Supabase has null IV data
        when(supabaseService.getIVRank("AAPL")).thenReturn(null);
        when(supabaseService.getIVPercentile("AAPL")).thenReturn(null);

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs, supabaseService);

        OptionChainResponse chain = mock(OptionChainResponse.class);
        when(chain.getSymbol()).thenReturn("AAPL");
        when(chain.getExpiryDatesInRange(anyInt(), anyInt(), anyInt())).thenReturn(Arrays.asList("2024-01-01"));

        OptionsStrategyFilter filter = new OptionsStrategyFilter();
        filter.setFilterExpressions(com.hemasundar.utils.MathExpressionParser.parseRules(
                Arrays.asList("IV_PERCENTILE >= HV_RANK * 1.5")));

        List<TradeSetup> trades = customStrategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1); // fail-open allows the trade
    }

    @Test
    public void testIvAndDteAndExpectedMoveAndStrategyNameBranches() throws Exception {
        FilterLogStore.getInstance().clear();
        TechnicalIndicatorCache.getInstance().clear();

        SupabaseService supabase = mock(SupabaseService.class);
        when(supabase.getIVRank("AAPL")).thenReturn(55.0);
        when(supabase.getIVPercentile("AAPL")).thenReturn(85.0);
        when(supabase.getCurrentIV("AAPL")).thenReturn(30.0);

        TechnicalIndicatorCache.getInstance().put("AAPL", TechnicalScreener.ScreeningResult.builder()
                .symbol("AAPL")
                .historicalVolatilityRank(40.0)
                .currentIV(30.0)
                .build());

        DummyStrategy customStrategy = new DummyStrategy(finnHubAPIs, ThinkOrSwimAPIs, supabase);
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
        filter.setMinIVRank(20.0);
        filter.setMaxIVRank(80.0);
        filter.setMinIVPercentile(20.0);
        filter.setMaxIVPercentile(90.0);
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

        // Test IV Percentile rejection and IllegalStateException propagation
        OptionsStrategyFilter failPerc = new OptionsStrategyFilter();
        failPerc.setMinIVPercentile(95.0);
        assertTrue(customStrategy.findTrades(chain, failPerc).isEmpty());

        when(supabase.getIVRank("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveIVRank("AAPL"));
        when(supabase.getIVPercentile("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveIVPercentile("AAPL"));
        when(supabase.getCurrentIV("AAPL")).thenThrow(new IllegalStateException("missing iv-min-records"));
        assertThrows(IllegalStateException.class, () -> customStrategy.resolveCurrentIV("AAPL"));

        // Runtime exceptions fail-open gracefully (doThrow avoids re-evaluating prior stub inside when())
        doThrow(new RuntimeException("transient")).when(supabase).getIVRank("AAPL");
        assertNull(customStrategy.resolveIVRank("AAPL"));
        doThrow(new RuntimeException("transient")).when(supabase).getIVPercentile("AAPL");
        assertNull(customStrategy.resolveIVPercentile("AAPL"));
        doThrow(new RuntimeException("transient")).when(supabase).getCurrentIV("AAPL");
        assertNull(customStrategy.resolveCurrentIV("AAPL"));

        assertNull(customStrategy.resolveExpectedMove(null, "2026-01-02"));
        assertNull(customStrategy.resolveExpectedMove(chain, ""));
    }
}
