package com.hemasundar.technical;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.VolatilityCalculator;
import com.hemasundar.cache.PriceHistoryCache;
import lombok.extern.slf4j.Slf4j;
import org.ta4j.core.BarSeries;

import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.strategies.FilterStage;
import com.hemasundar.services.FilterLogStore;
import lombok.Getter;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.ta4j.core.indicators.SMAIndicator;
import org.ta4j.core.indicators.helpers.HighestValueIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import org.ta4j.core.indicators.helpers.HighPriceIndicator;

/**
 * Technical stock screener that filters stocks based on technical criteria
 * and prints all indicator values for matching stocks.
 */
@Slf4j
@Component
public class TechnicalScreener {

    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final SchwabApiExecutor schwabApiExecutor;
    private final VolatilityCalculator volatilityCalculator;
    @Getter
    private final PriceHistoryCache priceHistoryCache;
    @Getter
    private final QuotesCache quotesCache;
    @Getter
    private final TechnicalIndicatorCache technicalIndicatorCache;
    @Getter
    private final FilterLogStore filterLogStore;

    @Autowired
    public TechnicalScreener(
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            SchwabApiExecutor schwabApiExecutor,
            VolatilityCalculator volatilityCalculator,
            PriceHistoryCache priceHistoryCache,
            QuotesCache quotesCache,
            TechnicalIndicatorCache technicalIndicatorCache,
            FilterLogStore filterLogStore) {
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.schwabApiExecutor = schwabApiExecutor;
        this.volatilityCalculator = volatilityCalculator;
        this.priceHistoryCache = priceHistoryCache != null ? priceHistoryCache : new PriceHistoryCache();
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
        this.filterLogStore = filterLogStore != null ? filterLogStore : new FilterLogStore();
    }

