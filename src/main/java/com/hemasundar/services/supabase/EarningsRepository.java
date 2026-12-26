package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Supabase-backed repository and Spring-managed Caffeine TTL cache for historical and upcoming
 * corporate earnings events ({@code public.earnings_events} &amp; {@code public.earnings_sync_status}).
 */
@Slf4j
@Component
public class EarningsRepository {

    static final String UPSERT_EARNINGS_RPC_PATH = "/rest/v1/rpc/upsert_symbol_earnings";
    static final String GET_ALL_EARNINGS_RPC_PATH = "/rest/v1/rpc/get_all_earnings_cache";
    static final ZoneId CDT_ZONE = ZoneId.of("America/Chicago");
    static final Duration HYDRATION_TTL = Duration.ofHours(6);
    static final int DEFAULT_LOOKBACK_DAYS = 30;

    private final SupabaseClient client;

    @Getter
    @Setter
    private volatile int cacheValidityDays;

    private final Cache<String, EarningsCache.CacheEntry> symbolCache = Caffeine.newBuilder()
            .maximumSize(2_000)
            .expireAfterWrite(HYDRATION_TTL)
            .build();

    private volatile String lastUpdated;
    private volatile Instant hydratedAt;

    /**
     * Initializes the earnings repository with configured freshness window.
     *
     * @param client            active Supabase client (nullable or unconfigured in isolated tests)
     * @param cacheValidityDays number of days cached symbol earnings stay valid before re-fetching
     */
    @Autowired
    public EarningsRepository(
            SupabaseClient client,
            @Value("${earnings.cache-validity-days:0}") int cacheValidityDays) {
        this.client = client;
        this.cacheValidityDays = cacheValidityDays;
    }

    /**
     * Retrieves cached earnings events for a symbol when present and within {@code cacheValidityDays}.
     *
     * @param symbol     the stock ticker symbol
     * @param targetDate the caller's upper-bound horizon date
     * @return list of earnings events (possibly empty for ETFs) if fresh, or {@code null} on miss/stale
     */
    public List<EarningCalendar> getEarningsFromCache(String symbol, LocalDate targetDate) {
        if (cacheValidityDays <= 0) {
            throw new IllegalStateException(
                    "earnings.cache-validity-days is not configured or invalid in application.properties");
        }
        if (StringUtils.isBlank(symbol)) {
            return null;
        }
        ensureHydrated();

        String normSym = symbol.trim().toUpperCase();
        EarningsCache.CacheEntry entry = symbolCache.getIfPresent(normSym);
        if (entry == null || StringUtils.isBlank(entry.getLastFetched())) {
            return null;
        }

        LocalDate lastFetched = LocalDate.parse(entry.getLastFetched().substring(0, 10));
        long daysSinceFetch = ChronoUnit.DAYS.between(lastFetched, LocalDate.now(CDT_ZONE));
        if (daysSinceFetch > cacheValidityDays) {
            log.debug("Earnings cache stale for {} (fetched {} days ago, max allowed: {}). Requesting fresh data.",
                    normSym, daysSinceFetch, cacheValidityDays);
            return null;
        }

        log.debug("Using cached earnings for {}", normSym);
        return entry.getEarnings() != null ? entry.getEarnings() : Collections.emptyList();
    }

    /**
     * Updates the symbol cache using the default 30-day lookback window and persists to Supabase.
     *
     * @param symbol   the stock ticker symbol
     * @param earnings newly fetched earnings events
     */
    public void updateCache(String symbol, List<EarningCalendar> earnings) {
        updateCache(symbol, LocalDate.now(CDT_ZONE).minusDays(DEFAULT_LOOKBACK_DAYS), earnings);
    }

    /**
     * Merges fetched earnings from {@code fromDate} onward with older historical events, updates the
     * in-memory Caffeine cache, and upserts the window into Supabase.
     *
     * @param symbol   the stock ticker symbol
     * @param fromDate inclusive lower bound of the FinnHub fetch window
     * @param earnings newly fetched earnings events within {@code [fromDate, toDate]}
     */
    public synchronized void updateCache(
            String symbol, LocalDate fromDate, List<EarningCalendar> earnings) {
        if (StringUtils.isBlank(symbol)) {
            return;
        }
        ensureHydrated();

        String normSym = symbol.trim().toUpperCase();
        LocalDate effectiveFromDate = fromDate != null
                ? fromDate
                : LocalDate.now(CDT_ZONE).minusDays(DEFAULT_LOOKBACK_DAYS);

        Map<LocalDate, EarningCalendar> freshByDate = new LinkedHashMap<>();
        if (CollectionUtils.isNotEmpty(earnings)) {
            for (EarningCalendar incoming : earnings) {
                if (incoming == null || incoming.getDate() == null) {
                    continue;
                }
                incoming.setSymbol(normSym);
                freshByDate.merge(incoming.getDate(), incoming, EarningsRepository::mergeEvents);
            }
        }

        List<EarningCalendar> merged = new ArrayList<>();
        EarningsCache.CacheEntry existingEntry = symbolCache.getIfPresent(normSym);
        if (existingEntry != null && CollectionUtils.isNotEmpty(existingEntry.getEarnings())) {
            for (EarningCalendar prev : existingEntry.getEarnings()) {
                if (prev == null || prev.getDate() == null) {
                    continue;
                }
                if (prev.getDate().isBefore(effectiveFromDate)) {
                    merged.add(prev);
                } else if (freshByDate.containsKey(prev.getDate())) {
                    // Preserve prior actuals/estimates if FinnHub omits a field inside the lookback window
                    freshByDate.compute(prev.getDate(), (d, incoming) -> mergeEvents(incoming, prev));
                }
            }
        }
        merged.addAll(freshByDate.values());
        merged.sort(Comparator.comparing(EarningCalendar::getDate, Comparator.nullsLast(Comparator.naturalOrder())));

        String nowIso = ZonedDateTime.now(CDT_ZONE).toOffsetDateTime().toString();
        symbolCache.put(normSym, EarningsCache.CacheEntry.builder()
                .lastFetched(nowIso)
                .earnings(merged)
                .build());
        this.lastUpdated = nowIso;

        if (client != null && client.isConfigured()) {
            List<EarningCalendar> windowEvents = merged.stream()
                    .filter(e -> e.getDate() != null && !e.getDate().isBefore(effectiveFromDate))
                    .toList();
            upsertSymbolToSupabase(normSym, effectiveFromDate, nowIso, windowEvents);
        }
    }

