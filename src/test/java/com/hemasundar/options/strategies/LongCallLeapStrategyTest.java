package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.LongCallLeap;
import com.hemasundar.options.models.LongCallLeapFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.StrategyTestUtils;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class LongCallLeapStrategyTest {

    private LongCallLeapStrategy strategy;
    private OptionChainResponse mockChain;

    @Mock
    private FinnHubAPIs finnHubAPIs;

    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new LongCallLeapStrategy(StrategyType.LONG_CALL_LEAP, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
        mockChain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        StrategyTestUtils.addOption(mockChain, "2026-06-19", 400, 140.0, 19.50, 20.00, 0.70, false);
        StrategyTestUtils.addOption(mockChain, "2026-06-19", 400, 150.0, 9.50, 10.00, 0.50, false);
    }

    @Test
    public void testFindValidTrades_Success() {
        LongCallLeapFilter filter = new LongCallLeapFilter();
        filter.setTargetDTE(400);

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertEquals(trades.size(), 2);
        assertTrue(trades.get(0) instanceof LongCallLeap);
    }

    @Test
    public void testFindTrades_StrictLimit() {
        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DTE >= 300", "DTE <= 500")))
                .topTradesCount(1)
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertNotNull(trades);
        assertEquals(trades.size(), 1);
    }

    @Test
    public void testFindTrades_WithRelaxation() {
        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300", "DTE <= 500", "COST_SAVINGS_PCT >= 99", "BREAKEVEN_CAGR <= 0", "OPTION_PRICE_PCT <= 1")))
                .topTradesCount(2)
                .relaxationPriority(List.of("BREAKEVEN_CAGR", "OPTION_PRICE_PCT", "COST_SAVINGS_PCT"))
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertNotNull(trades);
        assertEquals(trades.size(), 2);
    }

    @Test
    public void testFindTrades_NoRelaxationConfigured() {
        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300", "DTE <= 500", "COST_SAVINGS_PCT >= 99")))
                .topTradesCount(2)
                .relaxationPriority(null)
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertEquals(trades.size(), 0);
    }

    @Test
    public void testCustomSortPriority() {
        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DTE >= 300", "DTE <= 500")))
                .topTradesCount(10)
                .sortPriority(Arrays.asList("optionPricePercent", "breakevenCAGR"))
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertNotNull(trades);
        assertTrue(trades.size() > 0);
    }

    @Test
    public void testOptionPricePctFilter_RejectsExpensiveOptions() {
        StrategyTestUtils.addOption(mockChain, "2026-06-19", 400, 5.0, 144.50, 145.00, 1.00, false);

        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300", "DTE <= 500", "OPTION_PRICE_PCT <= 50")))
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertNotNull(trades);
        assertEquals(trades.size(), 2);
        for (TradeSetup trade : trades) {
            LongCallLeap leap = (LongCallLeap) trade;
            assertTrue(leap.getOptionPricePercent() <= 50.0);
            assertNotEquals(leap.getLongCall().getStrikePrice(), 5.0);
        }
    }

    @Test
    public void testOptionPricePctFilter_StrictThreshold() {
        LongCallLeapFilter filter = LongCallLeapFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300", "DTE <= 500", "OPTION_PRICE_PCT <= 10.0")))
                .build();

        List<TradeSetup> trades = strategy.findTrades(mockChain, filter);
        assertNotNull(trades);
        assertEquals(trades.size(), 1);
        LongCallLeap leap = (LongCallLeap) trades.get(0);
        assertEquals(leap.getLongCall().getStrikePrice(), 150.0);
        assertEquals(leap.getOptionPrice(), 10.0, 0.001);
        assertEquals(leap.getOptionPricePercent(), (10.0 / 150.0) * 100.0, 0.001);
    }

    @Test
    public void testAllExpressionFiltersRelaxationAndSortBranches() {
        OptionChainResponse empty = StrategyTestUtils.createMockChain("AAPL", 150.0);
        assertTrue(strategy.findValidTrades(empty, "2026-06-19", new LongCallLeapFilter()).isEmpty());

        mockChain.getCallExpDateMap().values().forEach(m -> m.values().forEach(list -> list.forEach(o -> {
            o.setTotalVolume(100);
            o.setOpenInterest(100);
        })));

        LegFilter leg = LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "OPEN_INTEREST >= 1")))
                .build();

        LongCallLeapFilter allFilters = LongCallLeapFilter.builder()
                .longCall(leg)
                .marginInterestRate(5.0)
                .savingsInterestRate(4.0)
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300",
                        "DTE <= 500",
                        "OPTION_PRICE_PCT <= 50",
                        "MAX_LOSS <= 5000",
                        "BREAKEVEN_CAGR <= 100",
                        "COST_SAVINGS_PCT >= -500",
                        "BREAK_EVEN_PCT <= 50")))
                .sortPriority(Arrays.asList("unknownField", "daysToExpiration", "costSavingsPercent"))
                .build();

        List<TradeSetup> strict = strategy.findTrades(mockChain, allFilters);
        assertEquals(strict.size(), 2);

        LongCallLeapFilter impossibleExprRelax = LongCallLeapFilter.builder()
                .topTradesCount(2)
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DTE >= 300",
                        "DTE <= 500",
                        "BREAKEVEN_CAGR <= 0.01",
                        "OPTION_PRICE_PCT <= 0.01",
                        "COST_SAVINGS_PCT >= 999")))
                .relaxationPriority(Arrays.asList("BREAKEVEN_CAGR", "OPTION_PRICE_PCT", "COST_SAVINGS_PCT"))
                .build();
        List<TradeSetup> relaxed = strategy.findTrades(mockChain, impossibleExprRelax);
        assertEquals(relaxed.size(), 2);
    }
}
