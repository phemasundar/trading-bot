package com.hemasundar.services;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.PriceHistoryCache;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.supabase.CustomScreenerRepository;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.services.supabase.ScreenerResultRepository;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.PriceDropScreener;
import com.hemasundar.technical.RelationalOperator;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TelegramUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * Service orchestrating predefined and custom technical screener executions,
 * including indicator cache prewarming, execution dispatching, Telegram alerting,
 * and Supabase result persistence.
 */
@Service
@Slf4j
public class ScreenerExecutionService {

    private final IVDataRepository ivDataRepository;
    private final ScreenerResultRepository screenerResultRepository;
    private final CustomScreenerRepository customScreenerRepository;
    private final SecuritiesResolver securitiesResolver;
    private final ExecutionStateTracker executionStateTracker;
    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final TelegramUtils telegramUtils;
    private final TechnicalScreener technicalScreener;
    private final PriceDropScreener priceDropScreener;
    private final StrategiesConfigLoader strategiesConfigLoader;
    private final SchwabApiExecutor schwabApiExecutor;
    private final TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService;
    private final PriceHistoryCache priceHistoryCache;
    private final QuotesCache quotesCache;

    /**
     * Spring-injected constructor; null caches and state tracker fall back to fresh instances.
     *
     * @param ivDataRepository                         IV statistics repository (cache cleared before each run)
     * @param screenerResultRepository                 persistence for global screener results
     * @param customScreenerRepository                 persistence for custom screener results
     * @param securitiesResolver                       resolves securities lists from YAML files
     * @param executionStateTracker                    tracks task, alerts and cancellation
     * @param thinkOrSwimAPIs                          Schwab market data client
     * @param telegramUtils                            Telegram alert sender
     * @param technicalScreener                        technical/fundamental indicator screener
     * @param priceDropScreener                        price-drop and 52-week-high-drop screener
     * @param strategiesConfigLoader                   loader for screener definitions
     * @param schwabApiExecutor                        bounded executor for Schwab API calls
     * @param technicalIndicatorPreCalculationService  indicator pre-calculation/persistence service
     * @param priceHistoryCache                        price history cache
     * @param quotesCache                              quotes cache
     */
    @Autowired
    public ScreenerExecutionService(
            IVDataRepository ivDataRepository,
            ScreenerResultRepository screenerResultRepository,
            CustomScreenerRepository customScreenerRepository,
            SecuritiesResolver securitiesResolver,
            ExecutionStateTracker executionStateTracker,
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            TelegramUtils telegramUtils,
            TechnicalScreener technicalScreener,
            PriceDropScreener priceDropScreener,
            StrategiesConfigLoader strategiesConfigLoader,
            SchwabApiExecutor schwabApiExecutor,
            TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService,
            PriceHistoryCache priceHistoryCache,
            QuotesCache quotesCache) {
        this.ivDataRepository = ivDataRepository;
        this.screenerResultRepository = screenerResultRepository;
        this.customScreenerRepository = customScreenerRepository;
        this.securitiesResolver = securitiesResolver;
        this.executionStateTracker = executionStateTracker != null ? executionStateTracker : new ExecutionStateTracker();
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.telegramUtils = telegramUtils;
        this.technicalScreener = technicalScreener;
        this.priceDropScreener = priceDropScreener;
        this.strategiesConfigLoader = strategiesConfigLoader;
        this.schwabApiExecutor = schwabApiExecutor;
        this.technicalIndicatorPreCalculationService = technicalIndicatorPreCalculationService;
        this.priceHistoryCache = priceHistoryCache != null ? priceHistoryCache : new PriceHistoryCache();
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
    }

