package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Repository for persisting and querying latest options strategy execution results
 * in Supabase ({@code latest_strategy_results}).
 */
@Log4j2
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

            if (StringUtils.isNotEmpty(result.getFilterConfig())) {
                payloadNode.set("filter_config", mapper.readTree(result.getFilterConfig()));
            }

            String payload = mapper.writeValueAsString(payloadNode);
            SupabaseResponse response = client.post(
                    LATEST_STRATEGY_RESULTS_PATH, "resolution=merge-duplicates", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 201) {
                log.debug("Successfully saved strategy result: {} with {} trades",
                        result.getStrategyId(), result.getTradesFound());
            } else {
                throw new IOException(String.format(
                        "Failed to save strategy result: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }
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
        try {
            SupabaseResponse response = client.get(
                    LATEST_STRATEGY_RESULTS_PATH + "?select=*&order=updated_at.desc");

            int statusCode = response.statusCode();
            if (statusCode == 200) {
                String body = StringUtils.defaultString(response.body());
                if (StringUtils.isEmpty(body) || "[]".equals(body)) {
                    log.debug("No strategy results found in database");
                    return Collections.emptyList();
                }

                ObjectMapper mapper = client.getObjectMapper();
                JsonNode arrayNode = mapper.readTree(body);
                List<StrategyResult> results = new ArrayList<>();
                for (JsonNode node : arrayNode) {
                    results.add(parseStrategyResult(mapper, node));
                }

                log.debug("Retrieved {} strategy results from database", results.size());
                return results;
            }
            throw new IOException(String.format(
                    "Failed to retrieve strategy results: %d. Body: %s",
                    statusCode, StringUtils.defaultString(response.body())));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve strategy results: " + e.getMessage(), e);
        }
    }

    private StrategyResult parseStrategyResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String strategyId = node.get("strategy_id").asText();
            String strategyName = node.get("strategy_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int tradesFound = node.get("trades_found").asInt();

            List<Trade> trades = mapper.readerForListOf(Trade.class).readValue(node.get("trades"));
            Instant updatedAt = Instant.parse(node.get("updated_at").asText());

            String filterConfig = null;
            String strategyType = null;
            JsonNode filterNode = node.get("filter_config");
            if (filterNode != null && !filterNode.isNull()) {
                filterConfig = filterNode.toString();
                if (filterNode.has("strategyType")) {
                    strategyType = filterNode.get("strategyType").asText();
                }
            }
            if (strategyType == null && CollectionUtils.isNotEmpty(trades) && trades.get(0).getStrategyType() != null) {
                strategyType = trades.get(0).getStrategyType();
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
