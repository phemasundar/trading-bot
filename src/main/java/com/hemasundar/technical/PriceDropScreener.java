package com.hemasundar.technical;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.PriceHistoryCache;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.utils.SchwabApiExecutor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.ListUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Technical screener detecting intraday, multi-day, and 52-week high price drops
 * matching configured mathematical percentage thresholds.
 */
@Slf4j
@Component
public class PriceDropScreener {

    private static final int QUOTE_BATCH_SIZE = 50;

    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final SchwabApiExecutor schwabApiExecutor;
    @Getter
    private final PriceHistoryCache priceHistoryCache;
    @Getter
    private final QuotesCache quotesCache;
    @Getter
    private final TechnicalIndicatorCache technicalIndicatorCache;
    @Getter
    private final FilterLogStore filterLogStore;

    /**
     * Spring constructor; any {@code null} cache or log store is replaced with a fresh instance.
     */
    @Autowired
    public PriceDropScreener(
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            SchwabApiExecutor schwabApiExecutor,
            PriceHistoryCache priceHistoryCache,
            QuotesCache quotesCache,
            TechnicalIndicatorCache technicalIndicatorCache,
            FilterLogStore filterLogStore) {
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.schwabApiExecutor = schwabApiExecutor;
        this.priceHistoryCache = priceHistoryCache != null ? priceHistoryCache : new PriceHistoryCache();
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
        this.filterLogStore = filterLogStore != null ? filterLogStore : new FilterLogStore();
    }

    /**
     * Screens stocks for price drops over a given number of trading days.
     * When {@code lookbackDays} is 0, uses intraday percent change from the Quotes API;
     * otherwise computes multi-day change from Price History candles.
     *
     * @param symbols       stock symbols to screen
     * @param dropRules     math expression rules evaluated against drop percentage
     * @param lookbackDays  trading days to look back (0 = intraday)
     * @param alertCallback error callback receiving {@code (context, message)}
     * @param screenerName  optional screener name for {@link FilterLogStore} logging
     * @return matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenPriceDrop(
            List<String> symbols, List<MathExpression> dropRules, int lookbackDays,
            BiConsumer<String, String> alertCallback, String screenerName) {
        if (lookbackDays == 0) {
            return screenIntradayDrop(symbols, dropRules, alertCallback, screenerName);
        }
        return screenMultiDayDrop(symbols, dropRules, lookbackDays, alertCallback, screenerName);
    }

    /**
     * Screens stocks for drops from their 52-week high using batched Quotes API lookups.
     *
     * @param symbols       stock symbols to screen
     * @param dropRules     math expression rules evaluated against drop percentage
     * @param alertCallback error callback receiving {@code (context, message)}
     * @param screenerName  optional screener name for {@link FilterLogStore} logging
     * @return matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screen52WeekHighDrop(
            List<String> symbols, List<MathExpression> dropRules,
            BiConsumer<String, String> alertCallback, String screenerName) {
        return screenQuoteBatchDrop(symbols, dropRules, alertCallback, screenerName,
                "52-Week High Drop", quote -> {
                    double currentPrice = quote.getLastPrice();
                    double high52w = quote.getFiftyTwoWeekHigh();
                    if (high52w <= 0 || currentPrice <= 0) {
                        return QuoteDropMetrics.invalid("Price/52W High Invalid");
                    }
                    double dropPct = ((high52w - currentPrice) / high52w) * 100.0;
                    return new QuoteDropMetrics(dropPct, high52w, "52W_HIGH", null);
                });
    }

    /** Screens for intraday price drops using Quotes API {@code netPercentChange}. */
    private List<ScreeningResult> screenIntradayDrop(
            List<String> symbols, List<MathExpression> dropRules,
            BiConsumer<String, String> alertCallback, String screenerName) {
        return screenQuoteBatchDrop(symbols, dropRules, alertCallback, screenerName,
                "Intraday drop", quote -> new QuoteDropMetrics(
                        Math.abs(quote.getNetPercentChange()), quote.getClosePrice(), "INTRADAY", null));
    }

    /** Extracted quote drop metrics (or an invalid-data filter-log stage). */
    private record QuoteDropMetrics(double dropPct, double referencePrice, String dropType, String invalidReason) {
        static QuoteDropMetrics invalid(String reason) {
            return new QuoteDropMetrics(0.0, 0.0, null, reason);
        }
    }

