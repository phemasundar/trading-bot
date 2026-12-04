package com.hemasundar.utils;

import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Spring-managed cache for earnings calendar data persisted to a runtime JSON file
 * to minimize FinnHub API calls across runs without mutating classpath resources.
 */
@Slf4j
@Component
public class EarningsCacheManager {

    @Getter
    @Setter
    private volatile int cacheValidityDays;

    private final Path cacheFilePath;

    @Getter
    private EarningsCache earningsCache;

    /**
     * Initializes the Spring-managed earnings cache from configured properties.
     *
     * @param cacheValidityDays  freshness window in days
     * @param configuredCacheDir optional directory overriding {@code tradingbot.cache.dir}
     */
    @Autowired
    public EarningsCacheManager(
            @Value("${earnings.cache-validity-days:${finnhub.cache-validity-days:0}}") int cacheValidityDays,
            @Value("${earnings.cache-dir:}") String configuredCacheDir) {
        this(cacheValidityDays, resolveCacheFilePath(configuredCacheDir), true);
    }

    /**
     * Creates an earnings cache instance backed by a specific JSON path, seeding from classpath if empty.
     *
     * @param cacheValidityDays freshness window in days
     * @param cacheFilePath     path to the runtime JSON cache file
     */
    public EarningsCacheManager(int cacheValidityDays, Path cacheFilePath) {
        this(cacheValidityDays, cacheFilePath, true);
    }

    /**
     * Creates an earnings cache instance with configurable classpath seeding for isolated tests.
     *
     * @param cacheValidityDays freshness window in days
     * @param cacheFilePath     path to the runtime JSON cache file
     * @param seedFromClasspath whether to fall back to classpath {@code earnings_cache.json}
     */
    public EarningsCacheManager(int cacheValidityDays, Path cacheFilePath, boolean seedFromClasspath) {
        this.cacheValidityDays = cacheValidityDays;
        this.cacheFilePath = cacheFilePath;
        loadCache(seedFromClasspath);
    }

    private static Path resolveCacheFilePath(String configuredCacheDir) {
        if (StringUtils.isNotBlank(configuredCacheDir)) {
            return Paths.get(configuredCacheDir, "earnings_cache.json");
        }
        String customDir = System.getProperty("tradingbot.cache.dir");
        if (StringUtils.isNotBlank(customDir)) {
            return Paths.get(customDir, "earnings_cache.json");
        }
        return Paths.get(System.getProperty("user.home"), ".trading-bot", "earnings_cache.json");
    }

    /**
     * Retrieves valid cached earnings for a symbol if available and within {@code cacheValidityDays}.
     *
     * @param symbol     the stock symbol
     * @param targetDate the upper-bound date of interest
     * @return list of earnings if cache entry is fresh, {@code null} otherwise
     */
    public synchronized List<EarningsCalendarResponse.EarningCalendar> getEarningsFromCache(
            String symbol, LocalDate targetDate) {
        if (cacheValidityDays <= 0) {
            throw new IllegalStateException(
                    "earnings.cache-validity-days is not configured or invalid in application.properties");
        }
        if (earningsCache == null || earningsCache.getCache() == null || !earningsCache.getCache().containsKey(symbol)) {
            return null;
        }

        EarningsCache.CacheEntry entry = earningsCache.getCache().get(symbol);
        if (entry == null || entry.getLastFetched() == null) {
            return null;
        }

        LocalDate lastFetched = LocalDate.parse(entry.getLastFetched().substring(0, 10));
        long daysSinceFetch = ChronoUnit.DAYS.between(lastFetched, LocalDate.now());

        if (daysSinceFetch > cacheValidityDays) {
            log.debug("Cache stale for {} (fetched {} days ago, max allowed: {}). Requesting fresh data.",
                    symbol, daysSinceFetch, cacheValidityDays);
            return null;
        }

        log.debug("Using cached earnings for {}", symbol);
        return entry.getEarnings();
    }

