package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hemasundar.pojos.IVDataPoint;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Repository for handling IV data operations with Supabase.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IVDataRepository {
    private static final String IV_DATA_PATH = "/rest/v1/iv_data";
    private static final String IV_STATS_BULK_RPC_PATH = "/rest/v1/rpc/get_iv_stats_bulk";
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final int BATCH_SIZE = 500;

    private final SupabaseClient client;
    private final Cache<String, Map<String, Object>> ivStatsCache = Caffeine.newBuilder()
            .maximumSize(2_000)
            .expireAfterWrite(Duration.ofHours(6))
            .build();

    @Getter
    @Setter
    @Value("${supabase.iv-min-records:0}")
    private int minIVRecords;

    /**
     * Verifies that {@code supabase.iv-min-records} is configured with a positive value.
     *
     * @throws IllegalStateException if the property is missing or not positive
     */
    private void validateConfig() {
        if (minIVRecords <= 0) {
            throw new IllegalStateException("Required configuration 'supabase.iv-min-records' is not configured or invalid in application.properties");
        }
    }

    /**
     * Upserts a single IV data point to Supabase by delegating to {@link #upsertIVDataBatch(List)}.
     *
     * @param dataPoint IV data point to upsert
     * @throws IOException if API call fails
     */
    public void upsertIVData(IVDataPoint dataPoint) throws IOException {
        if (dataPoint != null) {
            upsertIVDataBatch(Collections.singletonList(dataPoint));
        }
    }

    /**
     * Upserts a batch of IV data points to Supabase in chunks of 500 records.
     * Uses PostgreSQL's ON CONFLICT to update if entry exists for same symbol and date.
     * All JSON objects contain uniform keys to satisfy PostgREST batch constraints.
     *
     * @param dataPoints list of IV data points to upsert
     * @throws IOException if API call fails after retries
     */
    public void upsertIVDataBatch(List<IVDataPoint> dataPoints) throws IOException {
        if (CollectionUtils.isEmpty(dataPoints)) {
            return;
        }

        String path = IV_DATA_PATH + "?on_conflict=symbol,date";

        for (List<IVDataPoint> chunk : ListUtils.partition(dataPoints, BATCH_SIZE)) {
            ArrayNode arrayNode = client.getObjectMapper().createArrayNode();
            for (IVDataPoint dp : chunk) {
                if (dp == null || StringUtils.isBlank(dp.getSymbol())) continue;
                ObjectNode node = client.getObjectMapper().createObjectNode();
                node.put("symbol", dp.getSymbol().toUpperCase());
                node.put("date", dp.getCurrentDate().format(DATE_FORMATTER));
                node.put("strike", dp.getStrike());
                node.put("dte", dp.getDte());
                node.put("expiry_date", dp.getExpiryDate());
                node.put("put_iv", dp.getAtmPutIV());
                node.put("call_iv", dp.getAtmCallIV());
                node.put("underlying_price", dp.getUnderlyingPrice());
                arrayNode.add(node);
            }

            if (arrayNode.isEmpty()) continue;

            String jsonPayload = client.getObjectMapper().writeValueAsString(arrayNode);
            sendUpsertBatchWithRetry(path, jsonPayload, chunk);
        }
    }

    /**
     * POSTs one upsert chunk to Supabase, retrying up to 3 times with exponential backoff on HTTP 429.
     * On success the IV stats cache entries for the batch's symbols are invalidated.
     *
     * @param path        PostgREST path including the {@code on_conflict} clause
     * @param jsonPayload JSON array body
     * @param batch       data points contained in the payload (used for cache invalidation)
     * @throws IOException on non-retryable errors, interruption or exhausted retries
     */
    private void sendUpsertBatchWithRetry(String path, String jsonPayload, List<IVDataPoint> batch) throws IOException {
        int maxRetries = 3;
        int retryCount = 0;

        while (retryCount <= maxRetries) {
            try {
                SupabaseResponse response = client.post(path, "resolution=merge-duplicates,return=minimal", jsonPayload);

                int statusCode = response.statusCode();

                if (statusCode == 200 || statusCode == 201) {
                    for (IVDataPoint dp : batch) {
                        if (dp != null && dp.getSymbol() != null) {
                            ivStatsCache.invalidate(dp.getSymbol().toUpperCase());
                        }
                    }
                    log.debug("Successfully upserted {} IV records to Supabase", batch.size());
                    return;
                } else if (statusCode == 429 && retryCount < maxRetries) {
                    retryCount++;
                    long waitTime = (long) Math.pow(2, retryCount) * 1000;
                    log.warn("Rate limit exceeded (429), retry {}/{} after {}ms", retryCount, maxRetries, waitTime);
                    Thread.sleep(waitTime);
                } else {
                    throw new IOException(String.format("Supabase API error: %d. Body: %s",
                            statusCode, StringUtils.defaultString(response.body())));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for retry", e);
            } catch (Exception e) {
                if (e instanceof IOException) {
                    throw (IOException) e;
                }
                throw new IOException("Failed to upsert IV batch: " + e.getMessage(), e);
            }
        }

        throw new IOException(String.format("Failed to upsert IV batch of %d items after %d retries", batch.size(), maxRetries));
    }

    /**
     * Computes the IV Rank for a symbol using the PostgreSQL get_iv_stats_bulk RPC.
     *
     * @param symbol stock ticker
     * @return IV Rank in range [0, 100], or {@code null} if data is insufficient (< 20 records)
     * @throws IOException if the Supabase API call fails
     */
    public Double getIVRank(String symbol) throws IOException {
        validateConfig();
        Map<String, Object> stats = getIVStats(symbol);
        if (stats.get("ivRank") instanceof Number num) {
            return num.doubleValue();
        }
        return null;
    }

    /**
     * Computes the IV Percentile for a symbol using the PostgreSQL get_iv_stats_bulk RPC.
     *
     * @param symbol stock ticker
     * @return IV Percentile in range [0, 100], or {@code null} if data is insufficient (< 20 records)
     * @throws IOException if the Supabase API call fails
     */
    public Double getIVPercentile(String symbol) throws IOException {
        validateConfig();
        Map<String, Object> stats = getIVStats(symbol);
        if (stats.get("ivPercentile") instanceof Number num) {
            return num.doubleValue();
        }
        return null;
    }

    /**
     * Retrieves the latest saved 30-day ATM Implied Volatility percentage for a symbol
     * from the PostgreSQL get_iv_stats_bulk RPC (requires {@code >= minIVRecords} historical rows).
     *
     * @param symbol stock ticker
     * @return current IV percentage (e.g. {@code 32.5}), or {@code null} if insufficient data
     * @throws IOException if the Supabase API call fails
     */
    public Double getCurrentIV(String symbol) throws IOException {
        validateConfig();
        Map<String, Object> stats = getIVStats(symbol);
        if (stats.get("currentIV") instanceof Number num) {
            return num.doubleValue();
        }
        return null;
    }

    /**
     * Returns a map of IV statistics for a symbol over the past 1 year:
     * {@code currentIV}, {@code minIV}, {@code maxIV}, {@code ivPercentile}, {@code ivRank},
     * and {@code recordCount}.
     *
     * @param symbol stock ticker
     * @return map of stats, or empty map if data is insufficient
     * @throws IOException if the Supabase API call fails
     */
    public Map<String, Object> getIVStats(String symbol) throws IOException {
        validateConfig();
        if (StringUtils.isBlank(symbol)) {
            return Collections.emptyMap();
        }
        String symUpper = symbol.trim().toUpperCase();

        Map<String, Object> cached = ivStatsCache.getIfPresent(symUpper);
        if (cached != null) {
            return cached;
        }

        Map<String, Map<String, Object>> result = getIVStatsForSymbols(Collections.singletonList(symUpper));
        return result.getOrDefault(symUpper, Collections.emptyMap());
    }

    /**
     * Clears the in-memory IV stats cache.
     */
    public void clearIVStatsCache() {
        ivStatsCache.invalidateAll();
        ivStatsCache.cleanUp();
        log.debug("IV stats cache cleared");
    }

    /**
     * Preloads IV statistics for a collection of symbols into memory using bulk RPC.
     *
     * @param symbols collection of stock tickers
     */
    public void preloadIVStats(Collection<String> symbols) {
        getIVStatsForSymbols(symbols);
    }

    /**
     * Computes IV statistics for multiple symbols in a single bulk RPC request to Supabase.
     * Results are cached in memory for subsequent single or multi-symbol lookups.
     *
     * @param symbols collection of stock tickers
     * @return map of uppercase symbol to IV stats map
     */
    public Map<String, Map<String, Object>> getIVStatsForSymbols(Collection<String> symbols) {
        validateConfig();
        if (CollectionUtils.isEmpty(symbols)) {
            return Collections.emptyMap();
        }

        List<String> uncached = symbols.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .map(String::toUpperCase)
                .distinct()
                .filter(sym -> ivStatsCache.getIfPresent(sym) == null)
                .collect(Collectors.toList());

        if (!uncached.isEmpty()) {
            for (List<String> chunk : ListUtils.partition(uncached, BATCH_SIZE)) {
                fetchAndCacheBulkIVStats(chunk);
            }
        }

        Map<String, Map<String, Object>> results = new LinkedHashMap<>();
        for (String sym : symbols) {
            if (StringUtils.isNotBlank(sym)) {
                String upper = sym.trim().toUpperCase();
                Map<String, Object> stats = ivStatsCache.getIfPresent(upper);
                if (stats != null && !stats.isEmpty()) {
                    results.put(upper, stats);
                }
            }
        }
        return results;
    }

    /**
     * Calls the bulk IV stats RPC for the given symbols and stores the results in the cache.
     * Symbols absent from the response (insufficient records) are negatively cached as empty maps.
     * Failures are logged and swallowed, leaving the symbols uncached.
     *
     * @param symbols uppercase tickers to fetch
     */
    private void fetchAndCacheBulkIVStats(List<String> symbols) {
        try {
            ObjectNode requestBody = client.getObjectMapper().createObjectNode();
            ArrayNode symbolsNode = requestBody.putArray("p_symbols");
            symbols.forEach(symbolsNode::add);
            requestBody.put("p_min_records", minIVRecords);

            String payload = client.getObjectMapper().writeValueAsString(requestBody);
            SupabaseResponse response = client.post(IV_STATS_BULK_RPC_PATH, null, payload);

            if (response.statusCode() == 200) {
                String body = StringUtils.defaultString(response.body());
                JsonNode arrayNode = client.getObjectMapper().readTree(body);

                if (arrayNode.isArray()) {
                    for (JsonNode item : arrayNode) {
                        String sym = item.hasNonNull("symbol") ? item.get("symbol").asText().toUpperCase() : null;
                        if (sym == null) continue;

                        Map<String, Object> stats = new LinkedHashMap<>();
                        if (item.hasNonNull("current_iv")) stats.put("currentIV", item.get("current_iv").asDouble());
                        if (item.hasNonNull("min_iv")) stats.put("minIV", item.get("min_iv").asDouble());
                        if (item.hasNonNull("max_iv")) stats.put("maxIV", item.get("max_iv").asDouble());
                        if (item.hasNonNull("iv_percentile")) stats.put("ivPercentile", item.get("iv_percentile").asDouble());
                        if (item.hasNonNull("iv_rank")) stats.put("ivRank", item.get("iv_rank").asDouble());
                        if (item.hasNonNull("record_count")) stats.put("recordCount", item.get("record_count").asInt());

                        ivStatsCache.put(sym, stats);
                    }
                    // Negative caching: mark requested symbols that have < 20 records (absent from RPC response)
                    for (String sym : symbols) {
                        ivStatsCache.asMap().putIfAbsent(sym, Collections.emptyMap());
                    }
                    log.debug("Successfully retrieved bulk IV stats for {} symbols via RPC", arrayNode.size());
                }
            } else {
                log.error("Failed to fetch bulk IV stats from Supabase RPC: {} - {}",
                        response.statusCode(), StringUtils.defaultString(response.body()));
            }
        } catch (Exception e) {
            log.error("Exception fetching bulk IV stats via RPC: {}", e.getMessage(), e);
        }
    }
}
