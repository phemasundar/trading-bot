package com.hemasundar.technical;

import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.MathExpressionParser;
import org.ta4j.core.BarSeries;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.*;

/**
 * Unit tests for {@link StockIndicatorCalculator} and {@link ScreeningResult} formatting/indicators.
 */
public class StockIndicatorCalculatorTest {

    @Test
    public void testProjectCachedResult_StripsAndRetainsRequestedIndicators() {
        ScreeningResult cached = ScreeningResult.builder()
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

        ScreeningResult stripped = StockIndicatorCalculator.projectCachedResult(
                cached, TechnicalIndicators.builder().build());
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
        ScreeningResult retained = StockIndicatorCalculator.projectCachedResult(cached, selective);
        assertEquals(retained.getRsi(), 28.0);
        assertEquals(retained.getBollingerLower(), 140.0);
        assertEquals(retained.getMaValues(), Map.of(20, 145.0));
        assertEquals(retained.getEmaValues(), Map.of(9, 148.0));
    }

    @Test
    public void testCalculateIndicators_AllIndicatorsAndDynamicPeriods() {
        PriceHistoryResponse response = createMockResponse(120.0, 201);
        BarSeries series = TechnicalIndicatorUtils.buildBarSeries("TEST", response);

        QuotesResponse.Quote quote = new QuotesResponse.Quote();
        quote.setLastPrice(180.0);
        QuotesResponse.Fundamental fundamental = new QuotesResponse.Fundamental();
        fundamental.setSharesOutstanding(2_500_000_000L);
        QuotesResponse.Reference reference = new QuotesResponse.Reference();
        reference.setDescription("Test Corp");
        QuotesResponse.QuoteData quoteData = new QuotesResponse.QuoteData();
        quoteData.setQuote(quote);
        quoteData.setFundamental(fundamental);
        quoteData.setReference(reference);

        TechnicalIndicators indicators = TechnicalIndicators.builder()
                .rsiFilter(RSIFilter.builder().build())
                .bollingerFilter(BollingerBandsFilter.builder().build())
                .atrFilter(AverageTrueRangeFilter.builder().period(14).build())
                .maFilters(Map.of(
                        20, MovingAverageFilter.builder().period(20).build(),
                        50, MovingAverageFilter.builder().period(50).build(),
                        100, MovingAverageFilter.builder().period(100).build(),
                        200, MovingAverageFilter.builder().period(200).build()))
                .emaFilters(Map.of(9, ExponentialMovingAverageFilter.builder().period(9).build()))
                .build();
        TechFilterConditions conditions = TechFilterConditions.builder()
                .hvPeriod(20)
                .filterExpressions(List.of(
                        MathExpressionParser.parseExpression("VOLUME_SMA20 >= VOLUME_SMA50"),
                        MathExpressionParser.parseExpression("HIGH_20D >= ATR_DROP_FROM_HIGH_20D"),
                        MathExpressionParser.parseExpression("PRICE >= PRICE_DROP_FROM_HIGH_20D")))
                .build();

        ScreeningResult result = StockIndicatorCalculator.calculateIndicators(
                "TEST", series, 28.5, 45.0, indicators, conditions, quoteData);
        assertNotNull(result);
        assertEquals(result.getSymbol(), "TEST");
        assertEquals(result.getCompanyName(), "Test Corp");
        assertEquals(result.getHistoricalVolatility(), 28.5);
        assertEquals(result.getIndicatorValue("HISTORICAL_VOLATILITY"), 28.5);
        assertTrue(result.getRsi() > 0);
        assertTrue(result.getMaValues().get(200) > 0);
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
        assertNull(result.getIndicatorValue("SMA_INVALID"));
        assertNull(result.getIndicatorValue(null));
    }

    @Test
    public void testScreeningResultBuilderAndIVExpressions() {
        ScreeningResult result = ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .previousRsi(45.0)
                .rsi(35.0)
                .volume(1000000L)
                .bollingerUpper(160.0)
                .bollingerMiddle(150.0)
                .bollingerLower(140.0)
                .maValues(Map.of(20, 155.0, 50, 145.0, 100, 140.0, 200, 130.0))
                .historicalVolatilityRank(45.0)
                .ivPercentile(75.0)
                .ivRank(60.0)
                .currentIV(32.5)
                .build();

        assertEquals(result.getIndicatorValue("DOLLAR_VOLUME"), 150.0 * 1000000L);
        assertEquals(result.getIndicatorValue("IV_PERCENTILE"), 75.0);
        assertEquals(result.getIndicatorValue("IV_RANK"), 60.0);
        assertEquals(result.getIndicatorValue("CURRENT_IV"), 32.5);
        assertEquals(result.getIndicatorValue("HV_RANK"), 45.0);
        assertTrue(MathExpressionParser.parseExpression("IV_PERCENTILE >= HV_RANK * 1.5").evaluate(result::getIndicatorValue));
        assertFalse(MathExpressionParser.parseExpression("HV_RANK > IV_PERCENTILE").evaluate(result::getIndicatorValue));
        assertTrue(result.toString().contains("Bollinger Bands"));
    }

    @Test
    public void testScreeningResultFormattedSummaryVariants() {
        ScreeningResult result = ScreeningResult.builder()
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
                .maValues(Map.of(20, 155.0, 200, 130.0))
                .dropType("INTRADAY")
                .dropPercent(5.0)
                .referencePrice(158.0)
                .build();

        String summary = result.getFormattedSummary();
        assertTrue(summary.contains("Price: $150.00"));
        assertTrue(summary.contains("Drop: 5.00%"));
        assertTrue(summary.contains("Volume: 1.50M"));
        assertTrue(summary.contains("OVERSOLD"));
        assertTrue(summary.contains("TOUCHING LOWER"));

        result.setRsiOversold(false);
        result.setRsiBullishCrossover(true);
        result.setPriceTouchingLowerBand(false);
        result.setPriceTouchingUpperBand(true);
        result.setVolume(500L);
        summary = result.getFormattedSummary();
        assertTrue(summary.contains("Volume: 500"));
        assertTrue(summary.contains("CROSSOVER"));
        assertTrue(summary.contains("TOUCHING UPPER"));

        result.setRsiBullishCrossover(false);
        result.setRsiBearishCrossover(true);
        result.setRsiOverbought(true);
        result.setPriceTouchingUpperBand(false);
        result.setVolume(1500L);
        summary = result.getFormattedSummary();
        assertTrue(summary.contains("Volume: 1.50K"));
        assertTrue(summary.contains("INSIDE"));

        ScreeningResult extra = ScreeningResult.builder()
                .symbol("NVDA")
                .currentPrice(130.0)
                .emaValues(Map.of(9, 128.0))
                .maValues(null)
                .historicalVolatilityRank(42.5)
                .marketCapB(2500.0)
                .atr(3.45)
                .build();
        assertTrue(extra.getFormattedSummary().contains("EMAs"));
        assertTrue(extra.getFormattedSummary().contains("$2.50T"));
        extra.setMarketCapB(50.0);
        assertTrue(extra.getFormattedSummary().contains("$50.00B"));
        extra.setMarketCapB(0.5);
        assertTrue(extra.getFormattedSummary().contains("$500M"));
        assertTrue(extra.toString().contains("None configured"));
    }

    static PriceHistoryResponse createMockResponse(double price, int candleCount) {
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
