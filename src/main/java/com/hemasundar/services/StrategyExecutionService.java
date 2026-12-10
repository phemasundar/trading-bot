package com.hemasundar.services;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.ExecutionResult;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.options.strategies.AbstractTradingStrategy;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.AuthErrorUtils;
import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.OptionChainCache;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TelegramUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * Service layer orchestrating options trading strategy executions using an inverted
 * symbol-to-strategy micro-batched streaming pipeline.
 */
@Service
@Slf4j
public class StrategyExecutionService {

    /**
     * Number of option chains fetched and held in memory per micro-batch during Phase 2 streaming.
     * Bounds peak option-chain heap usage regardless of universe size.
     */
    public static final int OPTION_CHAIN_BATCH_SIZE = 16;

    private final SupabaseService supabaseService;
    private final SecuritiesResolver securitiesResolver;
    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final FinnHubAPIs finnHubAPIs;
    private final TechnicalScreener technicalScreener;
    private final StrategiesConfigLoader strategiesConfigLoader;
    private final SchwabApiExecutor schwabApiExecutor;
    private final TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService;
    private final ExecutionStateTracker executionStateTracker;
    private final AuthErrorUtils authErrorUtils;
    private final QuotesCache quotesCache;
    private final StrategyResultFinalizer strategyResultFinalizer;
    private final ExpectedMoveSnapshotService expectedMoveSnapshotService;

    /**
     * Full Spring-injected constructor.
     */
    @Autowired
    public StrategyExecutionService(
            SupabaseService supabaseService,
            SecuritiesResolver securitiesResolver,
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            FinnHubAPIs finnHubAPIs,
            TechnicalScreener technicalScreener,
            StrategiesConfigLoader strategiesConfigLoader,
            SchwabApiExecutor schwabApiExecutor,
            TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService,
            ExecutionStateTracker executionStateTracker,
            AuthErrorUtils authErrorUtils,
            QuotesCache quotesCache,
            StrategyResultFinalizer strategyResultFinalizer,
            ExpectedMoveSnapshotService expectedMoveSnapshotService) {
        this.supabaseService = supabaseService;
        this.securitiesResolver = securitiesResolver;
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.finnHubAPIs = finnHubAPIs;
        this.technicalScreener = technicalScreener;
        this.strategiesConfigLoader = strategiesConfigLoader;
        this.schwabApiExecutor = schwabApiExecutor;
        this.technicalIndicatorPreCalculationService = technicalIndicatorPreCalculationService;
        this.executionStateTracker = executionStateTracker != null ? executionStateTracker : new ExecutionStateTracker();
        this.authErrorUtils = authErrorUtils != null ? authErrorUtils : new AuthErrorUtils();
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.strategyResultFinalizer = strategyResultFinalizer;
        this.expectedMoveSnapshotService = expectedMoveSnapshotService;
    }

    /**
     * Convenience constructor creating internal collaborator defaults for isolated unit tests.
     */
    public StrategyExecutionService(
            SupabaseService supabaseService,
            SecuritiesResolver securitiesResolver,
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            FinnHubAPIs finnHubAPIs,
            TelegramUtils telegramUtils,
            TechnicalScreener technicalScreener,
            StrategiesConfigLoader strategiesConfigLoader,
            SchwabApiExecutor schwabApiExecutor,
            TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService,
            ApplicationEventPublisher eventPublisher,
            ExecutionStateTracker executionStateTracker) {
        this(supabaseService, securitiesResolver, thinkOrSwimAPIs, finnHubAPIs,
                telegramUtils, technicalScreener, strategiesConfigLoader, schwabApiExecutor,
                technicalIndicatorPreCalculationService, eventPublisher, executionStateTracker, null);
    }

