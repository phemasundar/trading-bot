package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Repository for storing, updating, retrieving, and deleting custom options
 * strategy execution results in Supabase ({@code custom_execution_results}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomExecutionRepository {
    private static final String CUSTOM_EXECUTION_RESULTS_PATH = "/rest/v1/custom_execution_results";

    private final SupabaseClient client;

    /**
     * Persists a new custom strategy execution result to Supabase.
     *
     * @param result     custom strategy execution result
     * @param securities target ticker symbols scanned during the run
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveCustomExecutionResult(StrategyResult result, List<String> securities) throws IOException {
        try {
            ObjectNode payloadNode = buildPayloadNode(client.getObjectMapper(), result, securities, false);
            SupabaseClient.postJson(client, CUSTOM_EXECUTION_RESULTS_PATH, "return=minimal", payloadNode, "save custom execution result");
            log.debug("Saved custom execution result: {} with {} trades",
                    result.getStrategyName(), result.getTradesFound());
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to save custom execution result: " + e.getMessage(), e);
        }
    }

    /**
     * Updates an existing custom execution result in Supabase by its primary key,
     * falling back to an insert if no matching row is found.
     *
     * @param id         primary key of the existing custom result row
     * @param result     updated {@link StrategyResult}
     * @param securities target ticker symbols scanned during the run
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void updateCustomExecutionResult(Long id, StrategyResult result, List<String> securities) throws IOException {
        try {
            ObjectNode payloadNode = buildPayloadNode(client.getObjectMapper(), result, securities, true);
            if (SupabaseClient.patchByIdOrInsert(client, CUSTOM_EXECUTION_RESULTS_PATH, id, payloadNode,
                    "custom execution result", () -> saveCustomExecutionResult(result, securities))) {
                log.debug("Updated custom execution result: id={} {} with {} trades",
                        id, result.getStrategyName(), result.getTradesFound());
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to update custom execution result: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves the most recent custom execution results ordered newest-first.
     *
     * @param limit maximum number of rows to fetch
     * @return list of parsed {@link StrategyResult} records
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<StrategyResult> getRecentCustomExecutions(int limit) throws IOException {
        List<StrategyResult> results = SupabaseClient.getList(
                client,
                CUSTOM_EXECUTION_RESULTS_PATH + "?order=created_at.desc&limit=" + limit,
                "custom executions",
                this::parseCustomExecutionResult);
        log.debug("Retrieved {} custom execution results from database", results.size());
        return results;
    }

    /**
     * Deletes a custom execution result row by its database primary key.
     *
     * @param id record primary key to delete
     * @throws IOException if the Supabase delete request fails
     */
    public void deleteCustomExecution(String id) throws IOException {
        SupabaseClient.deleteById(client, CUSTOM_EXECUTION_RESULTS_PATH, id, "custom execution result");
        log.debug("Deleted custom execution result with id={}", id);
    }

    private ObjectNode buildPayloadNode(
            ObjectMapper mapper, StrategyResult result, List<String> securities, boolean includeCreatedAt) throws IOException {
        ObjectNode payloadNode = mapper.createObjectNode();
        payloadNode.put("strategy_name", result.getStrategyName());
        payloadNode.put("execution_time_ms", result.getExecutionTimeMs());
        payloadNode.put("trades_found", result.getTradesFound());
        payloadNode.set("trades", mapper.valueToTree(result.getTrades()));

        if (StringUtils.isNotEmpty(result.getFilterConfig())) {
            payloadNode.set("filter_config", mapper.readTree(result.getFilterConfig()));
        }

        ArrayNode securitiesArray = mapper.createArrayNode();
        if (securities != null) {
            securities.forEach(securitiesArray::add);
        }
        payloadNode.set("securities", securitiesArray);
        if (includeCreatedAt) {
            payloadNode.put("created_at", Instant.now().toString());
        }
        return payloadNode;
    }

    private StrategyResult parseCustomExecutionResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String strategyName = node.get("strategy_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int tradesFound = node.get("trades_found").asInt();

            List<Trade> trades = mapper.readerForListOf(Trade.class).readValue(node.get("trades"));

            String createdAtStr = node.hasNonNull("created_at")
                    ? node.get("created_at").asText()
                    : Instant.now().toString();
            Instant createdAt;
            try {
                createdAt = Instant.parse(createdAtStr);
            } catch (Exception e) {
                createdAt = Instant.now();
            }

            JsonNode filterNode = node.get("filter_config");
            String filterConfig = (filterNode != null && !filterNode.isNull()) ? filterNode.toString() : null;

            return StrategyResult.builder()
                    .strategyId(String.valueOf(node.get("id").asLong()))
                    .strategyName(strategyName)
                    .executionTimeMs(executionTimeMs)
                    .tradesFound(tradesFound)
                    .trades(trades)
                    .updatedAt(createdAt)
                    .filterConfig(filterConfig)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse custom execution result: " + e.getMessage(), e);
        }
    }
}
