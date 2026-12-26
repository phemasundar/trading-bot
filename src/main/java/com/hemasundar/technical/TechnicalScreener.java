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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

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

    /**
     * Spring constructor. Null caches/log store fall back to fresh instances.
     *
     * @param thinkOrSwimAPIs         Schwab market data client
     * @param schwabApiExecutor       bounded executor for parallel Schwab calls
     * @param volatilityCalculator    historical volatility rank calculator
     * @param priceHistoryCache       price history cache, or null for a new one
     * @param quotesCache             quotes cache, or null for a new one
     * @param technicalIndicatorCache indicator cache, or null for a new one
     * @param filterLogStore          screening funnel log store, or null for a new one
     */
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

    /**
     * Convenience constructor that creates fresh caches and a new filter log store.
     */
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
        ScreeningResult cachedResult = technicalIndicatorCache.get(symbol);
        if (cachedResult != null) {
            return StockIndicatorCalculator.projectCachedResult(cachedResult, indicators);
        }

        Integer hvPeriod = conditions != null ? conditions.getHvPeriod() : 20;
        PriceHistoryCache.HistoricalData cachedData = priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs);
        PriceHistoryResponse priceHistory = cachedData != null ? cachedData.getPriceHistory() : null;
        if (priceHistory == null) {
            return null;
        }

        Double hvRank = (hvPeriod != null && hvPeriod > 0)
                ? volatilityCalculator.calculateHvRank(priceHistory, hvPeriod)
                : null;

        BarSeries series = TechnicalIndicatorUtils.buildBarSeries(symbol, priceHistory);
        if (series.getBarCount() == 0) {
            log.warn("[{}] No price history available", symbol);
            return null;
        }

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

        return StockIndicatorCalculator.calculateIndicators(symbol, series, hvRank, indicators, conditions, quoteData);
    }

    /**
     * Formats the left-hand indicator value and its right-hand target (constant or scaled/offset indicator) for log output.
     *
     * @param expr   the indicator condition expression
     * @param result screening result supplying indicator values
     * @return display text, or null if the expression/result is null or the left value is unavailable
     */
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
