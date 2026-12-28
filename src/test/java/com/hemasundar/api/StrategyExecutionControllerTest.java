package com.hemasundar.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hemasundar.config.ApplicationConfigValidator;
import com.hemasundar.config.ConfigValidationInterceptor;
import com.hemasundar.config.RolesConfigLoader;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.config.TechnicalFilterChainParser;
import com.hemasundar.config.properties.SupabaseConfig;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.ExecuteRequest;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.strategies.AbstractTradingStrategy;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.services.supabase.CustomExecutionRepository;
import com.hemasundar.services.supabase.StrategyResultRepository;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class StrategyExecutionControllerTest {

    private MockMvc mockMvc;

    @Mock
    private StrategyExecutionService executionService;
    @Mock
    private ScreenerExecutionService screenerExecutionService;
    @Mock
    private ExecutionStateTracker stateTracker;
    @Mock
    private FilterLogStore filterLogStore;
    @Mock
    private SecuritiesResolver securitiesResolver;
    @Mock
    private StrategiesConfigLoader strategiesConfigLoader;
    @Mock
    private SupabaseConfig supabaseConfig;
    @Mock
    private StrategyResultRepository strategyResultRepository;
    @Mock
    private CustomExecutionRepository customExecutionRepository;
    @Mock
    private TechnicalFilterChainParser technicalFilterChainParser;
    @Mock
    private RolesConfigLoader rolesConfigLoader;
    @Mock
    private ApplicationConfigValidator configValidator;

    private StrategyExecutionController strategyController;
    private ExecutionRequestMapper executionRequestMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private ConfigValidationInterceptor interceptor;
    private TaskExecutor taskExecutor;

    @BeforeMethod
    public void setup() throws IOException {
        MockitoAnnotations.openMocks(this);
        interceptor = new ConfigValidationInterceptor(configValidator, objectMapper);
        when(configValidator.validateConfig()).thenReturn(Collections.emptyList());
        when(configValidator.validateEarningsCache()).thenReturn(Optional.empty());
        when(configValidator.validateIVData()).thenReturn(Optional.empty());
        doReturn(true).when(stateTracker).tryStartGlobalExecution(nullable(String.class), nullable(Runnable.class));
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class));
        doCallRealMethod().when(securitiesResolver)
                .resolveTargetSymbols(nullable(String.class), nullable(String.class), anyMap());

        SimpleAsyncTaskExecutor asyncExecutor = new SimpleAsyncTaskExecutor("test-exec-");
        asyncExecutor.setVirtualThreads(true);
        taskExecutor = asyncExecutor;

        executionRequestMapper = new ExecutionRequestMapper(
                strategiesConfigLoader, securitiesResolver, technicalFilterChainParser);
        strategyController = new StrategyExecutionController(
                executionService, screenerExecutionService, stateTracker,
                filterLogStore, strategyResultRepository, customExecutionRepository, executionRequestMapper, taskExecutor);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        strategyController,
                        new AuthConfigController(supabaseConfig, rolesConfigLoader),
                        new SecuritiesController(securitiesResolver),
                        new ConfigController(),
                        new LogController(filterLogStore))
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();
    }

    @Test
    public void testGetStrategies_SuccessAndError() throws Exception {
        AbstractTradingStrategy mockStrategy = mock(AbstractTradingStrategy.class);
        when(mockStrategy.getStrategyType()).thenReturn(StrategyType.PUT_CREDIT_SPREAD);
        OptionsConfig config = OptionsConfig.builder()
                .alias("Bullish Put Spread")
                .strategy(mockStrategy)
                .build();
        when(executionService.getEnabledStrategies()).thenReturn(Collections.singletonList(config));

        mockMvc.perform(get("/api/strategies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Bullish Put Spread"));

        when(executionService.getEnabledStrategies()).thenThrow(new IOException("Disk error"));
        mockMvc.perform(get("/api/strategies"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Failed to load strategies: Disk error"));
    }

    @Test
    public void testGetLatestResults_ErrorAndCustomResults() throws Exception {
        when(strategyResultRepository.getAllLatestStrategyResults()).thenThrow(new IOException("DB error"));
        mockMvc.perform(get("/api/results"))
                .andExpect(status().isInternalServerError());

        when(customExecutionRepository.getRecentCustomExecutions(10)).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/custom?limit=10"))
                .andExpect(status().isOk());
    }

    @Test
    public void testExecuteStrategies_SuccessAndAlreadyRunning() throws Exception {
        ExecuteRequest request = ExecuteRequest.builder()
                .strategyIndices(Arrays.asList(0))
                .screenerIndices(Arrays.asList(1))
                .build();
        when(stateTracker.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Execution started for 2 items"));

        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testExecuteCustomStrategy_Variants() throws Exception {
        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(CustomExecuteRequest.builder().strategyType("PUT_CREDIT_SPREAD").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(CustomExecuteRequest.builder().strategyType("PUT_CREDIT_SPREAD").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(CustomExecuteRequest.builder().strategyType("INVALID_TYPE").securities("AAPL").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        Map<String, List<String>> securities = new HashMap<>();
        securities.put("portfolio", Arrays.asList("AAPL", "MSFT"));
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(securities);
        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(CustomExecuteRequest.builder().strategyType("PUT_CREDIT_SPREAD").securitiesFile("portfolio").build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        CustomExecuteRequest complex = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securities("AAPL")
                .filter(Map.of(
                        "targetDTE", 45,
                        "conditions", List.of("MAX_LOSS <= 500.0"),
                        "shortLeg", Map.of("conditions", List.of("DELTA >= 0.15"))))
                .build();
        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(complex))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        CustomExecuteRequest leap = CustomExecuteRequest.builder()
                .strategyType("LONG_CALL_LEAP")
                .securities("AAPL")
                .filter(Map.of("sortPriority", "delta,premium"))
                .build();
        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(leap))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    public void testExecuteCustomBatch_Scenarios() throws Exception {
        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        when(customExecutionRepository.getRecentCustomExecutions(100)).thenReturn(Collections.emptyList());
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No custom strategies found to execute"));

        StrategyResult mockResult = new StrategyResult();
        mockResult.setStrategyId("123");
        mockResult.setStrategyName("Bullish Put Spread");
        mockResult.setFilterConfig(Map.of("strategyType", "PUT_CREDIT_SPREAD", "securities", "AAPL"));
        when(customExecutionRepository.getRecentCustomExecutions(100)).thenReturn(List.of(mockResult));
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));

        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securities("AAPL")
                .customResultId(42L)
                .build();
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Custom batch execution started for 1 strategies"));

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(CustomExecuteRequest.builder().strategyType("PUT_CREDIT_SPREAD").build()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));

        when(securitiesResolver.loadSecuritiesMaps()).thenThrow(new IllegalStateException("File missing"));
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(CustomExecuteRequest.builder().strategyType("PUT_CREDIT_SPREAD").securitiesFile("portfolio").build()))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Failed to load securities: File missing"));
    }

    @Test
    public void testStatusCancelClearLogsDeleteAndConfig() throws Exception {
        when(stateTracker.isExecutionRunning()).thenReturn(false);
        mockMvc.perform(post("/api/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No execution is currently running"));

        when(stateTracker.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelled").value(true));

        when(stateTracker.buildStatusSnapshot()).thenReturn(Map.of(
                "running", true,
                "currentTask", "Scanning AAPL",
                "startTimeMs", 1000L,
                "alerts", List.of(ExecutionAlert.builder()
                        .severity(ExecutionAlert.Severity.ERROR)
                        .source("Auth")
                        .message("Auth failed")
                        .timestamp(123456789L)
                        .build())));
        mockMvc.perform(get("/api/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.currentTask").value("Scanning AAPL"))
                .andExpect(jsonPath("$.alerts[0].message").value("Auth failed"));

        mockMvc.perform(post("/api/clear-errors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared").value(true));
        verify(stateTracker).clearAlerts();

        mockMvc.perform(delete("/api/results/custom/123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        verify(customExecutionRepository).deleteCustomExecution("123");

        doThrow(new IOException("DB error")).when(customExecutionRepository).deleteCustomExecution("123");
        mockMvc.perform(delete("/api/results/custom/123"))
                .andExpect(status().isInternalServerError());

        when(filterLogStore.getEntries()).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/filter-logs")).andExpect(status().isOk());
        mockMvc.perform(post("/api/filter-logs/clear"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared").value(true));
        verify(filterLogStore).clear();

        when(supabaseConfig.getUrl()).thenReturn("https://xyz.supabase.co");
        when(supabaseConfig.getAnonKey()).thenReturn("anon-key");
        mockMvc.perform(get("/api/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supabaseUrl").value("https://xyz.supabase.co"));

        mockMvc.perform(get("/api/config")).andExpect(status().isOk());

        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL")));
        mockMvc.perform(get("/api/securities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portfolio[0]").value("AAPL"));
    }

    @Test
    public void testValidationAndAtomicLockAndTaskRejection() throws Exception {
        when(configValidator.validateConfig()).thenReturn(List.of("Missing required property: supabase.iv-min-records"));
        mockMvc.perform(post("/api/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteRequest(List.of(0), null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Missing required property: supabase.iv-min-records"));

        when(configValidator.validateConfig()).thenReturn(Collections.emptyList());
        mockMvc.perform(post("/api/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"strategyIndices\":[-1],\"screenerIndices\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("Strategy index must be >= 0")));

        mockMvc.perform(post("/api/execute/custom")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"strategyType\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("strategyType is required")));

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        doReturn(false).when(stateTracker).tryStartGlobalExecution(nullable(String.class), nullable(Runnable.class));
        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(ExecuteRequest.builder().strategyIndices(List.of(0)).build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));

        TaskExecutor rejectingExecutor = command -> {
            throw new RejectedExecutionException("Shutting down");
        };
        StrategyExecutionController customController = new StrategyExecutionController(
                executionService, screenerExecutionService, stateTracker,
                filterLogStore, strategyResultRepository, customExecutionRepository, executionRequestMapper, rejectingExecutor);
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        when(stateTracker.isExecutionRunning()).thenReturn(false);
        doReturn(true).when(stateTracker).tryStartGlobalExecution(nullable(String.class), nullable(Runnable.class));

        customMockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(ExecuteRequest.builder().strategyIndices(List.of(0)).build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError());

        verify(stateTracker).finishGlobalExecution();
    }

    @Test
    public void testExecuteCustomStrategy_UnsupportedFilterReturns400() throws Exception {
        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securities("AAPL")
                .filter(Map.of("badKey", 123))
                .build();
        mockMvc.perform(post("/api/execute/custom")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unsupported filter parameter: 'badKey'"));
    }
}
