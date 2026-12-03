package com.hemasundar.options.models;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.utils.MathExpressionParser;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class OptionsStrategyFilterTest {

    @Test
    public void testEffectiveMaxLossLimitFromExpressions() {
        OptionsStrategyFilter filter = OptionsStrategyFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("MAX_LOSS <= 1200", "MAX_LOSS <= 800")))
                .build();

        assertEquals(filter.getEffectiveMaxLossLimit(), 800.0);

        OptionsStrategyFilter unconstrained = new OptionsStrategyFilter();
        assertNull(unconstrained.getEffectiveMaxLossLimit());
    }

    @Test
    public void testEffectiveMinReturnOnRiskFromExpressions() {
        OptionsStrategyFilter filter = OptionsStrategyFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("RETURN_ON_RISK >= 12", "ROR >= 20")))
                .build();

        assertEquals(filter.getEffectiveMinReturnOnRisk(), 20.0);

        OptionsStrategyFilter nonNumericRight = OptionsStrategyFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("RETURN_ON_RISK >= HV_RANK")))
                .build();
        assertNull(nonNumericRight.getEffectiveMinReturnOnRisk());
    }

    @Test
    public void testLegFilterExpressionsEvaluation() {
        OptionChainResponse.OptionData leg = new OptionChainResponse.OptionData();
        leg.setDelta(-0.20);
        leg.setOpenInterest(250);

        LegFilter legFilter = LegFilter.builder()
                .filterExpressions(MathExpressionParser.parseRules(List.of("DELTA <= 0.25", "OPEN_INTEREST >= 100")))
                .build();

        assertTrue(LegFilter.passes(legFilter, leg));
        assertTrue(LegFilter.passes(null, leg));
        assertFalse(legFilter.passes(null));
    }

    @Test
    public void testEarningsFilterExpressionsJsonIgnored() throws Exception {
        OptionsStrategyFilter filter = OptionsStrategyFilter.builder()
                .targetDTE(30)
                .conditions(List.of("DTE >= 25", "DTE <= 70"))
                .earningsFilters(Map.of("conditions", List.of("DAYS_TO_NEXT_EARNINGS >= DTE")))
                .earningsFilterExpressions(List.of(new MathExpression()))
                .build();

        ObjectMapper mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(filter);

        assertFalse(json.contains("earningsFilterExpressions"));
        assertTrue(json.contains("earningsFilters"));
        assertTrue(json.contains("DAYS_TO_NEXT_EARNINGS >= DTE"));
    }
}
