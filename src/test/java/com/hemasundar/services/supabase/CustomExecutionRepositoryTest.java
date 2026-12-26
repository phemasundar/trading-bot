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

public class CustomExecutionRepositoryTest {

    @Mock
    private SupabaseClient client;

    private CustomExecutionRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());

        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new CustomExecutionRepository(client);
    }

    @Test
    public void testSaveCustomExecutionResult_Success() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .filterConfig(Map.of("key", "val"))
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveCustomExecutionResult(result);

        verify(client).post(contains("custom_execution_results"), eq("return=minimal"), anyString());
    }

    @Test(expectedExceptions = IOException.class)
    public void testSaveCustomExecutionResult_Error() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(500, "error"));

        repository.saveCustomExecutionResult(result);
    }

    @Test
    public void testUpdateCustomExecutionResult_Success() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .build();

        when(client.patch(anyString(), eq("return=representation"), anyString()))
                .thenReturn(new SupabaseResponse(204, ""));

        repository.updateCustomExecutionResult(123L, result);

        verify(client).patch(contains("custom_execution_results?id=eq.123"), eq("return=representation"), anyString());
    }

    @Test
    public void testUpdateCustomExecutionResult_EmptyArrayFallsBackToInsert() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .build();

        when(client.patch(anyString(), eq("return=representation"), anyString()))
                .thenReturn(new SupabaseResponse(200, "[]"));
        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.updateCustomExecutionResult(123L, result);

        verify(client).post(contains("custom_execution_results"), eq("return=minimal"), anyString());
    }

    @Test(expectedExceptions = IOException.class)
    public void testUpdateCustomExecutionResult_Error() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .build();

        when(client.patch(anyString(), eq("return=representation"), anyString()))
                .thenReturn(new SupabaseResponse(404, "not found"));

        repository.updateCustomExecutionResult(123L, result);
    }

    @Test
    public void testGetRecentCustomExecutions_Success() throws IOException {
        String jsonResponse = "[{" +
                "\"id\":1," +
                "\"strategy_name\":\"custom-strat\"," +
                "\"created_at\":\"2024-03-20T10:00:00Z\"," +
                "\"trades\":[]," +
                "\"trades_found\":0," +
                "\"execution_time_ms\":50," +
                "\"filter_config\":{\"strategyType\":\"PUT_CREDIT_SPREAD\"}" +
                "}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, jsonResponse));

        List<StrategyResult> results = repository.getRecentCustomExecutions(10);

        Assert.assertEquals(results.size(), 1);
        Assert.assertEquals(results.get(0).getStrategyName(), "custom-strat");
        Assert.assertEquals(results.get(0).getStrategyType(), "PUT_CREDIT_SPREAD");
        Assert.assertEquals(results.get(0).getFilterConfig().get("strategyType"), "PUT_CREDIT_SPREAD");
    }

    @Test
    public void testDeleteCustomExecution_Success() throws IOException {
        when(client.delete(anyString())).thenReturn(new SupabaseResponse(204, ""));

        repository.deleteCustomExecution("123");

        verify(client).delete(contains("custom_execution_results?id=eq.123"));
    }

    @Test
    public void testSaveCustomExecutionResult_NullSecurities() throws IOException {
        StrategyResult result = StrategyResult.builder()
                .strategyName("custom-strat")
                .trades(Collections.emptyList())
                .tradesFound(0)
                .executionTimeMs(50)
                .build();

        when(client.post(anyString(), eq("return=minimal"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveCustomExecutionResult(result);

        verify(client).post(anyString(), eq("return=minimal"), anyString());
    }
}