    /**
     * Updates the cache with fresh forward-only data and persists to disk.
     * Retains historical past data (before today) and replaces all future data
     * (today and onward).
     *
     * @param symbol   the stock ticker symbol
     * @param earnings newly fetched upcoming earnings events
     */
    public synchronized void updateCache(String symbol, List<EarningsCalendarResponse.EarningCalendar> earnings) {
        if (earningsCache == null) {
            earningsCache = EarningsCache.builder().build();
        }

        LocalDate today = LocalDate.now();
        List<EarningsCalendarResponse.EarningCalendar> updatedEarnings = new ArrayList<>();

        EarningsCache.CacheEntry existingEntry = earningsCache.getCache().get(symbol);
        if (existingEntry != null && CollectionUtils.isNotEmpty(existingEntry.getEarnings())) {
            existingEntry.getEarnings().stream()
                    .filter(e -> e.getDate() != null && e.getDate().isBefore(today))
                    .forEach(updatedEarnings::add);
        }

        if (CollectionUtils.isNotEmpty(earnings)) {
            earnings.stream()
                    .filter(e -> e.getDate() == null || !e.getDate().isBefore(today))
                    .forEach(e -> {
                        if (StringUtils.isBlank(e.getSymbol()) || !e.getSymbol().equalsIgnoreCase(symbol)) {
                            e.setSymbol(symbol);
                        }
                        updatedEarnings.add(e);
                    });
        }

        updatedEarnings.sort(Comparator.comparing(
                EarningsCalendarResponse.EarningCalendar::getDate,
                Comparator.nullsLast(Comparator.naturalOrder())));

        String nowIso = ZonedDateTime.now(ZoneId.of("America/Chicago")).toOffsetDateTime().toString();
        EarningsCache.CacheEntry entry = EarningsCache.CacheEntry.builder()
                .lastFetched(nowIso)
                .earnings(updatedEarnings)
                .build();

        earningsCache.setLastUpdated(nowIso);
        earningsCache.getCache().put(symbol, entry);
        saveCache();
    }

    private void loadCache(boolean seedFromClasspath) {
        if (cacheFilePath != null && Files.exists(cacheFilePath)) {
            try (InputStream is = Files.newInputStream(cacheFilePath)) {
                earningsCache = JavaUtils.readJsonStream(is, EarningsCache.class);
                if (earningsCache != null) {
                    if (StringUtils.isBlank(earningsCache.getLastUpdated())) {
                        earningsCache.setLastUpdated(Files.getLastModifiedTime(cacheFilePath)
                                .toInstant()
                                .atZone(ZoneId.of("America/Chicago"))
                                .toOffsetDateTime()
                                .toString());
                    }
                    String lastUpdated = earningsCache.getLastUpdated();
                    if (StringUtils.isNotBlank(lastUpdated) && lastUpdated.length() >= 10
                            && earningsCache.getCache() != null) {
                        String updatedDatePrefix = lastUpdated.substring(0, 10);
                        earningsCache.getCache().values().forEach(entry -> {
                            if (entry != null && updatedDatePrefix.equals(entry.getLastFetched())) {
                                entry.setLastFetched(lastUpdated);
                            }
                        });
                    }
                    if (earningsCache.getCache() != null && earningsCache.getCache().containsKey("GOOG")) {
                        earningsCache.getCache().remove("GOOGL");
                    }
                    return;
                }
            } catch (Exception e) {
                log.warn("Failed to load earnings cache from {}: {}", cacheFilePath, e.getMessage());
            }
        }

        if (seedFromClasspath) {
            try (InputStream is = EarningsCacheManager.class.getClassLoader().getResourceAsStream("earnings_cache.json")) {
                if (is != null) {
                    earningsCache = JavaUtils.readJsonStream(is, EarningsCache.class);
                    log.debug("Seeded initial earnings cache from classpath");
                    return;
                }
            } catch (Exception e) {
                log.warn("Could not seed earnings cache from classpath: {}", e.getMessage());
            }
        }

        earningsCache = EarningsCache.builder().build();
    }

    private void saveCache() {
        if (cacheFilePath == null) {
            return;
        }
        try {
            if (cacheFilePath.getParent() != null && !Files.exists(cacheFilePath.getParent())) {
                Files.createDirectories(cacheFilePath.getParent());
            }
            JavaUtils.writePrettyJsonFile(cacheFilePath.toFile(), earningsCache);
        } catch (Exception e) {
            log.error("Failed to save earnings cache to {}: {}", cacheFilePath, e.getMessage());
        }
    }
}
