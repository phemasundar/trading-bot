package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class EarningsRepositoryTest {

    @Mock
    private SupabaseClient mockClient;

    private ObjectMapper objectMapper;
    private EarningsRepository repository;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        when(mockClient.getObjectMapper()).thenReturn(objectMapper);
        when(mockClient.isConfigured()).thenReturn(false);
        repository = new EarningsRepository(mockClient, 5);
    }

    @Test
    public void testGetEarningsCache_HydratesFromSupabaseAndNormalizesGoogl() {
        when(mockClient.isConfigured()).thenReturn(true);
        String todayDate = LocalDate.now(EarningsRepository.CDT_ZONE).toString();
        String staleDate = LocalDate.now(EarningsRepository.CDT_ZONE).minusDays(6).toString();
        String rpcJson = """
                {
                  "lastUpdated": "%sT12:00:00Z",
                  "symbols": {
                    "GOOG": {
                      "lastFetched": "%sT12:00:00Z",
                      "earnings": [
                        { "symbol": "GOOG", "date": "2026-07-30", "hour": "amc", "year": 2026, "quarter": 2,
                          "epsEstimate": "2.40", "epsActual": "2.51", "revenueEstimate": 95000, "revenueActual": "96000" }
                      ]
                    },
                    "GOOGL": {
                      "lastFetched": "%sT12:00:00Z",
                      "earnings": [
                        { "symbol": "GOOGL", "date": "2026-07-30", "hour": "amc" }
                      ]
                    },
                    "QQQ": {
                      "lastFetched": "%sT12:00:00Z",
                      "earnings": []
                    },
                    "STALE": {
                      "lastFetched": "%sT12:00:00Z",
                      "earnings": [
                        { "symbol": "STALE", "date": "2026-09-01" }
                      ]
                    }
                  }
                }
                """.formatted(todayDate, todayDate, todayDate, todayDate, staleDate, staleDate);
        when(mockClient.post(eq(EarningsRepository.GET_ALL_EARNINGS_RPC_PATH), isNull(), eq("{}")))
                .thenReturn(new SupabaseResponse(200, rpcJson));

        EarningsCache cache = repository.getEarningsCache();
        assertNotNull(cache);
        assertNotNull(cache.getLastUpdated());
        assertTrue(cache.getCache().containsKey("GOOG"));
        assertFalse(cache.getCache().containsKey("GOOGL"));
        assertEquals(cache.getCache().get("GOOG").getEarnings().get(0).getEpsActual(), "2.51");

        List<EarningCalendar> qqq = repository.getEarningsFromCache("qqq", LocalDate.now().plusYears(1));
        assertNotNull(qqq);
        assertTrue(qqq.isEmpty(), "Zero-event ETF cache entry within TTL should still be a cache hit");

        assertNull(repository.getEarningsFromCache("STALE", LocalDate.now().plusYears(1)),
                "Entry older than 5 days should miss and trigger re-fetch");
        assertNull(repository.getEarningsFromCache("MISSING", LocalDate.now().plusYears(1)));
        assertNull(repository.getEarningsFromCache("  ", LocalDate.now()));

        // Verify TTL hydration happens only once across repeated lookups
        verify(mockClient, times(1))
                .post(eq(EarningsRepository.GET_ALL_EARNINGS_RPC_PATH), isNull(), eq("{}"));
    }

    @Test
    public void testGetEarningsFromCache_DynamicValidityAndMissingConfigThrows() {
        String fiveDaysAgo = LocalDate.now(EarningsRepository.CDT_ZONE).minusDays(5).toString();
        EarningsRepository shortRepo = new EarningsRepository(mockClient, 3);
        shortRepo.updateCache("AAPL", null, Collections.emptyList());
        shortRepo.getEarningsCache().getCache().get("AAPL").setLastFetched(fiveDaysAgo);
        assertNull(shortRepo.getEarningsFromCache("AAPL", LocalDate.now()));

        EarningsRepository longRepo = new EarningsRepository(mockClient, 10);
        longRepo.updateCache("AAPL", null, Collections.emptyList());
        longRepo.getEarningsCache().getCache().get("AAPL").setLastFetched(fiveDaysAgo);
        assertNotNull(longRepo.getEarningsFromCache("AAPL", LocalDate.now()));
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void testGetEarningsFromCache_ThrowsWhenValidityNotConfigured() {
        EarningsRepository unconfigured = new EarningsRepository(mockClient, 0);
        unconfigured.getEarningsFromCache("AAPL", LocalDate.now());
    }

    @Test
    public void testUpdateCache_RetainsOlderEventsBackfillsActualsAndPrunesRescheduledWindowDates()
            throws Exception {
        when(mockClient.isConfigured()).thenReturn(true);
        LocalDate fromDate = LocalDate.now(EarningsRepository.CDT_ZONE).minusDays(30);
        LocalDate oldPastDate = fromDate.minusDays(60);
        LocalDate windowPastDate = fromDate.plusDays(10);
        LocalDate cancelledFutureDate = LocalDate.now(EarningsRepository.CDT_ZONE).plusDays(20);
        LocalDate newFutureDate = LocalDate.now(EarningsRepository.CDT_ZONE).plusDays(45);

        String preloadedJson = """
                {
                  "lastUpdated": "%sT12:00:00Z",
                  "symbols": {
                    "META": {
                      "lastFetched": "%sT12:00:00Z",
                      "earnings": [
                        { "symbol": "META", "date": "%s", "epsEstimate": "5.00", "epsActual": "5.10" },
                        { "symbol": "META", "date": "%s", "hour": "amc", "epsEstimate": "5.50", "epsActual": null, "revenueEstimate": 42000 },
                        { "symbol": "META", "date": "%s", "epsEstimate": "5.80" }
                      ]
                    }
                  }
                }
                """.formatted(LocalDate.now(EarningsRepository.CDT_ZONE), LocalDate.now(EarningsRepository.CDT_ZONE),
                oldPastDate, windowPastDate, cancelledFutureDate);

        when(mockClient.post(eq(EarningsRepository.GET_ALL_EARNINGS_RPC_PATH), isNull(), eq("{}")))
                .thenReturn(new SupabaseResponse(200, preloadedJson));
        when(mockClient.post(eq(EarningsRepository.UPSERT_EARNINGS_RPC_PATH), isNull(), any()))
                .thenReturn(new SupabaseResponse(204, ""));

        EarningCalendar updatedPast = new EarningCalendar();
        updatedPast.setDate(windowPastDate);
        updatedPast.setEpsEstimate("5.50");
        updatedPast.setEpsActual("5.95");
        updatedPast.setRevenueActual("43500");

        EarningCalendar duplicateWindowSameDate = new EarningCalendar();
        duplicateWindowSameDate.setDate(windowPastDate);
        duplicateWindowSameDate.setQuarter(3);
        duplicateWindowSameDate.setYear(2026);

        EarningCalendar upcoming = new EarningCalendar();
        upcoming.setDate(newFutureDate);
        upcoming.setEpsEstimate("6.10");

        repository.updateCache("meta", fromDate, List.of(updatedPast, duplicateWindowSameDate, upcoming));

        List<EarningCalendar> stored = repository.getEarningsFromCache("META", newFutureDate.plusDays(10));
        assertNotNull(stored);
        assertEquals(stored.size(), 3, "Old historical + updated lookback + fresh future should remain");
        assertEquals(stored.get(0).getDate(), oldPastDate);
        assertEquals(stored.get(0).getEpsActual(), "5.10");
        assertEquals(stored.get(1).getDate(), windowPastDate);
        assertEquals(stored.get(1).getEpsActual(), "5.95");
        assertEquals(stored.get(1).getRevenueActual(), "43500");
        assertEquals(stored.get(1).getHour(), "amc", "Existing non-blank hour should be preserved on merge");
        assertEquals(stored.get(1).getQuarter(), Integer.valueOf(3));
        assertEquals(stored.get(2).getDate(), newFutureDate);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(mockClient, times(1))
                .post(eq(EarningsRepository.UPSERT_EARNINGS_RPC_PATH), isNull(), payloadCaptor.capture());

        JsonNode rpcPayload = objectMapper.readTree(payloadCaptor.getValue());
        assertEquals(rpcPayload.get("p_symbol").asText(), "META");
        assertEquals(rpcPayload.get("p_from_date").asText(), fromDate.toString());
        assertEquals(rpcPayload.get("p_events").size(), 2, "Only window events >= fromDate are sent in RPC");
    }

    @Test
    public void testHydrationAndUpsertErrorResilience() {
        when(mockClient.isConfigured()).thenReturn(true);
        when(mockClient.post(eq(EarningsRepository.GET_ALL_EARNINGS_RPC_PATH), isNull(), eq("{}")))
                .thenReturn(new SupabaseResponse(500, "db down"))
                .thenThrow(new RuntimeException("timeout"))
                .thenReturn(new SupabaseResponse(200, "{\"lastUpdated\":null,\"symbols\":{}}"));
        when(mockClient.post(eq(EarningsRepository.UPSERT_EARNINGS_RPC_PATH), isNull(), any()))
                .thenReturn(new SupabaseResponse(500, "err"))
                .thenThrow(new RuntimeException("io"))
                .thenReturn(new SupabaseResponse(200, ""));

        assertNotNull(repository.getEarningsCache());
        assertNull(repository.getEarningsFromCache("NVDA", LocalDate.now()));

        EarningCalendar ev = new EarningCalendar();
        ev.setDate(LocalDate.now().plusDays(10));
        repository.updateCache("NVDA", null, List.of(ev));

        verify(mockClient, times(3))
                .post(eq(EarningsRepository.UPSERT_EARNINGS_RPC_PATH), isNull(), any());
        verify(mockClient, times(3))
                .post(eq(EarningsRepository.GET_ALL_EARNINGS_RPC_PATH), isNull(), eq("{}"));
    }

    @Test
    public void testBlankSymbolUpdateIsIgnored() {
        repository.updateCache("  ", null, Collections.emptyList());
        verify(mockClient, never()).post(any(), any(), any());
    }
}