    /**
     * Returns a snapshot of all cached symbol earnings entries for calendar rendering.
     *
     * @return {@link EarningsCache} snapshot hydrated from Supabase
     */
    public EarningsCache getEarningsCache() {
        ensureHydrated();
        return EarningsCache.builder()
                .lastUpdated(lastUpdated)
                .cache(new LinkedHashMap<>(symbolCache.asMap()))
                .build();
    }

    /**
     * Clears the in-memory Caffeine earnings cache so the next access re-hydrates from Supabase.
     */
    public synchronized void clearCache() {
        symbolCache.invalidateAll();
        symbolCache.cleanUp();
        lastUpdated = null;
        hydratedAt = null;
    }

    /**
     * Lazily hydrates the in-memory cache from Supabase when it is stale (older than the hydration TTL); double-checked under a lock. No-op if Supabase is not configured.
     */
    private void ensureHydrated() {
        if (client == null || !client.isConfigured()) {
            return;
        }
        Instant snapshot = hydratedAt;
        if (snapshot != null && Duration.between(snapshot, Instant.now()).compareTo(HYDRATION_TTL) < 0) {
            return;
        }
        synchronized (this) {
            if (hydratedAt != null && Duration.between(hydratedAt, Instant.now()).compareTo(HYDRATION_TTL) < 0) {
                return;
            }
            hydrateFromSupabase();
        }
    }

    /**
     * Loads all cached earnings via the get-all-earnings RPC into the Caffeine cache, normalizing timestamps to Chicago time and mapping {@code GOOGL} to {@code GOOG}. Failures are logged and leave the cache unchanged.
     */
    private void hydrateFromSupabase() {
        try {
            SupabaseResponse response = client.post(GET_ALL_EARNINGS_RPC_PATH, null, "{}");
            if (response.statusCode() != 200) {
                log.warn("Failed to hydrate earnings cache from Supabase: HTTP {} - {}",
                        response.statusCode(), response.body());
                return;
            }
            String body = StringUtils.defaultString(response.body());
            if (StringUtils.isBlank(body)) {
                return;
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode root = mapper.readTree(body);
            if (root == null || root.isNull()) {
                return;
            }

            if (root.hasNonNull("lastUpdated")) {
                this.lastUpdated = normalizeToChicagoIso(root.get("lastUpdated").asText());
            }

            JsonNode symbolsNode = root.get("symbols");
            if (symbolsNode != null && symbolsNode.isObject()) {
                boolean hasGoog = symbolsNode.has("GOOG");
                Iterator<Map.Entry<String, JsonNode>> fields = symbolsNode.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> entry = fields.next();
                    String sym = entry.getKey() != null ? entry.getKey().trim().toUpperCase() : "";
                    if (StringUtils.isBlank(sym) || (hasGoog && "GOOGL".equals(sym))) {
                        continue;
                    }
                    String canonicalSym = "GOOGL".equals(sym) ? "GOOG" : sym;
                    JsonNode entryNode = entry.getValue();
                    String symFetched = entryNode.hasNonNull("lastFetched")
                            ? normalizeToChicagoIso(entryNode.get("lastFetched").asText())
                            : this.lastUpdated;

                    List<EarningCalendar> events = new ArrayList<>();
                    JsonNode earningsArr = entryNode.get("earnings");
                    if (earningsArr != null && earningsArr.isArray()) {
                        for (JsonNode item : earningsArr) {
                            EarningCalendar ev = mapper.treeToValue(item, EarningCalendar.class);
                            if (ev != null) {
                                ev.setSymbol(canonicalSym);
                                events.add(ev);
                            }
                        }
                    }
                    symbolCache.put(canonicalSym, EarningsCache.CacheEntry.builder()
                            .lastFetched(symFetched)
                            .earnings(events)
                            .build());
                }
            }
            hydratedAt = Instant.now();
            log.debug("Hydrated earnings cache for {} symbols from Supabase", symbolCache.estimatedSize());
        } catch (Exception e) {
            log.warn("Error hydrating earnings cache from Supabase: {}", e.getMessage());
        }
    }

