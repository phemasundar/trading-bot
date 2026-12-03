package com.hemasundar;

import com.hemasundar.options.models.IronCondorFilter;
import com.hemasundar.options.models.LongCallLeapFilter;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.utils.FilterParser;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

public class VerifyMappingTest {

    @Test
    public void testStrategyMapping() {
        Map<String, Object> filterMap = new HashMap<>();
        filterMap.put("targetDTE", 45);
        filterMap.put("conditions", List.of("BREAKEVEN_CAGR <= 12.5", "COST_SAVINGS_PCT >= 15.0"));
        filterMap.put("longCall", Map.of("conditions", List.of("DELTA >= 0.70", "DELTA <= 0.85")));

        List<String> relaxation = Arrays.asList("BREAKEVEN_CAGR", "OPTION_PRICE_PCT");
        filterMap.put("relaxationPriority", relaxation);

        LongCallLeapFilter filter = (LongCallLeapFilter) FilterParser.buildFilter(StrategyType.LONG_CALL_LEAP, filterMap);

        assertEquals(filter.getTargetDTE(), Integer.valueOf(45));
        assertEquals(filter.getFilterExpressions().size(), 2);
        assertNotNull(filter.getLongCall());
        assertEquals(filter.getLongCall().getFilterExpressions().size(), 2);
        assertEquals(filter.getRelaxationPriority(), relaxation);

        Map<String, Object> icMap = new HashMap<>();
        icMap.put("conditions", List.of("NET_CREDIT >= 150.0", "MAX_LOSS <= 1000.0"));
        icMap.put("putShortLeg", Map.of("conditions", List.of("DELTA <= 0.30")));

        IronCondorFilter icFilter = (IronCondorFilter) FilterParser.buildFilter(StrategyType.IRON_CONDOR, icMap);
        assertEquals(icFilter.getEffectiveMaxLossLimit(), 1000.0);
        assertNotNull(icFilter.getPutShortLeg());
        assertEquals(icFilter.getPutShortLeg().getFilterExpressions().size(), 1);
    }
}
