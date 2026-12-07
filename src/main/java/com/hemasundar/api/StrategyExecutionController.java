package com.hemasundar.api;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.ExecuteRequest;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.utils.AuthErrorUtils;
import com.hemasundar.services.supabase.EarningsRepository;
import com.hemasundar.utils.SecuritiesResolver;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * REST controller for options strategy execution, custom execution history,
 * market status, live quotes, IV Rank queries, and earnings calendar refreshes.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StrategyExecutionController {

    private static final String CACHE_CONTROL_NO_STORE = "no-cache, no-store, must-revalidate";

    private final StrategyExecutionService executionService;
    private final ScreenerExecutionService screenerExecutionService;
    private final SecuritiesResolver securitiesResolver;
    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final ExecutionRequestMapper executionRequestMapper;
    private final AuthErrorUtils authErrorUtils;
    private final EarningsRepository earningsRepository;
    private final TaskExecutor applicationTaskExecutor;
    private final Optional<IVDataRepository> ivDataRepository;

    /**
     * Returns all enabled options strategies with index, name, type, and metadata.
     *
     * @return list of strategy metadata maps or HTTP 503 if dynamic Wikipedia fetching fails
     * @throws IOException if loading strategy configurations fails
     */
    @GetMapping("/strategies")
    public ResponseEntity<?> getEnabledStrategies() throws IOException {
        try {
            List<OptionsConfig> strategies = executionService.getEnabledStrategies();
            List<Map<String, Object>> response = IntStream.range(0, strategies.size())
                    .mapToObj(i -> {
                        OptionsConfig config = strategies.get(i);
                        Map<String, Object> map = new LinkedHashMap<>();
                        map.put("index", i);
                        map.put("name", config.getName());
                        map.put("type", config.getStrategy().getStrategyType().name());
                        map.put("displayType", config.getStrategy().getStrategyType().getDisplayName());
                        map.put("descriptionFile", config.getDescriptionFile());
                        String securitiesFile = config.getFilter() != null ? config.getFilter().getSecuritiesFile() : null;
                        map.put("securitiesFile", securitiesFile);
                        map.put("termType", config.getTermType());
                        map.put("greeks", config.getGreeks());
                        return map;
                    })
                    .collect(Collectors.toList());
            return ResponseEntity.ok()
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(response);
        } catch (IllegalStateException e) {
            log.error("Dynamic securities fetch failed (Wikipedia): {}", e.getMessage());
            return ResponseEntity.status(503)
                    .body(Map.of(
                            "error", "Failed to load dynamic securities from Wikipedia.",
                            "details", e.getMessage(),
                            "hint", "Wikipedia may be unreachable or the page structure has changed. Check the application logs for details."));
        } catch (IOException e) {
            throw new IOException("Failed to load strategies: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new RuntimeException("Failed to load strategies: " + e.getMessage(), e);
        }
    }

    /**
     * Returns all latest strategy results persisted in Supabase.
     *
     * @return list of latest {@link StrategyResult} entries
     */
    @GetMapping("/results")
    public ResponseEntity<List<StrategyResult>> getLatestResults() {
        try {
            List<StrategyResult> results = executionService.getAllLatestStrategyResults();
            return ResponseEntity.ok()
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(results);
        } catch (Exception e) {
            executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                    "Failed to load results: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Returns recent custom execution results ordered by recency.
     *
     * @param limit maximum number of recent custom results to return
     * @return list of custom {@link StrategyResult} entries
     * @throws IOException if fetching from Supabase fails
     */
    @GetMapping("/results/custom")
    public ResponseEntity<List<StrategyResult>> getRecentCustomResults(
            @RequestParam(defaultValue = "10") int limit) throws IOException {
        try {
            List<StrategyResult> results = executionService.getRecentCustomExecutions(limit);
            return ResponseEntity.ok()
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(results);
        } catch (Exception e) {
            executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                    "Failed to load custom execution results: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Executes selected predefined options strategies and/or technical screeners asynchronously.
     *
     * @param request indices of strategies and screeners to execute
     * @return execution initiation status
     */
    @PostMapping("/execute")
    public ResponseEntity<Map<String, String>> executeStrategies(@Valid @RequestBody ExecuteRequest request) {
        ensureNotRunning();

        Set<Integer> indices = new HashSet<>(request.getStrategyIndices());
        Set<Integer> screenerIndices = request.getScreenerIndices() != null
                ? new HashSet<>(request.getScreenerIndices())
                : null;
        log.info("REST: Execute strategies with indices: {}, screener indices: {}", indices, screenerIndices);

        submitExecution("Initializing execution...", () -> {
            try {
                if (CollectionUtils.isNotEmpty(indices)) {
                    executionService.executeStrategies(indices);
                }
                if (CollectionUtils.isNotEmpty(screenerIndices)) {
                    List<ScreenerConfig> allScreeners = screenerExecutionService.getEnabledScreeners();
                    executionService.setCurrentExecutionTask("Initializing Screeners...");
                    screenerExecutionService.executeScreeners(screenerIndices, allScreeners);
                }
            } catch (Throwable e) {
                log.error("Strategy execution failed", e);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            }
        });

        int total = indices.size() + (screenerIndices != null ? screenerIndices.size() : 0);
        return ResponseEntity.ok(Map.of(
                "status", "started",
                "message", "Execution started for " + total + " items"));
    }

    /**
     * Executes a single custom options strategy with user-provided filters and ticker universe.
     *
     * @param request custom strategy payload
     * @return execution initiation status
     * @throws IOException if static securities YAML files cannot be read
     */
    @PostMapping("/execute/custom")
    public ResponseEntity<Map<String, String>> executeCustomStrategy(
            @Valid @RequestBody CustomExecuteRequest request) throws IOException {
        ensureNotRunning();

        OptionsConfig config = executionRequestMapper.buildOptionsConfig(request);
        String displayName = config.getStrategy() != null && config.getStrategy().getStrategyType() != null
                ? config.getStrategy().getStrategyType().getDisplayName()
                : request.getStrategyType();
        log.info("REST: Custom execute {} on {} securities", displayName, config.getSecurities().size());

        Long customResultId = request.getCustomResultId();
        String taskLabel = resolveTaskLabel(config, displayName);
        submitExecution(taskLabel, () -> {
            try {
                executionService.executeCustomStrategy(config, customResultId);
            } catch (Throwable t) {
                log.error("Custom strategy execution failed", t);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, t.getMessage()));
            }
        });

        return ResponseEntity.ok(Map.of(
                "status", "started",
                "message", "Custom execution started: " + displayName + " on " + config.getSecurities().size() + " securities"));
    }

    /**
     * Executes a batch of custom options strategies sequentially in the background.
     *
     * @param requests optional custom execution payloads; loads stored custom runs when omitted
     * @return batch execution initiation status
     * @throws IOException if loading stored custom runs or securities files fails
     */
    @PostMapping("/execute/custom/batch")
    public ResponseEntity<Map<String, String>> executeCustomBatch(
            @RequestBody(required = false) List<@Valid CustomExecuteRequest> requests) throws IOException {
        ensureNotRunning();

        List<CustomExecuteRequest> executionRequests = CollectionUtils.isNotEmpty(requests)
                ? requests
                : executionRequestMapper.loadStoredCustomStrategyBatchRequests(
                        executionService.getRecentCustomExecutions(100));

        if (CollectionUtils.isEmpty(executionRequests)) {
            throw new IllegalArgumentException("No valid custom strategies found to execute");
        }

        List<OptionsConfig> configs = new ArrayList<>();
        List<Long> customResultIds = new ArrayList<>();
        for (CustomExecuteRequest req : executionRequests) {
            configs.add(executionRequestMapper.buildOptionsConfig(req));
            customResultIds.add(req.getCustomResultId());
        }

        log.info("REST: Batch custom execution started for {} strategies", configs.size());

        String firstLabel = resolveTaskLabel(configs.get(0), "Custom Strategy");
        String initialTask = configs.size() > 1
                ? String.format("Custom Strategy: %s (1 of %d)", firstLabel, configs.size())
                : firstLabel;
        submitExecution(initialTask, () -> {
            try {
                executionService.executeCustomStrategies(configs, customResultIds);
            } catch (Throwable t) {
                log.error("Custom strategy batch execution failed", t);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, t.getMessage()));
            }
        });

        return ResponseEntity.ok(Map.of(
                "status", "started",
                "message", "Custom batch execution started for " + configs.size() + " strategies"));
    }

    /**
     * Returns current background execution progress, elapsed time, and deduplicated alerts.
     *
     * @return execution status payload
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        boolean running = executionService.isExecutionRunning();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("running", running);
        if (running) {
            response.put("startTimeMs", executionService.getExecutionStartTimeMs());
            response.put("elapsedMs", System.currentTimeMillis() - executionService.getExecutionStartTimeMs());
            response.put("currentTask", executionService.getCurrentExecutionTask());
        }
        List<ExecutionAlert> alerts = executionService.getAlerts();
        if (CollectionUtils.isNotEmpty(alerts)) {
            response.put("alerts", alerts);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Clears all captured execution alerts.
     *
     * @return confirmation payload
     */
    @PostMapping("/clear-errors")
    public ResponseEntity<Map<String, Boolean>> clearErrors() {
        executionService.clearAlerts();
        return ResponseEntity.ok(Map.of("cleared", true));
    }

    /**
     * Requests cancellation of a currently running strategy or screener execution.
     *
     * @return confirmation payload
     */
    @PostMapping("/cancel")
    public ResponseEntity<Map<String, Boolean>> cancelExecution() {
        if (!executionService.isExecutionRunning()) {
            throw new IllegalArgumentException("No execution is currently running");
        }
        executionService.cancelExecution();
        return ResponseEntity.ok(Map.of("cancelled", true));
    }

    /**
     * Fetches live session status for U.S. Equity and Options markets.
     *
     * @return map containing {@code equityStatus} and {@code optionsStatus}
     */
    @GetMapping("/market-status")
    public ResponseEntity<Map<String, String>> getMarketStatus() {
        try {
            MarketHoursResponse hours = thinkOrSwimAPIs.getMarketHours();
            String equityStatus = hours.getEquity() != null && hours.getEquity().containsKey("EQ")
                    ? MarketHoursResponse.resolveMarketStatus(hours.getEquity().get("EQ"))
                    : "CLOSED";
            String optionsStatus = hours.getOption() != null && hours.getOption().containsKey("EQO")
                    ? MarketHoursResponse.resolveMarketStatus(hours.getOption().get("EQO"))
                    : "CLOSED";

            return ResponseEntity.ok(Map.of("equityStatus", equityStatus, "optionsStatus", optionsStatus));
        } catch (Exception e) {
            log.error("Failed to fetch market hours", e);
            if (authErrorUtils.isAuthError(e)) {
                executionService.addAlert(ExecutionAlert.Severity.ERROR, "Market Status", AlertMessages.AUTH_FAILED);
            } else {
                executionService.addAlert(ExecutionAlert.Severity.WARNING, "Market Status",
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            }
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", StringUtils.defaultString(e.getMessage()),
                            "equityStatus", "CLOSED",
                            "optionsStatus", "CLOSED"));
        }
    }

    /**
     * Deletes a custom strategy execution result by database primary key.
     *
     * @param id database primary key
     * @return deletion confirmation payload
     * @throws IOException if deleting from Supabase fails
     */
    @DeleteMapping("/results/custom/{id}")
    public ResponseEntity<Map<String, Object>> deleteCustomResult(@PathVariable String id) throws IOException {
        executionService.deleteCustomExecution(id);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    /**
     * Returns today's intraday price quote snapshot for a comma-separated list of ticker symbols.
     *
     * @param symbols comma-separated stock ticker symbols
     * @return list of per-symbol price/change quote maps
     */
    @GetMapping("/quotes")
    public ResponseEntity<List<Map<String, Object>>> getQuotes(@RequestParam String symbols) {
        if (StringUtils.isBlank(symbols)) {
            throw new IllegalArgumentException("symbols parameter is required");
        }
        List<String> symbolList = Arrays.stream(symbols.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();

        if (symbolList.isEmpty()) {
            throw new IllegalArgumentException("No valid symbols provided");
        }

        Map<String, QuotesResponse.QuoteData> quoteMap = thinkOrSwimAPIs.getQuotes(symbolList, "quote", null);
        List<Map<String, Object>> response = new ArrayList<>();
        for (String symbol : symbolList) {
            QuotesResponse.QuoteData data = quoteMap.get(symbol);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("symbol", symbol);
            if (data != null && data.getQuote() != null) {
                QuotesResponse.Quote q = data.getQuote();
                entry.put("lastPrice", q.getLastPrice());
                entry.put("netChange", q.getNetChange());
                entry.put("netPercentChange", q.getNetPercentChange());
            } else {
                entry.put("lastPrice", null);
                entry.put("netChange", null);
                entry.put("netPercentChange", null);
            }
            response.add(entry);
        }
        return ResponseEntity.ok()
                .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                .body(response);
    }

    /**
     * Returns current IV Rank, IV Percentile, and historical IV statistics for a symbol.
     *
     * @param symbol ticker symbol
     * @return IV metrics map or HTTP 204 when insufficient historical records exist
     * @throws IOException if querying Supabase fails
     */
    @GetMapping("/iv-rank")
    public ResponseEntity<?> getIVRank(@RequestParam String symbol) throws IOException {
        if (ivDataRepository.isEmpty()) {
            return ResponseEntity.status(503).body(Map.of("error", "Supabase is not configured"));
        }
        IVDataRepository repo = ivDataRepository.get();
        Double ivRank = repo.getIVRank(symbol);
        if (ivRank == null) {
            return ResponseEntity.noContent().build();
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("symbol", symbol);
        response.put("ivRank", Math.round(ivRank * 10.0) / 10.0);
        response.putAll(repo.getIVStats(symbol));
        return ResponseEntity.ok(response);
    }

    /**
     * Returns cached earnings calendar events grouped by date and cache timestamps.
     *
     * @return earnings calendar payload with {@code events}, {@code lastUpdated}, and job status
     */
    @GetMapping("/earnings-calendar")
    public ResponseEntity<Map<String, Object>> getEarningsCalendar() {
        EarningsCache cache = earningsRepository.getEarningsCache();
        Map<String, List<Map<String, Object>>> eventsByDate = new TreeMap<>();
        if (cache != null && MapUtils.isNotEmpty(cache.getCache())) {
            Map<String, Map<String, Map<String, Object>>> dateEventsMap = new TreeMap<>();
            cache.getCache().forEach((symbol, entry) -> {
                if (entry.getEarnings() == null) {
                    return;
                }
                for (EarningCalendar earning : entry.getEarnings()) {
                    if (earning.getDate() == null) {
                        continue;
                    }
                    String dateKey = earning.getDate().toString();
                    String sym = StringUtils.isNotBlank(symbol) ? symbol : earning.getSymbol();
                    if (StringUtils.isBlank(sym)) {
                        continue;
                    }
                    String normalizedSym = sym.trim().toUpperCase();
                    String canonicalSymbol = "GOOGL".equals(normalizedSym) ? "GOOG" : normalizedSym;

                    Map<String, Object> event = new LinkedHashMap<>();
                    event.put("symbol", canonicalSymbol);
                    event.put("date", dateKey);
                    event.put("quarter", earning.getQuarter());
                    event.put("year", earning.getYear());
                    event.put("hour", earning.getHour());
                    event.put("epsEstimate", earning.getEpsEstimate());
                    event.put("epsActual", earning.getEpsActual());
                    event.put("revenueEstimate", earning.getRevenueEstimate());
                    event.put("revenueActual", earning.getRevenueActual());
                    event.put("lastFetched", entry.getLastFetched());

                    Map<String, Map<String, Object>> dayMap = dateEventsMap.computeIfAbsent(dateKey, k -> new LinkedHashMap<>());
                    dayMap.merge(canonicalSymbol, event, (existing, replacement) ->
                            (existing.get("epsEstimate") != null || existing.get("revenueEstimate") != null)
                                    ? existing : replacement);
                }
            });

            dateEventsMap.forEach((dateKey, dayMap) -> {
                List<Map<String, Object>> dayEvents = new ArrayList<>(dayMap.values());
                dayEvents.sort(Comparator.comparing(e -> (String) e.get("symbol")));
                eventsByDate.put(dateKey, dayEvents);
            });
        }

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("events", eventsByDate);
        responseBody.put("lastUpdated", cache != null ? cache.getLastUpdated() : null);
        responseBody.put("refreshing", executionService.isExecutionRunning());
        responseBody.put("currentTask", executionService.getCurrentExecutionTask());
        return ResponseEntity.ok(responseBody);
    }

    /**
     * Triggers an asynchronous forced refresh of earnings data across all unique symbols
     * in predefined securities YAML files.
     *
     * @return refresh initiation response
     * @throws IOException if loading static securities maps fails
     */
    @PostMapping("/earnings-calendar/refresh")
    public ResponseEntity<Map<String, Object>> refreshEarningsCalendar() throws IOException {
        ensureNotRunning();

        List<String> symbols = securitiesResolver.loadSecuritiesMaps().values().stream()
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(StringUtils::isNotBlank)
                .map(s -> s.trim().toUpperCase())
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(symbols)) {
            throw new IllegalArgumentException("No securities found in predefined YAML files");
        }
        submitExecution("Refreshing Earnings...", () -> {
            try {
                executionService.pullEarningsForSymbols(symbols, true);
            } catch (Exception e) {
                log.error("Earnings refresh failed", e);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            }
        });
        return ResponseEntity.ok(Map.of(
                "status", "started",
                "refreshing", true,
                "totalSymbols", symbols.size(),
                "message", "Started refreshing earnings for " + symbols.size() + " stocks"));
    }

    private String resolveTaskLabel(OptionsConfig config, String fallback) {
        if (config != null && config.getStrategy() != null) {
            return config.getName();
        }
        return config != null && StringUtils.isNotBlank(config.getAlias()) ? config.getAlias() : fallback;
    }

    private void submitExecution(String initialTask, Runnable task) {
        AsyncExecutionHelper.submitExecution(applicationTaskExecutor, executionService, initialTask, task);
    }

    private void ensureNotRunning() {
        if (executionService.isExecutionRunning()) {
            throw new IllegalArgumentException("An execution is already running");
        }
    }
}
