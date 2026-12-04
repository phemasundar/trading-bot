package com.hemasundar.utils;

import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class EarningsCacheManagerTest {

    private Path tempDir;
    private Path cacheFile;
    private EarningsCacheManager manager;

    @BeforeMethod
    public void setUp() throws IOException {
        tempDir = Files.createTempDirectory("earnings-cache-test");
        cacheFile = tempDir.resolve("earnings_cache.json");
        manager = new EarningsCacheManager(5, cacheFile, false);
    }

    @AfterMethod
    public void tearDown() throws IOException {
        if (tempDir != null && Files.exists(tempDir)) {
            try (Stream<Path> walk = Files.walk(tempDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
    }

    @Test
    public void testUpdateAndGetCache() {
        String symbol = "TEST_TICKER";
        EarningsCalendarResponse.EarningCalendar event = new EarningsCalendarResponse.EarningCalendar();
        event.setSymbol(symbol);
        event.setDate(LocalDate.now().plusDays(5));

        manager.updateCache(symbol, Collections.singletonList(event));

        List<EarningsCalendarResponse.EarningCalendar> cached = manager.getEarningsFromCache(
                symbol, LocalDate.now().plusDays(10));

        assertNotNull(cached);
        assertEquals(cached.size(), 1);
        assertEquals(cached.get(0).getSymbol(), symbol);
        assertTrue(Files.exists(cacheFile), "Cache updates should persist to isolated JSON file");

        EarningsCacheManager reloaded = new EarningsCacheManager(5, cacheFile, false);
        assertNotNull(reloaded.getEarningsFromCache(symbol, LocalDate.now().plusDays(10)));
    }

    @Test
    public void testGetFromCache_FreshAt5Days_StaleAt6Days() {
        String symbol = "STALE_TICKER";
        EarningsCache cache = manager.getEarningsCache();

        EarningsCache.CacheEntry validEntry = EarningsCache.CacheEntry.builder()
                .lastFetched(LocalDate.now().minusDays(5).toString())
                .earnings(Collections.emptyList())
                .build();
        cache.getCache().put(symbol, validEntry);
        assertNotNull(manager.getEarningsFromCache(symbol, LocalDate.now()));

        EarningsCache.CacheEntry staleEntry = EarningsCache.CacheEntry.builder()
                .lastFetched(LocalDate.now().minusDays(6).toString())
                .earnings(Collections.emptyList())
                .build();
        cache.getCache().put(symbol, staleEntry);
        assertNull(manager.getEarningsFromCache(symbol, LocalDate.now()));

        manager.setCacheValidityDays(10);
        assertNotNull(manager.getEarningsFromCache(symbol, LocalDate.now()));

        manager.setCacheValidityDays(3);
        cache.getCache().put(symbol, validEntry);
        assertNull(manager.getEarningsFromCache(symbol, LocalDate.now()));
    }

    @Test
    public void testUpdateCache_RetainsPastDataAndReplacesFullFutureData() {
        String symbol = "META_TEST";
        LocalDate pastDate = LocalDate.now().minusDays(30);
        LocalDate staleFutureDate = LocalDate.now().plusDays(6);
        LocalDate newFutureDate = LocalDate.now().plusDays(90);

        EarningsCalendarResponse.EarningCalendar pastEvent = new EarningsCalendarResponse.EarningCalendar();
        pastEvent.setSymbol(symbol);
        pastEvent.setDate(pastDate);

        EarningsCalendarResponse.EarningCalendar staleFutureEvent = new EarningsCalendarResponse.EarningCalendar();
        staleFutureEvent.setSymbol(symbol);
        staleFutureEvent.setDate(staleFutureDate);

        manager.getEarningsCache().getCache().put(symbol, EarningsCache.CacheEntry.builder()
                .lastFetched(LocalDate.now().minusDays(10).toString())
                .earnings(List.of(pastEvent, staleFutureEvent))
                .build());

        EarningsCalendarResponse.EarningCalendar freshFutureEvent = new EarningsCalendarResponse.EarningCalendar();
        freshFutureEvent.setSymbol(symbol);
        freshFutureEvent.setDate(newFutureDate);

        manager.updateCache(symbol, List.of(freshFutureEvent));

        List<EarningsCalendarResponse.EarningCalendar> updated = manager.getEarningsFromCache(
                symbol, LocalDate.now().plusDays(120));
        assertNotNull(updated);
        assertEquals(updated.size(), 2);
        assertEquals(updated.get(0).getDate(), pastDate, "Historical past earnings should be preserved");
        assertEquals(updated.get(1).getDate(), newFutureDate, "Stale future earnings should be replaced by fresh future earnings");
        assertTrue(manager.getEarningsCache().getCache().get(symbol).getLastFetched().contains("T"),
                "lastFetched should store full ISO offset timestamp in America/Chicago");
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void testGetEarningsFromCache_ThrowsWhenNotConfigured() {
        manager.setCacheValidityDays(0);
        manager.getEarningsFromCache("TEST_TICKER", LocalDate.now());
    }

    @Test
    public void testLoadCache_NormalizesGooglAndBackfillsLastUpdated() throws IOException {
        Files.writeString(cacheFile, "{\"cache\":{\"GOOG\":{\"lastFetched\":\"2026-12-01\",\"earnings\":[]},\"GOOGL\":{\"lastFetched\":\"2026-12-01\",\"earnings\":[]}}}");

        EarningsCacheManager loaded = new EarningsCacheManager(5, cacheFile, false);

        assertNotNull(loaded.getEarningsCache());
        assertNotNull(loaded.getEarningsCache().getLastUpdated());
        assertFalse(loaded.getEarningsCache().getCache().containsKey("GOOGL"));
        assertTrue(loaded.getEarningsCache().getCache().containsKey("GOOG"));
    }
}
