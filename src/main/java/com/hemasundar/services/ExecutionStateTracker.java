package com.hemasundar.services;

import com.hemasundar.dto.ExecutionAlert;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Thread-safe component managing global strategy/screener execution lifecycle state,
 * deduplicated execution alerts, and state-change listener notifications.
 */
@Slf4j
@Component
public class ExecutionStateTracker {

    private final AtomicBoolean executionRunning = new AtomicBoolean(false);
    private final AtomicBoolean cancellationRequested = new AtomicBoolean(false);
    private final AtomicReference<String> currentExecutionTask = new AtomicReference<>("");
    private final AtomicBoolean authFailed = new AtomicBoolean(false);
    private final Map<String, AlertGroup> alertGroups = new LinkedHashMap<>();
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

    /** Requests cancellation if an execution is currently running and logs the transition. */
    public void cancelExecution() {
        if (executionRunning.get()) {
            requestCancellation();
            log.info("Cancellation requested for ongoing execution");
        }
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

    /** Returns {@code true} if execution should halt early due to cancellation or auth failure. */
    public boolean isStopping() {
        return cancellationRequested.get() || authFailed.get();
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
     * Atomically acquires the global execution lock, resets metadata and alerts,
     * invokes an optional setup callback before publishing state changes, and notifies listeners.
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

    /** Resets transient cancellation/auth flags, clears stale alerts, and marks a new execution as started. */
    public void startGlobalExecution(String initialTask) {
        executionRunning.set(true);
        resetExecutionMetadata(initialTask);
        notifyStateChanged();
    }

    /** Clears cancellation/auth flags and alerts, records the start time and sets the initial task label (blank if {@code null}). */
    private void resetExecutionMetadata(String initialTask) {
        cancellationRequested.set(false);
        authFailed.set(false);
        synchronized (alertGroups) {
            alertGroups.clear();
        }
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

    /**
     * Adds an alert, deduplicating by {@code severity + message} across symbols.
     *
     * @param severity alert severity level
     * @param source   context source (symbol or subsystem)
     * @param message  human-readable alert message
     */
    public void addAlert(ExecutionAlert.Severity severity, String source, String message) {
        String key = severity.name() + ":" + message;
        synchronized (alertGroups) {
            AlertGroup group = alertGroups.get(key);
            if (group == null) {
                alertGroups.put(key, new AlertGroup(severity, message, source));
            } else {
                group.addSource(source);
            }
        }
        if (severity == ExecutionAlert.Severity.ERROR) {
            log.error("[ALERT][ERROR] {}: {}", source, message);
        } else {
            log.warn("[ALERT][WARN] {}: {}", source, message);
        }
        notifyStateChanged();
    }

    /** Returns an unmodifiable snapshot of deduplicated execution alerts. */
    public List<ExecutionAlert> getAlerts() {
        synchronized (alertGroups) {
            return alertGroups.values().stream()
                    .map(AlertGroup::toAlert)
                    .collect(Collectors.toList());
        }
    }

    /** Clears all captured alerts and resets the auth-failure short-circuit flag. */
    public void clearAlerts() {
        synchronized (alertGroups) {
            alertGroups.clear();
        }
        setAuthFailed(false);
    }

    /**
     * Builds a point-in-time status payload matching {@code GET /api/status}.
     *
     * @return status map containing running state, timing metrics, active task, and alerts
     */
    public Map<String, Object> buildStatusSnapshot() {
        boolean running = isExecutionRunning();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("running", running);
        if (running) {
            long startTimeMs = getExecutionStartTimeMs();
            response.put("startTimeMs", startTimeMs);
            response.put("elapsedMs", System.currentTimeMillis() - startTimeMs);
            response.put("currentTask", getCurrentExecutionTask());
        }
        List<ExecutionAlert> alerts = getAlerts();
        if (CollectionUtils.isNotEmpty(alerts)) {
            response.put("alerts", alerts);
        }
        return response;
    }

    /**
     * Groups multiple-source alerts under a single {@code (severity, message)} key.
     * Displays the first 3 sources and appends {@code (+N more)} for the rest.
     */
    private static final class AlertGroup {
        private final ExecutionAlert.Severity severity;
        private final String message;
        private final long timestamp = System.currentTimeMillis();
        private final List<String> sources = new ArrayList<>();

        /** Creates a group keyed by severity and message with its first originating source. */
        AlertGroup(ExecutionAlert.Severity severity, String message, String firstSource) {
            this.severity = severity;
            this.message = message;
            this.sources.add(firstSource);
        }

        /** Appends {@code source} if not already present (order preserved). */
        void addSource(String source) {
            if (!sources.contains(source)) {
                sources.add(source);
            }
        }

        /** Converts the group into an {@link ExecutionAlert} with a combined, truncated source list. */
        ExecutionAlert toAlert() {
            int n = sources.size();
            String combined = n <= 3
                    ? String.join(", ", sources)
                    : sources.get(0) + ", " + sources.get(1) + ", " + sources.get(2)
                            + " (+" + (n - 3) + " more)";
            return ExecutionAlert.builder()
                    .severity(severity)
                    .source(combined)
                    .message(message)
                    .timestamp(timestamp)
                    .build();
        }
    }
}
