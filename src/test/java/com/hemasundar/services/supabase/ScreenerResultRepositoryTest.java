package com.hemasundar.services.supabase;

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
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ScreenerResultRepositoryTest {

    @Mock
    private SupabaseClient client;

    private ScreenerResultRepository repository;
    private ObjectMapper mapper;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());

        when(client.getObjectMapper()).thenReturn(mapper);
        repository = new ScreenerResultRepository(client);
    }

    @Test
    public void testSaveScreenerResult_Success() throws IOException {
        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerId("test-screener")
                .screenerName("Test")
                .results(Collections.emptyList())
                .resultsFound(0)
                .executionTimeMs(100)
                .filterConfig(Collections.singletonMap("screenerType", "RSI_OVERSOLD"))
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(201, ""));

        repository.saveScreenerResult(result);

        verify(client).post(contains("latest_screener_results"), eq("resolution=merge-duplicates"), contains("\"filter_config\""));
    }

    @Test(expectedExceptions = IOException.class)
    public void testSaveScreenerResult_Error() throws IOException {
        ScreenerExecutionResult result = ScreenerExecutionResult.builder()
                .screenerId("test-screener")
                .results(Collections.emptyList())
                .build();

        when(client.post(anyString(), eq("resolution=merge-duplicates"), anyString()))
                .thenReturn(new SupabaseResponse(400, "{\"error\":\"bad\"}"));

        repository.saveScreenerResult(result);
    }

    @Test
    public void testGetAllLatestScreenerResults_Success() throws IOException {
        String jsonResponse = "[{" +
                "\"screener_id\":\"s1\"," +
                "\"screener_name\":\"n1\"," +
                "\"execution_time_ms\":100," +
                "\"results_found\":1," +
                "\"results\":[{\"symbol\":\"AAPL\"}]," +
                "\"filter_config\":{\"screenerType\":\"RSI_OVERSOLD\"}," +
                "\"updated_at\":\"2024-03-20T10:00:00Z\"" +
                "}]";

        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, jsonResponse));

        List<ScreenerExecutionResult> results = repository.getAllLatestScreenerResults();

        Assert.assertEquals(results.size(), 1);
        Assert.assertEquals(results.get(0).getScreenerId(), "s1");
        Assert.assertEquals(results.get(0).getResults().get(0).getSymbol(), "AAPL");
        Assert.assertEquals(results.get(0).getFilterConfig().get("screenerType"), "RSI_OVERSOLD");
    }

    @Test
    public void testGetAllLatestScreenerResults_Empty() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[]"));

        List<ScreenerExecutionResult> results = repository.getAllLatestScreenerResults();
        Assert.assertTrue(results.isEmpty());
    }

    @Test(expectedExceptions = IOException.class)
    public void testGetAllLatestScreenerResults_ParseError() throws IOException {
        when(client.get(anyString())).thenReturn(new SupabaseResponse(200, "[{\"invalid\":\"json\"}]"));

        repository.getAllLatestScreenerResults();
    }
}
