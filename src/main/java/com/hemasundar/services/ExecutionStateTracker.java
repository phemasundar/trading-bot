package com.hemasundar.services;

import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe component managing global strategy/screener execution lifecycle state
 * and notifying registered state listeners whenever lifecycle status changes.
 */
@Component
public class ExecutionStateTracker {

    private final AtomicBoolean executionRunning = new AtomicBoolean(false);
    private final AtomicBoolean cancellationRequested = new AtomicBoolean(false);
    private final AtomicReference<String> currentExecutionTask = new AtomicReference<>("");
    private final AtomicBoolean authFailed = new AtomicBoolean(false);
    private volatile Runnable stateChangeListener;

    @Getter
    private volatile long executionStartTimeMs;

    /**
     * Registers a listener invoked whenever execution state or alerts change.
     *
     * @param listener callback notified on state transitions (or {@code null} to clear)
     */
    public void setStateChangeListener(Runnable listener) {
        this.stateChangeListener = listener;
    }

    /**
     * Notifies the registered listener of an execution state or alert update.
     */
    public void notifyStateChanged() {
        Runnable listener = stateChangeListener;
        if (listener != null) {
            listener.run();
        }
    }

    /** Returns {@code true} if a strategy, screener, or calendar refresh job is currently active. */
    public boolean isExecutionRunning() {
        return executionRunning.get();
    }

    /** Returns {@code true} if the user has requested cancellation of the active execution. */
    public boolean isCancellationRequested() {
        return cancellationRequested.get();
    }

    /** Flags the active execution for cooperative cancellation at the next checkpoint. */
    public void requestCancellation() {
        cancellationRequested.set(true);
        notifyStateChanged();
    }

    /** Returns {@code true} if an authentication failure aborted further API calls in this run. */
    public boolean isAuthFailed() {
        return authFailed.get();
    }

    /** Sets the authentication-failure short-circuit flag. */
    public void setAuthFailed(boolean failed) {
        authFailed.set(failed);
        notifyStateChanged();
    }

    /** Returns the human-readable description of the current execution step. */
    public String getCurrentExecutionTask() {
        return currentExecutionTask.get();
    }

    /** Updates the live task label displayed on the frontend progress banner. */
    public void setCurrentExecutionTask(String task) {
        currentExecutionTask.set(task != null ? task : "");
        notifyStateChanged();
    }

    /**
     * Atomically acquires the global execution lock and initializes execution metadata.
     *
     * @param initialTask initial task label displayed to clients
     * @return {@code true} if the lock was acquired, {@code false} if an execution is already running
     */
    public boolean tryStartGlobalExecution(String initialTask) {
        return tryStartGlobalExecution(initialTask, null);
    }

    /**
     * Atomically acquires the global execution lock, resets metadata, invokes an optional setup callback
     * before publishing state changes, and notifies listeners.
     *
     * @param initialTask initial task label displayed to clients
     * @param onAcquired  optional callback run synchronously after acquiring the lock
     * @return {@code true} if the lock was acquired, {@code false} if an execution is already running
     */
    public boolean tryStartGlobalExecution(String initialTask, Runnable onAcquired) {
        if (!executionRunning.compareAndSet(false, true)) {
            return false;
        }
        resetExecutionMetadata(initialTask);
        if (onAcquired != null) {
            onAcquired.run();
        }
        notifyStateChanged();
        return true;
    }

    /** Resets transient cancellation/auth flags and marks a new execution as started. */
    public void startGlobalExecution(String initialTask) {
        executionRunning.set(true);
        resetExecutionMetadata(initialTask);
        notifyStateChanged();
    }

    private void resetExecutionMetadata(String initialTask) {
        cancellationRequested.set(false);
        authFailed.set(false);
        executionStartTimeMs = System.currentTimeMillis();
        currentExecutionTask.set(initialTask != null ? initialTask : "");
    }

    /** Marks the active execution complete and resets cancellation and task status. */
    public void finishGlobalExecution() {
        executionRunning.set(false);
        cancellationRequested.set(false);
        currentExecutionTask.set("");
        notifyStateChanged();
    }
}
