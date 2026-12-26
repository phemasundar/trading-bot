package com.hemasundar.cache;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.pojos.PriceHistoryResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Thread-safe bounded Spring cache for 1-year daily price history responses with TTL eviction.
 */
@Slf4j
@Component
public class PriceHistoryCache extends AbstractApiCache<PriceHistoryCache.HistoricalData> {

    public static final int DEFAULT_MAX_SIZE = 750;
    public static final Duration DEFAULT_TTL = Duration.ofHours(6);

    /**
     * Creates a price history cache using default size and TTL bounds.
     */
    public PriceHistoryCache() {
        super(DEFAULT_MAX_SIZE, DEFAULT_TTL);
    }

    /**
     * Creates a price history cache with explicit maximum size and TTL bounds.
     *
     * @param maxSize maximum cached symbols
     * @param ttl     expiration duration after write
     */
    public PriceHistoryCache(int maxSize, Duration ttl) {
        super(maxSize, ttl);
    }

    /**
     * Retrieves cached historical data for a symbol.
     *
     * @param symbol stock ticker
     * @return cached {@link HistoricalData}, or {@code null} on miss
     */
    @Override
    public HistoricalData get(String symbol) {
        HistoricalData data = symbol != null ? cache.getIfPresent(symbol) : null;
        if (data != null) {
            hits.incrementAndGet();
            log.debug("[PriceHistoryCache] HIT for {}", symbol);
        } else {
            misses.incrementAndGet();
            log.debug("[PriceHistoryCache] MISS for {}", symbol);
        }
        return data;
    }

    /**
     * Returns cached 1-year daily history for {@code symbol}, fetching from Schwab API on miss.
     *
     * @param symbol    stock ticker
     * @param schwabApi Schwab market data client
     * @return populated {@link HistoricalData} wrapper
     */
    public HistoricalData getHistoricalData(String symbol, ThinkOrSwimAPIs schwabApi) {
        HistoricalData data = get(symbol);
        if (data != null) {
            return data;
        }

        apiCallCounter.incrementAndGet();
        log.debug("[PriceHistoryCache] Fetching price history for {}", symbol);
        PriceHistoryResponse priceHistory = schwabApi.getYearlyPriceHistory(symbol, 1);

        data = new HistoricalData(priceHistory);
        put(symbol, data);
        return data;
    }

    /**
     * Caches historical data for a symbol.
     *
     * @param symbol stock ticker
     * @param data   historical data wrapper
     */
    @Override
    public void put(String symbol, HistoricalData data) {
        super.put(symbol, data);
        log.debug("[PriceHistoryCache] Cached data for {}", symbol);
    }

    /**
     * Wrapper holding a symbol's 1-year {@link PriceHistoryResponse}.
     */
    public static class HistoricalData {
        private final PriceHistoryResponse priceHistory;

        /**
         * Wraps the given price history response.
         *
         * @param priceHistory one-year price history for a symbol
         */
        public HistoricalData(PriceHistoryResponse priceHistory) {
            this.priceHistory = priceHistory;
        }

        /**
         * @return the wrapped price history response
         */
        public PriceHistoryResponse getPriceHistory() {
            return priceHistory;
        }
    }
}
