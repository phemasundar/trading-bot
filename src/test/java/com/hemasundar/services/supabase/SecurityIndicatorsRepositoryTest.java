package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.technical.ScreeningResult;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SecurityIndicatorsRepositoryTest {

    @Mock
    private SupabaseClient client;

    private SecurityIndicatorsRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());

        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new SecurityIndicatorsRepository(client);
    }

    @Test
    public void testSaveSecurityIndicators_Success() throws IOException {
        ScreeningResult result = ScreeningResult.builder()
                .symbol("NVDA")
                .companyName("NVIDIA Corp")
                .currentPrice(128.5)
                .volume(45000000L)
                .rsi(55.0)
                .maValues(Map.of(20, 125.0))
                .emaValues(Map.of(9, 127.0))
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveSecurityIndicators(List.of(result));

        verify(client).post(eq("/rest/v1/latest_security_indicators"), eq("resolution=merge-duplicates"), anyString());
    }

    @Test
    public void testSaveSecurityIndicators_Empty() throws IOException {
        repository.saveSecurityIndicators(Collections.emptyList());
        verify(client, never()).post(anyString(), anyString(), anyString());
    }

    @Test
    public void testGetAllSecurityIndicators_Success() throws IOException {
        String json = "[{\"symbol\":\"NVDA\",\"company_name\":\"NVIDIA Corp\",\"current_price\":128.5,\"volume\":45000000,\"rsi\":55.0,\"ma_values\":{\"20\":125.0},\"ema_values\":{\"9\":127.0}}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, json));

        List<ScreeningResult> list = repository.getAllSecurityIndicators();
        Assert.assertNotNull(list);
        Assert.assertEquals(list.size(), 1);
        Assert.assertEquals(list.get(0).getSymbol(), "NVDA");
        Assert.assertEquals(list.get(0).getCurrentPrice(), 128.5);
    }

    @Test
    public void testGetSecurityIndicatorsForSymbols_Success() throws IOException {
        String json = "[{\"symbol\":\"AAPL\",\"company_name\":\"Apple Inc\",\"current_price\":224.0}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, json));

        Map<String, ScreeningResult> map = repository.getSecurityIndicatorsForSymbols(List.of("AAPL"));
        Assert.assertNotNull(map);
        Assert.assertTrue(map.containsKey("AAPL"));
        Assert.assertEquals(map.get("AAPL").getCurrentPrice(), 224.0);
    }

    @Test
    public void testGetSecurityIndicatorsForSymbols_WithImpliedVolatility() throws IOException {
        String json = "[{\"symbol\":\"AAPL\",\"company_name\":\"Apple Inc\",\"current_price\":224.0,"
                + "\"volatility\":{\"impliedVolatility\":{\"ivPercentile\":55.0,\"ivRank\":42.0,\"currentIV\":0.32,\"recordCount\":120}}}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, json));

        Map<String, ScreeningResult> map = repository.getSecurityIndicatorsForSymbols(List.of("AAPL"));
        Assert.assertNotNull(map);
        ScreeningResult res = map.get("AAPL");
        Assert.assertNotNull(res);
        Assert.assertEquals(res.getIvPercentile(), 55.0);
        Assert.assertEquals(res.getIvRank(), 42.0);
        Assert.assertEquals(res.getCurrentIV(), 0.32);
        Assert.assertEquals(res.getIvDays(), Integer.valueOf(120));
    }

    @Test
    public void testSaveSecurityIndicators_FullFieldsAndNullSkipsAndHttpError() throws IOException {
        ScreeningResult blank = ScreeningResult.builder().symbol("   ").build();
        ScreeningResult full = ScreeningResult.builder()
                .symbol("msft")
                .companyName("Microsoft")
                .currentPrice(420.0)
                .marketCapB(3100.0)
                .volume(25_000_000L)
                .volumeMaValues(Map.of(20, 22_000_000.0))
                .atr(8.5)
                .historicalVolatilityRank(48.0)
                .ivPercentile(62.0)
                .ivRank(55.0)
                .currentIV(24.5)
                .ivDays(180)
                .allTechnicalIndicatorsSummary("Custom Summary")
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(500, "Server Error"))
                .thenThrow(new RuntimeException("Network timeout"));

        repository.saveSecurityIndicators(java.util.Arrays.asList(null, blank, full));
        repository.saveSecurityIndicators(List.of(full));
        repository.saveSecurityIndicators(java.util.Arrays.asList(null, blank));

        verify(client, org.mockito.Mockito.times(2))
                .post(eq("/rest/v1/latest_security_indicators"), eq("resolution=merge-duplicates"), anyString());
    }

    @Test
    public void testGetAllSecurityIndicators_FullNestedJsonAndBranches() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[]"));
        Assert.assertTrue(repository.getAllSecurityIndicators().isEmpty());

        String richJson = "["
                + "{\"symbol\":\"MSFT\",\"company_name\":\"Microsoft\",\"current_price\":420.0,"
                + "\"market_cap_b\":3100.0,\"indicators_summary\":\"Sum\",\"updated_at\":\"2026-01-01T00:00:00Z\","
                + "\"rsi\":{\"custom\":{\"value\":28.5,\"previousValue\":31.0,\"isOversold\":true,\"isOverbought\":false,\"isBullishCrossover\":false,\"isBearishCrossover\":false}},"
                + "\"bollinger\":{\"custom\":{\"lower\":100.0,\"middle\":110.0,\"upper\":120.0,\"priceTouchingLower\":true,\"priceTouchingUpper\":false}},"
                + "\"moving_averages\":{\"sma\":{\"20\":108.0,\"50\":105.0},\"ema\":{\"9\":109.0}},"
                + "\"volume\":{\"currentVolume\":5000000,\"sma\":{\"20\":4500000.0}},"
                + "\"volatility\":{\"atr\":{\"value\":3.2},\"historicalVolatility\":{\"hvRank\":64.0},\"impliedVolatility\":{\"ivDays\":90}}},"
                + "{\"symbol\":\"GOOG\",\"current_price\":180.0,\"iv_percentile\":70.0,\"iv_rank\":60.0,\"current_iv\":29.0,\"record_count\":45},"
                + "{\"symbol\":\"META\",\"current_price\":500.0,\"iv_days\":30}"
                + "]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, richJson));
        List<ScreeningResult> results = repository.getAllSecurityIndicators();
        Assert.assertEquals(results.size(), 3);
        ScreeningResult msft = results.get(0);
        Assert.assertEquals(msft.getMarketCapB(), 3100.0);
        Assert.assertEquals(msft.getRsi(), 28.5);
        Assert.assertTrue(msft.isRsiOversold());
        Assert.assertEquals(msft.getBollingerLower(), 100.0);
        Assert.assertEquals(msft.getMaValues().get(20), 108.0);
        Assert.assertEquals(msft.getEmaValues().get(9), 109.0);
        Assert.assertEquals(msft.getVolume(), 5000000L);
        Assert.assertEquals(msft.getVolumeMaValues().get(20), 4500000.0);
        Assert.assertEquals(msft.getAtr(), 3.2);
        Assert.assertEquals(msft.getHistoricalVolatilityRank(), 64.0);
        Assert.assertEquals(msft.getIvDays(), Integer.valueOf(90));
        Assert.assertEquals(results.get(1).getIvPercentile(), 70.0);
        Assert.assertEquals(results.get(1).getIvDays(), Integer.valueOf(45));
        Assert.assertEquals(results.get(2).getIvDays(), Integer.valueOf(30));

        when(client.get(anyString())).thenReturn(new SupabaseResponse(500, "err"));
        Assert.assertThrows(IOException.class, () -> repository.getAllSecurityIndicators());
    }

    @Test
    public void testGetSecurityIndicatorsForSymbols_EdgeCases() throws IOException {
        Assert.assertTrue(repository.getSecurityIndicatorsForSymbols(Collections.emptyList()).isEmpty());
        verify(client, never()).get(anyString());

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[]"));
        Assert.assertTrue(repository.getSecurityIndicatorsForSymbols(List.of("AAPL")).isEmpty());

        when(client.get(anyString())).thenReturn(new SupabaseResponse(500, "fail"));
        Assert.assertThrows(IOException.class, () -> repository.getSecurityIndicatorsForSymbols(List.of("AAPL")));

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "{bad json"));
        Assert.assertThrows(IOException.class, () -> repository.getSecurityIndicatorsForSymbols(List.of("AAPL")));
    }

    @Test
    public void testEnrichAndRefreshIVIndicators() throws IOException {
        IVDataRepository ivRepo = org.mockito.Mockito.mock(IVDataRepository.class);
        SecurityIndicatorsRepository enrichedRepo = new SecurityIndicatorsRepository(client, ivRepo);

        when(ivRepo.getIVStatsForSymbols(org.mockito.ArgumentMatchers.anySet()))
                .thenReturn(Map.of("NVDA", Map.of(
                        "ivPercentile", 65.5,
                        "ivRank", 52.0,
                        "currentIV", 41.2,
                        "recordCount", 250)));

        String json = "[{\"symbol\":\"NVDA\",\"current_price\":130.0}]";
        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, json));
        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        enrichedRepo.updateSecurityIndicatorsIV(List.of("NVDA"));
        verify(client).post(eq("/rest/v1/latest_security_indicators"), eq("resolution=merge-duplicates"),
                org.mockito.ArgumentMatchers.contains("\"ivPercentile\":65.5"));

        // Empty input no-ops
        enrichedRepo.updateSecurityIndicatorsIV(Collections.emptyList());
        enrichedRepo.enrichWithIVData(Collections.emptyList());
    }
}