    /** Convenience constructor that creates new price history and quotes caches; see the full constructor for parameters. */
    public ScreenerExecutionService(
            IVDataRepository ivDataRepository,
            ScreenerResultRepository screenerResultRepository,
            CustomScreenerRepository customScreenerRepository,
            SecuritiesResolver securitiesResolver,
            ExecutionStateTracker executionStateTracker,
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            TelegramUtils telegramUtils,
            TechnicalScreener technicalScreener,
            PriceDropScreener priceDropScreener,
            StrategiesConfigLoader strategiesConfigLoader,
            SchwabApiExecutor schwabApiExecutor,
            TechnicalIndicatorPreCalculationService technicalIndicatorPreCalculationService) {
        this(ivDataRepository, screenerResultRepository, customScreenerRepository,
                securitiesResolver, executionStateTracker, thinkOrSwimAPIs,
                telegramUtils, technicalScreener, priceDropScreener, strategiesConfigLoader,
                schwabApiExecutor, technicalIndicatorPreCalculationService,
                new PriceHistoryCache(), new QuotesCache());
    }

    /**
     * Loads all enabled technical screeners from strategies-config.json
     */
    public List<ScreenerConfig> getEnabledScreeners() throws IOException {
        return strategiesConfigLoader.loadScreeners(securitiesResolver.loadSecuritiesMaps());
    }

    /**
     * Retrieves all latest technical screener results from Supabase.
     */
    public List<ScreenerExecutionResult> getLatestScreenerResults() throws IOException {
        return screenerResultRepository != null
                ? screenerResultRepository.getAllLatestScreenerResults()
                : Collections.emptyList();
    }

    /**
     * Executes the selected global screeners and persists their results.
     *
     * @param screenerIndices indices into {@code allScreeners} to run
     * @param allScreeners    all configured screeners
     */
    public void executeScreeners(Set<Integer> screenerIndices, List<ScreenerConfig> allScreeners) {
        executeScreenersInternal(screenerIndices, allScreeners, false, null);
    }

    /**
     * Executes a one-off custom screener and persists its {@code filterConfig}.
     *
     * @param config the resolved screener configuration
     */
    public void executeCustomScreener(ScreenerConfig config) {
        executeCustomScreener(config, null);
    }

    /**
     * Executes a one-off custom screener and updates an existing record if {@code customResultId} is provided.
     *
     * @param config         the resolved screener configuration
     * @param customResultId optional database ID of existing custom result to update in place
     */
    public void executeCustomScreener(ScreenerConfig config, Long customResultId) {
        executeCustomScreeners(
                List.of(config),
                customResultId != null ? List.of(customResultId) : Collections.emptyList()
        );
    }

    /**
     * Executes a batch of custom screeners sequentially.
     *
     * @param configs         list of resolved screener configurations
     * @param customResultIds list of existing database IDs to update in place (or null/0 to save)
     */
    public void executeCustomScreeners(List<ScreenerConfig> configs, List<Long> customResultIds) {
        if (CollectionUtils.isEmpty(configs)) {
            return;
        }

        if (ivDataRepository != null) {
            ivDataRepository.clearIVStatsCache();
        }

        prewarmCachesForConfigs(configs);

        for (int i = 0; i < configs.size(); i++) {
            if (executionStateTracker.isCancellationRequested()) {
                log.info("Custom screener batch cancelled by user request");
                break;
            }

            ScreenerConfig screenerConfig = configs.get(i);
            Long customResultId = (customResultIds != null && i < customResultIds.size()) ? customResultIds.get(i) : null;

            log.info("Running custom screener ({}/{}): {}", i + 1, configs.size(), screenerConfig.getName());
            executionStateTracker.setCurrentExecutionTask(
                    String.format("Custom Screener: %s (%d of %d)", screenerConfig.getName(), i + 1, configs.size()));

            executeSingleScreener(screenerConfig, true, customResultId);
        }
    }

