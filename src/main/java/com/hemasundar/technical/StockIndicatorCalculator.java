package com.hemasundar.technical;

import com.hemasundar.pojos.QuotesResponse;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.SMAIndicator;
import org.ta4j.core.indicators.helpers.HighPriceIndicator;
import org.ta4j.core.indicators.helpers.HighestValueIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Stateless TA4J indicator calculator projecting cached or freshly evaluated
 * technical indicator values into {@link ScreeningResult} DTOs.
 */
@Slf4j
@UtilityClass
public class StockIndicatorCalculator {

    /**
     * Projects a cached full {@link ScreeningResult} down to only the indicators requested
     * by {@code indicators}.
     *
     * @param cachedResult full cached indicator snapshot
     * @param indicators   requested indicator definitions
     * @return filtered copy of the cached snapshot
     */
    public static ScreeningResult projectCachedResult(ScreeningResult cachedResult, TechnicalIndicators indicators) {
        ScreeningResult.ScreeningResultBuilder builder = cachedResult.toBuilder();
        builder.allTechnicalIndicatorsSummary(cachedResult.getFormattedSummary());

        if (indicators.getRsiFilter() == null) {
            builder.rsi(0.0).previousRsi(0.0).rsiOversold(false).rsiOverbought(false)
                    .rsiBullishCrossover(false).rsiBearishCrossover(false);
        }

        if (indicators.getBollingerFilter() == null) {
            builder.bollingerLower(0.0).bollingerMiddle(0.0).bollingerUpper(0.0)
                    .priceTouchingLowerBand(false).priceTouchingUpperBand(false);
        }

        if (indicators.getMaFilters() != null) {
            Map<Integer, Double> filteredMa = new HashMap<>();
            for (Integer p : indicators.getMaFilters().keySet()) {
                if (cachedResult.getMaValues() != null && cachedResult.getMaValues().containsKey(p)) {
                    filteredMa.put(p, cachedResult.getMaValues().get(p));
                }
            }
            builder.maValues(filteredMa.isEmpty() ? null : filteredMa);
        } else {
            builder.maValues(null);
        }

        if (indicators.getEmaFilters() != null) {
            Map<Integer, Double> filteredEma = new HashMap<>();
            for (Integer p : indicators.getEmaFilters().keySet()) {
                if (cachedResult.getEmaValues() != null && cachedResult.getEmaValues().containsKey(p)) {
                    filteredEma.put(p, cachedResult.getEmaValues().get(p));
                }
            }
            builder.emaValues(filteredEma.isEmpty() ? null : filteredEma);
        } else {
            builder.emaValues(null);
        }

        return builder.build();
    }

    /**
     * Computes all configured TA4J technical indicators (RSI, Bollinger, ATR, SMAs, EMAs,
     * volume SMAs, rolling highs) and enriches metadata from {@code quoteData}.
     *
     * @param symbol               ticker symbol
     * @param series               TA4J bar series built from historical price candles
     * @param historicalVolatility pre-calculated annualized historical volatility percentage (nullable)
     * @param hvRank               pre-calculated historical volatility rank (nullable)
     * @param indicators           requested indicator definitions
     * @param conditions           optional filter conditions referencing dynamic periods
     * @param quoteData            optional live quote metadata for market cap and company name
     * @return populated {@link ScreeningResult}
     */
    public static ScreeningResult calculateIndicators(
            String symbol,
            BarSeries series,
            Double historicalVolatility,
            Double hvRank,
            TechnicalIndicators indicators,
            TechFilterConditions conditions,
            QuotesResponse.QuoteData quoteData) {

        double currentPrice = series.getBar(series.getEndIndex()).getClosePrice().doubleValue();
        ScreeningResult.ScreeningResultBuilder builder = ScreeningResult.builder()
                .symbol(symbol)
                .currentPrice(currentPrice)
                .historicalVolatility(historicalVolatility)
                .historicalVolatilityRank(hvRank);

        if (indicators.getRsiFilter() != null) {
            RSIFilter rsi = indicators.getRsiFilter();
            builder.rsi(rsi.getCurrentRSI(series))
                    .previousRsi(rsi.getPreviousRSI(series))
                    .rsiOversold(rsi.isOversold(series))
                    .rsiOverbought(rsi.isOverbought(series))
                    .rsiBullishCrossover(rsi.isBullishCrossover(series))
                    .rsiBearishCrossover(rsi.isBearishCrossover(series));
        }

        if (indicators.getBollingerFilter() != null) {
            BollingerBandsFilter bb = indicators.getBollingerFilter();
            builder.bollingerLower(bb.getLowerBand(series))
                    .bollingerMiddle(bb.getMiddleBand(series))
                    .bollingerUpper(bb.getUpperBand(series))
                    .priceTouchingLowerBand(bb.isPriceTouchingLowerBand(series))
                    .priceTouchingUpperBand(bb.isPriceTouchingUpperBand(series));
        }

        if (indicators.getAtrFilter() != null) {
            builder.atr(indicators.getAtrFilter().getCurrentATR(series));
        }

        if (indicators.getMaFilters() != null) {
            Map<Integer, Double> maValues = new HashMap<>();
            for (Map.Entry<Integer, MovingAverageFilter> entry : indicators.getMaFilters().entrySet()) {
                maValues.put(entry.getKey(), entry.getValue().getCurrentSMA(series));
            }
            builder.maValues(maValues);
        }

        if (indicators.getEmaFilters() != null) {
            Map<Integer, Double> emaValues = new HashMap<>();
            for (Map.Entry<Integer, ExponentialMovingAverageFilter> entry : indicators.getEmaFilters().entrySet()) {
                emaValues.put(entry.getKey(), entry.getValue().getCurrentEMA(series));
            }
            builder.emaValues(emaValues);
        }

        builder.volume(series.getBar(series.getEndIndex()).getVolume().longValue());

        if (conditions != null && conditions.getFilterExpressions() != null) {
            applyVolumeSmaPeriods(series, conditions, builder);
            applyHighPeriods(series, conditions, builder);
        }

        if (quoteData != null) {
            Double mcap = quoteData.getMarketCapB();
            if (mcap != null) {
                builder.marketCapB(mcap);
                log.debug("Symbol {}: Calculated Market Cap B: {}", symbol, mcap);
            } else {
                log.debug("Symbol {}: Market Cap data missing in quote", symbol);
            }
            if (quoteData.getReference() != null) {
                builder.companyName(quoteData.getReference().getDescription());
            }
        } else {
            log.debug("Symbol {}: quoteData is null", symbol);
        }

        return builder.build();
    }