    /**
     * Persists a symbol's earnings events through the upsert RPC, retrying up to 3 times on non-success status or exceptions.
     *
     * @param symbol       ticker symbol
     * @param fromDate     start date of the fetched window
     * @param fetchedAtIso fetch timestamp in ISO format
     * @param events       earnings events to store
     */
    private void upsertSymbolToSupabase(
            String symbol, LocalDate fromDate, String fetchedAtIso, List<EarningCalendar> events) {
        try {
            ObjectMapper mapper = client.getObjectMapper();
            ObjectNode payloadNode = mapper.createObjectNode();
            payloadNode.put("p_symbol", symbol);
            payloadNode.put("p_from_date", fromDate.toString());
            payloadNode.put("p_fetched_at", fetchedAtIso);
            ArrayNode eventsArray = mapper.createArrayNode();
            for (EarningCalendar ev : events) {
                ObjectNode item = mapper.createObjectNode();
                item.put("date", ev.getDate().toString());
                if (ev.getHour() != null) item.put("hour", ev.getHour()); else item.putNull("hour");
                if (ev.getYear() != null) item.put("year", ev.getYear()); else item.putNull("year");
                if (ev.getQuarter() != null) item.put("quarter", ev.getQuarter()); else item.putNull("quarter");
                if (ev.getEpsEstimate() != null) item.put("epsEstimate", ev.getEpsEstimate()); else item.putNull("epsEstimate");
                if (ev.getEpsActual() != null) item.put("epsActual", ev.getEpsActual()); else item.putNull("epsActual");
                if (ev.getRevenueEstimate() != null) item.put("revenueEstimate", ev.getRevenueEstimate()); else item.putNull("revenueEstimate");
                if (ev.getRevenueActual() != null) item.put("revenueActual", ev.getRevenueActual()); else item.putNull("revenueActual");
                eventsArray.add(item);
            }
            payloadNode.set("p_events", eventsArray);

            String payload = mapper.writeValueAsString(payloadNode);
            int maxRetries = 3;
            for (int attempt = 1; attempt <= maxRetries; attempt++) {
                try {
                    SupabaseResponse response = client.post(UPSERT_EARNINGS_RPC_PATH, null, payload);
                    int status = response.statusCode();
                    if (status == 200 || status == 204) {
                        return;
                    }
                    log.warn("Failed to upsert earnings for {} (attempt {}/{}): HTTP {} - {}",
                            symbol, attempt, maxRetries, status, response.body());
                } catch (Exception ex) {
                    log.warn("Exception upserting earnings for {} (attempt {}/{}): {}",
                            symbol, attempt, maxRetries, ex.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Failed to serialize earnings upsert payload for {}: {}", symbol, e.getMessage());
        }
    }

    /**
     * Merges two earnings events field by field, preferring non-null/non-blank values from {@code preferred}.
     *
     * @return merged event, or whichever argument is non-null if the other is {@code null}
     */
    private static EarningCalendar mergeEvents(EarningCalendar preferred, EarningCalendar fallback) {
        if (preferred == null) return fallback;
        if (fallback == null) return preferred;
        EarningCalendar merged = new EarningCalendar();
        merged.setDate(preferred.getDate() != null ? preferred.getDate() : fallback.getDate());
        merged.setSymbol(StringUtils.isNotBlank(preferred.getSymbol()) ? preferred.getSymbol() : fallback.getSymbol());
        merged.setHour(StringUtils.isNotBlank(preferred.getHour()) ? preferred.getHour() : fallback.getHour());
        merged.setYear(preferred.getYear() != null ? preferred.getYear() : fallback.getYear());
        merged.setQuarter(preferred.getQuarter() != null ? preferred.getQuarter() : fallback.getQuarter());
        merged.setEpsEstimate(preferred.getEpsEstimate() != null ? preferred.getEpsEstimate() : fallback.getEpsEstimate());
        merged.setEpsActual(preferred.getEpsActual() != null ? preferred.getEpsActual() : fallback.getEpsActual());
        merged.setRevenueEstimate(preferred.getRevenueEstimate() != null ? preferred.getRevenueEstimate() : fallback.getRevenueEstimate());
        merged.setRevenueActual(preferred.getRevenueActual() != null ? preferred.getRevenueActual() : fallback.getRevenueActual());
        return merged;
    }

    /**
     * Converts an offset timestamp to an ISO string in the Chicago time zone; returns the input unchanged if blank or unparseable.
     */
    private static String normalizeToChicagoIso(String rawTimestamp) {
        if (StringUtils.isBlank(rawTimestamp)) {
            return rawTimestamp;
        }
        try {
            return OffsetDateTime.parse(rawTimestamp).atZoneSameInstant(CDT_ZONE).toOffsetDateTime().toString();
        } catch (Exception e) {
            return rawTimestamp;
        }
    }
}
