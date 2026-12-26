package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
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
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class StrategyResultRepositoryTest {

    @Mock
    private SupabaseClient client;

    private StrategyResultRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());

        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new StrategyResultRepository(client);
    }

    @Test
    public void testSaveStrategyResult_Success() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyId("test-strategy")
                .strategyName("Test")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(150)
                .filterConfig(Map.of("minDTE", 30))
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveStrategyResult(result);

        verify(client).post(contains("latest_strategy_results"), eq("resolution=merge-duplicates"), anyString());
    }

    @Test
    public void testGetAllLatestStrategyResults_Success() throws IOException {
        String jsonResponse = "[{" +
                "\"strategy_id\":\"st1\"," +
                "\"strategy_name\":\"name1\"," +
                "\"execution_time_ms\":200," +
                "\"trades_found\":2," +
                "\"trades\":[{\"ticker\":\"AAPL\"}]," +
                "\"updated_at\":\"2024-03-20T11:00:00Z\"," +
                "\"filter_config\":{\"targetDTE\":45}" +
                "}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, jsonResponse));

        List<StrategyResult> results = repository.getAllLatestStrategyResults();

        Assert.assertEquals(results.size(), 1);
        Assert.assertEquals(results.get(0).getStrategyId(), "st1");
        Assert.assertNotNull(results.get(0).getFilterConfig());
    }

    @Test
    public void testGetAllLatestStrategyResults_Empty() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[]"));

        List<StrategyResult> results = repository.getAllLatestStrategyResults();
        Assert.assertTrue(results.isEmpty());
    }

    @Test(expectedExceptions = IOException.class)
    public void testGetAllLatestStrategyResults_Error() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(500, "error"));

        repository.getAllLatestStrategyResults();
    }
}
