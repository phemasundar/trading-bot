package com.hemasundar.api;

import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.ExecuteRequest;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.services.supabase.CustomExecutionRepository;
import com.hemasundar.services.supabase.StrategyResultRepository;
import com.hemasundar.technical.ScreenerConfig;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * REST controller for options strategy execution, custom execution history,
 * and execution lifecycle status/cancellation controls.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StrategyExecutionController {

    private static final String CACHE_CONTROL_NO_STORE = "no-cache, no-store, must-revalidate";

    private final StrategyExecutionService executionService;
    private final ScreenerExecutionService screenerExecutionService;
    private final ExecutionStateTracker stateTracker;
    private final FilterLogStore filterLogStore;
    private final StrategyResultRepository strategyResultRepository;
    private final CustomExecutionRepository customExecutionRepository;
    private final ExecutionRequestMapper executionRequestMapper;
    private final TaskExecutor applicationTaskExecutor;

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
     * @throws IOException if fetching from Supabase fails
     */
    @GetMapping("/results")
    public ResponseEntity<List<StrategyResult>> getLatestResults() throws IOException {
        try {
            List<StrategyResult> results = strategyResultRepository.getAllLatestStrategyResults();
            return ResponseEntity.ok()
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(results);
        } catch (Exception e) {
            stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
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
            List<StrategyResult> results = customExecutionRepository.getRecentCustomExecutions(limit);
            return ResponseEntity.ok()
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(results);
        } catch (Exception e) {
            stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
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
                    stateTracker.setCurrentExecutionTask("Initializing Screeners...");
                    screenerExecutionService.executeScreeners(screenerIndices, allScreeners);
                }
            } catch (Throwable e) {
                log.error("Strategy execution failed", e);
                stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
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
                stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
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
                        customExecutionRepository.getRecentCustomExecutions(100));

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
                stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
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
        return ResponseEntity.ok(stateTracker.buildStatusSnapshot());
    }

    /**
     * Clears all captured execution alerts.
     *
     * @return confirmation payload
     */
    @PostMapping("/clear-errors")
    public ResponseEntity<Map<String, Boolean>> clearErrors() {
        stateTracker.clearAlerts();
        return ResponseEntity.ok(Map.of("cleared", true));
    }

    /**
     * Requests cancellation of a currently running strategy or screener execution.
     *
     * @return confirmation payload
     */
    @PostMapping("/cancel")
    public ResponseEntity<Map<String, Boolean>> cancelExecution() {
        if (!stateTracker.isExecutionRunning()) {
            throw new IllegalArgumentException("No execution is currently running");
        }
        stateTracker.cancelExecution();
        return ResponseEntity.ok(Map.of("cancelled", true));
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
        customExecutionRepository.deleteCustomExecution(id);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    /** Returns the display label for an execution task: the strategy name, else the alias, else the fallback. */
    private String resolveTaskLabel(OptionsConfig config, String fallback) {
        if (config != null && config.getStrategy() != null) {
            return config.getName();
        }
        return config != null && StringUtils.isNotBlank(config.getAlias()) ? config.getAlias() : fallback;
    }

    /** Submits the task to the application executor with shared execution state and filter-log tracking. */
    private void submitExecution(String initialTask, Runnable task) {
        AsyncExecutionHelper.submitExecution(applicationTaskExecutor, stateTracker, filterLogStore, initialTask, task);
    }

    /**
     * Guards against concurrent runs.
     *
     * @throws IllegalArgumentException if an execution is already running
     */
    private void ensureNotRunning() {
        if (stateTracker.isExecutionRunning()) {
            throw new IllegalArgumentException("An execution is already running");
        }
    }
}
