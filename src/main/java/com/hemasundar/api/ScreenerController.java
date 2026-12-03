package com.hemasundar.api;

import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.CustomScreenerRequest;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.services.SupabaseService;
import com.hemasundar.technical.ScreenerConfig;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/**
 * REST controller for technical screeners and screener results.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ScreenerController {

    private final ScreenerExecutionService screenerExecutionService;
    private final StrategyExecutionService executionService;
    private final SupabaseService supabaseService;
    private final ExecutionRequestMapper executionRequestMapper;

    /**
     * Returns all enabled technical screeners with index, name, and type.
     *
     * @return list of enabled screener metadata maps
     * @throws IOException if reading screener configurations fails
     */
    @GetMapping("/screeners")
    public ResponseEntity<List<Map<String, Object>>> getEnabledScreeners() throws IOException {
        List<ScreenerConfig> screeners = screenerExecutionService.getEnabledScreeners();
        List<Map<String, Object>> response = IntStream.range(0, screeners.size())
                .mapToObj(i -> {
                    ScreenerConfig config = screeners.get(i);
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("index", i);
                    map.put("name", config.getName());
                    map.put("type", config.getScreenerType().name());
                    map.put("descriptionFile", config.getDescriptionFile());
                    return map;
                })
                .toList();
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(response);
    }

    /**
     * Returns all latest screener results from the database.
     *
     * @return list of {@link ScreenerExecutionResult} entries
     * @throws IOException if retrieving results fails
     */
    @GetMapping("/results/screeners")
    public ResponseEntity<List<ScreenerExecutionResult>> getScreenerResults() throws IOException {
        try {
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .body(screenerExecutionService.getLatestScreenerResults());
        } catch (Exception e) {
            executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                    "Failed to load screener results: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Returns the most recent manual custom technical screener execution results.
     *
     * @param limit maximum number of recent results to return
     * @return list of recent custom {@link ScreenerExecutionResult} entries
     * @throws IOException if retrieving custom results fails
     */
    @GetMapping("/results/custom/screeners")
    public ResponseEntity<List<ScreenerExecutionResult>> getRecentCustomScreenerResults(
            @RequestParam(defaultValue = "10") int limit) throws IOException {
        try {
            List<ScreenerExecutionResult> results = supabaseService.getRecentCustomScreenerExecutions(limit);
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .body(results);
        } catch (Exception e) {
            executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                    "Failed to load custom screener results: " + e.getMessage());
            throw e;
        }
    }

    /**
     * Executes a single custom technical screener with user-provided parameters.
     *
     * @param request custom screener configuration payload
     * @return execution status response
     * @throws IOException if securities mapping files cannot be read
     */
    @PostMapping("/execute/custom-screener")
    public ResponseEntity<Map<String, String>> executeCustomScreener(
            @Valid @RequestBody CustomScreenerRequest request) throws IOException {
        ensureNotRunning();

        ScreenerConfig screenerConfig = executionRequestMapper.buildScreenerConfig(request);
        log.info("REST: Custom screener {} on {} securities",
                screenerConfig.getScreenerType().getDisplayName(), screenerConfig.getSecurities().size());

        Map<String, Object> requestParams = executionRequestMapper.buildScreenerRequestParams(request);
        Long customResultId = request.getCustomResultId();

        CompletableFuture.runAsync(() -> {
            executionService.startGlobalExecution("Custom Screener: " + screenerConfig.getName());
            try {
                screenerExecutionService.executeCustomScreener(screenerConfig, requestParams, customResultId);
            } catch (Exception e) {
                log.error("Custom screener execution failed", e);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            } finally {
                executionService.finishGlobalExecution();
            }
        });

        return ResponseEntity.ok(Map.of(
                "status", "started",
                "message", "Custom screener started: " + screenerConfig.getScreenerType().getDisplayName()
                        + " on " + screenerConfig.getSecurities().size() + " securities"));
    }

    /**
     * Executes a batch of custom screeners sequentially in background.
     *
     * @param requests optional list of custom screener payloads; falls back to stored recent runs when empty
     * @return batch execution status response
     * @throws IOException if loading saved runs or securities files fails
     */
    @PostMapping("/execute/custom-screener/batch")
    public ResponseEntity<Map<String, String>> executeCustomScreenerBatch(
            @RequestBody(required = false) List<@Valid CustomScreenerRequest> requests) throws IOException {
        ensureNotRunning();

        List<CustomScreenerRequest> executionRequests = CollectionUtils.isNotEmpty(requests)
                ? requests
                : executionRequestMapper.loadStoredScreenerBatchRequests(
                        supabaseService.getRecentCustomScreenerExecutions(100));

        if (CollectionUtils.isEmpty(executionRequests)) {
            throw new IllegalArgumentException("No valid custom screeners found to execute");
        }

        List<ScreenerConfig> configs = new ArrayList<>();
        List<Map<String, Object>> requestParamsList = new ArrayList<>();
        List<Long> customResultIds = new ArrayList<>();

        for (CustomScreenerRequest req : executionRequests) {
            configs.add(executionRequestMapper.buildScreenerConfig(req));
            requestParamsList.add(executionRequestMapper.buildScreenerRequestParams(req));
            customResultIds.add(req.getCustomResultId());
        }

        log.info("REST: Batch custom screener execution started for {} screeners", configs.size());

        CompletableFuture.runAsync(() -> {
            executionService.startGlobalExecution("Custom Screener Batch (1 of " + configs.size() + ")");
            try {
                screenerExecutionService.executeCustomScreeners(configs, requestParamsList, customResultIds);
            } catch (Exception e) {
                log.error("Custom screener batch execution failed", e);
                executionService.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            } finally {
                executionService.finishGlobalExecution();
            }
        });

        return ResponseEntity.ok(Map.of(
                "status", "started",
                "message", "Custom screener batch execution started for " + configs.size() + " screeners"));
    }

    /**
     * Deletes a specific custom screener execution result by its Supabase ID.
     *
     * @param id database primary key
     * @return deletion confirmation response
     * @throws IOException if the deletion request fails
     */
    @DeleteMapping("/results/custom/screeners/{id}")
    public ResponseEntity<Map<String, Object>> deleteCustomScreenerResult(@PathVariable String id) throws IOException {
        supabaseService.deleteCustomScreenerExecution(id);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    private void ensureNotRunning() {
        if (executionService.isExecutionRunning()) {
            throw new IllegalArgumentException("An execution is already running");
        }
    }
}
