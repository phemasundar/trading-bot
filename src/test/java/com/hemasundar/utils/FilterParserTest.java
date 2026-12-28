package com.hemasundar.utils;

import com.hemasundar.options.models.BrokenWingButterflyFilter;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.options.models.IronCondorFilter;
import com.hemasundar.options.models.LongCallLeapFilter;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.ZebraFilter;
import com.hemasundar.options.strategies.StrategyType;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class FilterParserTest {

    @Test
    public void testBuildFilter_CommonFields() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("targetDTE", "45");
        filterMap.put("earningsFilters", Map.of("conditions", List.of("DAYS_TO_NEXT_EARNINGS >= DTE")));
        filterMap.put("priceVsMaxDebitRatio", "0.5");
        filterMap.put("marginInterestRate", 6.0);
        filterMap.put("savingsInterestRate", 10.0);
        filterMap.put("includeOnly", "AAPL,MSFT");
        filterMap.put("excludeIf", List.of("TSLA"));
        filterMap.put("topTradesCount", 5.0);

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);

        Assert.assertEquals(filter.getTargetDTE(), Integer.valueOf(45));
        Assert.assertNotNull(filter.getEarningsFilterExpressions());
        Assert.assertFalse(filter.getEarningsFilterExpressions().isEmpty());
        Assert.assertNotNull(filter.getEarningsFilters());
        Assert.assertEquals(filter.getPriceVsMaxDebitRatio(), 0.5);
        Assert.assertEquals(filter.getMarginInterestRate(), 6.0);
        Assert.assertEquals(filter.getSavingsInterestRate(), 10.0);
        Assert.assertEquals(filter.getIncludeOnly(), List.of("AAPL", "MSFT"));
        Assert.assertEquals(filter.getExcludeIf(), List.of("TSLA"));
        Assert.assertEquals(filter.getTopTradesCount(), Integer.valueOf(5));
    }

    @Test
    public void testBuildFilter_CreditSpread() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("shortLeg", Map.of("conditions", List.of("DELTA >= 0.2", "DELTA <= 0.4")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
        Assert.assertTrue(filter instanceof CreditSpreadFilter);
        CreditSpreadFilter csFilter = (CreditSpreadFilter) filter;
        Assert.assertNotNull(csFilter.getShortLeg());
        Assert.assertEquals(csFilter.getShortLeg().getFilterExpressions().size(), 2);
    }

    @Test
    public void testBuildFilter_IronCondor() {
        Map<String, Object> filterMap = new HashMap<>();
        Map<String, Object> legMap = Map.of("conditions", List.of("DELTA >= 0.1"));
        filterMap.put("putShortLeg", legMap);
        filterMap.put("callShortLeg", legMap);

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.IRON_CONDOR, filterMap);
        Assert.assertTrue(filter instanceof IronCondorFilter);
        IronCondorFilter icFilter = (IronCondorFilter) filter;
        Assert.assertNotNull(icFilter.getPutShortLeg());
        Assert.assertNotNull(icFilter.getCallShortLeg());
    }

    @Test
    public void testBuildFilter_LongCallLeap() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("relaxationPriority", "BREAKEVEN_CAGR,OPTION_PRICE_PCT");
        filterMap.put("sortPriority", List.of("daysToExpiration", "costSavingsPercent"));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.LONG_CALL_LEAP, filterMap);
        Assert.assertTrue(filter instanceof LongCallLeapFilter);
        LongCallLeapFilter leapFilter = (LongCallLeapFilter) filter;
        Assert.assertEquals(leapFilter.getRelaxationPriority(), List.of("BREAKEVEN_CAGR", "OPTION_PRICE_PCT"));
        Assert.assertEquals(leapFilter.getSortPriority(), List.of("daysToExpiration", "costSavingsPercent"));
    }

    @Test
    public void testBuildFilter_BrokenWingButterfly() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("leg1Long", Map.of("conditions", List.of("IV >= 30")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, filterMap);
        Assert.assertTrue(filter instanceof BrokenWingButterflyFilter);
        BrokenWingButterflyFilter bwbFilter = (BrokenWingButterflyFilter) filter;
        Assert.assertNotNull(bwbFilter.getLeg1Long());
        Assert.assertEquals(bwbFilter.getLeg1Long().getFilterExpressions().size(), 1);
    }

    @Test
    public void testBuildFilter_Zebra() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("longCall", Map.of("conditions", List.of("VOLUME >= 100")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.BULLISH_ZEBRA, filterMap);
        Assert.assertTrue(filter instanceof ZebraFilter);
        ZebraFilter zebraFilter = (ZebraFilter) filter;
        Assert.assertNotNull(zebraFilter.getLongCall());
        Assert.assertEquals(zebraFilter.getLongCall().getFilterExpressions().size(), 1);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Invalid leg filter 'longLeg'.*")
    public void testApplyLegFilter_InvalidTypeThrows() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("longLeg", "not a map");
        FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unsupported filter parameter: 'otherLeg'.*")
    public void testUnknownFilterParameter_Throws() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("otherLeg", Map.of("conditions", List.of("DELTA <= 0.2")));
        FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unsupported filter parameter in earningsFilters.*")
    public void testUnknownEarningsFilterParameter_Throws() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("earningsFilters", Map.of("badKey", true));
        FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
    }

    @Test
    public void testApplyLegFilter_NullLegAllowed() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("shortLeg", null);
        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
        CreditSpreadFilter csFilter = (CreditSpreadFilter) filter;
        Assert.assertNull(csFilter.getShortLeg());
        Assert.assertNull(csFilter.getLongLeg());
    }

    @Test(expectedExceptions = NumberFormatException.class)
    public void testToInt_Invalid() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("targetDTE", "abc");
        FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
    }

    @Test(expectedExceptions = NumberFormatException.class)
    public void testToDouble_Invalid() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("priceVsMaxDebitRatio", "xyz");
        FilterParser.buildFilter(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, filterMap);
    }

    @Test
    public void testBuildFilter_WithConditions() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("conditions", List.of(
                "DTE >= 25",
                "DTE <= 50",
                "MAX_LOSS <= 1000",
                "RETURN_ON_RISK >= 12%",
                "IV_RANK >= 30",
                "SHORT_LEG.DELTA <= 0.2",
                "DAYS_TO_NEXT_EARNINGS >= DTE"
        ));
        filterMap.put("shortLeg", Map.of("conditions", List.of("OPEN_INTEREST >= 500", "VOLUME >= 100")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);

        Assert.assertNotNull(filter.getConditions());
        Assert.assertEquals(filter.getConditions().size(), 7);
        Assert.assertNotNull(filter.getFilterExpressions());
        Assert.assertEquals(filter.getFilterExpressions().size(), 7);
        Assert.assertEquals(filter.getDteExpressions().size(), 2);
        Assert.assertEquals(filter.getIvExpressions().size(), 1);
        Assert.assertNotNull(filter.getEarningsFilterExpressions());
        Assert.assertFalse(filter.getEarningsFilterExpressions().isEmpty());

        CreditSpreadFilter csFilter = (CreditSpreadFilter) filter;
        Assert.assertNotNull(csFilter.getShortLeg());
        Assert.assertEquals(csFilter.getShortLeg().getFilterExpressions().size(), 3);
    }

    @Test
    public void testBuildFilter_IronCondorConditionsRouting() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("conditions", List.of(
                "PUT_SHORT.DELTA <= 0.15",
                "PUT_SHORT.OPEN_INTEREST >= 100",
                "CALL_SHORT.DELTA <= 0.15",
                "CALL_SHORT.OPEN_INTEREST >= 100",
                "PUT_LONG.DELTA <= 0.05",
                "CALL_LONG.DELTA <= 0.05"
        ));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.IRON_CONDOR, filterMap);
        IronCondorFilter icFilter = (IronCondorFilter) filter;

        Assert.assertEquals(icFilter.getPutShortLeg().getFilterExpressions().size(), 2);
        Assert.assertEquals(icFilter.getCallShortLeg().getFilterExpressions().size(), 2);
        Assert.assertEquals(icFilter.getPutLongLeg().getFilterExpressions().size(), 1);
        Assert.assertEquals(icFilter.getCallLongLeg().getFilterExpressions().size(), 1);
    }

    @Test
    public void testBuildFilter_BWBConditionsRouting() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("conditions", List.of(
                "LEG1.DELTA >= 0.50",
                "LEG2.DELTA <= 0.40",
                "LEG3.OPEN_INTEREST >= 50"
        ));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, filterMap);
        BrokenWingButterflyFilter bwbFilter = (BrokenWingButterflyFilter) filter;

        Assert.assertEquals(bwbFilter.getLeg1Long().getFilterExpressions().size(), 1);
        Assert.assertEquals(bwbFilter.getLeg2Short().getFilterExpressions().size(), 1);
        Assert.assertEquals(bwbFilter.getLeg3Long().getFilterExpressions().size(), 1);
    }

    @Test
    public void testFilterType_ParseFilter_CreditSpread() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("conditions", List.of("DTE >= 330", "MAX_LOSS <= 20000", "CAGR >= 18", "IV_PERCENTILE >= 30"));
        filterMap.put("shortLeg", Map.of("conditions", List.of("DELTA <= 0.2", "OPEN_INTEREST >= 1")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.PUT_CREDIT_SPREAD, filterMap);
        CreditSpreadFilter csFilter = (CreditSpreadFilter) filter;

        Assert.assertEquals(csFilter.getFilterExpressions().size(), 4);
        Assert.assertEquals(csFilter.getDteExpressions().size(), 1);
        Assert.assertEquals(csFilter.getIvExpressions().size(), 1);
        Assert.assertEquals(csFilter.getShortLeg().getFilterExpressions().size(), 2);
    }

    @Test
    public void testFilterType_ParseFilter_IronCondor() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("conditions", List.of("DTE >= 0", "DTE <= 1", "MAX_LOSS <= 500", "RETURN_ON_RISK >= 12"));
        filterMap.put("putShortLeg", Map.of("conditions", List.of("DELTA <= 0.15", "OPEN_INTEREST >= 100")));
        filterMap.put("callShortLeg", Map.of("conditions", List.of("DELTA <= 0.15", "OPEN_INTEREST >= 100")));
        filterMap.put("earningsFilters", Map.of("conditions", List.of("DAYS_TO_NEXT_EARNINGS >= DTE")));

        OptionsStrategyFilter filter = FilterParser.buildFilter(StrategyType.IRON_CONDOR, filterMap);
        IronCondorFilter icFilter = (IronCondorFilter) filter;

        Assert.assertEquals(icFilter.getFilterExpressions().size(), 4);
        Assert.assertEquals(icFilter.getDteExpressions().size(), 2);
        Assert.assertEquals(icFilter.getEarningsFilterExpressions().size(), 1);
        Assert.assertEquals(icFilter.getPutShortLeg().getFilterExpressions().size(), 2);
        Assert.assertEquals(icFilter.getCallShortLeg().getFilterExpressions().size(), 2);
    }

    @Test
    public void testInitFilterExpressions_NullSafe() {
        FilterParser.initFilterExpressions(null);
    }
}