    /**
     * Shared batched Quotes API drop-screening loop used by intraday and 52-week-high screeners.
     */
    private List<ScreeningResult> screenQuoteBatchDrop(
            List<String> symbols,
            List<MathExpression> dropRules,
            BiConsumer<String, String> alertCallback,
            String screenerName,
            String logLabel,
            Function<QuotesResponse.Quote, QuoteDropMetrics> metricsExtractor) {
        List<ScreeningResult> results = new ArrayList<>();
        log.debug("Screening {} symbols for {} rules", symbols.size(), logLabel.toLowerCase());

        int batchStart = 0;
        for (List<String> batch : ListUtils.partition(symbols, QUOTE_BATCH_SIZE)) {
            try {
                Map<String, QuotesResponse.QuoteData> quotes = thinkOrSwimAPIs.getQuotes(batch);
                for (Map.Entry<String, QuotesResponse.QuoteData> entry : quotes.entrySet()) {
                    String symbol = entry.getKey();
                    QuotesResponse.QuoteData quoteData = entry.getValue();
                    if (quoteData == null || quoteData.getQuote() == null) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Quote Data Missing", 1, 0);
                        }
                        continue;
                    }

                    QuotesResponse.Quote quote = quoteData.getQuote();
                    QuoteDropMetrics metrics = metricsExtractor.apply(quote);
                    if (metrics.invalidReason() != null) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, metrics.invalidReason(), 1, 0);
                        }
                        continue;
                    }

                    double currentPrice = quote.getLastPrice();
                    ScreeningResult result = buildResult(symbol, currentPrice, quote.getTotalVolume(),
                            metrics.dropPct(), metrics.referencePrice(), metrics.dropType());
                    if (evaluateDropRules(dropRules, result, screenerName)) {
                        results.add(result);
                        log.debug("[{}] Down {}% [{}] (${} -> ${})",
                                symbol, String.format("%.2f", metrics.dropPct()), metrics.dropType(),
                                String.format("%.2f", metrics.referencePrice()), String.format("%.2f", currentPrice));
                    }
                }
            } catch (Exception e) {
                log.warn("Error fetching quotes for batch starting at {}: {}", batchStart, e.getMessage());
                if (alertCallback != null) {
                    alertCallback.accept("Batch " + batchStart, e.getMessage());
                }
            }
            batchStart += batch.size();
        }

        log.info("{} screening complete. Found {} stocks matching criteria.", logLabel, results.size());
        return results;
    }

    /** Screens for multi-day price drops using Price History API candles. */
    private List<ScreeningResult> screenMultiDayDrop(
            List<String> symbols, List<MathExpression> dropRules, int lookbackDays,
            BiConsumer<String, String> alertCallback, String screenerName) {
        log.debug("Screening {} symbols for drop rules over {} days (parallel)", symbols.size(), lookbackDays);

        List<ScreeningResult> parallelResults = schwabApiExecutor.executeParallel(
                symbols, symbol -> {
                    PriceHistoryCache.HistoricalData cachedData = priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs);
                    PriceHistoryResponse history = cachedData != null ? cachedData.getPriceHistory() : null;

                    if (history == null || CollectionUtils.isEmpty(history.getCandles())) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Price History Missing", 1, 0);
                        }
                        return null;
                    }

                    List<PriceHistoryResponse.CandleData> candles = history.getCandles();
                    int totalBars = candles.size();
                    if (totalBars < lookbackDays + 1) {
                        log.debug("[{}] Not enough price history ({} bars, need {})", symbol, totalBars, lookbackDays + 1);
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Insufficient Bars (< " + (lookbackDays + 1) + ")", 1, 0);
                        }
                        return null;
                    }

                    PriceHistoryResponse.CandleData currentCandle = candles.get(totalBars - 1);
                    double currentPrice = currentCandle.getClose();
                    long volume = currentCandle.getVolume();
                    double referencePrice = candles.get(totalBars - 1 - lookbackDays).getClose();

                    if (referencePrice <= 0) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Reference Price Invalid", 1, 0);
                        }
                        return null;
                    }

                    double dropPct = ((referencePrice - currentPrice) / referencePrice) * 100.0;
                    String dropType = lookbackDays == 21 ? "1M" : (lookbackDays == 63 ? "3M" : lookbackDays + "D");

                    ScreeningResult result = buildResult(symbol, currentPrice, volume, dropPct, referencePrice, dropType);
                    if (evaluateDropRules(dropRules, result, screenerName)) {
                        log.debug("[{}] Down {}% over {} days (${} -> ${})",
                                symbol, String.format("%.2f", dropPct), lookbackDays,
                                String.format("%.2f", referencePrice), String.format("%.2f", currentPrice));
                        return result;
                    }
                    return null;
                }, alertCallback);

        List<ScreeningResult> results = new ArrayList<>();
        for (ScreeningResult r : parallelResults) {
            if (r != null) {
                results.add(r);
            }
        }

        log.info("Multi-day drop screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /** Evaluates all drop rules against a built {@link ScreeningResult} using the math evaluator. */
    private boolean evaluateDropRules(List<MathExpression> dropRules, ScreeningResult result, String screenerName) {
        if (CollectionUtils.isEmpty(dropRules)) {
            return false;
        }
        boolean passesAll = true;
        for (MathExpression expr : dropRules) {
            boolean passes = expr.evaluate(result::getIndicatorValue);
            if (screenerName != null) {
                filterLogStore.logFilter(screenerName, result.getSymbol(), "Technical: " + expr, 1, passes ? 1 : 0);
            }
            if (!passes) {
                passesAll = false;
                break;
            }
        }
        return passesAll;
    }

    /** Builds a {@link ScreeningResult} enriched with cached indicators, market cap, and company name. */
    private ScreeningResult buildResult(
            String symbol, double currentPrice, long volume,
            double dropPercent, double referencePrice, String dropType) {
        ScreeningResult cachedResult = technicalIndicatorCache.get(symbol);
        ScreeningResult.ScreeningResultBuilder builder = cachedResult != null
                ? cachedResult.toBuilder()
                : ScreeningResult.builder();

        builder.symbol(symbol)
                .currentPrice(currentPrice)
                .volume(volume)
                .dropPercent(dropPercent)
                .referencePrice(referencePrice)
                .dropType(dropType);

        QuotesResponse.QuoteData quoteData = quotesCache.get(symbol);
        if (quoteData != null) {
            builder.marketCapB(quoteData.getMarketCapB());
            if (quoteData.getReference() != null) {
                builder.companyName(quoteData.getReference().getDescription());
            }
        }

        ScreeningResult built = builder.build();
        built.setAllTechnicalIndicatorsSummary(built.getFormattedSummary());
        return built;
    }
}
