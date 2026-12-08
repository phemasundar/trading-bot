package com.hemasundar.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.config.ApplicationConfigValidator;
import com.hemasundar.config.ConfigValidationInterceptor;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.EarningsRepository;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.utils.AuthErrorUtils;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class MarketAndEarningsControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ThinkOrSwimAPIs thinkOrSwimAPIs;
    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private SecuritiesResolver securitiesResolver;
    @Mock
    private ExecutionStateTracker stateTracker;
    @Mock
    private FilterLogStore filterLogStore;
    @Mock
    private AuthErrorUtils authErrorUtils;
    @Mock
    private ApplicationConfigValidator configValidator;

    private EarningsRepository earningsRepository;
    private ConfigValidationInterceptor interceptor;
    private TaskExecutor taskExecutor;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        interceptor = new ConfigValidationInterceptor(configValidator, new ObjectMapper());
        when(configValidator.validateConfig()).thenReturn(Collections.emptyList());
        when(configValidator.validateEarningsCache()).thenReturn(Optional.empty());
        when(configValidator.validateIVData()).thenReturn(Optional.empty());
        doReturn(true).when(stateTracker).tryStartGlobalExecution(nullable(String.class), nullable(Runnable.class));

        earningsRepository = new EarningsRepository(null, 5);
        SimpleAsyncTaskExecutor asyncExecutor = new SimpleAsyncTaskExecutor("test-mkt-");
        asyncExecutor.setVirtualThreads(true);
        taskExecutor = asyncExecutor;

        MarketDataController marketController = new MarketDataController(
                thinkOrSwimAPIs, stateTracker, authErrorUtils, Optional.empty());
        EarningsCalendarController earningsController = new EarningsCalendarController(
                finnHubAPIs, earningsRepository, securitiesResolver, stateTracker, filterLogStore, taskExecutor);

        mockMvc = MockMvcBuilders.standaloneSetup(marketController, earningsController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();
    }

    @Test
    public void testGetMarketStatus_SuccessAndError() throws Exception {
        MarketHoursResponse mockResponse = new MarketHoursResponse();
        MarketHoursResponse.MarketData equityData = new MarketHoursResponse.MarketData();
        equityData.setIsOpen(true);
        mockResponse.setEquity(Map.of("EQ", equityData));
        when(thinkOrSwimAPIs.getMarketHours()).thenReturn(mockResponse);

        mockMvc.perform(get("/api/market-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equityStatus").value("OPEN"));

        when(thinkOrSwimAPIs.getMarketHours()).thenThrow(new RuntimeException("API Down"));
        mockMvc.perform(get("/api/market-status"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.equityStatus").value("CLOSED"))
                .andExpect(jsonPath("$.error").value("API Down"));
    }

    @Test
    public void testGetQuotes_SuccessAndBlank() throws Exception {
        QuotesResponse.Quote quote = new QuotesResponse.Quote();
        quote.setLastPrice(150.0);
        quote.setNetChange(2.5);
        quote.setNetPercentChange(1.69);
        QuotesResponse.QuoteData data = new QuotesResponse.QuoteData();
        data.setQuote(quote);

        when(thinkOrSwimAPIs.getQuotes(List.of("AAPL"), "quote", null)).thenReturn(Map.of("AAPL", data));

        mockMvc.perform(get("/api/quotes?symbols=AAPL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].symbol").value("AAPL"))
                .andExpect(jsonPath("$[0].lastPrice").value(150.0));

        mockMvc.perform(get("/api/quotes?symbols="))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("symbols parameter is required"));
    }

    @Test
    public void testGetIVRank_AllPaths() throws Exception {
        mockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Supabase is not configured"));

        IVDataRepository mockRepo = mock(IVDataRepository.class);
        when(mockRepo.getIVRank("AAPL")).thenReturn(62.3);
        when(mockRepo.getIVStats("AAPL")).thenReturn(Map.of("minIV", 18.4, "maxIV", 45.6, "currentIV", 34.1));
        when(mockRepo.getIVRank("NODATA")).thenReturn(null);
        when(mockRepo.getIVRank("ERR")).thenThrow(new IOException("Connection reset"));
        when(mockRepo.getMinIVRecords()).thenReturn(20);

        MarketDataController customController = new MarketDataController(
                thinkOrSwimAPIs, stateTracker, authErrorUtils, Optional.of(mockRepo));
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        customMockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("AAPL"))
                .andExpect(jsonPath("$.ivRank").value(62.3));

        customMockMvc.perform(get("/api/iv-rank?symbol=NODATA"))
                .andExpect(status().isNoContent());

        customMockMvc.perform(get("/api/iv-rank?symbol=ERR"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Connection reset"));

        when(configValidator.validateIVData()).thenReturn(Optional.of(AlertMessages.CONFIG_MISSING_IV_RECORDS));
        mockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(AlertMessages.CONFIG_MISSING_IV_RECORDS));
    }

    @Test
    public void testEarningsCalendar_GetRefreshAndValidation() throws Exception {
        LocalDate testDate = LocalDate.now(JavaUtils.APP_ZONE).plusYears(10);
        EarningCalendar earning1 = new EarningCalendar();
        earning1.setDate(testDate);
        earning1.setSymbol("GOOGL");
        earning1.setHour("amc");
        EarningCalendar earning2 = new EarningCalendar();
        earning2.setDate(testDate);
        earning2.setSymbol("GOOG");
        earning2.setHour("amc");

        earningsRepository.updateCache("GOOG", List.of(earning1));
        earningsRepository.updateCache("GOOGL", List.of(earning2));

        mockMvc.perform(get("/api/earnings-calendar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events").exists())
                .andExpect(jsonPath("$.refreshing").exists())
                .andExpect(jsonPath("$.events['" + testDate + "'].length()").value(1))
                .andExpect(jsonPath("$.events['" + testDate + "'][0].symbol").value("GOOG"));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of(
                "portfolio", List.of("AAPL", "MSFT"),
                "top100", List.of("MSFT", "NVDA")));
        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"))
                .andExpect(jsonPath("$.totalSymbols").value(3));

        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Collections.emptyMap());
        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No securities found in predefined YAML files"));

        when(configValidator.validateEarningsCache()).thenReturn(Optional.of(AlertMessages.CONFIG_MISSING_EARNINGS_VALIDITY));
        mockMvc.perform(get("/api/earnings-calendar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(AlertMessages.CONFIG_MISSING_EARNINGS_VALIDITY));
    }
}
