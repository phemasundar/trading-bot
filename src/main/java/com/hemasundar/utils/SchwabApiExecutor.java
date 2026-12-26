package com.hemasundar.utils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Shared virtual-thread executor for parallel Schwab API calls with semaphore-bounded concurrency.
 *
 * <p>Executes one virtual thread per symbol while capping in-flight concurrent requests via a
 * {@link Semaphore}, waits for all to complete, and returns results in the original symbol order.
 *
 * <h3>Rate-limit safety</h3>
 * The Schwab Market Data API allows 120 requests/minute (~2 req/sec).
 * Each {@code getOptionChain} call takes 1–3 s on average, so with
 * {@code parallel-threads=8} we sustain at most 8 concurrent requests;
 * blocking I/O and 429 pauses park virtual threads rather than platform carrier threads.
 *
 * <h3>Configuration</h3>
 * <pre>
 *   schwab.api.parallel-threads=8          # max concurrent API permits
 *   schwab.api.rate-limit-pause-ms=60000   # pause on 429 before single retry
 * </pre>
 */
@Slf4j
@Component
public class SchwabApiExecutor {

    private final ExecutorService executor;
    private final Semaphore concurrencyLimiter;
    private final long rateLimitPauseMs;

    /**
     * Creates the executor.
     *
     * @param parallelThreads maximum concurrent API calls (minimum 1)
     * @param rateLimitPauseMs pause in milliseconds before the single retry after a 429
     */
    public SchwabApiExecutor(
            @Value("${schwab.api.parallel-threads:8}") int parallelThreads,
            @Value("${schwab.api.rate-limit-pause-ms:60000}") long rateLimitPauseMs) {
        int permits = Math.max(1, parallelThreads);
        this.concurrencyLimiter = new Semaphore(permits);
        this.executor = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("schwab-vt-", 0).factory());
        this.rateLimitPauseMs = rateLimitPauseMs;
        log.info("SchwabApiExecutor initialised with virtual threads (max concurrent={}), rate-limit pause {}ms",
                permits, rateLimitPauseMs);
    }

    /**
     * Executes {@code apiCall} for each symbol in parallel and returns results
     * in the same order as the input list. Symbols whose call throws an exception
     * produce a {@code null} in the result list; callers should filter these out.
     *
     * <p>A single automatic retry is attempted when the exception message contains
     * "429" (rate-limited). The thread sleeps for {@code rateLimitPauseMs} before
     * retrying.
     *
     * @param symbols list of stock symbols to process
     * @param apiCall function that takes a symbol and calls the Schwab API
     * @param alertCallback optional callback to receive error messages (symbol, errorMsg)
     * @param <T>     return type of the API call
     * @return list of results in the same order as {@code symbols}; may contain nulls
     */
    public <T> List<T> executeParallel(List<String> symbols, Function<String, T> apiCall, BiConsumer<String, String> alertCallback) {
        List<CompletableFuture<T>> futures = new ArrayList<>(symbols.size());

        for (String symbol : symbols) {
            futures.add(CompletableFuture.supplyAsync(
                    () -> executePermittedWithRetry(symbol, apiCall), executor));
        }

        List<T> results = new ArrayList<>(symbols.size());
        for (int i = 0; i < futures.size(); i++) {
            try {
                results.add(futures.get(i).join());
            } catch (Exception e) {
                log.error("Parallel API call failed for symbol [{}]: {}", symbols.get(i), e.getMessage());
                if (alertCallback != null) {
                    alertCallback.accept(symbols.get(i), e.getMessage() != null ? e.getMessage() : e.toString());
                }
                results.add(null);
            }
        }
        return results;
    }

    /** Convenience overload of {@link #executeParallel(List, Function, BiConsumer)} without an error callback. */
    public <T> List<T> executeParallel(List<String> symbols, Function<String, T> apiCall) {
        return executeParallel(symbols, apiCall, null);
    }

    /**
     * Executes an API action with one automatic 429 retry after pausing.
     */
    public <T> T executeWithRetry(String identifier, Supplier<T> apiCall) {
        try {
            return apiCall.get();
        } catch (Exception e) {
            if (isRateLimitError(e)) {
                log.warn("[{}] Rate-limited (429) — pausing {}ms then retrying",
                        identifier, rateLimitPauseMs);
                try {
                    Thread.sleep(rateLimitPauseMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                // Single retry after pause
                return apiCall.get();
            }
            throw e;
        }
    }

    /**
     * Acquires a concurrency permit, runs the call with 429 retry, and always releases the permit.
     *
     * @throws IllegalStateException if interrupted while waiting for a permit
     */
    private <T> T executePermittedWithRetry(String symbol, Function<String, T> apiCall) {
        try {
            concurrencyLimiter.acquire();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for Schwab API permit", ie);
        }
        try {
            return invokeWithRetry(symbol, apiCall);
        } finally {
            concurrencyLimiter.release();
        }
    }

    /** Applies {@code apiCall} to the symbol under {@link #executeWithRetry(String, Supplier)}. */
    private <T> T invokeWithRetry(String symbol, Function<String, T> apiCall) {
        return executeWithRetry(symbol, () -> apiCall.apply(symbol));
    }

    /** Returns true if the exception message indicates an HTTP 429 or rate-limit error. */
    private boolean isRateLimitError(Exception e) {
        String msg = e.getMessage();
        return msg != null && (msg.contains("429") || msg.toLowerCase().contains("rate limit"));
    }

    /** Stops accepting tasks on bean destruction and waits up to 30 seconds for running calls before forcing shutdown. */
    @PreDestroy
    public void shutdown() {
        log.info("Shutting down SchwabApiExecutor thread pool");
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