    /**
     * Convenience constructor with explicit {@link ExpectedMoveSnapshotService} for isolated unit tests.
     */
    public StrategyExecutionService(
            SupabaseService supabaseService,
            SecuritiesResolver securitiesResolver,
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            FinnHubAPIs finnHubAPIs,
            TelegramUtils telegramUtils,
            TechnicalScreener technicalScreener,
            StrategiesConfigLoader strategiesConfigLoader,
            SchwabApiExecutor schwabApiExecutor,
            TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService,
            ApplicationEventPublisher eventPublisher,
            ExecutionStateTracker executionStateTracker,
            ExpectedMoveSnapshotService expectedMoveSnapshotService) {
        this.supabaseService = supabaseService;
        this.securitiesResolver = securitiesResolver;
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.finnHubAPIs = finnHubAPIs;
        this.technicalScreener = technicalScreener;
        this.strategiesConfigLoader = strategiesConfigLoader;
        this.schwabApiExecutor = schwabApiExecutor;
        this.technicalIndicatorPreCalculationService = technicalIndicatorPreCalculationService;
        this.executionStateTracker = executionStateTracker != null ? executionStateTracker : new ExecutionStateTracker();
        this.authErrorUtils = new AuthErrorUtils();
        this.quotesCache = new QuotesCache();
        this.strategyResultFinalizer = new StrategyResultFinalizer(
                supabaseService, telegramUtils, eventPublisher, this.executionStateTracker, this.quotesCache);
        this.expectedMoveSnapshotService = expectedMoveSnapshotService;
    }

    /**
     * Loads all enabled strategies from {@code strategies-config.yml}.
     *
     * @return list of enabled strategy configurations
     * @throws IOException if reading configuration or securities files fails
     */
    public List<OptionsConfig> getEnabledStrategies() throws IOException {
        Map<String, List<String>> securitiesMap = securitiesResolver.loadSecuritiesMaps();
        return strategiesConfigLoader.load(FilePaths.strategiesConfig, securitiesMap);
    }

    /**
     * Executes selected predefined strategies using the micro-batched symbol-to-strategy streaming pipeline.
     *
     * @param strategyIndices set of 0-based strategy indices to execute
     * @return {@link ExecutionResult} containing results from all executed strategies
     * @throws IOException if loading strategy configurations fails
     */
    public ExecutionResult executeStrategies(Set<Integer> strategyIndices) throws IOException {
        long startTime = executionStateTracker.getExecutionStartTimeMs() > 0
                ? executionStateTracker.getExecutionStartTimeMs()
                : System.currentTimeMillis();
        String executionId = "exec_" + startTime;

        log.info("Starting execution: {}", executionId);
        if (supabaseService != null) {
            supabaseService.clearIVStatsCache();
        }

        List<OptionsConfig> allStrategies = getEnabledStrategies();
        List<OptionsConfig> selectedStrategies = strategyIndices.stream()
                .filter(i -> i >= 0 && i < allStrategies.size())
                .map(allStrategies::get)
                .collect(Collectors.toList());

        if (selectedStrategies.isEmpty()) {
            log.warn("No valid strategies selected for execution");
            return ExecutionResult.builder()
                    .executionId(executionId)
                    .timestamp(LocalDateTime.now(JavaUtils.APP_ZONE))
                    .results(Collections.emptyList())
                    .totalTradesFound(0)
                    .totalExecutionTimeMs(System.currentTimeMillis() - startTime)
                    .telegramSent(false)
                    .build();
        }

        OptionChainCache cache = new OptionChainCache(thinkOrSwimAPIs);
        List<StrategyResult> results = executeStrategyBatch(selectedStrategies, null, cache, false);
        int totalTrades = results.stream().mapToInt(StrategyResult::getTradesFound).sum();

        ExecutionResult executionResult = ExecutionResult.builder()
                .executionId(executionId)
                .timestamp(LocalDateTime.now(JavaUtils.APP_ZONE))
                .results(results)
                .totalTradesFound(totalTrades)
                .totalExecutionTimeMs(System.currentTimeMillis() - startTime)
                .telegramSent(true)
                .build();

        cache.printStats();
        log.info("Execution completed: {} strategies, {} total trades, {}ms",
                results.size(), totalTrades, executionResult.getTotalExecutionTimeMs());
        return executionResult;
    }

