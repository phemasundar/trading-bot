package com.hemasundar.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hemasundar.config.ApplicationConfigValidator;
import com.hemasundar.config.ConfigValidationInterceptor;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.config.TechnicalFilterChainParser;
import com.hemasundar.dto.CustomScreenerRequest;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.supabase.CustomScreenerRepository;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.ScreenerType;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class ScreenerControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ScreenerExecutionService screenerExecutionService;
    @Mock
    private ExecutionStateTracker stateTracker;
    @Mock
    private FilterLogStore filterLogStore;
    @Mock
    private CustomScreenerRepository customScreenerRepository;
    @Mock
    private SecuritiesResolver securitiesResolver;
    @Mock
    private StrategiesConfigLoader strategiesConfigLoader;
    @Mock
    private TechnicalFilterChainParser technicalFilterChainParser;
    @Mock
    private ApplicationConfigValidator configValidator;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeMethod
    public void setup() throws IOException {
        MockitoAnnotations.openMocks(this);
        when(configValidator.validateConfig()).thenReturn(Collections.emptyList());
        when(configValidator.validateEarningsCache()).thenReturn(Optional.empty());
        when(configValidator.validateIVData()).thenReturn(Optional.empty());
        doReturn(true).when(stateTracker).tryStartGlobalExecution(nullable(String.class), nullable(Runnable.class));
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class));
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class), anyMap());

        SimpleAsyncTaskExecutor taskExecutor = new SimpleAsyncTaskExecutor("test-screener-");
        taskExecutor.setVirtualThreads(true);
        ExecutionRequestMapper mapper = new ExecutionRequestMapper(
                strategiesConfigLoader, securitiesResolver, technicalFilterChainParser);
        ScreenerController controller = new ScreenerController(
                screenerExecutionService, stateTracker, filterLogStore, customScreenerRepository, mapper, taskExecutor);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(new ConfigValidationInterceptor(configValidator, objectMapper))
                .build();
    }

    @Test
    public void testGetEnabledAndLatestScreeners() throws Exception {
        ScreenerConfig screener = ScreenerConfig.builder()
                .alias("RSI Oversold")
                .screenerType(ScreenerType.RSI_OVERSOLD)
                .build();
        when(screenerExecutionService.getEnabledScreeners()).thenReturn(Collections.singletonList(screener));

        mockMvc.perform(get("/api/screeners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("RSI Oversold"))
                .andExpect(jsonPath("$[0].index").value(0));

        when(screenerExecutionService.getEnabledScreeners()).thenThrow(new IOException("Disk error"));
        mockMvc.perform(get("/api/screeners"))
                .andExpect(status().isInternalServerError());

        when(screenerExecutionService.getLatestScreenerResults()).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/screeners")).andExpect(status().isOk());

        when(screenerExecutionService.getLatestScreenerResults()).thenThrow(new RuntimeException("DB error"));
        mockMvc.perform(get("/api/results/screeners")).andExpect(status().isInternalServerError());

        when(customScreenerRepository.getRecentCustomScreenerExecutions(10)).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/custom/screeners?limit=10")).andExpect(status().isOk());

        when(customScreenerRepository.getRecentCustomScreenerExecutions(10)).thenThrow(new IOException("DB error"));
        mockMvc.perform(get("/api/results/custom/screeners?limit=10")).andExpect(status().isInternalServerError());
    }

    @Test
    public void testExecuteCustomScreener_Variants() throws Exception {
        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(CustomScreenerRequest.builder().screenerType("RSI_OVERSOLD").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(CustomScreenerRequest.builder().screenerType("INVALID_TYPE").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid screener type: INVALID_TYPE"));

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(CustomScreenerRequest.builder().screenerType("RSI_OVERSOLD").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));

        Map<String, Object> techFilters = new HashMap<>();
        techFilters.put("RSI", Map.of("condition", "OVERSOLD"));
        techFilters.put("BOLLINGER_BAND", Map.of("condition", "LOWER_BAND"));

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(CustomScreenerRequest.builder()
                        .screenerType("RSI_OVERSOLD")
                        .securities("AAPL,MSFT")
                        .alias("My scan")
                        .technicalFilters(techFilters)
                        .build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));

        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL")));
        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(CustomScreenerRequest.builder()
                        .screenerType("RSI_OVERSOLD")
                        .securitiesFile("portfolio")
                        .build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/execute/custom-screener")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"screenerType\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("screenerType is required")));
    }

    @Test
    public void testExecuteCustomScreenerBatchAndDelete() throws Exception {
        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        when(customScreenerRepository.getRecentCustomScreenerExecutions(100)).thenReturn(Collections.emptyList());
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No custom screeners found to execute"));

        ScreenerExecutionResult mockResult = ScreenerExecutionResult.builder()
                .screenerId("123")
                .screenerName("RSI Oversold")
                .filterConfig(Map.of("screenerType", "RSI_OVERSOLD", "securities", "AAPL"))
                .build();
        when(customScreenerRepository.getRecentCustomScreenerExecutions(100)).thenReturn(List.of(mockResult));
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));

        CustomScreenerRequest req = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securities("AAPL")
                .customResultId(42L)
                .build();
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Custom screener batch execution started for 1 screeners"));

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(CustomScreenerRequest.builder().screenerType("RSI_OVERSOLD").build()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));

        when(securitiesResolver.loadSecuritiesMaps()).thenThrow(new IllegalStateException("File missing"));
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(CustomScreenerRequest.builder().screenerType("RSI_OVERSOLD").securitiesFile("portfolio").build()))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Failed to load securities: File missing"));

        mockMvc.perform(delete("/api/results/custom/screeners/123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        verify(customScreenerRepository).deleteCustomScreenerExecution("123");

        doThrow(new IOException("DB error")).when(customScreenerRepository).deleteCustomScreenerExecution("123");
        mockMvc.perform(delete("/api/results/custom/screeners/123"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testExecuteCustomScreener_UnsupportedFilterKeyReturns400() throws Exception {
        when(technicalFilterChainParser.parseTechnicalFilters(org.mockito.ArgumentMatchers.anyMap()))
                .thenThrow(new IllegalArgumentException("Unsupported technical filter: 'VOLUME'"));
        CustomScreenerRequest req = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securities("AAPL")
                .technicalFilters(Map.of("VOLUME", Map.of("conditions", List.of("DOLLAR_VOLUME >= 50000000"))))
                .build();
        mockMvc.perform(post("/api/execute/custom-screener")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unsupported technical filter: 'VOLUME'"));
    }
}