    /**
     * Runs the screeners at the given indices sequentially after clearing the IV cache and prewarming caches;
     * stops early if cancellation is requested. Out-of-range indices are ignored.
     *
     * @param isCustom       whether results are saved as custom screener results
     * @param customResultId existing custom result ID to update in place, or null
     */
    private void executeScreenersInternal(Set<Integer> screenerIndices, List<ScreenerConfig> allScreeners, boolean isCustom, Long customResultId) {
        if (CollectionUtils.isEmpty(screenerIndices) || allScreeners == null) {
            log.debug("No screener indices provided, skipping technical screeners");
            return;
        }

        if (ivDataRepository != null) {
            ivDataRepository.clearIVStatsCache();
        }

        List<ScreenerConfig> selectedScreeners = screenerIndices.stream()
                .filter(i -> i >= 0 && i < allScreeners.size())
                .map(allScreeners::get)
                .collect(Collectors.toList());

        prewarmCachesForConfigs(selectedScreeners);

        for (ScreenerConfig screenerConfig : selectedScreeners) {
            if (executionStateTracker.isCancellationRequested()) {
                log.info("Screener execution cancelled by user request");
                break;
            }
            log.info("Running screener: {}", screenerConfig.getName());
            executionStateTracker.setCurrentExecutionTask("Screener: " + screenerConfig.getName());
            executeSingleScreener(screenerConfig, isCustom, customResultId);
        }
    }

