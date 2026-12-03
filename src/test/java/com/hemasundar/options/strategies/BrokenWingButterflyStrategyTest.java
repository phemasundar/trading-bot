package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.BrokenWingButterflyFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.StrategyTestUtils;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class BrokenWingButterflyStrategyTest {

    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    private BrokenWingButterflyStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new BrokenWingButterflyStrategy(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_Success() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.40, 2.50, 0.20, false);

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("TOTAL_DEBIT <= 500")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);

        assertEquals(trades.size(), 1);
        assertEquals(-trades.get(0).getNetCredit(), 450.0);
    }

    @Test
    public void testRejectByWingWidthRatio() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 160.0, 0.10, 0.20, 0.05, false);

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);

        assertTrue(strategy.findTrades(chain, filter).isEmpty());
    }

    @Test
    public void testRejectByDefaultDebitFilter() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 9.90, 10.00, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 2.00, 2.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 1.40, 1.50, 0.20, false);

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);

        assertTrue(strategy.findTrades(chain, filter).isEmpty());
    }

    @Test
    public void testFilterByPriceVsMaxDebitRatio() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 100.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 90.0, 12.00, 12.10, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 100.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 105.0, 2.00, 2.10, 0.20, false);

        BrokenWingButterflyFilter filter = new BrokenWingButterflyFilter();
        filter.setTargetDTE(30);
        filter.setPriceVsMaxDebitRatio(2.0);
        assertTrue(strategy.findTrades(chain, filter).isEmpty());

        filter.setPriceVsMaxDebitRatio(5.0);
        assertFalse(strategy.findTrades(chain, filter).isEmpty());
    }

    @Test
    public void testFilterByUpperBreakevenDeltaExpression() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 12.00, 12.10, 0.80, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 5.00, 5.10, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.40, 2.50, 0.35, false);

        BrokenWingButterflyFilter reject = new BrokenWingButterflyFilter();
        reject.setTargetDTE(30);
        reject.setFilterExpressions(MathExpressionParser.parseRules(List.of("UPPER_BREAK_EVEN_DELTA <= 0.20")));
        assertTrue(strategy.findTrades(chain, reject).isEmpty());

        BrokenWingButterflyFilter pass = new BrokenWingButterflyFilter();
        pass.setTargetDTE(30);
        pass.setFilterExpressions(MathExpressionParser.parseRules(List.of("UPPER_BREAK_EVEN_DELTA <= 0.40")));
        assertFalse(strategy.findTrades(chain, pass).isEmpty());
    }

    @Test
    public void testFindValidTrades_ExpressionFiltersAndEmptyChain() {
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

        LegFilter leg = LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.05", "OPEN_INTEREST >= 10")))
                .build();

        BrokenWingButterflyFilter passing = new BrokenWingButterflyFilter();
        passing.setTargetDTE(30);
        passing.setLeg1Long(leg);
        passing.setLeg2Short(leg);
        passing.setLeg3Long(leg);
        passing.setFilterExpressions(MathExpressionParser.parseRules(List.of(
                "MAX_LOSS <= 2000",
                "RETURN_ON_RISK >= 1",
                "BREAK_EVEN_PCT <= 50")));
        assertEquals(strategy.findTrades(chain, passing).size(), 1);

        BrokenWingButterflyFilter failingLegExpr = new BrokenWingButterflyFilter();
        failingLegExpr.setTargetDTE(30);
        failingLegExpr.setLeg1Long(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA <= 0.10"))).build());
        assertTrue(strategy.findTrades(chain, failingLegExpr).isEmpty());
    }
}
