package com.hemasundar.technical;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.PriceHistoryCache;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.dto.ExecutionLogEntry;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.services.FilterLogStore;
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
        technicalScreener = new TechnicalScreener(ThinkOrSwimAPIs, schwabApiExecutor, new VolatilityCalculator());
        technicalScreener.getPriceHistoryCache().clear();
        technicalScreener.getQuotesCache().clear();
        technicalScreener.getTechnicalIndicatorCache().clear();
    }

    @Test
    public void testAnalyzeStockNullHistory() {
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(null);

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();
        TechnicalScreener.ScreeningResult result = technicalScreener.analyzeStock("AAPL", indicators, null);

        assertNull(result);
    }

    @Test
    public void testAnalyzeStockEmptyHistory() {
        PriceHistoryResponse response = new PriceHistoryResponse();
        response.setCandles(new ArrayList<>());
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();
        TechnicalScreener.ScreeningResult result = technicalScreener.analyzeStock("TSLA", indicators, null);

        assertNull(result);
    }

    @Test
    public void testAnalyzeStockSuccess() {
        PriceHistoryResponse response = createMockResponse(100.0, 10);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .bollingerFilter(BollingerBandsFilter.builder().build())
                .maFilters(new java.util.HashMap<>(java.util.Map.of(
                        20, MovingAverageFilter.builder().period(20).build()
                )))
                .build();

        TechnicalScreener.ScreeningResult result = technicalScreener.analyzeStock("MSFT", indicators, null);

        assertNotNull(result);
        assertEquals(result.getSymbol(), "MSFT");
        assertTrue(result.getCurrentPrice() > 0);
        assertTrue(result.getRsi() >= 0);
    }

    @Test
    public void testScreenStocksCriteriaMet() {
        PriceHistoryResponse response = createMockResponse(50.0, 30);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .build();

        TechFilterConditions conditions = TechFilterConditions.builder()
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("50000")
                                .build()))
                .build();

        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);

        List<TechnicalScreener.ScreeningResult> results = technicalScreener.screenStocks(Arrays.asList("GOOGL"), chain, null);

        assertNotNull(results);
        assertEquals(results.size(), 1, "Should find 1 stock as flat price meets dollar volume requirement");
        assertEquals(results.get(0).getSymbol(), "GOOGL");
    }

    @Test
    public void testScreenStocksCriteriaNotMet() {
        PriceHistoryResponse response = createMockResponse(100.0, 30);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();

        // Require massive dollar volume
        TechFilterConditions conditions = TechFilterConditions.builder()
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("100000000")
                                .build()))
                .build();

        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);

        List<TechnicalScreener.ScreeningResult> results = technicalScreener.screenStocks(Arrays.asList("NVDA"), chain, null);

        assertNotNull(results);
        assertEquals(results.size(), 0, "Should find 0 stocks as dollar volume 100K < 100M");
    }

    @Test
    public void testScreenStocks_DollarVolumeCriteria() {
        PriceHistoryResponse response = createMockResponse(100.0, 30);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();

        // Require high dollar volume that is not met (100 price * 1000 volume = 100,000 < 50,000,000)
        TechFilterConditions notMet = TechFilterConditions.builder()
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("50000000")
                                .build()))
                .build();
        List<TechnicalScreener.ScreeningResult> results = technicalScreener.screenStocks(List.of("NVDA"), TechnicalFilterChain.of(indicators, notMet), null);
        assertNotNull(results);
        assertEquals(results.size(), 0, "Should find 0 stocks as dollar volume 100K < 50M");

        // Require lower dollar volume that is met (100 price * 1000 volume = 100,000 >= 50,000)
        TechFilterConditions met = TechFilterConditions.builder()
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("50000")
                                .build()))
                .build();
        results = technicalScreener.screenStocks(List.of("NVDA"), TechnicalFilterChain.of(indicators, met), null);
        assertNotNull(results);
        assertEquals(results.size(), 1, "Should find 1 stock as dollar volume 100K >= 50K");
    }

    @Test
    public void testAnalyzeStock_AllIndicators() {
        // Create 201 candles for MA200
        PriceHistoryResponse response = createMockResponse(100.0, 201);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .bollingerFilter(BollingerBandsFilter.builder().build())
                .maFilters(new java.util.HashMap<>(java.util.Map.of(
                        20, MovingAverageFilter.builder().period(20).build(),
                        50, MovingAverageFilter.builder().period(50).build(),
                        100, MovingAverageFilter.builder().period(100).build(),
                        200, MovingAverageFilter.builder().period(200).build()
                )))
                .dollarVolumeFilter(DollarVolumeFilter.builder().build())
                .build();

        TechnicalScreener.ScreeningResult result = technicalScreener.analyzeStock("TEST", indicators, null);
        
        assertNotNull(result);
        assertEquals(result.getSymbol(), "TEST");
        assertTrue(result.getRsi() > 0);
        assertTrue(result.getMaValues().get(200) > 0);
    }

    @Test
    public void testMeetsAllCriteria_ConditionCoverage() {
        // We will exercise meetsAllCriteria through evaluate indirectly
        PriceHistoryResponse response = createMockResponse(100.0, 201);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        // Scenario 1: RSI condition coverage
        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .build();

        TechFilterConditions conditions = TechFilterConditions.builder()
                .rsiCondition(RSICondition.OVERSOLD)
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("RSI")
                                .operator(RelationalOperator.LESS_THAN)
                                .rightVariable("30")
                                .build()))
                .build();

        // This will call analyzeStock which builds result, then meetsAllCriteria
        List<TechnicalScreener.ScreeningResult> results =
                technicalScreener.screenStocks(List.of("T"), TechnicalFilterChain.of(indicators, conditions), null);
        assertNotNull(results);

        // Scenario 2: Require Price Below MA200
        conditions = TechFilterConditions.builder()
                .filterExpressions(java.util.List.of(
                        MathExpression.builder()
                                .leftVariable("PRICE")
                                .operator(RelationalOperator.LESS_THAN)
                                .rightVariable("SMA200")
                                .build()))
                .build();
        results = technicalScreener.screenStocks(List.of("T"), TechnicalFilterChain.of(indicators, conditions), null);
        assertNotNull(results);
    }

    @Test
    public void testScreeningResultBuilderAndProperties() {
        TechnicalScreener.ScreeningResult result = TechnicalScreener.ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .previousRsi(45.0)
                .rsi(35.0)
                .rsiOversold(false)
                .volume(1000000L)
                .bollingerUpper(160.0)
                .bollingerMiddle(150.0)
                .bollingerLower(140.0)
                .priceTouchingLowerBand(false)
                .maValues(new java.util.HashMap<>(java.util.Map.of(
                        20, 155.0,
                        50, 145.0,
                        100, 140.0,
                        200, 130.0
                )))
                .build();

        assertEquals(result.getSymbol(), "AAPL");
        assertEquals(result.getCurrentPrice(), 150.0);
        assertEquals(result.getRsi(), 35.0);
        assertEquals(result.getVolume(), 1000000L);
        assertEquals(result.getDollarVolume(), 150.0 * 1000000L);
        assertEquals(result.getIndicatorValue("DOLLAR_VOLUME"), 150.0 * 1000000L);
        assertEquals(result.getBollingerUpper(), 160.0);
        assertEquals(result.getMaValues().get(20), 155.0);
        
        // Exercise toString to cover field access for all fields
        String toString = result.toString();
        assertNotNull(toString);
        assertTrue(toString.contains("AAPL"));
        assertTrue(toString.contains("150.00"));
        assertTrue(toString.contains("Bollinger Bands"));
    }

    @Test
    public void testScreeningResultFormattedSummary() {
        TechnicalScreener.ScreeningResult result = TechnicalScreener.ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .previousRsi(45.0)
                .rsi(35.0)
                .rsiOversold(true)
                .volume(1500000L)
                .bollingerUpper(160.0)
                .bollingerMiddle(150.0)
                .bollingerLower(140.0)
                .priceTouchingLowerBand(true)
                .maValues(new java.util.HashMap<>(java.util.Map.of(
                        20, 155.0,
                        50, 145.0,
                        100, 140.0,
                        200, 130.0
                )))
                .dropType("INTRADAY")
                .dropPercent(5.0)
                .referencePrice(158.0)
                .build();

        String summary = result.getFormattedSummary();
        assertNotNull(summary);
        assertTrue(summary.contains("Price: $150.00"));
        assertTrue(summary.contains("Drop: 5.00%"));
        assertTrue(summary.contains("Ref Price: $158.00"));
        assertTrue(summary.contains("Volume: 1.50M"));
        assertTrue(summary.contains("OVERSOLD"));
        assertTrue(summary.contains("TOUCHING LOWER"));
        assertTrue(summary.contains("MA20"));
        assertTrue(summary.contains("MA200"));

        // Test with crossover, touch upper band, other volumes, etc.
        result.setRsiOversold(false);
        result.setRsiBullishCrossover(true);
        result.setPriceTouchingLowerBand(false);
        result.setPriceTouchingUpperBand(true);
        result.setVolume(500L);
        summary = result.getFormattedSummary();
        assertTrue(summary.contains("Volume: 500"));
        assertTrue(summary.contains("CROSSOVER"));
        assertTrue(summary.contains("TOUCHING UPPER"));

        // Test with bearish crossover, overbought, volume in K
        result.setRsiBullishCrossover(false);
        result.setRsiBearishCrossover(true);
        result.setRsiOverbought(true);
        result.setPriceTouchingUpperBand(false);
        result.setVolume(1500L);
        summary = result.getFormattedSummary();
        System.out.println("DEBUG FORMATTED SUMMARY:\n" + summary);
        assertTrue(summary.contains("Volume: 1.50K"));
        assertTrue(summary.contains("CROSSOVER"));
        assertTrue(summary.contains("INSIDE"));
    }

    @Test
    public void testScreenStocks_LogsToFilterLogStore() {
        technicalScreener.getFilterLogStore().clear();

        PriceHistoryResponse response = createMockResponse(100.0, 30);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

        TechnicalIndicators indicators = TechnicalIndicators.builder().build();
        TechFilterConditions conditions = TechFilterConditions.builder()
                .filterExpressions(List.of(
                        MathExpression.builder()
                                .leftVariable("DOLLAR_VOLUME")
                                .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                                .rightVariable("50000")
                                .build()))
                .build();
        TechnicalFilterChain chain = TechnicalFilterChain.of(indicators, conditions);

        List<TechnicalScreener.ScreeningResult> results = technicalScreener.screenStocks(
                List.of("AAPL"), chain, null, "PCS - Short Term");

        assertEquals(results.size(), 1);
        List<ExecutionLogEntry> entries = technicalScreener.getFilterLogStore().getEntries();
        assertFalse(entries.isEmpty());
        com.hemasundar.dto.ExecutionLogEntry entry = entries.get(entries.size() - 1);
        assertEquals(entry.getStrategyName(), "PCS - Short Term");
        assertEquals(entry.getSymbol(), "AAPL");
        assertTrue(entry.getFilterStage().startsWith("Technical:"));
        assertNotNull(entry.getDetails());
        assertEquals(entry.getTradesIn(), 1);
        assertEquals(entry.getTradesOut(), 1);
    }

    @Test
    public void testIVIndicatorValuesAndCrossVolatilityComparison() {
        TechnicalScreener.ScreeningResult result = TechnicalScreener.ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .historicalVolatilityRank(45.0)
                .ivPercentile(75.0)
                .ivRank(60.0)
                .currentIV(32.5)
                .build();

        assertEquals(result.getIndicatorValue("IV_PERCENTILE"), 75.0);
        assertEquals(result.getIndicatorValue("IV_RANK"), 60.0);
        assertEquals(result.getIndicatorValue("CURRENT_IV"), 32.5);
        assertEquals(result.getIndicatorValue("HV_RANK"), 45.0);

        // Test expression: IV_PERCENTILE > HV_RANK
        MathExpression expr1 = com.hemasundar.utils.MathExpressionParser.parseExpression("IV_PERCENTILE > HV_RANK");
        assertTrue(expr1.evaluate(result::getIndicatorValue));

        // Test expression: IV_PERCENTILE >= HV_RANK * 1.5 (75.0 >= 45.0 * 1.5 = 67.5 -> true)
        MathExpression expr2 = com.hemasundar.utils.MathExpressionParser.parseExpression("IV_PERCENTILE >= HV_RANK * 1.5");
        assertTrue(expr2.evaluate(result::getIndicatorValue));

        // Test failing expression: HV_RANK > IV_PERCENTILE
        MathExpression expr3 = MathExpressionParser.parseExpression("HV_RANK > IV_PERCENTILE");
        assertFalse(expr3.evaluate(result::getIndicatorValue));
    }

    @Test
    public void testAnalyzeStock_TechnicalIndicatorCacheHitBranches() {
        TechnicalScreener.ScreeningResult cached = TechnicalScreener.ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .rsi(28.0)
                .previousRsi(32.0)
                .rsiOversold(true)
                .bollingerLower(140.0)
                .bollingerMiddle(148.0)
                .bollingerUpper(156.0)
                .priceTouchingLowerBand(true)
                .maValues(Map.of(20, 145.0, 50, 140.0))
                .emaValues(Map.of(9, 148.0, 21, 146.0))
                .build();
        technicalScreener.getTechnicalIndicatorCache().put("AAPL", cached);

        TechnicalScreener.ScreeningResult stripped = technicalScreener.analyzeStock(
                "AAPL", TechnicalIndicators.builder().build(), null);
        assertEquals(stripped.getRsi(), 0.0);
        assertFalse(stripped.isRsiOversold());
        assertEquals(stripped.getBollingerLower(), 0.0);
        assertFalse(stripped.isPriceTouchingLowerBand());
        assertNull(stripped.getMaValues());
        assertNull(stripped.getEmaValues());

        TechnicalIndicators selective = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .bollingerFilter(BollingerBandsFilter.builder().build())
                .maFilters(Map.of(20, MovingAverageFilter.builder().period(20).build()))
                .emaFilters(Map.of(9, ExponentialMovingAverageFilter.builder().period(9).build()))
                .build();
        TechnicalScreener.ScreeningResult retained = technicalScreener.analyzeStock("AAPL", selective, null);
        assertEquals(retained.getRsi(), 28.0);
        assertEquals(retained.getBollingerLower(), 140.0);
        assertEquals(retained.getMaValues(), Map.of(20, 145.0));
        assertEquals(retained.getEmaValues(), Map.of(9, 148.0));
    }

    @Test
    public void testAnalyzeStock_AtrEmaVolumeSmaHighsAndOnDemandQuote() {
        PriceHistoryResponse response = createMockResponse(120.0, 60);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory(anyString(), anyInt()))
                .thenReturn(response);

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

        TechnicalScreener.ScreeningResult result = technicalScreener.analyzeStock("NVDA", indicators, conditions);
        assertNotNull(result);
        assertEquals(result.getCompanyName(), "NVIDIA Corp");
        assertNotNull(result.getAtr());
        assertTrue(result.getEmaValues().containsKey(9));
        assertTrue(result.getVolumeMaValues().containsKey(20));
        assertTrue(result.getVolumeMaValues().containsKey(50));
        assertTrue(result.getHighValues().containsKey(20));

        assertNotNull(result.getIndicatorValue("NATR"));
        assertNotNull(result.getIndicatorValue("EMA9"));
        assertNotNull(result.getIndicatorValue("VOLUME_SMA20"));
        assertNotNull(result.getIndicatorValue("HIGH_20D"));
        assertNotNull(result.getIndicatorValue("ATR_DROP_FROM_HIGH_20D"));
        assertNotNull(result.getIndicatorValue("PRICE_DROP_FROM_HIGH_20D"));
        assertEquals(result.getIndicatorValue("MARKET_CAP_B"), 450.0);
        assertEquals(result.getIndicatorValue("DROP_PCT"), 0.0);
        assertEquals(result.getIndicatorValue("BB_LOWER"), 0.0);
        assertEquals(result.getIndicatorValue("BB_MIDDLE"), 0.0);
        assertEquals(result.getIndicatorValue("BB_UPPER"), 0.0);
        assertEquals(result.getIndicatorValue("PREVIOUS_RSI"), 0.0);
        assertNull(result.getIndicatorValue("SMA_INVALID"));
        assertNull(result.getIndicatorValue(null));
    }

    @Test
    public void testScreenStocks_FundamentalConditionsNullResultAndExpressionFormatting() {
        technicalScreener.getFilterLogStore().clear();
        PriceHistoryResponse response = createMockResponse(100.0, 40);
        Mockito.when(ThinkOrSwimAPIs.getYearlyPriceHistory("GOOD", 1)).thenReturn(response);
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

        List<TechnicalScreener.ScreeningResult> res = technicalScreener.screenStocks(
                List.of("BAD", "GOOD"),
                TechnicalFilterChain.of(indicators, scaledCond),
                fundFail,
                null,
                "TestStrat");
        assertTrue(res.isEmpty());

        List<ExecutionLogEntry> entries = technicalScreener.getFilterLogStore().getEntries();
        assertTrue(entries.stream().anyMatch(e -> "BAD".equals(e.getSymbol())
                && "Technical Data Error".equals(e.getFilterStage())));

        List<TechnicalScreener.ScreeningResult> passEmpty = technicalScreener.screenStocks(
                List.of("GOOD"),
                TechnicalFilterChain.of(TechnicalIndicators.builder().build(), TechFilterConditions.builder().build()),
                null,
                null,
                "TestStratEmpty");
        assertEquals(passEmpty.size(), 1);
    }

    @Test
    public void testFormattedSummaryAndToStringExtraBranches() {
        TechnicalScreener.ScreeningResult res = TechnicalScreener.ScreeningResult.builder()
                .symbol("NVDA")
                .currentPrice(130.0)
                .emaValues(Map.of(9, 128.0))
                .maValues(null)
                .historicalVolatilityRank(42.5)
                .ivPercentile(60.0)
                .ivRank(50.0)
                .currentIV(25.0)
                .marketCapB(2500.0)
                .atr(3.45)
                .build();

        String s1 = res.getFormattedSummary();
        assertTrue(s1.contains("EMAs"));
        assertTrue(s1.contains("HV Rank: 42.5"));
        assertTrue(s1.contains("$2.50T"));
        assertTrue(s1.contains("ATR: 3.45"));

        res.setMarketCapB(50.0);
        assertTrue(res.getFormattedSummary().contains("$50.00B"));

        res.setMarketCapB(0.5);
        assertTrue(res.getFormattedSummary().contains("$500M"));

        String str = res.toString();
        assertTrue(str.contains("None configured"));
        assertTrue(str.contains("42.5"));
    }

    private PriceHistoryResponse createMockResponse(double price, int candleCount) {
        PriceHistoryResponse response = new PriceHistoryResponse();
        List<PriceHistoryResponse.CandleData> candles = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int i = 0; i < candleCount; i++) {
            PriceHistoryResponse.CandleData c = new PriceHistoryResponse.CandleData();
            c.setDatetime(now - (candleCount - i) * 86400000L);
            c.setOpen(price + i);
            c.setHigh(price + i + 1);
            c.setLow(price + i - 1);
            c.setClose(price + i);
            c.setVolume(1000L);
            candles.add(c);
        }
        response.setCandles(candles);
        return response;
    }
}