    /**
     * Prewarms price history, quote and technical indicator caches for the distinct symbols
     * across all given screener configs; failures are reported as execution alerts.
     */
    private void prewarmCachesForConfigs(List<ScreenerConfig> configs) {
        List<String> allSymbolsToPrewarm = configs.stream()
                .filter(s -> s.getSecurities() != null)
                .flatMap(s -> s.getSecurities().stream())
                .distinct()
                .toList();

        if (CollectionUtils.isEmpty(allSymbolsToPrewarm)) {
            return;
        }

        BiConsumer<String, String> prewarmAlertCallback = (sourceContext, errorMsg) ->
                executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, "Prewarm: " + sourceContext, errorMsg);
        priceHistoryCache.prewarm(allSymbolsToPrewarm, schwabApiExecutor,
                symbol -> priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs),
                prewarmAlertCallback);

        log.debug("[Prewarm] Starting QuotesCache prewarm for {} symbols", allSymbolsToPrewarm.size());
        quotesCache.prewarm(allSymbolsToPrewarm, schwabApiExecutor,
                symbol -> thinkOrSwimAPIs.getQuote(symbol, null),
                prewarmAlertCallback);

        technicalIndicatorPreCalculationService.preCalculateAll(allSymbolsToPrewarm, prewarmAlertCallback);
    }

    /**
     * Runs one screener (by its type), sends a Telegram alert when matches are found and
     * saves the result to Supabase (inserting or updating a custom result). Errors are recorded as alerts, not thrown.
     *
     * @param isCustom       whether to persist as a custom screener result
     * @param customResultId existing custom result ID to update in place, or null
     */
    private void executeSingleScreener(ScreenerConfig screenerConfig, boolean isCustom, Long customResultId) {
        long screenerStartTime = System.currentTimeMillis();

        // Get securities from config
        List<String> securitiesToScan = screenerConfig.getSecurities();
        if (CollectionUtils.isEmpty(securitiesToScan)) {
            executionStateTracker.addAlert(ExecutionAlert.Severity.WARNING,
                    String.format(AlertMessages.SRC_SCREENER_FMT, screenerConfig.getName()),
                    AlertMessages.NO_SECURITIES_CONFIGURED);
            return;
        }

        BiConsumer<String, String> alertCallback = (sourceContext, errorMsg) -> {
            String source = String.format("Screener %s (%s)", screenerConfig.getName(), sourceContext);
            executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, source, errorMsg);
        };

        List<ScreeningResult> screenerResults;
        try {
            // Route to appropriate screener based on type
            screenerResults = switch (screenerConfig.getScreenerType()) {
                case PRICE_DROP -> {
                    TechFilterConditions cond = screenerConfig.getConditions();
                    List<MathExpression> dropRules = extractDropExpressions(cond, 5.0);
                    int days = cond.getLookbackDays() != null ? cond.getLookbackDays() : 0;
                    yield priceDropScreener.screenPriceDrop(securitiesToScan, dropRules, days, alertCallback, screenerConfig.getName());
                }
                case HIGH_52W_DROP -> {
                    TechFilterConditions cond = screenerConfig.getConditions();
                    List<MathExpression> dropRules = extractDropExpressions(cond, 20.0);
                    yield priceDropScreener.screen52WeekHighDrop(securitiesToScan, dropRules, alertCallback, screenerConfig.getName());
                }
                default -> {
                    yield technicalScreener.screenStocks(
                            securitiesToScan,
                            screenerConfig.getFilterChain(),
                            screenerConfig.getFundamentalConditions(),
                            alertCallback,
                            screenerConfig.getName());
                }
            };
        } catch (Exception e) {
            executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR,
                    String.format(AlertMessages.SRC_SCREENER_FMT, screenerConfig.getName()),
                    String.format(AlertMessages.SCREENER_EXEC_FAILED_FMT, e.getMessage()));
            return;
        }

        log.info("[{}] Found {} stocks matching criteria", screenerConfig.getName(), screenerResults.size());

        if (!screenerResults.isEmpty()) {
            log.debug("[{}] Matching stocks: {}", screenerConfig.getName(),
                    screenerResults.stream().map(ScreeningResult::getSymbol)
                            .toList());
            try {
                telegramUtils.sendTechnicalScreenerAlert(screenerConfig.getName(), screenerResults);
            } catch (Exception e) {
                executionStateTracker.addAlert(ExecutionAlert.Severity.WARNING,
                        String.format(AlertMessages.SRC_SCREENER_FMT, screenerConfig.getName()),
                        AlertMessages.TELEGRAM_SEND_FAILED);
            }
        }

        // Save screener result
        long screenerExecutionTime = System.currentTimeMillis() - screenerStartTime;
        Map<String, Object> resolvedFilterConfig = screenerConfig.getFilterConfig();

        ScreenerExecutionResult scrResult = ScreenerExecutionResult.builder()
                .screenerId(screenerConfig.getName())
                .screenerName(screenerConfig.getName())
                .executionTimeMs(screenerExecutionTime)
                .resultsFound(screenerResults.size())
                .results(screenerResults)
                .filterConfig(resolvedFilterConfig)
                .build();
        try {
            if (isCustom) {
                if (customResultId != null && customResultId > 0) {
                    customScreenerRepository.updateCustomScreenerResult(customResultId, scrResult);
                    log.debug("[{}] Updated custom screener result in Supabase: id={}", screenerConfig.getName(), customResultId);
                } else {
                    customScreenerRepository.saveCustomScreenerResult(scrResult);
                    log.debug("[{}] Saved custom screener result to Supabase", screenerConfig.getName());
                }
            } else {
                screenerResultRepository.saveScreenerResult(scrResult);
                log.debug("[{}] Saved global screener result to Supabase", screenerConfig.getName());
            }
        } catch (Exception e) {
            executionStateTracker.addAlert(ExecutionAlert.Severity.WARNING,
                    String.format(AlertMessages.SRC_SCREENER_FMT, screenerConfig.getName()),
                    AlertMessages.SAVE_SCREENER_RESULT_FAILED);
        }
    }

    /**
     * Extracts DROP_PCT math expressions from the conditions, falling back to a
     * default threshold expression when none are configured.
     */
    private List<MathExpression> extractDropExpressions(
            TechFilterConditions cond, double defaultThreshold) {

        List<MathExpression> expressions = new ArrayList<>();
        if (cond.getFilterExpressions() != null) {
            for (MathExpression expr : cond.getFilterExpressions()) {
                if ("DROP_PCT".equalsIgnoreCase(expr.getLeftVariable())) {
                    expressions.add(expr);
                }
            }
        }
        if (expressions.isEmpty()) {
            expressions.add(MathExpression.builder()
                    .leftVariable("DROP_PCT")
                    .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                    .rightVariable(String.valueOf(defaultThreshold))
                    .build());
        }
        return expressions;
    }
}
