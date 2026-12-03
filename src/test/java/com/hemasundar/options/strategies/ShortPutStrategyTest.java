package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CreditSpreadFilter;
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

public class ShortPutStrategyTest {

    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    private ShortPutStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new ShortPutStrategy(StrategyType.SHORT_PUT, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_Success() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 2.50, 2.60, -0.30, true);

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("NET_CREDIT >= 100")));
        filter.setShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.20", "DELTA <= 0.40")))
                .build());

        List<TradeSetup> trades = strategy.findTrades(chain, filter);

        assertEquals(trades.size(), 1);
        TradeSetup trade = trades.get(0);
        assertEquals(trade.getNetCredit(), 250.0, 0.01);
        assertEquals(trade.getMaxLoss(), (145.0 - 2.50) * 100, 0.01);
    }

    @Test
    public void testFindValidTrades_NoPuts() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("DTE >= 20", "DTE <= 40")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(trades.size(), 0);
        assertEquals(strategy.findValidTrades(chain, "2026-01-02", filter).size(), 0);
    }

    @Test
    public void testFindValidTrades_FilterOutByDelta() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 2.50, 2.60, -0.50, true);

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setTargetDTE(30);
        filter.setShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.20", "DELTA <= 0.40")))
                .build());

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(trades.size(), 0);
    }

    @Test
    public void testFindValidTrades_UnifiedExpressionFilters() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 2.50, 2.60, -0.30, true);
        chain.getPutExpDateMap().values().forEach(m -> m.values().forEach(list -> list.forEach(o -> {
            o.setTotalVolume(100);
            o.setOpenInterest(100);
        })));

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setTargetDTE(30);
        filter.setShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of(
                        "DELTA >= 0.1", "DELTA <= 0.9", "VOLUME >= 1", "OPEN_INTEREST >= 1")))
                .build());
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of(
                "NET_CREDIT >= 100",
                "NET_CREDIT <= 1000",
                "MAX_LOSS <= 20000",
                "RETURN_ON_RISK >= 1",
                "CAGR >= 1",
                "BREAK_EVEN_PCT <= 50")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);
    }
}
