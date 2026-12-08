package com.hemasundar.services.supabase;


import com.hemasundar.technical.ScreeningResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class CustomScreenerRepositoryTest {

    @Mock
    private SupabaseClient client;

    private CustomScreenerRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());

        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new CustomScreenerRepository(client);
    }

    @Test
    public void testSaveCustomScreenerResult_Success() throws IOException {
        Map<String, Object> filterConfig = new HashMap<>();
        filterConfig.put("screenerType", "RSI_OVERSOLD");
        filterConfig.put("minVolume", 500000L);

        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerId("1")
                .screenerName("RSI Oversold")
                .executionTimeMs(150)
                .resultsFound(1)
                .filterConfig(filterConfig)
                .results(Collections.singletonList(
                        ScreeningResult.builder()
                                .symbol("AAPL")
                                .currentPrice(150.0)
                                .rsi(25.0)
                                .build()))
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveCustomScreenerResult(result, List.of("AAPL"));

        verify(client).post(contains("custom_screener_results"), eq("return=minimal"), contains("\"filter_config\""));
    }

    @Test
    public void testUpdateCustomScreenerResult_Success() throws IOException {
        Map<String, Object> filterConfig = new HashMap<>();
        filterConfig.put("screenerType", "RSI_OVERSOLD");

        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerId("101")
                .screenerName("RSI Oversold")
                .executionTimeMs(150)
                .resultsFound(1)
                .filterConfig(filterConfig)
                .results(Collections.singletonList(
                        ScreeningResult.builder()
                                .symbol("AAPL")
                                .currentPrice(150.0)
                                .rsi(25.0)
                                .build()))
                .build();

        when(client.patch(anyString(), eq("return=representation"), anyString()))
                .thenReturn(new SupabaseResponse(200, "[{\"id\":101}]"));

        repository.updateCustomScreenerResult(101L, result, List.of("AAPL"));

        verify(client).patch(contains("custom_screener_results?id=eq.101"), eq("return=representation"), contains("\"filter_config\""));
    }

    @Test
    public void testSaveCustomScreenerResult_NullSecuritiesAndParams() throws IOException {
        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerId("2")
                .screenerName("BB Lower")
                .executionTimeMs(200)
                .resultsFound(0)
                .results(Collections.emptyList())
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(200, ""));

        repository.saveCustomScreenerResult(result, null);

        verify(client).post(contains("custom_screener_results"), eq("return=minimal"), anyString());
    }

    @Test(expectedExceptions = IOException.class)
    public void testSaveCustomScreenerResult_Failure() throws IOException {
        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerName("Price Drop")
                .results(Collections.emptyList())
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(500, "error details"));

        repository.saveCustomScreenerResult(result, Collections.emptyList());
    }

    @Test
    public void testGetRecentCustomScreenerExecutions_Success() throws IOException {
        String jsonResponse = "[{" +
                "\"id\":101," +
                "\"screener_name\":\"RSI Oversold\"," +
                "\"execution_time_ms\":120," +
                "\"results_found\":1," +
                "\"created_at\":\"2026-05-31T22:00:00Z\"," +
                "\"results\":[{\"symbol\":\"AAPL\",\"currentPrice\":150.0}]," +
                "\"filter_config\":{\"screenerType\":\"RSI_OVERSOLD\"}" +
                "}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, jsonResponse));

        List<ScreenerExecutionResult> results = repository.getRecentCustomScreenerExecutions(5);

        Assert.assertEquals(results.size(), 1);
        Assert.assertEquals(results.get(0).getScreenerId(), "101");
        Assert.assertEquals(results.get(0).getScreenerName(), "RSI Oversold");
        Assert.assertEquals(results.get(0).getResultsFound(), 1);
        Assert.assertNotNull(results.get(0).getFilterConfig());
        Assert.assertEquals(results.get(0).getFilterConfig().get("screenerType"), "RSI_OVERSOLD");
    }

    @Test(expectedExceptions = IOException.class)
    public void testGetRecentCustomScreenerExecutions_Failure() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(400, ""));

        repository.getRecentCustomScreenerExecutions(5);
    }

    @Test
    public void testDeleteCustomScreenerExecution_Success() throws IOException {
        when(client.delete(anyString())).thenReturn(new SupabaseResponse(204, ""));

        repository.deleteCustomScreenerExecution("101");

        verify(client).delete(contains("custom_screener_results?id=eq.101"));
    }

    @Test(expectedExceptions = IOException.class)
    public void testDeleteCustomScreenerExecution_Failure() throws IOException {
        when(client.delete(anyString())).thenReturn(new SupabaseResponse(404, "does not exist"));

        repository.deleteCustomScreenerExecution("101");
    }
}
