package com.hemasundar.services;

import com.hemasundar.dto.ExecutionLogEntry;
import lombok.extern.log4j.Log4j2;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Thread-safe singleton store for filter-stage execution log entries.
 * Strategy classes write entries directly here during execution.
 * The store is cleared at the start of each execution and pushes change notifications
 * to registered listeners for real-time Server-Sent Events (SSE) updates.
 * <p>
 * Backed by a bounded synchronized {@link ArrayList} (instead of {@code CopyOnWriteArrayList})
 * to avoid O(N^2) array-copy heap churn across tens of thousands of filter stage logs.
 */
@Log4j2
public class FilterLogStore {

    public static final int MAX_ENTRIES = 50_000;
    private static final FilterLogStore INSTANCE = new FilterLogStore();

    private final List<ExecutionLogEntry> entries = new ArrayList<>();
    private volatile IntConsumer changeListener;

    private FilterLogStore() {}

    /**
     * Returns the singleton {@link FilterLogStore} instance.
     *
     * @return global {@link FilterLogStore} singleton
     */
    public static FilterLogStore getInstance() {
        return INSTANCE;
    }

    /**
     * Registers a listener invoked whenever log entries are added or cleared.
     *
     * @param listener consumer receiving the current log entry count (or {@code null} to clear)
     */
    public void setChangeListener(IntConsumer listener) {
        this.changeListener = listener;
    }

    /**
     * Logs a symbol-level filter stage (no expiry context, e.g. Historical Volatility, DTE Filter).
     * These entries appear in the "Other" block in the UI.
     */
    public void logFilter(String strategyName, String symbol, String filterStage, int tradesIn, int tradesOut) {
        logFilter(strategyName, symbol, null, filterStage, null, tradesIn, tradesOut);
    }

    /**
     * Logs a symbol-level filter stage with evaluated context/details.
     */
    public void logSymbolFilter(String strategyName, String symbol, String filterStage, String details, int tradesIn, int tradesOut) {
        logFilter(strategyName, symbol, null, filterStage, details, tradesIn, tradesOut);
    }

    /**
     * Logs a per-expiry filter stage. Pass the expiry date string (e.g. "2025-01-17") so the UI
     * can group filters under the correct expiry sub-block.
     *
     * @param expiry null for symbol-level filters; a date string for per-expiry filters
     */
    public void logFilter(String strategyName, String symbol, String expiry, String filterStage, int tradesIn, int tradesOut) {
        logFilter(strategyName, symbol, expiry, filterStage, null, tradesIn, tradesOut);
    }

    /**
     * Logs a filter stage with optional expiry date and contextual details.
     *
     * @param expiry  null for symbol-level filters; a date string for per-expiry filters
     * @param details optional string with evaluated metric values or condition bounds
     */
    public void logFilter(String strategyName, String symbol, String expiry, String filterStage, String details, int tradesIn, int tradesOut) {
        int filtered = tradesIn - tradesOut;
        log.debug("[FILTER][{}][{}][{}] {}{} — in: {}, passed: {}, filtered: {}",
                strategyName, symbol, expiry != null ? expiry : "symbol-level",
                filterStage, details != null ? " (" + details + ")" : "", tradesIn, tradesOut, filtered);

        ExecutionLogEntry entry = ExecutionLogEntry.builder()
                .strategyName(strategyName)
                .symbol(symbol)
                .expiry(expiry)
                .filterStage(filterStage)
                .details(details)
                .tradesIn(tradesIn)
                .tradesOut(tradesOut)
                .build();

        int currentSize;
        synchronized (entries) {
            if (entries.size() < MAX_ENTRIES) {
                entries.add(entry);
            }
            currentSize = entries.size();
        }
        notifyListener(currentSize);
    }

    /**
     * Returns a snapshot of all collected log entries.
     */
    public List<ExecutionLogEntry> getEntries() {
        synchronized (entries) {
            return new ArrayList<>(entries);
        }
    }

    /**
     * Clears all log entries. Called at the start of each execution.
     */
    public void clear() {
        synchronized (entries) {
            entries.clear();
        }
        log.debug("[FILTER] Filter log store cleared for new execution");
        notifyListener(0);
    }

    private void notifyListener(int count) {
        IntConsumer listener = changeListener;
        if (listener != null) {
            listener.accept(count);
        }
    }
}
