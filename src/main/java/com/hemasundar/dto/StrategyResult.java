package com.hemasundar.dto;

import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.utils.JavaUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Represents the result of executing a single trading strategy.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Slf4j
public class StrategyResult {

    /**
     * Unique identifier for the strategy (e.g., "strategy_0")
     */
    private String strategyId;

    /**
     * Display name/alias of the strategy
     */
    private String strategyName;

    /**
     * Type of trading strategy (e.g., "LONG_CALL_LEAP")
     */
    private String strategyType;

    /**
     * Execution time for this strategy in milliseconds
     */
    private long executionTimeMs;

    /**
     * Number of trades found by this strategy
     */
    private int tradesFound;

    /**
     * List of trades found by this strategy
     */
    private List<Trade> trades;

    /**
     * Timestamp when this result was last updated (from database)
     */
    private Instant updatedAt;

    /**
     * Filter configuration map used during this execution, persisted directly as JSONB
     * in Supabase and returned as structured JSON to the UI.
     */
    private Map<String, Object> filterConfig;

    /**
     * The filename of the markdown description for this strategy.
     */
    private String descriptionFile;

    /**
     * Builds a StrategyResult from a trades map (symbol_expiry → TradeSetup list).
     * Shared by StrategyExecutionService and SampleTestNG (TestNG).
     *
     * @param strategyId      unique identifier (alias + termType + securitiesFile)
     * @param strategyName    display name of the strategy (alias only)
     * @param allTrades       map of "SYMBOL_expiryDate" → List of TradeSetup
     * @param executionTimeMs time taken to execute the strategy
     * @param filter          the filter config used
     * @param descriptionFile the markdown description filename
     * @return StrategyResult ready for Supabase persistence
     */
    public static StrategyResult fromTrades(String strategyId,
            String strategyName,
            Map<String, List<TradeSetup>> allTrades,
            long executionTimeMs,
            OptionsStrategyFilter filter,
            String descriptionFile) {
        return fromTrades(strategyId, strategyName, allTrades, executionTimeMs, filter, descriptionFile, s -> null);
    }

    /**
     * Builds a StrategyResult from a trades map with an optional company name resolver per symbol.
     *
     * @param strategyId          unique identifier
     * @param strategyName        display name of the strategy
     * @param allTrades           map of {@code "SYMBOL_expiryDate"} to {@link TradeSetup} list
     * @param executionTimeMs     time taken to execute the strategy
     * @param filter              the filter config used
     * @param descriptionFile     markdown description filename
     * @param companyNameResolver function resolving optional company descriptions from symbol
     * @return StrategyResult ready for Supabase persistence
     */
    public static StrategyResult fromTrades(String strategyId,
            String strategyName,
            Map<String, List<TradeSetup>> allTrades,
            long executionTimeMs,
            OptionsStrategyFilter filter,
            String descriptionFile,
            Function<String, String> companyNameResolver) {
        String stratType = filter != null ? filter.getStrategyType() : null;
        Function<String, String> resolver = companyNameResolver != null ? companyNameResolver : s -> null;
        List<Trade> tradeDTOs = new ArrayList<>();
        for (Map.Entry<String, List<TradeSetup>> entry : allTrades.entrySet()) {
            String key = entry.getKey();
            String symbol = key.contains("_") ? key.substring(0, key.indexOf("_")) : key;
            String companyName = resolver.apply(symbol);
            for (TradeSetup setup : entry.getValue()) {
                Trade trade = Trade.fromTradeSetup(setup, symbol, companyName);
                if (trade.getStrategyType() == null && stratType != null) {
                    trade.setStrategyType(stratType);
                }
                tradeDTOs.add(trade);
            }
        }

        // Convert filter to a structured map for persistence
        Map<String, Object> filterMap = null;
        if (filter != null) {
            try {
                filterMap = JavaUtils.convertObjectToMap(filter);
            } catch (Exception e) {
                log.warn("Failed to convert filter config to map: {}", e.getMessage());
            }
        }

        return StrategyResult.builder()
                .strategyId(strategyId)
                .strategyName(strategyName)
                .strategyType(stratType)
                .executionTimeMs(executionTimeMs)
                .tradesFound(tradeDTOs.size())
                .trades(tradeDTOs)
                .filterConfig(filterMap)
                .descriptionFile(descriptionFile)
                .build();
    }
}
