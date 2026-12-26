package com.hemasundar.services;

import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.technical.ScreeningResult;
import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Mutable per-strategy accumulator used across the inverted symbol-to-strategy micro-batch pipeline.
 */
final class StrategyExecutionContext {

    final int index;
    final OptionsConfig config;
    final Long customResultId;
    final boolean isCustomExecution;
    final long strategyStartTime = System.currentTimeMillis();
    final Map<String, ScreeningResult> techResultsMap = new HashMap<>();
    final Map<String, List<TradeSetup>> allTrades = new LinkedHashMap<>();
    List<String> targetSecurities = Collections.emptyList();
    int remainingSymbols;
    boolean evaluatedAtLeastOneSymbol;
    boolean failedDuringPrep;
    boolean finalized;
    StrategyResult result;

    /**
     * Creates a context for one strategy run.
     *
     * @param index             position of the strategy in the execution request
     * @param config            resolved strategy configuration
     * @param customResultId    existing custom result ID to update in place, or null
     * @param isCustomExecution whether this is a one-off custom execution
     */
    StrategyExecutionContext(int index, OptionsConfig config, Long customResultId, boolean isCustomExecution) {
        this.index = index;
        this.config = config;
        this.customResultId = customResultId;
        this.isCustomExecution = isCustomExecution;
    }

    /**
     * Records a symbol's trades into {@code allTrades}: sorts by return on risk (descending), keeps the top
     * {@code maxTradesToSend} and groups them by expiry under keys {@code SYMBOL_expiryDate}.
     * No-op when {@code trades} is empty.
     *
     * @param symbol ticker symbol
     * @param trades trades found for the symbol
     */
    void recordSymbolTrades(String symbol, List<TradeSetup> trades) {
        if (CollectionUtils.isEmpty(trades)) {
            return;
        }
        List<TradeSetup> mutableTrades = new ArrayList<>(trades);
        mutableTrades.sort((t1, t2) -> Double.compare(t2.getReturnOnRisk(), t1.getReturnOnRisk()));

        int maxTradesToSend = config.getMaxTradesToSend();
        List<TradeSetup> topTrades = mutableTrades.size() > maxTradesToSend
                ? mutableTrades.subList(0, maxTradesToSend)
                : mutableTrades;

        Map<String, List<TradeSetup>> tradesByExpiry = topTrades.stream()
                .collect(Collectors.groupingBy(
                        TradeSetup::getExpiryDate,
                        LinkedHashMap::new,
                        Collectors.toList()));

        for (Map.Entry<String, List<TradeSetup>> entry : tradesByExpiry.entrySet()) {
            allTrades.put(symbol + "_" + entry.getKey(), entry.getValue());
        }
    }
}
