package com.hemasundar.cache;

import com.hemasundar.pojos.QuotesResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Thread-safe bounded Spring cache for Schwab quote and fundamental data with TTL eviction.
 */
@Slf4j
@Component
public class QuotesCache extends AbstractApiCache<QuotesResponse.QuoteData> {

    public static final int DEFAULT_MAX_SIZE = 750;
    public static final Duration DEFAULT_TTL = Duration.ofMinutes(30);

    /**
     * Creates a quotes cache using default size and TTL bounds.
     */
    public QuotesCache() {
        super(DEFAULT_MAX_SIZE, DEFAULT_TTL);
    }

    /**
     * Creates a quotes cache with explicit maximum size and TTL bounds.
     *
     * @param maxSize maximum cached symbols
     * @param ttl     expiration duration after write
     */
    public QuotesCache(int maxSize, Duration ttl) {
        super(maxSize, ttl);
    }
}
