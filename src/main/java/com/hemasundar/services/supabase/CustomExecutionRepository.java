package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Repository for storing, updating, retrieving, and deleting custom options
 * strategy execution results in Supabase ({@code custom_execution_results}).
 */
@Log4j2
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
            ObjectMapper mapper = client.getObjectMapper();
            String payload = mapper.writeValueAsString(buildPayloadNode(mapper, result, securities, false));
            SupabaseResponse response = client.post(CUSTOM_EXECUTION_RESULTS_PATH, "return=minimal", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 201) {
                log.debug("Saved custom execution result: {} with {} trades",
                        result.getStrategyName(), result.getTradesFound());
            } else {
                throw new IOException(String.format("Failed to save custom execution result: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }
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
            ObjectMapper mapper = client.getObjectMapper();
            String payload = mapper.writeValueAsString(buildPayloadNode(mapper, result, securities, true));
            SupabaseResponse response = client.patch(
                    CUSTOM_EXECUTION_RESULTS_PATH + "?id=eq." + id, "return=representation", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 204) {
                String responseBody = StringUtils.defaultString(response.body());
                if (responseBody.startsWith("[") && "[]".equals(responseBody.trim())) {
                    log.warn("Custom execution result id={} not found for update, falling back to insert", id);
                    saveCustomExecutionResult(result, securities);
                } else {
                    log.debug("Updated custom execution result: id={} {} with {} trades",
                            id, result.getStrategyName(), result.getTradesFound());
                }
            } else {
                throw new IOException(String.format("Failed to update custom execution result id=%d: %d. Body: %s",
                        id, statusCode, StringUtils.defaultString(response.body())));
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
        try {
            SupabaseResponse response = client.get(
                    CUSTOM_EXECUTION_RESULTS_PATH + "?order=created_at.desc&limit=" + limit);

            int statusCode = response.statusCode();
            if (statusCode != 200) {
                throw new IOException("Failed to retrieve custom executions: " + statusCode);
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode rootArray = mapper.readTree(response.body());
            List<StrategyResult> results = new ArrayList<>();
            for (JsonNode node : rootArray) {
                results.add(parseCustomExecutionResult(mapper, node));
            }

            log.debug("Retrieved {} custom execution results from database", results.size());
            return results;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve custom executions: " + e.getMessage(), e);
        }
    }

    /**
     * Deletes a custom execution result row by its database primary key.
     *
     * @param id record primary key to delete
     * @throws IOException if the Supabase delete request fails
     */
    public void deleteCustomExecution(String id) throws IOException {
        try {
            SupabaseResponse response = client.delete(CUSTOM_EXECUTION_RESULTS_PATH + "?id=eq." + id);
            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 204) {
                log.debug("Deleted custom execution result with id={}", id);
            } else {
                throw new IOException(String.format(
                        "Failed to delete custom execution result id=%s: %d. Body: %s",
                        id, statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to delete custom execution result: " + e.getMessage(), e);
        }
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
                    : (node.hasNonNull("executed_at") ? node.get("executed_at").asText() : Instant.now().toString());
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
