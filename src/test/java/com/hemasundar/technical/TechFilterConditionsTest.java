package com.hemasundar.technical;

import org.testng.Assert;
import org.testng.annotations.Test;

public class TechFilterConditionsTest {

    @Test
    public void testTechFilterConditionsBuilderAndGetters() {
        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .bollingerCondition(BollingerCondition.LOWER_BAND)
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("1000000")
                                .build(),
                        MathExpression.builder()
                                .leftVariable("PRICE")
                                .operator(RelationalOperator.LESS_THAN)
                                .rightVariable("SMA20")
                                .build(),
                        MathExpression.builder()
                                .leftVariable("DROP_PCT")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("5.5")
                                .build()))
                .lookbackDays(10)
                .build();

        Assert.assertEquals(conditions.getRsiCondition(), RSICondition.OVERSOLD);
        Assert.assertEquals(conditions.getBollingerCondition(), BollingerCondition.LOWER_BAND);
        Assert.assertEquals(3, conditions.getFilterExpressions().size());
        Assert.assertEquals(Integer.valueOf(10), conditions.getLookbackDays());
    }

    @Test
    public void testGetSummary_AllSet() {
        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .bollingerCondition(BollingerCondition.LOWER_BAND)
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("1000000")
                                .build(),
                        MathExpression.builder()
                                .leftVariable("PRICE")
                                .operator(RelationalOperator.LESS_THAN)
                                .rightVariable("SMA20")
                                .build()))
                .build();

        String summary = conditions.getSummary();
        Assert.assertNotNull(summary);
        Assert.assertTrue(summary.contains("RSI: OVERSOLD"));
        Assert.assertTrue(summary.contains("BB: LOWER_BAND"));
        Assert.assertTrue(summary.contains("PRICE < SMA20"));
        Assert.assertTrue(summary.contains("VOLUME >= 1000000"));
    }

    @Test
    public void testGetSummary_NoneSet() {
        TechFilterConditions conditions = TechFilterConditions.builder().build();
        String summary = conditions.getSummary();
        Assert.assertEquals(summary, "No conditions set");
    }

    @Test
    public void testGetSummary_CustomRangeAndEnums() {
        TechFilterConditions customRange = TechFilterConditions.builder()
                .rsiCondition(RSICondition.CUSTOM_RANGE)
                .minRsi(35.0)
                .maxRsi(65.0)
                .build();
        Assert.assertEquals(customRange.getSummary(), "RSI: 35.0-65.0");

        Assert.assertEquals(RSICondition.values().length, 5);
        Assert.assertEquals(RSICondition.valueOf("OVERSOLD"), RSICondition.OVERSOLD);
        Assert.assertEquals(BollingerCondition.values().length, 2);
        Assert.assertEquals(BollingerCondition.valueOf("LOWER_BAND"), BollingerCondition.LOWER_BAND);
    }
}
