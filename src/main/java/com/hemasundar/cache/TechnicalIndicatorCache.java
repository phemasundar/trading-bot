package com.hemasundar.cache;

import com.hemasundar.technical.TechnicalScreener.ScreeningResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Thread-safe bounded Spring cache for pre-calculated technical indicator snapshots with TTL eviction.
 */
@Slf4j
@Component
public class TechnicalIndicatorCache extends AbstractApiCache<ScreeningResult> {

    public static final int DEFAULT_MAX_SIZE = 750;
    public static final Duration DEFAULT_TTL = Duration.ofHours(6);

    /**
     * Creates a technical indicator cache using default size and TTL bounds.
     */
    public TechnicalIndicatorCache() {
        super(DEFAULT_MAX_SIZE, DEFAULT_TTL);
    }

    /**
     * Creates a technical indicator cache with explicit maximum size and TTL bounds.
     *
     * @param maxSize maximum cached symbols
     * @param ttl     expiration duration after write
     */
    public TechnicalIndicatorCache(int maxSize, Duration ttl) {
        super(maxSize, ttl);
    }

    /**
     * Caches indicator data for a symbol.
     *
     * @param symbol stock ticker
     * @param data   calculated indicator snapshot
     */
    @Override
    public void put(String symbol, ScreeningResult data) {
        super.put(symbol, data);
        log.debug("[TechnicalIndicatorCache] Cached data for {}", symbol);
    }
}
