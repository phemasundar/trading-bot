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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Technical screener detecting intraday, multi-day, and 52-week high price drops
 * matching configured mathematical percentage thresholds.
 */
@Slf4j
@Component
public class PriceDropScreener {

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

    /** Convenience constructor creating default (unshared) caches and filter log store. */
    public PriceDropScreener(ThinkOrSwimAPIs thinkOrSwimAPIs, SchwabApiExecutor schwabApiExecutor) {
        this(thinkOrSwimAPIs, schwabApiExecutor,
                new PriceHistoryCache(), new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    /**
     * Screens stocks for price drops over a given number of trading days.
     * When lookbackDays is 0, uses intraday (daily) percent change from Quotes API.
     * When lookbackDays > 0, uses Price History API to compute multi-day change.
     *
     * @param symbols        List of stock symbols to screen
     * @param dropRules      Math expression rules to evaluate drop percentage against
     * @param lookbackDays   Number of trading days to look back (0 = intraday)
     * @param alertCallback  Error callback
     * @param screenerName   Optional screener name for logging to FilterLogStore
     * @return List of ScreeningResult for stocks matching the criteria
     */
    public List<ScreeningResult> screenPriceDrop(
            List<String> symbols, List<MathExpression> dropRules, int lookbackDays, BiConsumer<String, String> alertCallback, String screenerName) {

        if (lookbackDays == 0) {
            return screenIntradayDrop(symbols, dropRules, alertCallback, screenerName);
        } else {
            return screenMultiDayDrop(symbols, dropRules, lookbackDays, alertCallback, screenerName);
        }
    }

    /** Overload of {@link #screenPriceDrop(List, List, int, BiConsumer, String)} without filter logging. */
    public List<ScreeningResult> screenPriceDrop(
            List<String> symbols, List<MathExpression> dropRules, int lookbackDays, BiConsumer<String, String> alertCallback) {
        return screenPriceDrop(symbols, dropRules, lookbackDays, alertCallback, null);
    }

    /**
     * Screens stocks for drops from their 52-week high.
     *
     * @param symbols        List of stock symbols to screen
     * @param dropRules      Math expression rules to evaluate drop percentage against
     * @param alertCallback  Error callback
     * @param screenerName   Optional screener name for logging to FilterLogStore
     * @return List of ScreeningResult for stocks matching the criteria
     */
    public List<ScreeningResult> screen52WeekHighDrop(
            List<String> symbols, List<MathExpression> dropRules, BiConsumer<String, String> alertCallback, String screenerName) {

        List<ScreeningResult> results = new ArrayList<>();

        log.debug("Screening {} symbols for 52-week high drop rules", symbols.size());

        // Fetch quotes in batches of 50 (API limit consideration)
        for (int i = 0; i < symbols.size(); i += 50) {
            List<String> batch = symbols.subList(i, Math.min(i + 50, symbols.size()));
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
                    double currentPrice = quote.getLastPrice();
                    double high52w = quote.getFiftyTwoWeekHigh();

                    if (high52w <= 0 || currentPrice <= 0) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Price/52W High Invalid", 1, 0);
                        }
                        continue;
                    }

                    double dropPct = ((high52w - currentPrice) / high52w) * 100.0;
                    ScreeningResult result = buildResult(symbol, currentPrice, quote.getTotalVolume(),
                            dropPct, high52w, "52W_HIGH");
                    boolean passes = evaluateDropRules(dropRules, result, screenerName);

                    if (passes) {
                        results.add(buildResult(symbol, currentPrice, quote.getTotalVolume(),
                                dropPct, high52w, "52W_HIGH"));
                        log.debug("[{}] Down {}% from 52W high (${} -> ${})",
                                symbol, String.format("%.2f", dropPct),
                                String.format("%.2f", high52w), String.format("%.2f", currentPrice));
                    }
                }
            } catch (Exception e) {
                log.warn("Error fetching quotes for batch starting at {}: {}", i, e.getMessage());
                if (alertCallback != null) {
                    alertCallback.accept("Batch " + i, e.getMessage());
                }
            }
        }

        log.info("52-Week High Drop screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /** Overload of {@link #screen52WeekHighDrop(List, List, BiConsumer, String)} without filter logging. */
    public List<ScreeningResult> screen52WeekHighDrop(
            List<String> symbols, List<MathExpression> dropRules, BiConsumer<String, String> alertCallback) {
        return screen52WeekHighDrop(symbols, dropRules, alertCallback, null);
    }

    /**
     * Screens for intraday price drops using Quotes API netPercentChange.
     */
    private List<ScreeningResult> screenIntradayDrop(
            List<String> symbols, List<MathExpression> dropRules, BiConsumer<String, String> alertCallback, String screenerName) {

        List<ScreeningResult> results = new ArrayList<>();

        log.debug("Screening {} symbols for intraday drop rules", symbols.size());

        for (int i = 0; i < symbols.size(); i += 50) {
            List<String> batch = symbols.subList(i, Math.min(i + 50, symbols.size()));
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
                    double percentChange = quote.getNetPercentChange();
                    double currentPrice = quote.getLastPrice();
                    double closePrice = quote.getClosePrice();

                    // netPercentChange is negative for drops
                    double dropPct = Math.abs(percentChange);
                    ScreeningResult result = buildResult(symbol, currentPrice, quote.getTotalVolume(),
                            dropPct, closePrice, "INTRADAY");
                    boolean passes = evaluateDropRules(dropRules, result, screenerName);

                    if (passes) {
                        results.add(result);
                        log.debug("[{}] Down {}% intraday (${} -> ${})",
                                symbol, String.format("%.2f", dropPct),
                                String.format("%.2f", closePrice), String.format("%.2f", currentPrice));
                    }
                }
            } catch (Exception e) {
                log.warn("Error fetching quotes for batch starting at {}: {}", i, e.getMessage());
                if (alertCallback != null) {
                    alertCallback.accept("Batch " + i, e.getMessage());
                }
            }
        }

        log.info("Intraday drop screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /**
     * Screens for multi-day price drops using Price History API.
     */
    private List<ScreeningResult> screenMultiDayDrop(
            List<String> symbols, List<MathExpression> dropRules, int lookbackDays, BiConsumer<String, String> alertCallback, String screenerName) {

        log.debug("Screening {} symbols for drop rules over {} days (parallel)",
                symbols.size(), lookbackDays);

        long screenT0 = System.currentTimeMillis();

        // ── Parallel execution (Track B) ──
        List<ScreeningResult> parallelResults = schwabApiExecutor.executeParallel(
                symbols, symbol -> {
                    PriceHistoryCache.HistoricalData cachedData = priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs);
                    PriceHistoryResponse history = cachedData != null ? cachedData.getPriceHistory() : null;

                    if (history == null || history.getCandles() == null
                            || history.getCandles().isEmpty()) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Price History Missing", 1, 0);
                        }
                        return null;
                    }

                    List<PriceHistoryResponse.CandleData> candles = history.getCandles();
                    int totalBars = candles.size();

                    if (totalBars < lookbackDays + 1) {
                        log.debug("[{}] Not enough price history ({} bars, need {})",
                                symbol, totalBars, lookbackDays + 1);
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Insufficient Bars (< " + (lookbackDays + 1) + ")", 1, 0);
                        }
                        return null;
                    }

                    PriceHistoryResponse.CandleData currentCandle = candles.get(totalBars - 1);
                    double currentPrice = currentCandle.getClose();
                    long volume = currentCandle.getVolume();

                    PriceHistoryResponse.CandleData referenceCandle = candles.get(totalBars - 1 - lookbackDays);
                    double referencePrice = referenceCandle.getClose();

                    if (referencePrice <= 0) {
                        if (screenerName != null) {
                            filterLogStore.logFilter(screenerName, symbol, "Reference Price Invalid", 1, 0);
                        }
                        return null;
                    }

                    double dropPct = ((referencePrice - currentPrice) / referencePrice) * 100.0;

                    String dropType;
                    if (lookbackDays == 21) {
                        dropType = "1M";
                    } else if (lookbackDays == 63) {
                        dropType = "3M";
                    } else {
                        dropType = lookbackDays + "D";
                    }

                    ScreeningResult result = buildResult(symbol, currentPrice, volume, dropPct,
                            referencePrice, dropType);
                    boolean passes = evaluateDropRules(dropRules, result, screenerName);

                    if (passes) {
                        log.debug("[{}] Down {}% over {} days (${} -> ${})",
                                symbol, String.format("%.2f", dropPct), lookbackDays,
                                String.format("%.2f", referencePrice),
                                String.format("%.2f", currentPrice));
                        return result;
                    }
                    return null;
                }, alertCallback);

        // Collect non-null results
        List<ScreeningResult> results = new ArrayList<>();
        for (ScreeningResult r : parallelResults) {
            if (r != null)
                results.add(r);
        }

        log.info("Multi-day drop screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /**
     * Evaluates drop rules against a built ScreeningResult using the centralized
     * math expression evaluator.
     */
    private boolean evaluateDropRules(List<MathExpression> dropRules,
            ScreeningResult result, String screenerName) {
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

    /** Overload of {@link #evaluateDropRules(List, ScreeningResult, String)} without filter logging. */
    private boolean evaluateDropRules(List<MathExpression> dropRules,
            ScreeningResult result) {
        return evaluateDropRules(dropRules, result, null);
    }

    /**
     * Builds a ScreeningResult with drop-specific fields populated.
     */
    private ScreeningResult buildResult(
            String symbol, double currentPrice, long volume,
            double dropPercent, double referencePrice, String dropType) {

        ScreeningResult cachedResult = technicalIndicatorCache.get(symbol);
        ScreeningResult.ScreeningResultBuilder builder;
        
        if (cachedResult != null) {
            builder = cachedResult.toBuilder();
        } else {
            builder = ScreeningResult.builder();
        }

        builder.symbol(symbol)
                .currentPrice(currentPrice)
                .volume(volume)
                .dropPercent(dropPercent)
                .referencePrice(referencePrice)
                .dropType(dropType);

        // Fetch Market Cap and Company Name from QuotesCache (populated during prewarm)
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
