package com.hemasundar.technical;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TechnicalFilterChainTest {

    @Test
    public void testTechnicalFilterChain_Of() {
        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .maFilters(new HashMap<>(Map.of(
                        20, MovingAverageFilter.builder().period(20).build(),
                        50, MovingAverageFilter.builder().period(50).build()
                )))
                .emaFilters(new HashMap<>(Map.of(
                        9, ExponentialMovingAverageFilter.builder().period(9).build()
                )))
                .build();

        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .build();

        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);

        Assert.assertNotNull(chain.getIndicators());
        Assert.assertEquals(chain.getIndicators().getMaFilters().size(), 2);
        Assert.assertNotNull(chain.getIndicators().getMaFilters().get(20));
        Assert.assertEquals(chain.getIndicators().getEmaFilters().size(), 1);
        Assert.assertEquals(chain.getConditions().getRsiCondition(), RSICondition.OVERSOLD);
        Assert.assertEquals(chain.getFilters().size(), 3);
    }

    @Test
    public void testGetFiltersSummary() {
        RSIFilter rsi = RSIFilter.builder().period(14).build();
        BollingerBandsFilter bb = BollingerBandsFilter.builder().period(20).build();
        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().rsiFilter(rsi).bollingerFilter(bb).build(),
                TechFilterConditions.builder()
                        .rsiCondition(RSICondition.OVERSOLD)
                        .bollingerCondition(BollingerCondition.LOWER_BAND)
                        .filterExpressions(List.of(
                                MathExpression.builder()
                                        .leftVariable("DOLLAR_VOLUME")
                                        .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                        .rightVariable("25000000")
                                        .build()))
                        .build());

        String summary = chain.getFiltersSummary();
        Assert.assertTrue(summary.contains("RSI"));
        Assert.assertTrue(summary.contains("OVERSOLD"));
        Assert.assertTrue(summary.contains("Bollinger Bands"));
        Assert.assertEquals(chain.getFilters().size(), 2);
        Assert.assertEquals(chain.getConditions().getFilterExpressions().get(0).getLeftVariable(), "DOLLAR_VOLUME");
    }

    @Test
    public void testNullIndicatorsAndConditions() {
        TechnicalFilterChain chain = TechnicalFilterChain.of(null, null);

        Assert.assertNull(chain.getIndicators());
        Assert.assertNull(chain.getConditions());
        Assert.assertTrue(chain.getFilters().isEmpty());
        Assert.assertTrue(chain.getFiltersSummary().contains("NOT SET"));
    }
}
