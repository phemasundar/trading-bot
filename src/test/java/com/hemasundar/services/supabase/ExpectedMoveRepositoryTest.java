package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.dto.ExpectedMoveExpiryDto;
import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ExpectedMoveRepositoryTest {

    @Mock
    private SupabaseClient client;

    private ExpectedMoveRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new ExpectedMoveRepository(client);
    }

    @Test
    public void testSaveExpectedMoveSnapshots_DeduplicatesAndEmitsUniformKeys() throws IOException {
        ExpectedMoveExpiryDto expiry = ExpectedMoveExpiryDto.builder()
                .expiryDate("2026-11-20")
                .dte(24)
                .expirationType("MONTHLY")
                .valid(true)
                .spotPrice(138.45)
                .upsideMove(13.20)
                .downsideMove(13.20)
                .upperBound(151.65)
                .lowerBound(125.25)
                .upsideMovePct(9.53)
                .downsideMovePct(9.53)
                .upperBound2Sigma(164.85)
                .lowerBound2Sigma(112.05)
                .tierUsed("TIER_1_FIVE_STRIKE_BLEND")
                .tierLabel("Tier 1")
                .reason("Tier 1 5-strike blend (60/30/10)")
                .build();

        ExpectedMoveSnapshotDto first = ExpectedMoveSnapshotDto.builder()
                .symbol("nvda")
                .spotPrice(130.0)
                .build();
        ExpectedMoveSnapshotDto latest = ExpectedMoveSnapshotDto.builder()
                .symbol("NVDA")
                .spotPrice(138.45)
                .currentIv(46.2)
                .ivRank(38.4)
                .ivPercentile(44.1)
                .ivDays(252)
                .nextEarningsDate("2026-11-18")
                .expirations(List.of(expiry))
                .updatedAt("2026-10-27T19:45:00Z")
                .build();
        ExpectedMoveSnapshotDto sparse = ExpectedMoveSnapshotDto.builder()
                .symbol("AAPL")
                .spotPrice(225.5)
                .currentIv(Double.NaN)
                .expirations(null)
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates,return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(204, ""));

        repository.saveExpectedMoveSnapshots(Arrays.asList(null, first, latest, sparse));

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(client).post(
                eq("/rest/v1/latest_expected_moves?on_conflict=symbol"),
                eq("resolution=merge-duplicates,return=minimal"),
                payloadCaptor.capture());

        JsonNode rows = mapper.readTree(payloadCaptor.getValue());
        Assert.assertEquals(rows.size(), 2);
        Assert.assertEquals(rows.get(0).get("symbol").asText(), "NVDA");
        Assert.assertEquals(rows.get(0).get("spot_price").asDouble(), 138.45);
        Assert.assertEquals(rows.get(0).get("next_earnings_date").asText(), "2026-11-18");
        Assert.assertEquals(rows.get(0).get("expirations").size(), 1);
        Assert.assertEquals(rows.get(1).get("symbol").asText(), "AAPL");
        Assert.assertTrue(rows.get(1).get("current_iv").isNull());
        Assert.assertTrue(rows.get(1).get("iv_days").isNull());
        Assert.assertTrue(rows.get(1).get("next_earnings_date").isNull());
        Assert.assertEquals(rows.get(1).get("expirations").size(), 0);
    }

    @Test
    public void testSaveExpectedMoveSnapshots_EmptyOrBlankSymbolsSkipsPost() throws IOException {
        repository.saveExpectedMoveSnapshots(Collections.emptyList());
        repository.saveExpectedMoveSnapshots(List.of(ExpectedMoveSnapshotDto.builder().symbol("  ").build()));
        verify(client, never()).post(anyString(), anyString(), anyString());
    }

    @Test
    public void testSaveExpectedMoveSnapshots_HandlesNonSuccessAndExceptionsGracefully() throws IOException {
        ExpectedMoveSnapshotDto dto = ExpectedMoveSnapshotDto.builder().symbol("MSFT").spotPrice(420.0).build();

        when(client.post(anyString(), anyString(), anyString()))
                .thenReturn(new SupabaseResponse(500, "db error"))
                .thenThrow(new RuntimeException("network error"));

        repository.saveExpectedMoveSnapshots(List.of(dto));
        repository.saveExpectedMoveSnapshots(List.of(dto));
    }

    @Test
    public void testGetExpectedMoveSnapshot_Success() throws IOException {
        String json = """
                [{
                  "symbol": "NVDA",
                  "spot_price": 138.45,
                  "current_iv": 46.2,
                  "iv_rank": 38.4,
                  "iv_percentile": 44.1,
                  "iv_days": 252,
                  "next_earnings_date": "2026-11-18",
                  "updated_at": "2026-10-27T19:45:00Z",
                  "expirations": [
                    {
                      "expiryDate": "2026-11-20",
                      "dte": 24,
                      "expirationType": "MONTHLY",
                      "valid": true,
                      "spotPrice": 138.45,
                      "upsideMove": 13.20,
                      "downsideMove": 13.20,
                      "upperBound": 151.65,
                      "lowerBound": 125.25,
                      "upperBound2Sigma": 164.85,
                      "lowerBound2Sigma": 112.05,
                      "tierUsed": "TIER_1_FIVE_STRIKE_BLEND",
                      "tierLabel": "Tier 1",
                      "crossesEarnings": true
                    }
                  ]
                }]
                """;

        when(client.get("/rest/v1/latest_expected_moves?symbol=eq.NVDA&select=*&limit=1"))
                .thenReturn(new SupabaseResponse(200, json));

        Optional<ExpectedMoveSnapshotDto> opt = repository.getExpectedMoveSnapshot("nvda");
        Assert.assertTrue(opt.isPresent());
        ExpectedMoveSnapshotDto snap = opt.get();
        Assert.assertEquals(snap.getSymbol(), "NVDA");
        Assert.assertEquals(snap.getSpotPrice(), 138.45);
        Assert.assertEquals(snap.getCurrentIv(), 46.2);
        Assert.assertEquals(snap.getIvDays(), Integer.valueOf(252));
        Assert.assertEquals(snap.getNextEarningsDate(), "2026-11-18");
        Assert.assertEquals(snap.getExpirations().size(), 1);
        Assert.assertTrue(snap.getExpirations().get(0).isCrossesEarnings());
    }

    @Test
    public void testGetExpectedMoveSnapshot_EmptyAndBlank() throws IOException {
        Assert.assertTrue(repository.getExpectedMoveSnapshot(" ").isEmpty());

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[]"));
        Assert.assertTrue(repository.getExpectedMoveSnapshot("NVDA").isEmpty());
    }

    @Test(expectedExceptions = IOException.class)
    public void testGetExpectedMoveSnapshot_HttpErrorThrows() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(500, "server error"));
        repository.getExpectedMoveSnapshot("NVDA");
    }

    @Test
    public void testGetExpectedMoveUpdatedAtForSymbols_SuccessAndEdgeCases() throws IOException {
        Assert.assertTrue(repository.getExpectedMoveUpdatedAtForSymbols(Collections.emptyList()).isEmpty());
        Assert.assertTrue(repository.getExpectedMoveUpdatedAtForSymbols(List.of(" ", "")).isEmpty());

        String json = "[{\"symbol\":\"NVDA\",\"updated_at\":\"2026-10-27T19:45:00Z\"},{\"symbol\":\"AAPL\",\"updated_at\":null}]";
        when(client.get("/rest/v1/latest_expected_moves?symbol=in.(NVDA,AAPL)&select=symbol,updated_at"))
                .thenReturn(new SupabaseResponse(200, json));

        Map<String, String> map = repository.getExpectedMoveUpdatedAtForSymbols(List.of("nvda", "AAPL", "NVDA"));
        Assert.assertEquals(map.size(), 1);
        Assert.assertEquals(map.get("NVDA"), "2026-10-27T19:45:00Z");
    }

    @Test(expectedExceptions = IOException.class)
    public void testGetExpectedMoveUpdatedAtForSymbols_HttpErrorThrows() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(503, "unavailable"));
        repository.getExpectedMoveUpdatedAtForSymbols(List.of("NVDA"));
    }
}
