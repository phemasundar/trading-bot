package com.hemasundar.services;

import com.hemasundar.cache.QuotesCache;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import com.hemasundar.events.StrategyExecutionCompletedEvent;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import com.hemasundar.services.supabase.CustomExecutionRepository;
import com.hemasundar.services.supabase.StrategyResultRepository;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.utils.TelegramUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Finalizes an executed options strategy by constructing {@link StrategyResult},
 * enriching technical indicator summaries, dispatching Telegram alerts,
 * persisting results to Supabase, and publishing trade-history completion events.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StrategyResultFinalizer {

    private final StrategyResultRepository strategyResultRepository;
    private final CustomExecutionRepository customExecutionRepository;
    private final TelegramUtils telegramUtils;
    private final ApplicationEventPublisher eventPublisher;
    private final ExecutionStateTracker executionStateTracker;
    private final QuotesCache quotesCache;

    /**
     * Finalizes a strategy run and releases the mutable trade/screening maps regardless of outcome.
     *
     * @param config            strategy configuration
     * @param allTrades         collected trade setups grouped by {@code symbol_expiry}
     * @param techResultsMap    technical screening summaries keyed by symbol
     * @param executionTimeMs   wall-clock elapsed duration in milliseconds
     * @param isCustomExecution true when launched as a manual custom execution
     * @param customResultId    optional existing custom result row ID to update in-place
     * @return finalized {@link StrategyResult}, or {@code null} if an unexpected error aborted finalization
     */
    public StrategyResult finalizeStrategy(
            OptionsConfig config,
            Map<String, List<TradeSetup>> allTrades,
            Map<String, ScreeningResult> techResultsMap,
            long executionTimeMs,
            boolean isCustomExecution,
            Long customResultId) {
        try {
            if (config.hasTechnicalFilter() && config.getFilter() != null) {
                config.getFilter().setTechnicalFilterSummary(
                        config.getTechnicalFilterChain().getConditions() != null
                                ? config.getTechnicalFilterChain().getConditions().getSummary()
                                : null);
            }

            StrategyResult result = StrategyResult.fromTrades(
                    config.getStrategyId(),
                    config.getName(),
                    allTrades,
                    executionTimeMs,
                    config.getFilter(),
                    config.getDescriptionFile(),
                    symbol -> {
                        QuoteData quoteData = quotesCache != null ? quotesCache.get(symbol) : null;
                        return (quoteData != null && quoteData.getReference() != null)
                                ? quoteData.getReference().getDescription()
                                : null;
                    });

            if (techResultsMap != null && !techResultsMap.isEmpty()) {
                for (Trade trade : result.getTrades()) {
                    ScreeningResult sr = techResultsMap.get(trade.getSymbol());
                    if (sr != null) {
                        trade.setTechIndicators(sr.getAllTechnicalIndicatorsSummary());
                    }
                }
            }

            if (!allTrades.isEmpty()) {
                try {
                    telegramUtils.sendTradeAlerts(result);
                } catch (Exception e) {
                    executionStateTracker.addAlert(ExecutionAlert.Severity.WARNING, config.getName(),
                            AlertMessages.TELEGRAM_SEND_FAILED);
                }
            }

            persistResult(config, result, isCustomExecution, customResultId);

            if (result.getTradesFound() > 0) {
                try {
                    eventPublisher.publishEvent(
                            new StrategyExecutionCompletedEvent(result, isCustomExecution));
                } catch (Exception e) {
                    log.error("[{}] Failed to publish strategy execution completed event: {}",
                            config.getName(), e.getMessage());
                    executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                            AlertMessages.SAVE_HISTORICAL_TRADES_FAILED + ": "
                                    + config.getName() + " (" + e.getMessage() + ")");
                }
            }

            return result;
        } catch (Throwable t) {
            log.error("Error finalizing strategy {}: {}", config.getName(), t.getMessage(), t);
            if (isCustomExecution) {
                executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                        String.format("Error executing %s: %s", config.getName(), t.getMessage()));
            }
            return null;
        } finally {
            if (allTrades != null) {
                allTrades.clear();
            }
            if (techResultsMap != null) {
                techResultsMap.clear();
            }
        }
    }

    /**
     * Persists a finalized {@link StrategyResult} to {@code latest_strategy_results} for standard
     * runs, or inserts/updates {@code custom_execution_results} for custom runs, recording an
     * execution alert if persistence throws {@link IOException}.
     *
     * @param config            strategy execution configuration
     * @param result            finalized result payload to persist
     * @param isCustomExecution {@code true} when triggered as a custom execution
     * @param customResultId    existing custom result ID to update, or {@code null} to insert
     */
    private void persistResult(
            OptionsConfig config,
            StrategyResult result,
            boolean isCustomExecution,
            Long customResultId) {
        if (!isCustomExecution) {
            try {
                strategyResultRepository.saveStrategyResult(result);
                log.debug("[{}] Saved strategy result to database", config.getName());
            } catch (IOException e) {
                executionStateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_SUPABASE,
                        AlertMessages.SAVE_STRATEGY_RESULT_FAILED + " (" + e.getMessage() + ")");
            }
            return;
        }

        try {
            if (customResultId != null && customResultId > 0) {
                customExecutionRepository.updateCustomExecutionResult(customResultId, result);
                log.debug("Updated custom execution result in Supabase: id={}", customResultId);
            } else {
                customExecutionRepository.saveCustomExecutionResult(result);
                log.debug("Saved custom execution result to Supabase: {}", config.getName());
            }
        } catch (IOException e) {
            executionStateTracker.addAlert(ExecutionAlert.Severity.WARNING, AlertMessages.SRC_SUPABASE,
                    customResultId != null && customResultId > 0
                            ? AlertMessages.UPDATE_CUSTOM_RESULT_FAILED
                            : AlertMessages.SAVE_CUSTOM_RESULT_FAILED);
        }
    }
}
