package com.hemasundar.options.strategies;

import com.hemasundar.services.FilterLogStore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A log-aware filter runner that applies a sequence of {@link NamedFilter} steps to an input list.
 *
 * <p>This class has a single, explicit responsibility: execute a named filter chain and record
 * each step's result to {@link FilterLogStore}.
 *
 * @param <T> type of candidate or trade being filtered
 */
public class FilterPipeline<T> {

    private final FilterLogStore logStore;
    private final String strategy;
    private final String symbol;
    private final String expiry;
    private final List<NamedFilter<T>> steps = new ArrayList<>();

    /** Creates a pipeline with the given logging context; use {@code forContext} factories. */
    private FilterPipeline(FilterLogStore logStore, String strategy, String symbol, String expiry) {
        this.logStore = logStore;
        this.strategy = strategy;
        this.symbol = symbol;
        this.expiry = expiry;
    }

    /**
     * Creates a new pipeline bound to the given logging context and {@link FilterLogStore}.
     *
     * @param logStore filter log store receiving step counts (nullable)
     * @param strategy strategy display name
     * @param symbol   ticker symbol
     * @param expiry   expiry date string, or {@code null} for symbol-level filters
     * @return new {@link FilterPipeline} instance
     */
    public static <T> FilterPipeline<T> forContext(FilterLogStore logStore, String strategy, String symbol, String expiry) {
        return new FilterPipeline<>(logStore, strategy, symbol, expiry);
    }

    /**
     * Creates a new pipeline bound to the given logging context without an attached log store.
     *
     * @param strategy strategy display name
     * @param symbol   ticker symbol
     * @param expiry   expiry date string, or {@code null} for symbol-level filters
     * @return new {@link FilterPipeline} instance
     */
    public static <T> FilterPipeline<T> forContext(String strategy, String symbol, String expiry) {
        return new FilterPipeline<>(null, strategy, symbol, expiry);
    }

    /**
     * Adds a named filter step to this pipeline.
     *
     * @param name      human-readable label shown in the logs UI
     * @param predicate filter condition
     * @return this pipeline, for method chaining
     */
    public FilterPipeline<T> step(String name, Predicate<T> predicate) {
        steps.add(new NamedFilter<>(name, predicate));
        return this;
    }

    /**
     * Adds a named filter step to this pipeline using a {@link FilterStage} enum constant.
     *
     * @param stage     canonical filter stage identifier
     * @param predicate filter condition
     * @return this pipeline, for method chaining
     */
    public FilterPipeline<T> step(FilterStage stage, Predicate<T> predicate) {
        return step(stage.displayName(), predicate);
    }

    /**
     * Executes all registered filter steps in order against {@code input}.
     * After each step, the result count is recorded in {@link FilterLogStore} when attached.
     *
     * @param input full list of candidates to filter
     * @return candidates that survived all filter steps
     */
    public List<T> run(List<T> input) {
        List<T> current = input;
        for (NamedFilter<T> step : steps) {
            List<T> next = current.stream().filter(step.predicate()).toList();
            if (logStore != null) {
                logStore.logFilter(strategy, symbol, expiry, step.name(), current.size(), next.size());
            }
            current = next;
        }
        return current;
    }
}
