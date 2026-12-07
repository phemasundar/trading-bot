package com.hemasundar.technical;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.List;

public class TechnicalFilterChainTest {

    @Test
    public void testTechnicalFilterChain_Of() {
        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .maFilters(new java.util.HashMap<>(java.util.Map.of(
                        20, MovingAverageFilter.builder().period(20).build(),
                        50, MovingAverageFilter.builder().period(50).build()
                )))
                .build();
        
        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .build();
        
        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);
        
        Assert.assertNotNull(chain.getMaFilters());
        Assert.assertEquals(2, chain.getMaFilters().size());
        Assert.assertNotNull(chain.getMaFilters().get(20));
        Assert.assertNotNull(chain.getMaFilters().get(50));
        Assert.assertEquals(chain.getRsiCondition(), RSICondition.OVERSOLD);
        Assert.assertEquals(chain.getFilters().size(), 2);
    }

    @Test
    public void testTechnicalFilterChain_SingleIndicator() {
        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().rsiFilter(RSIFilter.builder().period(14).build()).build(),
                TechFilterConditions.builder().rsiCondition(RSICondition.OVERBOUGHT).build());

        Assert.assertNotNull(chain.getRsiFilter());
        Assert.assertEquals(chain.getRsiCondition(), RSICondition.OVERBOUGHT);
        Assert.assertNull(chain.getBollingerFilter());
    }

    @Test
    public void testGetFilterByType() {
        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().period(14).build())
                .build();
        TechFilterConditions conditions = TechFilterConditions.builder().build();
        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);
        
        RSIFilter filter = chain.getFilter(RSIFilter.class);
        Assert.assertNotNull(filter);
        
        DollarVolumeFilter dollarVolumeFilter = chain.getFilter(DollarVolumeFilter.class);
        Assert.assertNull(dollarVolumeFilter);
    }

    @Test
    public void testGetFiltersSummary() {
        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().rsiFilter(RSIFilter.builder().period(14).build()).build(),
                TechFilterConditions.builder().rsiCondition(RSICondition.OVERSOLD).build());

        String summary = chain.getFiltersSummary();
        Assert.assertTrue(summary.contains("RSI"));
        Assert.assertTrue(summary.contains("OVERSOLD"));
    }

    @Test
    public void testGettersAndBuilderAllFields() {
        RSIFilter rsi = RSIFilter.builder().period(14).build();
        BollingerBandsFilter bb = BollingerBandsFilter.builder().period(20).build();
        DollarVolumeFilter vol = DollarVolumeFilter.builder().minDollarVolume(50000000.0).build();
        MovingAverageFilter ma20 = MovingAverageFilter.builder().period(20).build();
        MovingAverageFilter ma50 = MovingAverageFilter.builder().period(50).build();

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(rsi)
                .bollingerFilter(bb)
                .dollarVolumeFilter(vol)
                .maFilters(new java.util.HashMap<>(java.util.Map.of(
                        20, ma20,
                        50, ma50
                )))
                .build();

        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .bollingerCondition(BollingerCondition.LOWER_BAND)
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("25000000")
                                .build()))
                .build();

        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);

        Assert.assertEquals(chain.getRsiFilter(), rsi);
        Assert.assertEquals(chain.getBollingerFilter(), bb);
        Assert.assertEquals(chain.getDollarVolumeFilter(), vol);
        Assert.assertEquals(chain.getMaFilters().get(20), ma20);
        Assert.assertEquals(chain.getMaFilters().get(50), ma50);
        Assert.assertEquals(chain.getRsiCondition(), RSICondition.OVERSOLD);
        Assert.assertEquals(chain.getBollingerCondition(), BollingerCondition.LOWER_BAND);
        Assert.assertEquals(1, chain.getConditions().getFilterExpressions().size());
        Assert.assertEquals("DOLLAR_VOLUME", chain.getConditions().getFilterExpressions().get(0).getLeftVariable());
    }

    @Test
    public void testOfWithOtherFields() {
        RSIFilter rsi = RSIFilter.builder().build();
        BollingerBandsFilter bb = BollingerBandsFilter.builder().build();

        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder()
                        .rsiFilter(rsi)
                        .bollingerFilter(bb)
                        .dollarVolumeFilter(DollarVolumeFilter.builder().build())
                        .build(),
                TechFilterConditions.builder()
                        .rsiCondition(RSICondition.OVERSOLD)
                        .bollingerCondition(BollingerCondition.LOWER_BAND)
                        .build());

        Assert.assertEquals(chain.getRsiFilter(), rsi);
        Assert.assertEquals(chain.getBollingerFilter(), bb);
        Assert.assertNotNull(chain.getDollarVolumeFilter());
        Assert.assertNotNull(chain.getFilter(DollarVolumeFilter.class));
        Assert.assertEquals(chain.getRsiCondition(), RSICondition.OVERSOLD);
        Assert.assertEquals(chain.getBollingerCondition(), BollingerCondition.LOWER_BAND);
    }

    @Test
    public void testNullConditions() {
        TechnicalIndicators indicators = TechnicalIndicators.builder().build();
        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, null);

        Assert.assertNull(chain.getRsiCondition());
        Assert.assertNull(chain.getBollingerCondition());
    }
}