    /**
     * Executes a single custom strategy with an inline {@link OptionsConfig}.
     *
     * @param config resolved strategy configuration
     * @return {@link ExecutionResult} containing the single custom result
     */
    public ExecutionResult executeCustomStrategy(OptionsConfig config) {
        return executeCustomStrategy(config, null);
    }

    /**
     * Executes a single custom strategy and optionally updates an existing {@code custom_execution_results} row.
     *
     * @param config         strategy configuration to execute
     * @param customResultId optional database ID of existing custom result to update in-place
     * @return {@link ExecutionResult} containing the single custom result
     */
    public ExecutionResult executeCustomStrategy(OptionsConfig config, Long customResultId) {
        return executeCustomStrategies(
                List.of(config),
                customResultId != null ? List.of(customResultId) : Collections.emptyList()
        );
    }

    /**
     * Executes a batch of custom strategies sequentially in a single execution lifecycle.
     *
     * @param configs         list of resolved strategy configurations to execute
     * @param customResultIds corresponding list of database IDs to update in-place (or null/0 to save)
     * @return {@link ExecutionResult} containing all custom strategy results
     */
    public ExecutionResult executeCustomStrategies(List<OptionsConfig> configs, List<Long> customResultIds) {
        if (CollectionUtils.isEmpty(configs)) {
            log.warn("executeCustomStrategies called with empty configs list");
            return null;
        }

        String initialTask = configs.size() > 1
                ? String.format("Custom Strategy: %s (1 of %d)", configs.get(0).getName(), configs.size())
                : configs.get(0).getName();
        boolean ownsLifecycle = !executionStateTracker.isExecutionRunning();
        if (ownsLifecycle) {
            executionStateTracker.startGlobalExecution(initialTask);
        } else {
            executionStateTracker.setCurrentExecutionTask(initialTask);
        }
        long startTime = executionStateTracker.getExecutionStartTimeMs() > 0
                ? executionStateTracker.getExecutionStartTimeMs()
                : System.currentTimeMillis();
        String executionId = "exec_custom_" + startTime;

        try {
            log.info("Starting custom execution batch: {} ({} strategies)", executionId, configs.size());
            if (supabaseService != null) {
                supabaseService.clearIVStatsCache();
            }

            OptionChainCache cache = new OptionChainCache(thinkOrSwimAPIs);
            List<StrategyResult> results = executeStrategyBatch(configs, customResultIds, cache, true);
            int totalTrades = results.stream().mapToInt(StrategyResult::getTradesFound).sum();

            cache.printStats();

            ExecutionResult executionResult = ExecutionResult.builder()
                    .executionId(executionId)
                    .timestamp(LocalDateTime.now(JavaUtils.APP_ZONE))
                    .results(results)
                    .totalTradesFound(totalTrades)
                    .totalExecutionTimeMs(System.currentTimeMillis() - startTime)
                    .telegramSent(true)
                    .build();

            log.info("Custom execution completed: {} total trades, {}ms",
                    executionResult.getTotalTradesFound(), executionResult.getTotalExecutionTimeMs());
            return executionResult;
        } finally {
            if (ownsLifecycle) {
                executionStateTracker.finishGlobalExecution();
            }
        }
    }

