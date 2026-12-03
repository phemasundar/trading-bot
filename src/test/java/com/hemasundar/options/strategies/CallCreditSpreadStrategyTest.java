package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CreditSpreadFilter;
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
import static org.testng.Assert.assertTrue;

public class CallCreditSpreadStrategyTest {

    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    private CallCreditSpreadStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new CallCreditSpreadStrategy(StrategyType.CALL_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_SuccessAndItmRejection() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        // ITM call strike (145 <= 150) should be skipped by OTM check
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 145.0, 6.00, 6.10, 0.65, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 155.0, 2.00, 2.10, 0.30, false);
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 160.0, 0.50, 0.60, 0.15, false);

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("NET_CREDIT >= 50")));

        List<TradeSetup> trades = strategy.findTrades(chain, filter);

        assertEquals(trades.size(), 1);
        TradeSetup trade = trades.get(0);
        assertEquals(trade.getNetCredit(), 140.0, 0.01);
        assertEquals(trade.getMaxLoss(), 360.0, 0.01);

        OptionChainResponse emptyChain = StrategyTestUtils.createMockChain("AAPL", 150.0);
        assertTrue(strategy.findValidTrades(emptyChain, "2026-01-02", filter).isEmpty());
    }
}
