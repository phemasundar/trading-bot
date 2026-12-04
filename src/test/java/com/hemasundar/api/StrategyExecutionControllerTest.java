package com.hemasundar.api;

import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.config.ApplicationConfigValidator;
import com.hemasundar.config.ConfigValidationInterceptor;
import com.hemasundar.config.properties.SupabaseConfig;
import com.hemasundar.dto.ExecuteRequest;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.CustomScreenerRequest;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.utils.EarningsCacheManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class StrategyExecutionControllerTest {

    private MockMvc mockMvc;

    @Mock
    private StrategyExecutionService executionService;

    @Mock
    private com.hemasundar.services.ScreenerExecutionService screenerExecutionService;

    @Mock
    private com.hemasundar.utils.SecuritiesResolver securitiesResolver;

    @Mock
    private com.hemasundar.apis.ThinkOrSwimAPIs thinkOrSwimAPIs;

    @Mock
    private com.hemasundar.config.StrategiesConfigLoader strategiesConfigLoader;

    @Mock
    private SupabaseConfig supabaseConfig;

    @Mock
    private com.hemasundar.utils.AuthErrorUtils authErrorUtils;

    @Mock
    private com.hemasundar.services.SupabaseService supabaseService;

    @Mock
    private com.hemasundar.utils.WikipediaSecuritiesFetcher wikipediaFetcher;

    @Mock
    private com.hemasundar.config.RolesConfigLoader rolesConfigLoader;
    @Mock
    private ApplicationConfigValidator configValidator;

    private StrategyExecutionController strategyController;
    private AuthConfigController authConfigController;
    private ScreenerController screenerController;
    private SecuritiesController securitiesController;
    private ConfigController configController;
    private LogController logController;
    private ExecutionRequestMapper executionRequestMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ConfigValidationInterceptor interceptor;
    private Path tempEarningsCacheDir;
    private EarningsCacheManager earningsCacheManager;
    private TaskExecutor taskExecutor;

    @BeforeMethod
    public void setup() throws IOException {
        MockitoAnnotations.openMocks(this);
        interceptor = new ConfigValidationInterceptor(configValidator, objectMapper);
        when(configValidator.validateConfig()).thenReturn(Collections.emptyList());
        when(configValidator.validateEarningsCache()).thenReturn(java.util.Optional.empty());
        when(configValidator.validateIVData()).thenReturn(java.util.Optional.empty());
        doReturn(true).when(executionService).tryStartGlobalExecution(nullable(String.class));

        tempEarningsCacheDir = Files.createTempDirectory("ctrl-earnings-cache");
        earningsCacheManager = new EarningsCacheManager(
                5, tempEarningsCacheDir.resolve("earnings_cache.json"), false);
        SimpleAsyncTaskExecutor asyncExecutor = new SimpleAsyncTaskExecutor("test-exec-");
        asyncExecutor.setVirtualThreads(true);
        taskExecutor = asyncExecutor;

        executionRequestMapper = new ExecutionRequestMapper(strategiesConfigLoader, securitiesResolver, wikipediaFetcher);
        strategyController = new StrategyExecutionController(
                executionService, screenerExecutionService, securitiesResolver, thinkOrSwimAPIs,
                executionRequestMapper, authErrorUtils, earningsCacheManager, taskExecutor, java.util.Optional.empty());
        authConfigController = new AuthConfigController(supabaseConfig, rolesConfigLoader);
        screenerController = new ScreenerController(
                screenerExecutionService, executionService, supabaseService, executionRequestMapper, taskExecutor);
        securitiesController = new SecuritiesController(securitiesResolver);
        configController = new ConfigController();
        logController = new LogController(executionService);

        mockMvc = MockMvcBuilders.standaloneSetup(strategyController, authConfigController, screenerController, securitiesController, configController, logController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();
    }

    @AfterMethod
    public void cleanup() throws IOException {
        if (tempEarningsCacheDir != null && Files.exists(tempEarningsCacheDir)) {
            Files.walk(tempEarningsCacheDir)
                    .sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
        }
    }

    @Test
    public void testGetStrategies_Success() throws Exception {
        com.hemasundar.options.strategies.AbstractTradingStrategy mockStrategy = mock(com.hemasundar.options.strategies.AbstractTradingStrategy.class);
        when(mockStrategy.getStrategyType()).thenReturn(com.hemasundar.options.strategies.StrategyType.PUT_CREDIT_SPREAD);
        com.hemasundar.options.models.OptionsConfig config = com.hemasundar.options.models.OptionsConfig.builder()
                .alias("Bullish Put Spread")
                .strategy(mockStrategy)
                .build();
        when(executionService.getEnabledStrategies()).thenReturn(Collections.singletonList(config));

        mockMvc.perform(get("/api/strategies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Bullish Put Spread"));
    }

    @Test
    public void testGetStrategies_Error() throws Exception {
        when(executionService.getEnabledStrategies()).thenThrow(new IOException("Disk error"));
        mockMvc.perform(get("/api/strategies"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Failed to load strategies: Disk error"));
    }

    @Test
    public void testGetEnabledScreeners() throws Exception {
        com.hemasundar.technical.ScreenerConfig screener = com.hemasundar.technical.ScreenerConfig.builder()
                .alias("RSI Oversold")
                .screenerType(com.hemasundar.technical.ScreenerType.RSI_OVERSOLD)
                .build();
        when(screenerExecutionService.getEnabledScreeners()).thenReturn(Collections.singletonList(screener));

        mockMvc.perform(get("/api/screeners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("RSI Oversold"))
                .andExpect(jsonPath("$[0].index").value(0));
    }

    @Test
    public void testGetEnabledScreeners_Error() throws Exception {
        when(screenerExecutionService.getEnabledScreeners()).thenThrow(new IOException("Disk error"));
        mockMvc.perform(get("/api/screeners"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testGetLatestResults_Error() throws Exception {
        when(executionService.getAllLatestStrategyResults()).thenThrow(new RuntimeException("DB error"));
        mockMvc.perform(get("/api/results"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testGetScreenerResults() throws Exception {
        when(screenerExecutionService.getLatestScreenerResults()).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/screeners"))
                .andExpect(status().isOk());
    }

    @Test
    public void testGetScreenerResults_Error() throws Exception {
        when(screenerExecutionService.getLatestScreenerResults()).thenThrow(new RuntimeException("DB error"));
        mockMvc.perform(get("/api/results/screeners"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testExecuteStrategy_AlreadyRunning() throws Exception {
        ExecuteRequest request = ExecuteRequest.builder()
                .strategyIndices(Arrays.asList(0))
                .build();
        when(executionService.isExecutionRunning()).thenReturn(true);

        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testExecuteStrategies() throws Exception {
        ExecuteRequest request = ExecuteRequest.builder()
                .strategyIndices(Arrays.asList(0))
                .screenerIndices(Arrays.asList(1))
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Execution started for 2 items"));
    }

    @Test
    public void testExecuteCustomStrategy_AlreadyRunning() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(true);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void testExecuteCustomStrategy_WithoutAlias() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));
    }

    @Test
    public void testExecuteCustomStrategy_InvalidType() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("INVALID_TYPE")
                .securities("AAPL")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void testExecuteCustomStrategy_WithSecuritiesFile() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securitiesFile("portfolio")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);
        
        Map<String, List<String>> securities = new HashMap<>();
        securities.put("portfolio", Arrays.asList("AAPL", "MSFT"));
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(securities);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    public void testExecuteCustomStrategy_WithComplexFilter() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securities("AAPL")
                .filter(Map.of(
                        "targetDTE", 45,
                        "conditions", List.of("MAX_LOSS <= 500.0"),
                        "shortLeg", Map.of("conditions", List.of("DELTA >= 0.15"))))
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }
    
    @Test
    public void testExecuteCustomStrategy_WithAlias() throws Exception {
        CustomExecuteRequest request = CustomExecuteRequest.builder()
                .strategyType("LONG_CALL_LEAP")
                .securities("AAPL")
                .filter(Map.of("sortPriority", "delta,premium"))
                .build();
        
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    public void testExecuteCustomBatch_AlreadyRunning() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testExecuteCustomBatch_EmptyPayload_NoRecents() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(executionService.getRecentCustomExecutions(100)).thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No custom strategies found to execute"));
    }

    @Test
    public void testExecuteCustomBatch_EmptyPayload_WithRecents() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        com.hemasundar.dto.StrategyResult mockResult = new com.hemasundar.dto.StrategyResult();
        mockResult.setStrategyId("123");
        mockResult.setStrategyName("Bullish Put Spread");
        mockResult.setFilterConfig("{\"strategyType\":\"PUT_CREDIT_SPREAD\",\"securities\":\"AAPL\"}");
        when(executionService.getRecentCustomExecutions(100)).thenReturn(List.of(mockResult));

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));
    }

    @Test
    public void testExecuteCustomBatch_Success() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securities("AAPL")
                .customResultId(42L)
                .build();

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"))
                .andExpect(jsonPath("$.message").value("Custom batch execution started for 1 strategies"));
    }

    @Test
    public void testExecuteCustomBatch_InvalidRequest() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .build();

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));
    }

    @Test
    public void testExecuteCustomBatch_SecuritiesError() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenThrow(new IllegalStateException("File missing"));
        CustomExecuteRequest req = CustomExecuteRequest.builder()
                .strategyType("PUT_CREDIT_SPREAD")
                .securitiesFile("portfolio")
                .build();

        mockMvc.perform(post("/api/execute/custom/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Failed to load securities: File missing"));
    }

    @Test
    public void testCancelExecution_NotRunning() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        mockMvc.perform(post("/api/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No execution is currently running"));
    }

    @Test
    public void testCancelExecution_Success() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelled").value(true));
    }

    @Test
    public void testGetStatus() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(true);
        when(executionService.getExecutionStartTimeMs()).thenReturn(1000L);
        when(executionService.getCurrentExecutionTask()).thenReturn("Scanning AAPL");
        when(executionService.getAlerts()).thenReturn(List.of(
                ExecutionAlert.builder()
                        .severity(ExecutionAlert.Severity.ERROR)
                        .source("Auth")
                        .message("Auth failed")
                        .timestamp(123456789L)
                        .build()
        ));

        mockMvc.perform(get("/api/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.currentTask").value("Scanning AAPL"))
                .andExpect(jsonPath("$.startTimeMs").value(1000))
                .andExpect(jsonPath("$.alerts[0].message").value("Auth failed"))
                .andExpect(jsonPath("$.alerts[0].severity").value("ERROR"));
    }

    @Test
    public void testClearErrors_Success() throws Exception {
        mockMvc.perform(post("/api/clear-errors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared").value(true));
        verify(executionService, org.mockito.Mockito.times(1)).clearAlerts();
    }

    @Test
    public void testGetAuthConfig() throws Exception {
        when(supabaseConfig.getUrl()).thenReturn("https://xyz.supabase.co");
        when(supabaseConfig.getAnonKey()).thenReturn("anon-key");

        mockMvc.perform(get("/api/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supabaseUrl").value("https://xyz.supabase.co"));
    }

    @Test
    public void testGetCustomResults() throws Exception {
        when(executionService.getRecentCustomExecutions(10)).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/custom?limit=10"))
                .andExpect(status().isOk());
    }

    @Test
    public void testGetConfig() throws Exception {
        mockMvc.perform(get("/api/config"))
                .andExpect(status().isOk());
    }

    @Test
    public void testGetSecuritiesMaps() throws Exception {
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL")));
        mockMvc.perform(get("/api/securities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portfolio[0]").value("AAPL"));
    }

    @Test
    public void testGetMarketStatus_Success() throws Exception {
        MarketHoursResponse mockResponse = new MarketHoursResponse();
        // Setup mock response structure
        MarketHoursResponse.MarketData equityData = new MarketHoursResponse.MarketData();
        equityData.setIsOpen(true);
        mockResponse.setEquity(Map.of("EQ", equityData));
        
        when(thinkOrSwimAPIs.getMarketHours()).thenReturn(mockResponse);

        mockMvc.perform(get("/api/market-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equityStatus").value("OPEN"));
    }

    @Test
    public void testGetMarketStatus_Error() throws Exception {
        when(thinkOrSwimAPIs.getMarketHours()).thenThrow(new RuntimeException("API Down"));

        mockMvc.perform(get("/api/market-status"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.equityStatus").value("CLOSED"))
                .andExpect(jsonPath("$.error").value("API Down"));
    }

    @Test
    public void testGetRecentCustomScreenerResults_Success() throws Exception {
        when(supabaseService.getRecentCustomScreenerExecutions(10)).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/results/custom/screeners?limit=10"))
                .andExpect(status().isOk());
    }

    @Test
    public void testGetRecentCustomScreenerResults_Error() throws Exception {
        when(supabaseService.getRecentCustomScreenerExecutions(10)).thenThrow(new IOException("DB error"));
        mockMvc.perform(get("/api/results/custom/screeners?limit=10"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testExecuteCustomScreener_AlreadyRunning() throws Exception {
        CustomScreenerRequest request = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(true);

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testExecuteCustomScreener_InvalidType() throws Exception {
        CustomScreenerRequest request = CustomScreenerRequest.builder()
                .screenerType("INVALID_TYPE")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid screener type: INVALID_TYPE"));
    }

    @Test
    public void testExecuteCustomScreener_NoSecurities() throws Exception {
        CustomScreenerRequest request = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));
    }

    @Test
    public void testExecuteCustomScreener_Success() throws Exception {
        java.util.Map<String, Object> techFilters = new java.util.HashMap<>();
        techFilters.put("RSI", java.util.Map.of("condition", "OVERSOLD"));
        techFilters.put("BOLLINGER_BAND", java.util.Map.of("condition", "LOWER_BAND"));
        techFilters.put("VOLUME", java.util.Map.of("conditions", java.util.List.of(">= 100000")));
        techFilters.put("SIMPLE_MOVING_AVERAGE", java.util.Map.of("conditions", java.util.List.of(
                "PRICE_BELOW_SMA20",
                "PRICE_BELOW_SMA50",
                "PRICE_BELOW_SMA100",
                "PRICE_BELOW_SMA200"
        )));
        techFilters.put("PRICE_DROP", java.util.Map.of("conditions", java.util.List.of(">= 5.0"), "config", java.util.Map.of("lookbackDays", 0)));

        CustomScreenerRequest request = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securities("AAPL,MSFT")
                .alias("My scan")
                .technicalFilters(techFilters)
                .build();

        when(executionService.isExecutionRunning()).thenReturn(false);

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));
    }

    @Test
    public void testExecuteCustomScreener_WithSecuritiesFile() throws Exception {
        CustomScreenerRequest request = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securitiesFile("portfolio")
                .build();

        when(executionService.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL")));

        mockMvc.perform(post("/api/execute/custom-screener")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    public void testExecuteCustomScreenerBatch_AlreadyRunning() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(true);
        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testExecuteCustomScreenerBatch_EmptyPayload_NoRecents() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(supabaseService.getRecentCustomScreenerExecutions(100)).thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No custom screeners found to execute"));
    }

    @Test
    public void testExecuteCustomScreenerBatch_EmptyPayload_WithRecents() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        com.hemasundar.dto.ScreenerExecutionResult mockResult = com.hemasundar.dto.ScreenerExecutionResult.builder()
                .screenerId("123")
                .screenerName("RSI Oversold")
                .requestParams(Map.of("screenerType", "RSI_OVERSOLD", "securities", "AAPL"))
                .build();
        when(supabaseService.getRecentCustomScreenerExecutions(100)).thenReturn(List.of(mockResult));

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"));
    }

    @Test
    public void testExecuteCustomScreenerBatch_Success() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        CustomScreenerRequest req = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securities("AAPL")
                .customResultId(42L)
                .build();

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"))
                .andExpect(jsonPath("$.message").value("Custom screener batch execution started for 1 screeners"));
    }

    @Test
    public void testExecuteCustomScreenerBatch_InvalidRequest() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        CustomScreenerRequest req = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .build();

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Provide a securities file, inline tickers, or both"));
    }

    @Test
    public void testExecuteCustomScreenerBatch_SecuritiesError() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenThrow(new IllegalStateException("File missing"));
        CustomScreenerRequest req = CustomScreenerRequest.builder()
                .screenerType("RSI_OVERSOLD")
                .securitiesFile("portfolio")
                .build();

        mockMvc.perform(post("/api/execute/custom-screener/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(List.of(req))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Failed to load securities: File missing"));
    }

    @Test
    public void testDeleteCustomResult_Success() throws Exception {
        mockMvc.perform(delete("/api/results/custom/123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        verify(executionService).deleteCustomExecution("123");
    }

    @Test
    public void testDeleteCustomResult_Error() throws Exception {
        doThrow(new IOException("DB error")).when(executionService).deleteCustomExecution("123");
        mockMvc.perform(delete("/api/results/custom/123"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testDeleteCustomScreenerResult_Success() throws Exception {
        mockMvc.perform(delete("/api/results/custom/screeners/123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        verify(supabaseService).deleteCustomScreenerExecution("123");
    }

    @Test
    public void testDeleteCustomScreenerResult_Error() throws Exception {
        doThrow(new IOException("DB error")).when(supabaseService).deleteCustomScreenerExecution("123");
        mockMvc.perform(delete("/api/results/custom/screeners/123"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    public void testGetFilterLogs() throws Exception {
        when(executionService.getFilterLogs()).thenReturn(Collections.emptyList());
        mockMvc.perform(get("/api/filter-logs"))
                .andExpect(status().isOk());
    }

    @Test
    public void testClearFilterLogs() throws Exception {
        mockMvc.perform(post("/api/filter-logs/clear"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared").value(true));
        verify(executionService).clearFilterLogs();
    }

    @Test
    public void testGetIVRank_ServiceUnavailable() throws Exception {
        mockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Supabase is not configured"));
    }

    @Test
    public void testGetIVRank_Success() throws Exception {
        IVDataRepository mockRepo = mock(IVDataRepository.class);
        when(mockRepo.getIVRank("AAPL")).thenReturn(62.3);
        when(mockRepo.getIVStats("AAPL")).thenReturn(Map.of("minIV", 18.4, "maxIV", 45.6, "currentIV", 34.1));

        when(mockRepo.getMinIVRecords()).thenReturn(20);
        StrategyExecutionController customController = new StrategyExecutionController(executionService, screenerExecutionService, securitiesResolver, thinkOrSwimAPIs, executionRequestMapper, authErrorUtils, earningsCacheManager, taskExecutor, java.util.Optional.of(mockRepo));
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        customMockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("AAPL"))
                .andExpect(jsonPath("$.ivRank").value(62.3))
                .andExpect(jsonPath("$.minIV").value(18.4))
                .andExpect(jsonPath("$.maxIV").value(45.6))
                .andExpect(jsonPath("$.currentIV").value(34.1));
    }

    @Test
    public void testGetIVRank_NoData() throws Exception {
        IVDataRepository mockRepo = mock(IVDataRepository.class);
        when(mockRepo.getIVRank("AAPL")).thenReturn(null);

        when(mockRepo.getMinIVRecords()).thenReturn(20);
        StrategyExecutionController customController = new StrategyExecutionController(executionService, screenerExecutionService, securitiesResolver, thinkOrSwimAPIs, executionRequestMapper, authErrorUtils, earningsCacheManager, taskExecutor, java.util.Optional.of(mockRepo));
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        customMockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isNoContent());
    }

    @Test
    public void testGetIVRank_Error() throws Exception {
        IVDataRepository mockRepo = mock(IVDataRepository.class);
        when(mockRepo.getIVRank("AAPL")).thenThrow(new IOException("Connection reset"));

        when(mockRepo.getMinIVRecords()).thenReturn(20);
        StrategyExecutionController customController = new StrategyExecutionController(executionService, screenerExecutionService, securitiesResolver, thinkOrSwimAPIs, executionRequestMapper, authErrorUtils, earningsCacheManager, taskExecutor, java.util.Optional.of(mockRepo));
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        customMockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Connection reset"));
    }

    @Test
    public void testGetQuotes_Success() throws Exception {
        com.hemasundar.pojos.QuotesResponse.Quote quote = new com.hemasundar.pojos.QuotesResponse.Quote();
        quote.setLastPrice(150.0);
        quote.setNetChange(2.5);
        quote.setNetPercentChange(1.69);

        com.hemasundar.pojos.QuotesResponse.QuoteData data = new com.hemasundar.pojos.QuotesResponse.QuoteData();
        data.setQuote(quote);

        when(thinkOrSwimAPIs.getQuotes(List.of("AAPL"), "quote", null))
                .thenReturn(Map.of("AAPL", data));

        mockMvc.perform(get("/api/quotes?symbols=AAPL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].symbol").value("AAPL"))
                .andExpect(jsonPath("$[0].lastPrice").value(150.0));
    }

    @Test
    public void testGetQuotes_BlankSymbols() throws Exception {
        mockMvc.perform(get("/api/quotes?symbols="))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("symbols parameter is required"));
    }

    @Test
    public void testGetEarningsCalendar() throws Exception {
        mockMvc.perform(get("/api/earnings-calendar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events").exists())
                .andExpect(jsonPath("$.refreshing").exists());
    }

    @Test
    public void testGetEarningsCalendar_DeduplicatesGoogAndGoogl() throws Exception {
        java.time.LocalDate testDate = java.time.LocalDate.now().plusYears(10);
        com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar earning1 =
                new com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar();
        earning1.setDate(testDate);
        earning1.setSymbol("GOOGL");
        earning1.setHour("amc");

        com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar earning2 =
                new com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar();
        earning2.setDate(testDate);
        earning2.setSymbol("GOOG");
        earning2.setHour("amc");

        earningsCacheManager.updateCache("GOOG", java.util.List.of(earning1));
        earningsCacheManager.updateCache("GOOGL", java.util.List.of(earning2));

        mockMvc.perform(get("/api/earnings-calendar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events['" + testDate.toString() + "']").isArray())
                .andExpect(jsonPath("$.events['" + testDate.toString() + "'].length()").value(1))
                .andExpect(jsonPath("$.events['" + testDate.toString() + "'][0].symbol").value("GOOG"));
    }

    @Test
    public void testRefreshEarningsCalendar_Success() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of(
                "portfolio", List.of("AAPL", "MSFT"),
                "top100", List.of("MSFT", "NVDA")));

        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("started"))
                .andExpect(jsonPath("$.refreshing").value(true))
                .andExpect(jsonPath("$.totalSymbols").value(3));
    }

    @Test
    public void testRefreshEarningsCalendar_AlreadyRunning() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(true);

        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testRefreshEarningsCalendar_EmptySecurities() throws Exception {
        when(executionService.isExecutionRunning()).thenReturn(false);
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Collections.emptyMap());

        mockMvc.perform(post("/api/earnings-calendar/refresh"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No securities found in predefined YAML files"));
    }

    @Test
    public void testExecute_ConfigValidationFailure() throws Exception {
        when(configValidator.validateConfig()).thenReturn(List.of("Missing required property: supabase.iv-min-records"));

        mockMvc.perform(post("/api/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteRequest(List.of(0), null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Missing required property: supabase.iv-min-records"));
    }

    @Test
    public void testExecuteCustom_ConfigValidationFailure() throws Exception {
        when(configValidator.validateConfig()).thenReturn(List.of("Missing required property: earnings.cache-validity-days"));

        mockMvc.perform(post("/api/execute/custom")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(CustomExecuteRequest.builder()
                        .strategyType("PUT_CREDIT_SPREAD")
                        .securities("AAPL")
                        .build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Missing required property: earnings.cache-validity-days"));
    }

    @Test
    public void testExecuteValidation_RejectsNegativeIndicesAndBlankTypes() throws Exception {
        mockMvc.perform(post("/api/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"strategyIndices\":[-1],\"screenerIndices\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Strategy index must be >= 0")));

        mockMvc.perform(post("/api/execute/custom")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"strategyType\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("strategyType is required")));

        mockMvc.perform(post("/api/execute/custom-screener")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"screenerType\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("screenerType is required")));
    }

    @Test
    public void testGetIVRank_MinRecordsMissing() throws Exception {
        when(configValidator.validateIVData()).thenReturn(java.util.Optional.of(com.hemasundar.dto.AlertMessages.CONFIG_MISSING_IV_RECORDS));

        mockMvc.perform(get("/api/iv-rank?symbol=AAPL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(com.hemasundar.dto.AlertMessages.CONFIG_MISSING_IV_RECORDS));
    }

    @Test
    public void testGetEarningsCalendar_ValidityDaysMissing() throws Exception {
        when(configValidator.validateEarningsCache()).thenReturn(java.util.Optional.of(com.hemasundar.dto.AlertMessages.CONFIG_MISSING_EARNINGS_VALIDITY));

        mockMvc.perform(get("/api/earnings-calendar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(com.hemasundar.dto.AlertMessages.CONFIG_MISSING_EARNINGS_VALIDITY));
    }

    @Test
    public void testExecuteStrategy_AtomicLockRaceRejected() throws Exception {
        ExecuteRequest request = ExecuteRequest.builder()
                .strategyIndices(List.of(0))
                .build();
        when(executionService.isExecutionRunning()).thenReturn(false);
        doReturn(false).when(executionService).tryStartGlobalExecution(nullable(String.class));

        mockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(request))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("An execution is already running"));
    }

    @Test
    public void testSubmitExecution_TaskRejectedReleasesLock() throws Exception {
        TaskExecutor rejectingExecutor = command -> {
            throw new java.util.concurrent.RejectedExecutionException("Shutting down");
        };
        StrategyExecutionController customController = new StrategyExecutionController(
                executionService, screenerExecutionService, securitiesResolver, thinkOrSwimAPIs,
                executionRequestMapper, authErrorUtils, earningsCacheManager, rejectingExecutor, java.util.Optional.empty());
        MockMvc customMockMvc = MockMvcBuilders.standaloneSetup(customController)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .addInterceptors(interceptor)
                .build();

        when(executionService.isExecutionRunning()).thenReturn(false);
        doReturn(true).when(executionService).tryStartGlobalExecution(nullable(String.class));

        customMockMvc.perform(post("/api/execute")
                .content(objectMapper.writeValueAsString(ExecuteRequest.builder().strategyIndices(List.of(0)).build()))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError());

        verify(executionService).finishGlobalExecution();
    }
}