    private List<StrategyResult> executeStrategyBatch(
            List<OptionsConfig> strategies,
            List<Long> customResultIds,
            OptionChainCache cache,
            boolean isCustomExecution) {

        List<String> allSymbols = strategies.stream()
                .filter(c -> c.getSecurities() != null)
                .flatMap(c -> c.getSecurities().stream())
                .distinct()
                .collect(Collectors.toList());

        if (!allSymbols.isEmpty()) {
            log.debug("Pre-warming quotes cache for {} unique symbols", allSymbols.size());
            quotesCache.prewarm(allSymbols, schwabApiExecutor,
                    symbol -> thinkOrSwimAPIs.getQuote(symbol, null),
                    (sourceContext, errorMsg) -> log.warn("Quotes prewarm error: {}", errorMsg));

            technicalIndicatorPreCalculationService.preCalculateAll(allSymbols,
                    (sourceContext, errorMsg) -> log.warn("Technical pre-calc error: {}", errorMsg));
        }

        List<StrategyExecutionContext> contexts = new ArrayList<>(strategies.size());
        Map<String, List<StrategyExecutionContext>> symbolToContexts = new LinkedHashMap<>();

        for (int i = 0; i < strategies.size(); i++) {
            OptionsConfig config = strategies.get(i);
            Long customResultId = (customResultIds != null && i < customResultIds.size()) ? customResultIds.get(i) : null;
            StrategyExecutionContext ctx = new StrategyExecutionContext(i, config, customResultId, isCustomExecution);
            contexts.add(ctx);

            try {
                List<String> securities = config.getSecurities() != null
                        ? config.getSecurities().stream().distinct().collect(Collectors.toList())
                        : Collections.emptyList();

                if (finnHubAPIs != null) {
                    finnHubAPIs.pullEarningsForSymbols(securities, false, executionStateTracker);
                }

                if (config.hasTechnicalFilter()) {
                    BiConsumer<String, String> alertCallback = (symbol, errorMsg) -> {
                        String source = String.format("Technical Filter: %s (%s)", config.getName(), symbol);
                        executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, source,
                                String.format(AlertMessages.SYMBOL_PROCESSING_FAILED_FMT, errorMsg));
                    };

                    List<ScreeningResult> screeningResults = technicalScreener.screenStocks(
                            securities, config.getTechnicalFilterChain(), alertCallback, config.getStrategyId());

                    for (ScreeningResult sr : screeningResults) {
                        ctx.techResultsMap.put(sr.getSymbol(), sr);
                    }

                    securities = screeningResults.stream()
                            .map(ScreeningResult::getSymbol)
                            .collect(Collectors.toList());
                    log.debug("[{}] Found {} stocks matching technical criteria: {}",
                            config.getName(), securities.size(), securities);
                }

                ctx.targetSecurities = securities;
                ctx.remainingSymbols = securities.size();

                for (String symbol : securities) {
                    symbolToContexts.computeIfAbsent(symbol, k -> new ArrayList<>()).add(ctx);
                }
            } catch (Throwable t) {
                log.error("Error preparing strategy {}: {}", config.getName(), t.getMessage(), t);
                ctx.failedDuringPrep = true;
                if (isCustomExecution) {
                    executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                            String.format("Error executing %s: %s", config.getName(), t.getMessage()));
                }
            }
        }

        finalizeReadyZeroSymbolStrategies(contexts, strategies.size());

        List<String> orderedSymbols = new ArrayList<>(symbolToContexts.keySet());
        for (int batchStart = 0; batchStart < orderedSymbols.size(); batchStart += OPTION_CHAIN_BATCH_SIZE) {
            if (executionStateTracker.isStopping()) {
                break;
            }

            int batchEnd = Math.min(batchStart + OPTION_CHAIN_BATCH_SIZE, orderedSymbols.size());
            List<String> microBatch = orderedSymbols.subList(batchStart, batchEnd);

            try {
                log.debug("Streaming option chain micro-batch {}-{} of {} symbols",
                        batchStart + 1, batchEnd, orderedSymbols.size());
                cache.prewarm(microBatch, schwabApiExecutor);
                if (supabaseService != null) {
                    try {
                        supabaseService.preloadIVStats(microBatch);
                    } catch (Exception e) {
                        log.warn("Failed to preload IV stats for micro-batch: {}", e.getMessage());
                    }
                }

                for (String symbol : microBatch) {
                    if (executionStateTracker.isStopping()) {
                        break;
                    }

                    List<StrategyExecutionContext> subscribedContexts = symbolToContexts.getOrDefault(symbol, Collections.emptyList());
                    for (StrategyExecutionContext ctx : subscribedContexts) {
                        if (ctx.finalized || ctx.failedDuringPrep) {
                            continue;
                        }
                        if (executionStateTracker.isStopping()) {
                            break;
                        }

                        updateCurrentExecutionTask(ctx, strategies.size());
                        evaluateSymbolForStrategy(ctx, symbol, cache);

                        if (ctx.remainingSymbols <= 0) {
                            finalizeStrategyContext(ctx);
                            finalizeReadyZeroSymbolStrategies(contexts, strategies.size());
                        }
                    }
                }

                if (!executionStateTracker.isStopping() && expectedMoveSnapshotService != null) {
                    expectedMoveSnapshotService.captureAndPersistForBatch(microBatch, cache);
                }
            } finally {
                cache.evictAll(microBatch);
            }
        }

        for (StrategyExecutionContext ctx : contexts) {
            if (!ctx.finalized && !ctx.failedDuringPrep && ctx.evaluatedAtLeastOneSymbol) {
                finalizeStrategyContext(ctx);
            }
        }
        finalizeReadyZeroSymbolStrategies(contexts, strategies.size());

        return contexts.stream()
                .filter(ctx -> ctx.result != null)
                .map(ctx -> ctx.result)
                .collect(Collectors.toList());
    }

    private void updateCurrentExecutionTask(StrategyExecutionContext ctx, int totalStrategies) {
        if (ctx.isCustomExecution) {
            executionStateTracker.setCurrentExecutionTask(String.format("Custom Strategy: %s (%d of %d)",
                    ctx.config.getName(), ctx.index + 1, totalStrategies));
        } else {
            executionStateTracker.setCurrentExecutionTask(ctx.config.getName());
        }
    }

    private void finalizeReadyZeroSymbolStrategies(List<StrategyExecutionContext> contexts, int totalStrategies) {
        for (StrategyExecutionContext ctx : contexts) {
            if (executionStateTracker.isStopping()) {
                break;
            }
            if (ctx.failedDuringPrep) {
                continue;
            }
            if (!ctx.finalized) {
                if (ctx.remainingSymbols == 0) {
                    updateCurrentExecutionTask(ctx, totalStrategies);
                    finalizeStrategyContext(ctx);
                } else {
                    break;
                }
            }
        }
    }

    private void evaluateSymbolForStrategy(StrategyExecutionContext ctx, String symbol, OptionChainCache cache) {
        OptionsConfig config = ctx.config;
        AbstractTradingStrategy strategy = config.getStrategy();

        ctx.evaluatedAtLeastOneSymbol = true;
        ctx.remainingSymbols--;

        try {
            OptionChainResponse optionChainResponse = cache.get(symbol);
            log.debug("[{}] Processing symbol: {}", strategy.getStrategyName(), symbol);

            OptionsStrategyFilter filter = config.getFilter();
            if (filter != null) {
                filter.setStrategyId(config.getStrategyId());
            }

            ctx.recordSymbolTrades(symbol, strategy.findTrades(optionChainResponse, filter));
        } catch (Exception e) {
            log.error("Error processing {}: {}", symbol, e.getMessage());
            String source = String.format(AlertMessages.SRC_STRATEGY_SYMBOL_FMT, strategy.getStrategyName(), symbol);
            if (authErrorUtils.isAuthError(e)) {
                executionStateTracker.setAuthFailed(true);
                executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, source, AlertMessages.AUTH_FAILED);
            } else {
                executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, source,
                        String.format(AlertMessages.SYMBOL_PROCESSING_FAILED_FMT, e.getMessage()));
            }
        }
    }

    private void finalizeStrategyContext(StrategyExecutionContext ctx) {
        if (ctx.finalized) {
            return;
        }
        ctx.finalized = true;
        long executionTime = System.currentTimeMillis() - ctx.strategyStartTime;
        ctx.result = strategyResultFinalizer.finalizeStrategy(
                ctx.config, ctx.allTrades, ctx.techResultsMap,
                executionTime, ctx.isCustomExecution, ctx.customResultId);
    }
}
