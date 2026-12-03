package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.BrokenWingButterflyFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.StrategyTestUtils;
import com.hemasundar.utils.VolatilityCalculator;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Optional;

import static org.testng.Assert.*;

public class BrokenWingButterflyStrategyTest {
    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;
    @Mock
    private VolatilityCalculator volatilityCalculator;

    private BrokenWingButterflyStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new BrokenWingButterflyStrategy(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, finnHubAPIs, ThinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_Success() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        // BWB Call candidate: 140/150/155
        // Leg 1 (Long 140): Ask 12.0
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.80, false);
        // Leg 2 (Short 150) x2: Bid 5.0
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 5.00, 5.10, 0.50, false);
        // Leg 3 (Long 155): Ask 2.5
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.40, 2.50, 0.20, false);

        // Lower Wing = (150-140)*100 = 1000
        // Upper Wing = (155-150)*100 = 500
        // Total Debit = (12.00 + 2.50 - 2*5.00)*100 = (14.50 - 10.00)*100 = 450
        // Default Debit Filter: 450 < 1200 / 2 (600) -> PASS
        // Wing Ratio Filter: 500 < 2 * 1000 -> PASS

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);

        filter.setMaxTotalDebit(500.0);

        List<TradeSetup> trades = strategy.findTrades(chain, filter);

        assertEquals(trades.size(), 1);
        TradeSetup trade = trades.get(0);
        // Total Debit = -Net Credit for a debit spread
        assertEquals(-trade.getNetCredit(), 450.0);
    }

    @Test
    public void testRejectByWingWidthRatio() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        // 140/145/160 -> Lower Wing = 5, Upper Wing = 15. 15 > 2*5.
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 160.0, 0.10, 0.20, 0.05, false);

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);


        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testRejectByDefaultDebitFilter() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        // Leg 1 Cost: 10.0 -> Limit is 5.0
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 9.90, 10.00, 0.80, false);
        // Short Legs: 2.0 x 2 = 4.0
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 2.00, 2.10, 0.50, false);
        // Leg 3: 1.5
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 1.40, 1.50, 0.20, false);

        // Total Debit = (10.0 + 1.5 - 4.0) * 100 = 7.5 * 100 = 750
        // 750 > 1000 / 2 (500) -> REJECT

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);


        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testFilterByPriceVsMaxDebitRatio() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 100.0);

        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 90.0, 12.00, 12.10, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 100.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 105.0, 2.00, 2.10, 0.20, false);

        // Debit = (12.10 + 2.10 - 10.00) * 100 = 4.20 * 100 = 420.
        // Price = 100.
        // Ratio = 2.0 -> Max Debit = 200. REJECT 420.
        // Ratio = 5.0 -> Max Debit = 500. PASS 420.

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);

        filter.setPriceVsMaxDebitRatio(2.0);

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());

        filter.setPriceVsMaxDebitRatio(5.0);
        trades = strategy.findTrades(chain, filter);
        assertFalse(trades.isEmpty());
    }

    @Test
    public void testFilterByUpperBreakevenDelta() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        // 140/150/155
        // Leg 1: 140, Leg 2: 150, Leg 3: 155
        // Debit: 4.5. Lower Wing: 10.
        // Upper BE = Short Strike (150) + (Lower Wing (10) - Net Debit (4.5)) = 150 + 5.5 = 155.5
        // Nearest strike to 155.5 is 155.
        
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 12.00, 12.10, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.40, 2.50, 0.35, false); // Delta 0.35

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);

        filter.setMaxUpperBreakevenDelta(0.20); // 0.35 > 0.20 REJECT

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.isEmpty());

        filter.setMaxUpperBreakevenDelta(0.40); // 0.35 < 0.40 PASS
        trades = strategy.findTrades(chain, filter);
        assertFalse(trades.isEmpty());
    }

    @Test
    public void testFindValidTrades_AllLegacyAndTradeFiltersAndEmptyChain() {
        OptionChainResponse emptyChain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        assertTrue(strategy.findValidTrades(emptyChain, "2026-01-02", new BrokenWingButterflyFilter()).isEmpty());

        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.40, 2.50, 0.20, false);
        chain.getCallExpDateMap().values().forEach(m -> m.values().forEach(list -> list.forEach(o -> {
            o.setTotalVolume(100);
            o.setOpenInterest(100);
        })));

        LegFilter leg1 = LegFilter.builder().minDelta(0.1).maxDelta(0.95).minPremium(0.5).maxPremium(50.0)
                .minVolume(1).minOpenInterest(1).minVolatility(1.0).maxVolatility(200.0).build();
        LegFilter leg2 = LegFilter.builder().minDelta(0.1).maxDelta(0.95).minPremium(0.5).maxPremium(50.0)
                .minVolume(1).minOpenInterest(1).minVolatility(1.0).maxVolatility(200.0).build();
        LegFilter leg3 = LegFilter.builder().minDelta(0.05).maxDelta(0.95).minPremium(0.5).maxPremium(50.0)
                .minVolume(1).minOpenInterest(1).minVolatility(1.0).maxVolatility(200.0).build();

        BrokenWingButterflyFilter passing = new BrokenWingButterflyFilter();
        passing.setTargetDTE(30);
        passing.setLeg1Long(leg1);
        passing.setLeg2Short(leg2);
        passing.setLeg3Long(leg3);
        passing.setMinTotalCredit(-1000.0);
        passing.setMaxTotalCredit(1000.0);
        passing.setMaxLossLimit(2000.0);
        passing.setMinReturnOnRisk(1);
        passing.setMinReturnOnRiskCAGR(1);
        passing.setMaxNetExtrinsicValueToPricePercentage(500.0);
        passing.setMinNetExtrinsicValueToPricePercentage(-500.0);
        passing.setMaxBreakEvenPercentage(50.0);
        assertEquals(strategy.findTrades(chain, passing).size(), 1);

        BrokenWingButterflyFilter failingMaxLoss = new BrokenWingButterflyFilter();
        failingMaxLoss.setTargetDTE(30);
        failingMaxLoss.setMaxLossLimit(100.0);
        assertTrue(strategy.findTrades(chain, failingMaxLoss).isEmpty());

        BrokenWingButterflyFilter failingCredit = new BrokenWingButterflyFilter();
        failingCredit.setTargetDTE(30);
        failingCredit.setMinTotalCredit(100.0);
        assertTrue(strategy.findTrades(chain, failingCredit).isEmpty());

        BrokenWingButterflyFilter failingMaxCredit = new BrokenWingButterflyFilter();
        failingMaxCredit.setTargetDTE(30);
        failingMaxCredit.setMaxTotalCredit(-600.0);
        assertTrue(strategy.findTrades(chain, failingMaxCredit).isEmpty());

        BrokenWingButterflyFilter failingLegExpr = new BrokenWingButterflyFilter();
        failingLegExpr.setTargetDTE(30);
        failingLegExpr.setLeg1Long(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA <= 0.10"))).build());
        assertTrue(strategy.findTrades(chain, failingLegExpr).isEmpty());
    }
}
