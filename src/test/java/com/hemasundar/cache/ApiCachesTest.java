package com.hemasundar.cache;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.SchwabApiExecutor;
import org.testng.annotations.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class ApiCachesTest {

    @Test
    public void testQuotesCache_HitMissEvictAndStats() {
        QuotesCache cache = new QuotesCache();
        QuotesResponse.QuoteData q1 = new QuotesResponse.QuoteData();
        QuotesResponse.QuoteData q2 = new QuotesResponse.QuoteData();

        assertNull(cache.get("AAPL"));
        assertEquals(cache.getMisses().get(), 1);
        assertFalse(cache.isCached(null));

        cache.put("AAPL", q1);
        cache.put("MSFT", q2);
        cache.put(null, q1);
        cache.put("NVDA", null);
        assertEquals(cache.size(), 2);
        assertSame(cache.get("AAPL"), q1);
        assertEquals(cache.getHits().get(), 1);

        cache.evict("AAPL");
        cache.evict(null);
        assertFalse(cache.isCached("AAPL"));

        cache.evictAll(List.of("MSFT"));
        cache.evictAll(null);
        assertEquals(cache.size(), 0);

        String stats = cache.getStats();
        assertTrue(stats.contains("Hits: 1"));
        assertTrue(stats.contains("Misses: 1"));
        cache.printStats();

        cache.clear();
        assertEquals(cache.getHits().get(), 0);
        assertEquals(cache.getMisses().get(), 0);
    }

    @Test
    public void testTechnicalIndicatorCache_AndPrewarm() {
        TechnicalIndicatorCache cache = new TechnicalIndicatorCache();
        TechnicalScreener.ScreeningResult res = TechnicalScreener.ScreeningResult.builder().symbol("AAPL").build();
        cache.put("AAPL", res);
        assertTrue(cache.isCached("AAPL"));
        assertSame(cache.get("AAPL"), res);

        SchwabApiExecutor executor = mock(SchwabApiExecutor.class);
        cache.prewarm(List.of("AAPL"), executor, s -> res, null);
        verifyNoInteractions(executor);

        when(executor.executeParallel(anyList(), any(), any())).thenAnswer(inv -> {
            List<String> syms = inv.getArgument(0);
            java.util.function.Function<String, TechnicalScreener.ScreeningResult> fn = inv.getArgument(1);
            return syms.stream().map(fn).toList();
        });
        TechnicalScreener.ScreeningResult msft = TechnicalScreener.ScreeningResult.builder().symbol("MSFT").build();
        cache.prewarm(List.of("MSFT", "FAIL"), executor, s -> "MSFT".equals(s) ? msft : null, null);
        assertTrue(cache.isCached("MSFT"));
        assertFalse(cache.isCached("FAIL"));
        assertEquals(cache.getApiCallCounter().get(), 2);

        cache.prewarm(null, executor, s -> res, null);
    }

    @Test
    public void testPriceHistoryCache_FetchMaxSizeAndTtlExpiration() throws Exception {
        ThinkOrSwimAPIs schwab = mock(ThinkOrSwimAPIs.class);
        PriceHistoryResponse resp = new PriceHistoryResponse();
        when(schwab.getYearlyPriceHistory("AAPL", 1)).thenReturn(resp);

        PriceHistoryCache cache = new PriceHistoryCache();
        PriceHistoryCache.HistoricalData first = cache.getHistoricalData("AAPL", schwab);
        assertNotNull(first);
        assertSame(first.getPriceHistory(), resp);
        assertSame(cache.getHistoricalData("AAPL", schwab), first);
        assertEquals(cache.getApiCallCounter().get(), 1);

        // Max size eviction
        QuotesCache bounded = new QuotesCache(2, Duration.ofMinutes(5));
        bounded.put("A", new QuotesResponse.QuoteData());
        bounded.put("B", new QuotesResponse.QuoteData());
        bounded.put("C", new QuotesResponse.QuoteData());
        assertEquals(bounded.size(), 2);

        // TTL expiration
        AtomicInteger dummy = new AtomicInteger();
        TechnicalIndicatorCache shortTtl = new TechnicalIndicatorCache(10, Duration.ofMillis(20));
        shortTtl.put("TTL", TechnicalScreener.ScreeningResult.builder().symbol("TTL").build());
        assertTrue(shortTtl.isCached("TTL"));
        Thread.sleep(60);
        assertNull(shortTtl.get("TTL"), "Entry should expire after short TTL" + dummy.get());
    }
}
