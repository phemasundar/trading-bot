package com.hemasundar.technical;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.dto.ExecutionLogEntry;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.MathExpressionParser;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.VolatilityCalculator;
import org.mockito.Mockito;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.testng.Assert.*;

/**
 * Unit tests for {@link TechnicalScreener} orchestration, expression filtering, and logging.
 */
public class TechnicalScreenerTest {

    private TechnicalScreener technicalScreener;
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;
    private SchwabApiExecutor schwabApiExecutor;

    @BeforeMethod
    public void setUp() {
        ThinkOrSwimAPIs = Mockito.mock(ThinkOrSwimAPIs.class);
        schwabApiExecutor = Mockito.mock(SchwabApiExecutor.class);
        Mockito.when(schwabApiExecutor.executeParallel(Mockito.anyList(), Mockito.any(), Mockito.any())).thenAnswer(inv -> {
            List<String> symbols = inv.getArgument(0);
            java.util.function.Function<String, Object> func = inv.getArgument(1);
            List<Object> res = new ArrayList<>();
            for (String s : symbols) {
                res.add(func.apply(s));
            }
            return res;
        });
        technicalScreener = new TechnicalScreener(
                ThinkOrSwimAPIs, schwabApiExecutor, new VolatilityCalculator(),
                new com.hemasundar.cache.PriceHistoryCache(),
                new com.hemasundar.cache.QuotesCache(),
                new com.hemasundar.cache.TechnicalIndicatorCache(),
                new com.hemasundar.services.FilterLogStore());
        technicalScreener.getPriceHistoryCache().clear();
        technicalScreener.getQuotesCache().clear();
        technicalScreener.getTechnicalIndicatorCache().clear();
    }

