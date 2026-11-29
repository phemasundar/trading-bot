package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.options.models.ZebraFilter;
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

public class ZebraStrategyTest {
    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;
    @Mock
    private VolatilityCalculator volatilityCalculator;

    private ZebraStrategy strategy;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        strategy = new ZebraStrategy(StrategyType.BULLISH_ZEBRA, finnHubAPIs, ThinkOrSwimAPIs, Optional.empty());
    }

    @Test
    public void testFindValidTrades_Success() {
        OptionChainResponse chain = StrategyTestUtils.createMockChain("AAPL", 150.0);

        // Short Call: 150 Strike (ATM), Price: 5.00
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 150.0, 4.90, 5.00, 0.50, false);
        // Long Call: 140 Strike (ITM), Price: 12.00 (x2)
        StrategyTestUtils.addOption(chain, "2026-01-02", 30, 140.0, 11.90, 12.00, 0.75, false);

        ZebraFilter filter = new ZebraFilter();
        filter.setTargetDTE(30);
        filter.setMaxNetExtrinsicValueToPricePercentage(2.0); // (2*longAsk - shortBid) - intrinsic?
        // Actually Zebra logic: netExtrinsic = (2*longExtrinsic - shortExtrinsic)

        List<TradeSetup> trades = strategy.findTrades(chain, filter);

        // Note: Zebra calculates extrinsic internally.
        // With 150 ATM, extrinsic is ~5.00.
        // With 140 ITM, intrinsic is 10, extrinsic is 2.00.
        // Net extrinsic = 2*2.00 - 5.00 = -1.00 (Perfect!)

        assertTrue(trades.size() >= 1);
    }

    @Test
    public void testFindValidTrades_AllLegacyTradeFiltersAndEmptyChain() {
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
                .minDelta(0.1).maxDelta(0.95)
                .minPremium(0.5).maxPremium(50.0)
                .minVolume(1).minOpenInterest(1)
                .minVolatility(1.0).maxVolatility(200.0)
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1")))
                .build();

        ZebraFilter filter = new ZebraFilter();
        filter.setTargetDTE(30);
        filter.setShortCall(legFilter);
        filter.setLongCall(legFilter);
        filter.setMaxLossLimit(5000.0);
        filter.setMaxTotalDebit(5000.0);
        filter.setMinReturnOnRisk(0);
        filter.setMinReturnOnRiskCAGR(0);
        filter.setMaxNetExtrinsicValueToPricePercentage(500.0);
        filter.setMinNetExtrinsicValueToPricePercentage(-500.0);
        filter.setMaxBreakEvenPercentage(50.0);

        List<TradeSetup> trades = strategy.findTrades(chain, filter);
        assertEquals(trades.size(), 1);

        ZebraFilter impossibleRor = new ZebraFilter();
        impossibleRor.setTargetDTE(30);
        impossibleRor.setMinReturnOnRisk(50);
        assertTrue(strategy.findTrades(chain, impossibleRor).isEmpty());
    }
}
