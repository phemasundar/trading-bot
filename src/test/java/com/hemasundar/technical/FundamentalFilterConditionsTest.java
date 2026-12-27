package com.hemasundar.technical;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Collections;
import java.util.List;

public class FundamentalFilterConditionsTest {

    @Test
    public void testEmptyExpressions() {
        FundamentalFilterConditions conditions = FundamentalFilterConditions.builder().build();
        Assert.assertTrue(conditions.getFilterExpressions().isEmpty());

        FundamentalFilterConditions emptyConditions = FundamentalFilterConditions.builder()
                .filterExpressions(Collections.emptyList())
                .build();
        Assert.assertTrue(emptyConditions.getFilterExpressions().isEmpty());
    }

    @Test
    public void testPopulatedExpressions() {
        MathExpression expr1 = MathExpression.builder()
                .leftVariable("MARKET_CAP_B")
                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                .rightVariable("10")
                .build();

        MathExpression expr2 = MathExpression.builder()
                .leftVariable("PE_RATIO")
                .operator(RelationalOperator.LESS_THAN)
                .rightVariable("25")
                .build();

        FundamentalFilterConditions conditions = FundamentalFilterConditions.builder()
                .filterExpressions(List.of(expr1, expr2))
                .build();

        Assert.assertEquals(conditions.getFilterExpressions().size(), 2);
        Assert.assertEquals(conditions.getFilterExpressions().get(0).getLeftVariable(), "MARKET_CAP_B");
        Assert.assertEquals(conditions.getFilterExpressions().get(1).getLeftVariable(), "PE_RATIO");
    }
}