    /** Computes volume SMAs for every {@code VOLUME_SMA<period>} variable referenced in the filter expressions and stores them on the builder. */
    private static void applyVolumeSmaPeriods(
            BarSeries series,
            TechFilterConditions conditions,
            ScreeningResult.ScreeningResultBuilder builder) {
        Set<Integer> volumeSmaPeriods = new LinkedHashSet<>();
        for (MathExpression expr : conditions.getFilterExpressions()) {
            addIfPresent(volumeSmaPeriods, extractVolumeSmaPeriod(expr.getLeftVariable()));
            addIfPresent(volumeSmaPeriods, extractVolumeSmaPeriod(expr.getRightVariable()));
        }
        if (volumeSmaPeriods.isEmpty()) {
            return;
        }
        VolumeIndicator volumeInd = new VolumeIndicator(series);
        Map<Integer, Double> volumeMaValues = new HashMap<>();
        for (Integer period : volumeSmaPeriods) {
            SMAIndicator sma = new SMAIndicator(volumeInd, period);
            double value = sma.getValue(series.getEndIndex()).doubleValue();
            volumeMaValues.put(period, value);
        }
        builder.volumeMaValues(volumeMaValues);
    }

    /** Computes the highest-high value for every high period referenced in the filter expressions and stores them on the builder. */
    private static void applyHighPeriods(
            BarSeries series,
            TechFilterConditions conditions,
            ScreeningResult.ScreeningResultBuilder builder) {
        Set<Integer> highPeriods = new LinkedHashSet<>();
        for (MathExpression expr : conditions.getFilterExpressions()) {
            addIfPresent(highPeriods, TechnicalIndicatorUtils.extractHighPeriod(expr.getLeftVariable()));
            addIfPresent(highPeriods, TechnicalIndicatorUtils.extractHighPeriod(expr.getRightVariable()));
        }
        if (highPeriods.isEmpty()) {
            return;
        }
        HighPriceIndicator highPrice = new HighPriceIndicator(series);
        Map<Integer, Double> highValuesMap = new HashMap<>();
        for (Integer period : highPeriods) {
            HighestValueIndicator highest = new HighestValueIndicator(highPrice, period);
            highValuesMap.put(period, highest.getValue(series.getEndIndex()).doubleValue());
        }
        builder.highValues(highValuesMap);
    }

    /** Adds {@code value} to {@code target} when non-null. */
    private static void addIfPresent(Set<Integer> target, Integer value) {
        if (value != null) {
            target.add(value);
        }
    }

    /**
     * Parses the period from a {@code VOLUME_SMA<n>} variable name.
     *
     * @return the period, or {@code null} if the variable is not a valid volume SMA
     */
    private static Integer extractVolumeSmaPeriod(String variable) {
        if (variable == null) {
            return null;
        }
        String key = variable.trim().toUpperCase();
        if (key.startsWith("VOLUME_SMA")) {
            try {
                return Integer.parseInt(key.substring(10));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
