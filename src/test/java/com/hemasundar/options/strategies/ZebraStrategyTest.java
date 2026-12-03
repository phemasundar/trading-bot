package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.options.models.ZebraFilter;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.StrategyTestUtils;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class ZebraStrategyTest {

    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    private ZebraStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new ZebraStrategy(StrategyType.BULLISH_ZEBRA, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_Success() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 4.90, 5.00, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.75, false);

        ZebraFilter filter = new ZebraFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("ANNUALIZED_EXTRINSIC_PCT <= 2.0")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertTrue(trades.size() >= 1);
    }

    @Test
    public void testFindValidTrades_ExpressionFiltersAndEmptyChain() {
        OptionChainResponse emptyChain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        assertTrue(strategy.findValidTrades(emptyChain, "2026-01-02", new ZebraFilter()).isEmpty());

        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 4.90, 5.00, 0.50, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.75, false);
        chain.getCallExpDateMap().values().forEach(m -> m.values().forEach(list -> list.forEach(o -> {
            o.setTotalVolume(100);
            o.setOpenInterest(100);
        })));

        LegFilter legFilter = LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "OPEN_INTEREST >= 10")))
                .build();

        ZebraFilter filter = new ZebraFilter();
        filter.setTargetDTE(30);
        filter.setShortCall(legFilter);
        filter.setLongCall(legFilter);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of(
                "MAX_LOSS <= 5000",
                "TOTAL_DEBIT <= 5000",
                "BREAK_EVEN_PCT <= 50")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);

        ZebraFilter impossibleRor = new ZebraFilter();
        impossibleRor.setTargetDTE(30);
        impossibleRor.setFilterExpressions(MathExpressionParser.parseRules(List.of("RETURN_ON_RISK >= 50")));
        assertTrue(strategy.findTrades(chain, impossibleRor).isEmpty());
    }
}
