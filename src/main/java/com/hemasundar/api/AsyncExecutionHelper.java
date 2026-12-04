package com.hemasundar.api;

import com.hemasundar.services.StrategyExecutionService;
import lombok.experimental.UtilityClass;
import org.springframework.core.task.TaskExecutor;

/**
 * Shared atomic lock acquisition and background task dispatch helper for execution controllers.
 */
@UtilityClass
class AsyncExecutionHelper {

    static void submitExecution(
            TaskExecutor taskExecutor,
            StrategyExecutionService executionService,
            String initialTask,
            Runnable task) {
        if (!executionService.tryStartGlobalExecution(initialTask)) {
            throw new IllegalArgumentException("An execution is already running");
        }
        try {
            taskExecutor.execute(() -> {
                try {
                    task.run();
                } finally {
                    executionService.finishGlobalExecution();
                }
            });
        } catch (RuntimeException ex) {
            executionService.finishGlobalExecution();
            throw ex;
        }
    }
}
