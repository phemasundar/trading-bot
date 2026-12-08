package com.hemasundar.jobs;

import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.ScreenerExecutionService;
import com.hemasundar.services.StrategyExecutionService;
import com.hemasundar.technical.ScreenerConfig;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class ScreenerJobServiceTest {

    @Mock
    private StrategyExecutionService strategyExecutionService;

    @Mock
    private ScreenerExecutionService screenerExecutionService;

    @Mock
    private ExecutionStateTracker executionStateTracker;

    private ScreenerJobService screenerJobService;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        screenerJobService = new ScreenerJobService(strategyExecutionService, screenerExecutionService, executionStateTracker);
    }

    @Test
    public void testRunScheduledScreeners_Success() throws Exception {
        // Mock strategies
        OptionsConfig strategy = OptionsConfig.builder().build();
        when(strategyExecutionService.getEnabledStrategies()).thenReturn(List.of(strategy));

        // Mock screeners
        ScreenerConfig screener = ScreenerConfig.builder().build();
        when(screenerExecutionService.getEnabledScreeners()).thenReturn(List.of(screener));

        screenerJobService.runScheduledScreeners();

        verify(strategyExecutionService).executeStrategies(anySet());
        verify(screenerExecutionService).executeScreeners(anySet(), anyList());
    }

    @Test
    public void testRunScheduledScreeners_NoneEnabled() throws Exception {
        when(strategyExecutionService.getEnabledStrategies()).thenReturn(Collections.emptyList());
        when(screenerExecutionService.getEnabledScreeners()).thenReturn(Collections.emptyList());

        screenerJobService.runScheduledScreeners();

        verify(strategyExecutionService, never()).executeStrategies(anySet());
        verify(screenerExecutionService, never()).executeScreeners(anySet(), anyList());
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testRunScheduledScreeners_ExceptionHandling() throws Exception {
        when(strategyExecutionService.getEnabledStrategies()).thenThrow(new RuntimeException("Test exception"));

        // Should throw exception out
        screenerJobService.runScheduledScreeners();
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void testRunScheduledScreeners_ThrowsWhenErrorAlertPresent() throws Exception {
        OptionsConfig strategy = OptionsConfig.builder().build();
        when(strategyExecutionService.getEnabledStrategies()).thenReturn(List.of(strategy));
        when(screenerExecutionService.getEnabledScreeners()).thenReturn(Collections.emptyList());

        ExecutionAlert errorAlert = ExecutionAlert.builder()
                .severity(ExecutionAlert.Severity.ERROR)
                .source("Supabase")
                .message("Save historical trades failed")
                .build();
        when(executionStateTracker.getAlerts()).thenReturn(List.of(errorAlert));

        screenerJobService.runScheduledScreeners();
    }
}
