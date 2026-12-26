package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.MapUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository for persisting and querying latest options strategy execution results
 * in Supabase ({@code latest_strategy_results}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StrategyResultRepository {
    private static final String LATEST_STRATEGY_RESULTS_PATH = "/rest/v1/latest_strategy_results";

    private final SupabaseClient client;

    /**
     * Upserts the latest execution result for a single predefined strategy.
     *
     * @param result strategy result to save
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveStrategyResult(StrategyResult result) throws IOException {
        try {
            ObjectMapper mapper = client.getObjectMapper();
            ObjectNode payloadNode = mapper.createObjectNode();
            payloadNode.put("strategy_id", result.getStrategyId());
            payloadNode.put("strategy_name", result.getStrategyName());
            payloadNode.put("execution_time_ms", result.getExecutionTimeMs());
            payloadNode.put("trades_found", result.getTradesFound());
            payloadNode.set("trades", mapper.valueToTree(result.getTrades()));
            payloadNode.put("updated_at", Instant.now().toString());

            if (MapUtils.isNotEmpty(result.getFilterConfig())) {
                payloadNode.set("filter_config", mapper.valueToTree(result.getFilterConfig()));
            }

            SupabaseClient.postJson(
                    client, LATEST_STRATEGY_RESULTS_PATH, "resolution=merge-duplicates", payloadNode, "save strategy result");
            log.debug("Successfully saved strategy result: {} with {} trades",
                    result.getStrategyId(), result.getTradesFound());
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to save strategy result: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves all latest strategy results from Supabase ordered most recent first.
     *
     * @return list of latest {@link StrategyResult} entries
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<StrategyResult> getAllLatestStrategyResults() throws IOException {
        List<StrategyResult> results = SupabaseClient.getList(
                client,
                LATEST_STRATEGY_RESULTS_PATH + "?select=*&order=updated_at.desc",
                "strategy results",
                this::parseStrategyResult);
        log.debug("Retrieved {} strategy results from database", results.size());
        return results;
    }

    /**
     * Maps a {@code latest_strategy_results} row to a {@link StrategyResult}, extracting the strategy type
     * from {@code filter_config.strategyType} when present.
     *
     * @throws IOException if a required column is missing or malformed
     */
    private StrategyResult parseStrategyResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String strategyId = node.get("strategy_id").asText();
            String strategyName = node.get("strategy_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int tradesFound = node.get("trades_found").asInt();

            List<Trade> trades = mapper.readerForListOf(Trade.class).readValue(node.get("trades"));
            Instant updatedAt = Instant.parse(node.get("updated_at").asText());

            Map<String, Object> filterConfig = null;
            String strategyType = null;
            JsonNode filterNode = node.get("filter_config");
            if (filterNode != null && !filterNode.isNull()) {
                filterConfig = mapper.convertValue(filterNode, new TypeReference<HashMap<String, Object>>() {});
                if (filterConfig.get("strategyType") instanceof String st) {
                    strategyType = st;
                }
            }

            return StrategyResult.builder()
                    .strategyId(strategyId)
                    .strategyName(strategyName)
                    .strategyType(strategyType)
                    .executionTimeMs(executionTimeMs)
                    .tradesFound(tradesFound)
                    .trades(trades)
                    .updatedAt(updatedAt)
                    .filterConfig(filterConfig)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse strategy result: " + e.getMessage(), e);
        }
    }
}
