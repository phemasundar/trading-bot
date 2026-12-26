package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.IronCondor;
import com.hemasundar.options.models.IronCondorFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.utils.MathExpressionParser;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class IronCondorStrategyTest {

    private IronCondorStrategy strategy;
    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        PutCreditSpreadStrategy putStrategy = new PutCreditSpreadStrategy(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());
        CallCreditSpreadStrategy callStrategy = new CallCreditSpreadStrategy(StrategyType.CALL_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, Optional.empty());

        strategy = new TestableIronCondorStrategy(finnHubAPIs, thinkOrSwimAPIs, Optional.empty(), putStrategy, callStrategy);
    }

    @Test
    public void testFindValidTrades_IronCondorFilter() {
        OptionChainResponse chain = createOptionChain(100.0);

        IronCondorFilter filter = new IronCondorFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("MAX_LOSS <= 1000", "NET_CREDIT >= 0.1")));
        filter.setPutShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "DELTA <= 0.4")))
                .build());
        filter.setCallShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "DELTA <= 0.4")))
                .build());

        List<TradeSetup> trades = strategy.findValidTrades(chain, "2024-04-19", filter);
        assertNotNull(trades);
        assertFalse(trades.isEmpty());

        for (TradeSetup trade : trades) {
            assertTrue(trade instanceof IronCondor);
            IronCondor ic = (IronCondor) trade;
            assertNotNull(ic.getPutLeg());
            assertNotNull(ic.getCallLeg());
            assertTrue(ic.getMaxLoss() <= 1000.0);
        }
    }

    @Test
    public void testFindValidTrades_PrePrunesWithUnifiedMaxLossExpression() {
        OptionChainResponse chain = createOptionChain(100.0);

        IronCondorFilter filter = new IronCondorFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(List.of(
                MathExpression.builder()
                        .leftVariable("MAX_LOSS")
                        .operator(RelationalOperator.LESS_THAN_OR_EQUAL)
                        .rightVariable("450")
                        .build()));
        filter.setPutShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "DELTA <= 0.4")))
                .build());
        filter.setCallShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "DELTA <= 0.4")))
                .build());

        List<TradeSetup> trades = strategy.findValidTrades(chain, "2024-04-19", filter);
        assertNotNull(trades);
        assertFalse(trades.isEmpty());
        for (TradeSetup trade : trades) {
            assertTrue(trade.getMaxLoss() <= 450.0);
        }
    }

    @Test
    public void testFindValidTrades_NoCallLegs() {
        OptionChainResponse chain = createOptionChain(100.0);
        chain.getCallExpDateMap().clear();

        IronCondorFilter filter = new IronCondorFilter();
        List<TradeSetup> trades = strategy.findValidTrades(chain, "2024-04-19", filter);

        assertNotNull(trades);
        assertTrue(trades.isEmpty());
    }

    @Test
    public void testFindValidTrades_CreditSpreadFilter() {
        OptionChainResponse chain = createOptionChain(100.0);

        CreditSpreadFilter filter = new CreditSpreadFilter();
        filter.setTargetDTE(30);
        filter.setFilterExpressions(MathExpressionParser.parseRules(List.of("MAX_LOSS <= 1000", "NET_CREDIT >= 0.1")));
        filter.setShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.1", "DELTA <= 0.4")))
                .build());

        List<TradeSetup> trades = strategy.findValidTrades(chain, "2024-04-19", filter);
        assertNotNull(trades);
        assertFalse(trades.isEmpty());
    }

    @Test
    public void testFindValidTrades_OverlapStrikes() {
        OptionChainResponse chain = createOptionChain(100.0);

        IronCondorFilter filter = new IronCondorFilter();
        filter.setTargetDTE(30);
        filter.setPutShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.8")))
                .build());
        filter.setCallShortLeg(LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA >= 0.8")))
                .build());

        List<TradeSetup> trades = strategy.findValidTrades(chain, "2024-04-19", filter);
        assertTrue(trades.isEmpty());
    }

    private OptionChainResponse createOptionChain(double price) {
        OptionChainResponse response = new OptionChainResponse();
        response.setSymbol("SYMBOL");
        response.setUnderlyingPrice(price);

        OptionChainResponse.ExpirationDateKey key = new OptionChainResponse.ExpirationDateKey("2024-04-19", 30);
        Map<String, List<OptionChainResponse.OptionData>> puts = new HashMap<>();
        Map<String, List<OptionChainResponse.OptionData>> calls = new HashMap<>();

        puts.put("80.0", List.of(createOption(OptionType.PUT, 80.0, 0.15, 0.40, true)));
        puts.put("85.0", List.of(createOption(OptionType.PUT, 85.0, 0.25, 0.80, true)));
        puts.put("90.0", List.of(createOption(OptionType.PUT, 90.0, 0.35, 1.50, true)));

        calls.put("110.0", List.of(createOption(OptionType.CALL, 110.0, 0.30, 1.20, false)));
        calls.put("115.0", List.of(createOption(OptionType.CALL, 115.0, 0.20, 0.70, false)));
        calls.put("120.0", List.of(createOption(OptionType.CALL, 120.0, 0.10, 0.30, false)));

        response.setPutExpDateMap(new HashMap<>(Map.of(key, puts)));
        response.setCallExpDateMap(new HashMap<>(Map.of(key, calls)));
        return response;
    }

    private OptionChainResponse.OptionData createOption(OptionType type, double strike, double delta, double mark,
                                                        boolean isPut) {
        OptionChainResponse.OptionData data = new OptionChainResponse.OptionData();
        data.setStrikePrice(strike);
        data.setDelta(isPut ? -delta : delta);
        data.setMark(mark);
        data.setBid(mark - 0.05);
        data.setAsk(mark + 0.05);
        data.setOpenInterest(100);
        data.setTotalVolume(50);
        data.setPutCall(type.toString());
        data.setExpirationDate("2024-04-19");
        data.setDaysToExpiration(30);
        data.setExtrinsicValue(mark);
        data.setIntrinsicValue(0.0);
        return data;
    }

    private static class TestableIronCondorStrategy extends IronCondorStrategy {
        TestableIronCondorStrategy(FinnHubAPIs finnHubAPIs,
                                   ThinkOrSwimAPIs thinkOrSwimAPIs,
                                   Optional<IVDataRepository> ivDataRepository,
                                   PutCreditSpreadStrategy putCreditSpreadStrategy,
                                   CallCreditSpreadStrategy callCreditSpreadStrategy) {
            super(StrategyType.IRON_CONDOR, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository, putCreditSpreadStrategy, callCreditSpreadStrategy);
        }

        @Override
        public List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                                OptionsStrategyFilter filter) {
            return super.findValidTrades(chain, expiryDate, filter);
        }
    }
}
