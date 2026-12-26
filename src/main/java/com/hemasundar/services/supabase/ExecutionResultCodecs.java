package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import com.hemasundar.technical.ScreeningResult;
import lombok.experimental.UtilityClass;
import org.apache.commons.collections4.MapUtils;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared JSON payload builders and row parsers for strategy and screener execution result
 * repositories ({@code latest_*} and {@code custom_*} tables).
 */
@UtilityClass
class ExecutionResultCodecs {

    private static final TypeReference<HashMap<String, Object>> FILTER_CONFIG_TYPE = new TypeReference<>() {};

    /**
     * Serializes a {@link StrategyResult} into a PostgREST JSON payload.
     *
     * @param mapper          Jackson mapper from {@link SupabaseClient}
     * @param result          strategy execution result to serialize
     * @param includeId       when {@code true}, writes {@code strategy_id}
     * @param timestampColumn optional timestamp field to stamp with {@link Instant#now()} (nullable)
     * @return populated JSON object node
     */
    static ObjectNode buildStrategyPayload(
            ObjectMapper mapper, StrategyResult result, boolean includeId, String timestampColumn) {
        ObjectNode node = mapper.createObjectNode();
        if (includeId) {
            node.put("strategy_id", result.getStrategyId());
        }
        node.put("strategy_name", result.getStrategyName());
        node.put("execution_time_ms", result.getExecutionTimeMs());
        node.put("trades_found", result.getTradesFound());
        node.set("trades", mapper.valueToTree(result.getTrades()));
        if (MapUtils.isNotEmpty(result.getFilterConfig())) {
            node.set("filter_config", mapper.valueToTree(result.getFilterConfig()));
        }
        if (timestampColumn != null) {
            node.put(timestampColumn, Instant.now().toString());
        }
        return node;
    }

    /**
     * Hydrates a {@link StrategyResult} from a Supabase JSON row.
     *
     * @param mapper             Jackson mapper from {@link SupabaseClient}
     * @param node               PostgREST row JSON object
     * @param isCustom           when {@code true}, reads numeric {@code id} and {@code created_at} (fallback now)
     * @param errorLabel         short entity label used in error messages
     * @return hydrated {@link StrategyResult}
     * @throws IOException if required columns are missing or malformed
     */
    static StrategyResult parseStrategyResult(
            ObjectMapper mapper, JsonNode node, boolean isCustom, String errorLabel) throws IOException {
        try {
            String strategyId = isCustom
                    ? String.valueOf(node.get("id").asLong())
                    : node.get("strategy_id").asText();
            List<Trade> trades = mapper.readerForListOf(Trade.class).readValue(node.get("trades"));
            Instant timestamp = isCustom
                    ? parseInstantOrNow(node.get("created_at"))
                    : Instant.parse(node.get("updated_at").asText());

            Map<String, Object> filterConfig = parseFilterConfig(mapper, node.get("filter_config"));
            String strategyType = filterConfig != null && filterConfig.get("strategyType") instanceof String st
                    ? st : null;

            return StrategyResult.builder()
                    .strategyId(strategyId)
                    .strategyName(node.get("strategy_name").asText())
                    .strategyType(strategyType)
                    .executionTimeMs(node.get("execution_time_ms").asLong())
                    .tradesFound(node.get("trades_found").asInt())
                    .trades(trades)
                    .updatedAt(timestamp)
                    .filterConfig(filterConfig)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse " + errorLabel + ": " + e.getMessage(), e);
        }
    }

    /**
     * Serializes a {@link ScreenerExecutionResult} into a PostgREST JSON payload.
     *
     * @param mapper          Jackson mapper from {@link SupabaseClient}
     * @param result          screener execution result to serialize
     * @param includeId       when {@code true}, writes {@code screener_id}
     * @param timestampColumn optional timestamp field to stamp with {@link Instant#now()} (nullable)
     * @return populated JSON object node
     */
    static ObjectNode buildScreenerPayload(
            ObjectMapper mapper, ScreenerExecutionResult result, boolean includeId, String timestampColumn) {
        ObjectNode node = mapper.createObjectNode();
        if (includeId) {
            node.put("screener_id", result.getScreenerId());
        }
        node.put("screener_name", result.getScreenerName());
        node.put("execution_time_ms", result.getExecutionTimeMs());
        node.put("results_found", result.getResultsFound());
        node.set("results", mapper.valueToTree(result.getResults()));
        if (MapUtils.isNotEmpty(result.getFilterConfig())) {
            node.set("filter_config", mapper.valueToTree(result.getFilterConfig()));
        }
        if (timestampColumn != null) {
            node.put(timestampColumn, Instant.now().toString());
        }
        return node;
    }

    /**
     * Hydrates a {@link ScreenerExecutionResult} from a Supabase JSON row.
     *
     * @param mapper     Jackson mapper from {@link SupabaseClient}
     * @param node       PostgREST row JSON object
     * @param isCustom   when {@code true}, reads numeric {@code id} and {@code created_at}
     * @param errorLabel short entity label used in error messages
     * @return hydrated {@link ScreenerExecutionResult}
     * @throws IOException if required columns are missing or malformed
     */
    static ScreenerExecutionResult parseScreenerResult(
            ObjectMapper mapper, JsonNode node, boolean isCustom, String errorLabel) throws IOException {
        try {
            String screenerId = isCustom
                    ? String.valueOf(node.get("id").asLong())
                    : node.get("screener_id").asText();
            List<ScreeningResult> results = mapper.readerForListOf(ScreeningResult.class).readValue(node.get("results"));
            Instant timestamp = Instant.parse(node.get(isCustom ? "created_at" : "updated_at").asText());
            Map<String, Object> filterConfig = parseFilterConfig(mapper, node.get("filter_config"));

            return ScreenerExecutionResult.builder()
                    .screenerId(screenerId)
                    .screenerName(node.get("screener_name").asText())
                    .executionTimeMs(node.get("execution_time_ms").asLong())
                    .resultsFound(node.get("results_found").asInt())
                    .results(results)
                    .filterConfig(filterConfig)
                    .updatedAt(timestamp)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse " + errorLabel + ": " + e.getMessage(), e);
        }
    }

    /** Parses an optional {@code filter_config} JSONB node into a mutable map, or {@code null}. */
    private static Map<String, Object> parseFilterConfig(ObjectMapper mapper, JsonNode filterNode) {
        if (filterNode == null || filterNode.isNull()) {
            return null;
        }
        return mapper.convertValue(filterNode, FILTER_CONFIG_TYPE);
    }

    /** Parses an ISO-8601 timestamp node, defaulting to {@link Instant#now()} if absent or unparseable. */
    private static Instant parseInstantOrNow(JsonNode node) {
        if (node == null || node.isNull()) {
            return Instant.now();
        }
        try {
            return Instant.parse(node.asText());
        } catch (Exception e) {
            return Instant.now();
        }
    }
}
