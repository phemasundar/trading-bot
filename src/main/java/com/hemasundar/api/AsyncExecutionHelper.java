package com.hemasundar.api;

import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import lombok.experimental.UtilityClass;
import org.springframework.core.task.TaskExecutor;

/**
 * Shared atomic lock acquisition and background task dispatch helper for execution controllers.
 */
@UtilityClass
class AsyncExecutionHelper {

    static void submitExecution(
            TaskExecutor taskExecutor,
            ExecutionStateTracker stateTracker,
            FilterLogStore filterLogStore,
            String initialTask,
            Runnable task) {
        Runnable clearLogs = filterLogStore != null ? filterLogStore::clear : null;
        if (!stateTracker.tryStartGlobalExecution(initialTask, clearLogs)) {
            throw new IllegalArgumentException("An execution is already running");
        }
        try {
            taskExecutor.execute(() -> {
                try {
                    task.run();
                } finally {
                    stateTracker.finishGlobalExecution();
                }
            });
        } catch (RuntimeException ex) {
            stateTracker.finishGlobalExecution();
            throw ex;
        }
    }
}
