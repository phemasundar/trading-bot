package com.hemasundar.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hemasundar.utils.SchwabApiExecutor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Base generic cache for API responses backed by {@link Caffeine} with TTL expiration
 * and optional maximum size bounds.
 *
 * @param <T> type of cached data
 */
@Slf4j
public abstract class AbstractApiCache<T> {

    private static final int PREWARM_BATCH_SIZE = 50;
    private static final Duration DEFAULT_TTL = Duration.ofHours(6);

    protected final Cache<String, T> cache;

    @Getter
    protected final AtomicInteger apiCallCounter = new AtomicInteger(0);
    @Getter
    protected final AtomicInteger hits = new AtomicInteger(0);
    @Getter
    protected final AtomicInteger misses = new AtomicInteger(0);

    /** Creates an unbounded cache with the default 6-hour TTL. */
    protected AbstractApiCache() {
        this(0, DEFAULT_TTL);
    }

    /**
     * Creates a cache with the default 6-hour TTL.
     *
     * @param maxSize maximum entries; {@code <= 0} means unbounded
     */
    protected AbstractApiCache(int maxSize) {
        this(maxSize, DEFAULT_TTL);
    }

    /**
     * Creates a cache with the given size bound and write-expiry.
     *
     * @param maxSize          maximum entries; {@code <= 0} means unbounded
     * @param expireAfterWrite TTL after write; {@code null} falls back to the 6-hour default
     */
    protected AbstractApiCache(int maxSize, Duration expireAfterWrite) {
        Duration ttl = expireAfterWrite != null ? expireAfterWrite : DEFAULT_TTL;
        Caffeine<Object, Object> builder = Caffeine.newBuilder().expireAfterWrite(ttl);
        if (maxSize > 0) {
            builder.maximumSize(maxSize);
        }
        this.cache = builder.build();
    }

    /**
     * Pre-warms the cache by fetching all uncached {@code symbols} in parallel via
     * the supplied {@link SchwabApiExecutor}, partitioned into bounded batches.
     *
     * @param symbols       union of all securities to fetch
     * @param executor      shared parallel executor
     * @param fetchFunction function to fetch the data from the API
     * @param alertCallback optional error callback
     */
    public void prewarm(List<String> symbols, SchwabApiExecutor executor,
                        Function<String, T> fetchFunction, BiConsumer<String, String> alertCallback) {
        if (CollectionUtils.isEmpty(symbols)) {
            return;
        }

        List<String> uncached = symbols.stream()
                .distinct()
                .filter(s -> !isCached(s))
                .toList();

        if (uncached.isEmpty()) {
            log.debug("Cache pre-warm: all {} symbols already cached", symbols.size());
            return;
        }

        log.debug("Cache pre-warm: fetching {} symbols in parallel (skipping {} already cached)",
                uncached.size(), symbols.size() - uncached.size());

        long t0 = System.currentTimeMillis();
        for (int start = 0; start < uncached.size(); start += PREWARM_BATCH_SIZE) {
            int end = Math.min(start + PREWARM_BATCH_SIZE, uncached.size());
            List<String> batch = uncached.subList(start, end);

            List<T> responses = executor.executeParallel(batch,
                    symbol -> {
                        apiCallCounter.incrementAndGet();
                        return fetchFunction.apply(symbol);
                    }, alertCallback);

            for (int i = 0; i < batch.size(); i++) {
                T resp = responses.get(i);
                if (resp != null) {
                    put(batch.get(i), resp);
                } else {
                    log.warn("Pre-warm failed for symbol: {}", batch.get(i));
                }
            }
        }

        log.debug("Cache pre-warm complete: {}/{} symbols fetched in {}ms",
                uncached.size(), symbols.size(), System.currentTimeMillis() - t0);
    }

    /**
     * Returns {@code true} if an unexpired entry is cached for {@code symbol}.
     *
     * @param symbol stock ticker
     * @return {@code true} if cached
     */
    public boolean isCached(String symbol) {
        return symbol != null && cache.getIfPresent(symbol) != null;
    }

    /**
     * Stores cached data for {@code symbol}.
     *
     * @param symbol stock ticker
     * @param data   cached payload
     */
    public void put(String symbol, T data) {
        if (symbol != null && data != null) {
            cache.put(symbol, data);
        }
    }

    /**
     * Evicts a single symbol from the cache.
     *
     * @param symbol stock ticker
     */
    public void evict(String symbol) {
        if (symbol != null) {
            cache.invalidate(symbol);
        }
    }

    /**
     * Evicts a collection of symbols from the cache.
     *
     * @param symbols stock tickers to remove
     */
    public void evictAll(Collection<String> symbols) {
        if (CollectionUtils.isNotEmpty(symbols)) {
            List<String> keys = symbols.stream().filter(Objects::nonNull).toList();
            if (!keys.isEmpty()) {
                cache.invalidateAll(keys);
            }
        }
    }

    /**
     * Retrieves cached data for {@code symbol}, recording hit/miss metrics.
     *
     * @param symbol stock ticker
     * @return cached payload if present and unexpired, otherwise {@code null}
     */
    public T get(String symbol) {
        T data = symbol != null ? cache.getIfPresent(symbol) : null;
        if (data != null) {
            hits.incrementAndGet();
        } else {
            misses.incrementAndGet();
        }
        return data;
    }

    /**
     * Triggers pending maintenance and returns the current number of live cached symbols.
     */
    public int size() {
        cache.cleanUp();
        return (int) cache.estimatedSize();
    }

    /**
     * Clears all cached data and resets counters.
     */
    public void clear() {
        cache.invalidateAll();
        cache.cleanUp();
        apiCallCounter.set(0);
        hits.set(0);
        misses.set(0);
        log.debug("[Cache] Cleared");
    }

    /**
     * Returns a formatted summary of hit/miss and API call counters.
     */
    public String getStats() {
        int totalCalls = hits.get() + misses.get();
        double hitRate = totalCalls > 0 ? (hits.get() * 100.0 / totalCalls) : 0;
        return String.format("Cache - Hits: %d | Misses: %d | Hit Rate: %.1f%% | Cached Symbols: %d | Total API calls: %d",
                hits.get(), misses.get(), hitRate, size(), apiCallCounter.get());
    }

    /**
     * Logs the current cache hit/miss and API call summary at debug level.
     */
    public void printStats() {
        log.debug(getStats());
    }
}