    @Test
    public void testAnalyzeStockNullAndEmptyHistory() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt())).thenReturn(null);
        assertNull(technicalScreener.analyzeStock("AAPL", TechnicalIndicators.builder().build(), null));

        PriceHistoryResponse empty = new PriceHistoryResponse();
        empty.setCandles(new ArrayList<>());
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt())).thenReturn(empty);
        assertNull(technicalScreener.analyzeStock("TSLA", TechnicalIndicators.builder().build(), null));
    }

    @Test
    public void testAnalyzeStockSuccess() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(100.0, 10));

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .bollingerFilter(BollingerBandsFilter.builder().build())
                .maFilters(new java.util.HashMap<>(Map.of(20, MovingAverageFilter.builder().period(20).build())))
                .build();

        ScreeningResult result = technicalScreener.analyzeStock("MSFT", indicators, null);
        assertNotNull(result);
        assertEquals(result.getSymbol(), "MSFT");
        assertTrue(result.getCurrentPrice() > 0);
        assertTrue(result.getRsi() >= 0);
    }

    @Test
    public void testScreenStocks_DollarVolumeCriteriaMetAndNotMet() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(100.0, 30));

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();
        TechFilterConditions notMet = TechFilterConditions.builder()
                .filterExpressions(List.of(MathExpression.builder()
                        .leftVariable("DOLLAR_VOLUME")
                        .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                        .rightVariable("100000000")
                        .build()))
                .build();
        assertEquals(technicalScreener.screenStocks(List.of("NVDA"), TechnicalFilterChain.of(indicators, notMet), null).size(), 0);

        TechFilterConditions met = TechFilterConditions.builder()
                .filterExpressions(List.of(MathExpression.builder()
                        .leftVariable("DOLLAR_VOLUME")
                        .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                        .rightVariable("50000")
                        .build()))
                .build();
        List<ScreeningResult> results = technicalScreener.screenStocks(
                Arrays.asList("GOOGL"), TechnicalFilterChain.of(indicators, met), null);
        assertEquals(results.size(), 1);
        assertEquals(results.get(0).getSymbol(), "GOOGL");
    }

    @Test
    public void testMeetsAllCriteria_ConditionCoverage() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(100.0, 201));

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .build();

        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .filterExpressions(List.of(MathExpression.builder()
                        .leftVariable("RSI")
                        .operator(RelationalOperator.LESS_THAN)
                        .rightVariable("30")
                        .build()))
                .build();
        assertNotNull(technicalScreener.screenStocks(List.of("T"), TechnicalFilterChain.of(indicators, conditions), null));

        conditions = TechFilterConditions.builder()
                .filterExpressions(List.of(MathExpression.builder()
                        .leftVariable("PRICE")
                        .operator(RelationalOperator.LESS_THAN)
                        .rightVariable("SMA200")
                        .build()))
                .build();
        assertNotNull(technicalScreener.screenStocks(List.of("T"), TechnicalFilterChain.of(indicators, conditions), null));
    }

    @Test
    public void testScreenStocks_LogsToFilterLogStore() {
        technicalScreener.getFilterLogStore().clear();
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(100.0, 30));

        TechnicalFilterChain chain = TechnicalFilterChain.of(
                TechnicalIndicators.builder().build(),
                TechFilterConditions.builder()
                        .filterExpressions(List.of(MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("50000")
                                .build()))
                        .build());

        List<ScreeningResult> results = technicalScreener.screenStocks(
                List.of("AAPL"), chain, null, "PCS - Short Term");
        assertEquals(results.size(), 1);
        List<ExecutionLogEntry> entries = technicalScreener.getFilterLogStore().getEntries();
        assertFalse(entries.isEmpty());
        ExecutionLogEntry entry = entries.get(entries.size() - 1);
        assertEquals(entry.getStrategyName(), "PCS - Short Term");
        assertEquals(entry.getSymbol(), "AAPL");
        assertTrue(entry.getFilterStage().startsWith("Technical:"));
        assertNotNull(entry.getDetails());
        assertEquals(entry.getTradesIn(), 1);
        assertEquals(entry.getTradesOut(), 1);
    }

    @Test
    public void testScreenStocks_FundamentalConditionsNullResultAndExpressionFormatting() {
        technicalScreener.getFilterLogStore().clear();
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory("GOOD", 1))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(100.0, 40));
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory("BAD", 1)).thenReturn(null);

        QuotesResponse.Quote quote = new QuotesResponse.Quote();
        quote.setLastPrice(140.0);
        QuotesResponse.Fundamental fundamental = new QuotesResponse.Fundamental();
        fundamental.setSharesOutstanding(1_000_000_000L);
        QuotesResponse.QuoteData quoteData = new QuotesResponse.QuoteData();
        quoteData.setQuote(quote);
        quoteData.setFundamental(fundamental);
        technicalScreener.getQuotesCache().put("GOOD", quoteData);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .maFilters(Map.of(20, MovingAverageFilter.builder().period(20).build()))
                .build();
        TechFilterConditions scaledCond = TechFilterConditions.builder()
                .filterExpressions(List.of(
                        MathExpressionParser.parseExpression("PRICE >= SMA20 * 0.95"),
                        MathExpressionParser.parseExpression("PRICE >= SMA20"),
                        MathExpressionParser.parseExpression("PRICE >= SMA999")))
                .build();
        FundamentalFilterConditions fundFail = FundamentalFilterConditions.builder()
                .filterExpressions(List.of(MathExpressionParser.parseExpression("MARKET_CAP_B >= 500")))
                .build();

        List<ScreeningResult> res = technicalScreener.screenStocks(
                List.of("BAD", "GOOD"),
                TechnicalFilterChain.of(indicators, scaledCond),
                fundFail,
                null,
                "TestStrat");
        assertTrue(res.isEmpty());

        List<ExecutionLogEntry> entries = technicalScreener.getFilterLogStore().getEntries();
        assertTrue(entries.stream().anyMatch(e -> "BAD".equals(e.getSymbol())
                && "Technical Data Error".equals(e.getFilterStage())));

        List<ScreeningResult> passEmpty = technicalScreener.screenStocks(
                List.of("GOOD"),
                TechnicalFilterChain.of(TechnicalIndicators.builder().build(), TechFilterConditions.builder().build()),
                null,
                null,
                "TestStratEmpty");
        assertEquals(passEmpty.size(), 1);
    }

    @Test
    public void testAnalyzeStock_OnDemandQuoteFetch() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(StockIndicatorCalculatorTest.createMockResponse(120.0, 60));

        QuotesResponse.Quote quote = new QuotesResponse.Quote();
        quote.setLastPrice(180.0);
        QuotesResponse.Fundamental fundamental = new QuotesResponse.Fundamental();
        fundamental.setSharesOutstanding(2_500_000_000L);
        QuotesResponse.Reference reference = new QuotesResponse.Reference();
        reference.setDescription("NVIDIA Corp");
        QuotesResponse.QuoteData quoteData = new QuotesResponse.QuoteData();
        quoteData.setQuote(quote);
        quoteData.setFundamental(fundamental);
        quoteData.setReference(reference);
        Mockito.when(ThinkOrSwimAPIs.getQuote("NVDA", null)).thenReturn(quoteData);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .atrFilter(AverageTrueRangeFilter.builder().period(14).build())
                .emaFilters(Map.of(9, ExponentialMovingAverageFilter.builder().period(9).build()))
                .build();
        TechFilterConditions conditions = TechFilterConditions.builder()
                .hvPeriod(20)
                .filterExpressions(List.of(
                        MathExpressionParser.parseExpression("VOLUME_SMA20 >= VOLUME_SMA50"),
                        MathExpressionParser.parseExpression("HIGH_20D >= ATR_DROP_FROM_HIGH_20D"),
                        MathExpressionParser.parseExpression("PRICE >= PRICE_DROP_FROM_HIGH_20D")))
                .build();

        ScreeningResult result = technicalScreener.analyzeStock("NVDA", indicators, conditions);
        assertNotNull(result);
        assertEquals(result.getCompanyName(), "NVIDIA Corp");
        assertEquals(result.getIndicatorValue("MARKET_CAP_B"), 450.0);
    }
}
