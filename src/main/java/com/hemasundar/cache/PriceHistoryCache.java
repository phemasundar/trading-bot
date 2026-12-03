package com.hemasundar.cache;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.pojos.PriceHistoryResponse;
import lombok.extern.log4j.Log4j2;

/**
 * Thread-safe bounded singleton cache for price history and calculated historical
 * volatility.
 */
@Log4j2
public class PriceHistoryCache extends AbstractApiCache<PriceHistoryCache.HistoricalData> {

    public static final int DEFAULT_MAX_SIZE = 750;
    private static final PriceHistoryCache INSTANCE = new PriceHistoryCache();

    private PriceHistoryCache() {
        super(DEFAULT_MAX_SIZE);
    }

    /**
     * Returns the singleton {@link PriceHistoryCache} instance.
     *
     * @return global price history cache singleton
     */
    public static PriceHistoryCache getInstance() {
        return INSTANCE;
    }

    /**
     * Retrieves cached historical data for a symbol.
     *
     * @param symbol Stock symbol
     * @return HistoricalData if cached, null otherwise
     */
    @Override
    public HistoricalData get(String symbol) {
        HistoricalData data = cache.get(symbol);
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
     * Gets the HistoricalData for a symbol. If not cached, fetches 1-year daily history.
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
     * @param symbol Stock symbol
     * @param data   Historical data to cache
     */
    @Override
    public void put(String symbol, HistoricalData data) {
        super.put(symbol, data);
        log.debug("[PriceHistoryCache] Cached data for {}", symbol);
    }

    /**
     * POJO containing price history and calculated volatility.
     */
    public static class HistoricalData {
        private final PriceHistoryResponse priceHistory;

        public HistoricalData(PriceHistoryResponse priceHistory) {
            this.priceHistory = priceHistory;
        }

        public PriceHistoryResponse getPriceHistory() {
            return priceHistory;
        }
    }
}