    public TechnicalScreener(
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            SchwabApiExecutor schwabApiExecutor,
            VolatilityCalculator volatilityCalculator) {
        this(thinkOrSwimAPIs, schwabApiExecutor, volatilityCalculator,
                new PriceHistoryCache(), new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    /**
     * Screens stocks against the given filter chain and optional fundamental conditions,
     * recording filter stages to FilterLogStore when strategyName is provided.
     *
     * @param symbols                List of stock symbols to screen
     * @param filterChain            Technical filter chain containing indicators and conditions
     * @param fundamentalConditions  Optional fundamental conditions (may be null)
     * @param alertCallback          Callback for reporting per-symbol API errors
     * @param strategyName           Optional strategy name for FilterLogStore logging (null to skip logging)
     * @return List of screening results for stocks matching all criteria
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            FundamentalFilterConditions fundamentalConditions,
            BiConsumer<String, String> alertCallback,
            String strategyName) {
        log.debug("\n{}", filterChain.getFiltersSummary());

        log.debug("Screening {} symbols in parallel", symbols.size());
        long screenT0 = System.currentTimeMillis();

        List<ScreeningResult> parallelResults = schwabApiExecutor.executeParallel(symbols, symbol -> {
            return analyzeStock(symbol, filterChain.getIndicators(), filterChain.getConditions());
        }, alertCallback);

        List<MathExpression> expressions = (filterChain != null && filterChain.getConditions() != null)
                ? filterChain.getConditions().getFilterExpressions()
                : Collections.emptyList();
        List<MathExpression> fundamentalExpressions = (fundamentalConditions != null)
                ? fundamentalConditions.getFilterExpressions()
                : Collections.emptyList();

        List<ScreeningResult> results = new ArrayList<>();
        for (int i = 0; i < symbols.size(); i++) {
            String symbol = symbols.get(i);
            ScreeningResult result = i < parallelResults.size() ? parallelResults.get(i) : null;

            if (result == null) {
                if (strategyName != null) {
                    filterLogStore.logFilter(strategyName, symbol, "Technical Data Error", 1, 0);
                }
                continue;
            }

            boolean passesAll = true;
            if (CollectionUtils.isNotEmpty(expressions)) {
                for (MathExpression expr : expressions) {
                    boolean passes = expr.evaluate(result::getIndicatorValue);
                    if (strategyName != null) {
                        String details = formatIndicatorExpressionDetails(expr, result);
                        filterLogStore.logSymbolFilter(strategyName, symbol, "Technical: " + expr, details, 1, passes ? 1 : 0);
                    }
                    if (!passes) {
                        passesAll = false;
                        break;
                    }
                }
            }

            if (passesAll && CollectionUtils.isNotEmpty(fundamentalExpressions)) {
                for (MathExpression expr : fundamentalExpressions) {
                    boolean passes = expr.evaluate(result::getIndicatorValue);
                    if (strategyName != null) {
                        String details = formatIndicatorExpressionDetails(expr, result);
                        filterLogStore.logSymbolFilter(strategyName, symbol, "Fundamental: " + expr, details, 1, passes ? 1 : 0);
                    }
                    if (!passes) {
                        passesAll = false;
                        break;
                    }
                }
            }

            if (passesAll && CollectionUtils.isEmpty(expressions) && CollectionUtils.isEmpty(fundamentalExpressions)) {
                if (strategyName != null) {
                    filterLogStore.logFilter(strategyName, symbol, FilterStage.TECHNICAL_FILTER.displayName(), 1, 1);
                }
            }

            if (passesAll) {
                results.add(result);
                log.debug("\n{}", result);
            }
        }

        log.info("Screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /**
     * Screens {@code symbols} against technical indicators and fundamental conditions
     * without attaching a screener log prefix.
     *
     * @param symbols               list of stock tickers to evaluate
     * @param filterChain           technical indicator settings and filter expressions
     * @param fundamentalConditions optional fundamental filter conditions (nullable)
     * @param alertCallback         optional error notification callback
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            FundamentalFilterConditions fundamentalConditions,
            BiConsumer<String, String> alertCallback) {
        return screenStocks(symbols, filterChain, fundamentalConditions, alertCallback, null);
    }

    /**
     * Convenience overload without fundamental conditions or screener log prefix.
     *
     * @param symbols       list of stock tickers to evaluate
     * @param filterChain   technical indicator settings and filter expressions
     * @param alertCallback optional error notification callback
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(List<String> symbols, TechnicalFilterChain filterChain, BiConsumer<String, String> alertCallback) {
        return screenStocks(symbols, filterChain, null, alertCallback, null);
    }

    /**
     * Convenience overload without fundamental conditions.
     *
     * @param symbols       list of stock tickers to evaluate
     * @param filterChain   technical indicator settings and filter expressions
     * @param alertCallback optional error notification callback
     * @param screenerName  optional screener label for filter logging
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            BiConsumer<String, String> alertCallback,
            String strategyName) {
        return screenStocks(symbols, filterChain, null, alertCallback, strategyName);
    }

    /**
     * Analyzes a single stock and calculates all technical values.
     */
    public ScreeningResult analyzeStock(String symbol, TechnicalIndicators indicators, TechFilterConditions conditions) {
        // If a fully populated result is already in cache, use it immediately
        ScreeningResult cachedResult = technicalIndicatorCache.get(symbol);
        if (cachedResult != null) {
            ScreeningResult.ScreeningResultBuilder builder = cachedResult.toBuilder();
            builder.allTechnicalIndicatorsSummary(cachedResult.getFormattedSummary());
            
            // Filter RSI
            if (indicators.getRsiFilter() == null) {
                builder.rsi(0.0).previousRsi(0.0).rsiOversold(false).rsiOverbought(false)
                       .rsiBullishCrossover(false).rsiBearishCrossover(false);
            }
            
            // Filter Bollinger
            if (indicators.getBollingerFilter() == null) {
                builder.bollingerLower(0.0).bollingerMiddle(0.0).bollingerUpper(0.0)
                       .priceTouchingLowerBand(false).priceTouchingUpperBand(false);
            }
            
            // Filter MAs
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
            
            // Filter EMAs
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

        Integer hvPeriod = conditions != null ? conditions.getHvPeriod() : 20;
        PriceHistoryCache.HistoricalData cachedData = priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs);
        PriceHistoryResponse priceHistory = cachedData != null ? cachedData.getPriceHistory() : null;
        
        if (priceHistory == null) {
            return null;
        }

        Double hvRank = null;
        if (hvPeriod != null && hvPeriod > 0) {
            hvRank = volatilityCalculator.calculateHvRank(priceHistory, hvPeriod);
        }

        BarSeries series = TechnicalIndicatorUtils.buildBarSeries(symbol, priceHistory);
        if (series.getBarCount() == 0) {
            log.warn("[{}] No price history available", symbol);
            return null;
        }

        double currentPrice = series.getBar(series.getEndIndex()).getClosePrice().doubleValue();

        ScreeningResult.ScreeningResultBuilder builder = ScreeningResult.builder()
                .symbol(symbol)
                .currentPrice(currentPrice)
                .historicalVolatilityRank(hvRank);

        // RSI
        if (indicators.getRsiFilter() != null) {
            RSIFilter rsi = indicators.getRsiFilter();
            builder.rsi(rsi.getCurrentRSI(series))
                    .previousRsi(rsi.getPreviousRSI(series))
                    .rsiOversold(rsi.isOversold(series))
                    .rsiOverbought(rsi.isOverbought(series))
                    .rsiBullishCrossover(rsi.isBullishCrossover(series))
                    .rsiBearishCrossover(rsi.isBearishCrossover(series));
        }

        // Bollinger Bands
        if (indicators.getBollingerFilter() != null) {
            BollingerBandsFilter bb = indicators.getBollingerFilter();
            builder.bollingerLower(bb.getLowerBand(series))
                    .bollingerMiddle(bb.getMiddleBand(series))
                    .bollingerUpper(bb.getUpperBand(series))
                    .priceTouchingLowerBand(bb.isPriceTouchingLowerBand(series))
                    .priceTouchingUpperBand(bb.isPriceTouchingUpperBand(series));
        }

        // ATR
        if (indicators.getAtrFilter() != null) {
            builder.atr(indicators.getAtrFilter().getCurrentATR(series));
        }

        // Moving Averages
        if (indicators.getMaFilters() != null) {
            Map<Integer, Double> maValues = new HashMap<>();
            for (Map.Entry<Integer, MovingAverageFilter> entry : indicators.getMaFilters().entrySet()) {
                maValues.put(entry.getKey(), entry.getValue().getCurrentSMA(series));
            }
            builder.maValues(maValues);
        }

        // Exponential Moving Averages
        if (indicators.getEmaFilters() != null) {
            Map<Integer, Double> emaValues = new HashMap<>();
            for (Map.Entry<Integer, ExponentialMovingAverageFilter> entry : indicators.getEmaFilters().entrySet()) {
                emaValues.put(entry.getKey(), entry.getValue().getCurrentEMA(series));
            }
            builder.emaValues(emaValues);
        }

        // Volume
        builder.volume(series.getBar(series.getEndIndex()).getVolume().longValue());

        // Volume SMA calculation when any VOLUME_SMA<N> expression is configured
        if (conditions != null && conditions.getFilterExpressions() != null) {
            Set<Integer> volumeSmaPeriods = new LinkedHashSet<>();
            for (MathExpression expr : conditions.getFilterExpressions()) {
                Integer p = extractVolumeSmaPeriod(expr.getLeftVariable());
                if (p != null) {
                    volumeSmaPeriods.add(p);
                }
                p = extractVolumeSmaPeriod(expr.getRightVariable());
                if (p != null) {
                    volumeSmaPeriods.add(p);
                }
            }
            if (!volumeSmaPeriods.isEmpty()) {
                VolumeIndicator volumeInd = new VolumeIndicator(series);
                Map<Integer, Double> volumeMaValues = new HashMap<>();
                for (Integer period : volumeSmaPeriods) {
                    SMAIndicator sma = new SMAIndicator(volumeInd, period);
                    double value = sma.getValue(series.getEndIndex()).doubleValue();
                    volumeMaValues.put(period, value);
                    if (period <= 20) {
                        builder.volumeSmaShort(value);
                    }
                    if (period >= 50) {
                        builder.volumeSmaLong(value);
                    }
                }
                builder.volumeMaValues(volumeMaValues);
            }

            Set<Integer> highPeriods = new LinkedHashSet<>();
            for (MathExpression expr : conditions.getFilterExpressions()) {
                Integer p = TechnicalIndicatorUtils.extractHighPeriod(expr.getLeftVariable());
                if (p != null) {
                    highPeriods.add(p);
                }
                p = TechnicalIndicatorUtils.extractHighPeriod(expr.getRightVariable());
                if (p != null) {
                    highPeriods.add(p);
                }
            }
            if (!highPeriods.isEmpty()) {
                HighPriceIndicator highPrice = new HighPriceIndicator(series);
                Map<Integer, Double> highValuesMap = new HashMap<>();
                for (Integer period : highPeriods) {
                    HighestValueIndicator highest = new HighestValueIndicator(highPrice, period);
                    double value = highest.getValue(series.getEndIndex()).doubleValue();
                    highValuesMap.put(period, value);
                }
                builder.highValues(highValuesMap);
            }
        }

        // Market Cap
        QuotesResponse.QuoteData quoteData = quotesCache.get(symbol);
        if (quoteData == null && thinkOrSwimAPIs != null) {
            try {
                log.debug("Symbol {}: quoteData missing in cache, fetching on-demand", symbol);
                quoteData = thinkOrSwimAPIs.getQuote(symbol, null);
                if (quoteData != null) {
                    quotesCache.put(symbol, quoteData);
                }
            } catch (Exception e) {
                log.warn("Symbol {}: On-demand quote fetch failed: {}", symbol, e.getMessage());
            }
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

    private String formatIndicatorExpressionDetails(MathExpression expr, ScreeningResult result) {
        if (expr == null || result == null) return null;
        Double leftVal = result.getIndicatorValue(expr.getLeftVariable());
        if (leftVal == null) return null;
        String leftVar = expr.getLeftVariable().toUpperCase();
        String leftStr = String.format("%s: %.1f", leftVar, leftVal);

        String rightVar = expr.getRightVariable().trim().toUpperCase();
        try {
            double rightConst = Double.parseDouble(rightVar);
            return leftStr + " (target: " + String.format("%.1f", rightConst) + ")";
        } catch (NumberFormatException e) {
            Double rightVal = result.getIndicatorValue(rightVar);
            if (rightVal != null) {
                double scale = expr.getRightScale() != null ? expr.getRightScale() : 1.0;
                double offset = expr.getRightOffset() != null ? expr.getRightOffset() : 0.0;
                double target = (rightVal * scale) + offset;
                if (scale != 1.0 || offset != 0.0) {
                    return String.format("%s, %s: %.1f (target: %.1f)", leftStr, rightVar, rightVal, target);
                }
                return String.format("%s, %s: %.1f", leftStr, rightVar, rightVal);
            }
            return leftStr + ", " + rightVar + ": N/A";
        }
    }
}
