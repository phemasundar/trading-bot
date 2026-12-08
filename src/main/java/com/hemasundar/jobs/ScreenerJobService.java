package com.hemasundar.jobs;

import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.technical.ScreenerConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Scheduled job service that executes all enabled options strategies and technical
 * screeners in batch mode, failing loudly if any ERROR-level alerts were emitted.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScreenerJobService {

    private final StrategyExecutionService strategyExecutionService;

    private final ScreenerExecutionService screenerExecutionService;

    private final ExecutionStateTracker executionStateTracker;

    /**
     * Runs all enabled options strategies followed by all enabled technical screeners,
     * throwing an {@link IllegalStateException} if any error alerts occurred during execution.
     *
     * @throws IOException if loading strategy or screener configurations fails
     */
    public void runScheduledScreeners() throws IOException {
        log.info("Starting scheduled Options Strategies and Technical Screeners execution...");
        // 1. Run Options Strategies
        List<OptionsConfig> enabledStrategies = strategyExecutionService.getEnabledStrategies();
        if (!enabledStrategies.isEmpty()) {
            Set<Integer> strategyIndices = IntStream.range(0, enabledStrategies.size()).boxed()
                    .collect(Collectors.toSet());
            strategyExecutionService.executeStrategies(strategyIndices);
            log.info("Successfully executed {} Options Strategies", enabledStrategies.size());
        } else {
            log.info("No Options Strategies enabled.");
        }

        // 2. Run Technical Screeners
        List<ScreenerConfig> enabledScreeners = screenerExecutionService.getEnabledScreeners();
        if (!enabledScreeners.isEmpty()) {
            Set<Integer> screenerIndices = IntStream.range(0, enabledScreeners.size()).boxed()
                    .collect(Collectors.toSet());
            screenerExecutionService.executeScreeners(screenerIndices, enabledScreeners);
            log.info("Successfully executed {} Technical Screeners", enabledScreeners.size());
        } else {
            log.info("No Technical Screeners enabled.");
        }

        // 3. Check for any ERROR severity alerts recorded during execution
        List<ExecutionAlert> errorAlerts = executionStateTracker.getAlerts().stream()
                .filter(a -> a.getSeverity() == ExecutionAlert.Severity.ERROR)
                .toList();
        if (!errorAlerts.isEmpty()) {
            String errorSummary = errorAlerts.stream()
                    .map(a -> String.format("[%s] %s", a.getSource(), a.getMessage()))
                    .collect(Collectors.joining("; "));
            log.error("Scheduled screener job completed with {} error alert(s): {}", errorAlerts.size(), errorSummary);
            throw new IllegalStateException(String.format("Scheduled job failed with %d error alert(s): %s",
                    errorAlerts.size(), errorSummary));
        }
    }
}
