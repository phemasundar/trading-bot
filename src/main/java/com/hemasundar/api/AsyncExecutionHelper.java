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

    /**
     * Acquires the global execution lock (optionally clearing filter logs), dispatches {@code task}
     * on {@code taskExecutor}, and guarantees lock release on completion or submission failure.
     *
     * @param taskExecutor   executor used to run the background task
     * @param stateTracker   global execution state tracker holding the lock
     * @param filterLogStore optional filter log store cleared when the lock is acquired
     * @param initialTask    human-readable label for the started task
     * @param task           work to execute asynchronously
     * @throws IllegalArgumentException if another execution is already running
     */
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
