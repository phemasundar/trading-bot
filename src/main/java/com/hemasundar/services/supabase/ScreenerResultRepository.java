package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.technical.ScreeningResult;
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
 * Repository for persisting and retrieving latest technical screener results
 * in Supabase ({@code latest_screener_results}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScreenerResultRepository {
    private static final String LATEST_SCREENER_RESULTS_PATH = "/rest/v1/latest_screener_results";

    private final SupabaseClient client;

    /**
     * Upserts the latest execution result for a single predefined technical screener.
     *
     * @param result screener execution result to save
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveScreenerResult(ScreenerExecutionResult result) throws IOException {
        ObjectMapper mapper = client.getObjectMapper();
        ObjectNode payloadNode = mapper.createObjectNode();
        payloadNode.put("screener_id", result.getScreenerId());
        payloadNode.put("screener_name", result.getScreenerName());
        payloadNode.put("execution_time_ms", result.getExecutionTimeMs());
        payloadNode.put("results_found", result.getResultsFound());
        payloadNode.set("results", mapper.valueToTree(result.getResults()));
        if (MapUtils.isNotEmpty(result.getFilterConfig())) {
            payloadNode.set("filter_config", mapper.valueToTree(result.getFilterConfig()));
        }
        payloadNode.put("updated_at", Instant.now().toString());

        SupabaseClient.postJson(
                client, LATEST_SCREENER_RESULTS_PATH, "resolution=merge-duplicates", payloadNode, "save screener result");
        log.debug("Successfully saved screener result: {} finding {} stocks",
                result.getScreenerId(), result.getResultsFound());
    }

    /**
     * Retrieves all latest screener results from Supabase ordered most recent first.
     *
     * @return list of latest {@link ScreenerExecutionResult} entries
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<ScreenerExecutionResult> getAllLatestScreenerResults() throws IOException {
        List<ScreenerExecutionResult> results = SupabaseClient.getList(
                client,
                LATEST_SCREENER_RESULTS_PATH + "?select=*&order=updated_at.desc",
                "screener results",
                this::parseScreenerResult);
        log.debug("Retrieved {} screener results from database", results.size());
        return results;
    }

    /**
     * Maps a Supabase row to a {@link ScreenerExecutionResult}, hydrating results and optional filter config.
     *
     * @throws IOException if a required field is missing or the row cannot be parsed
     */
    private ScreenerExecutionResult parseScreenerResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String screenerId = node.get("screener_id").asText();
            String screenerName = node.get("screener_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int resultsFound = node.get("results_found").asInt();

            List<ScreeningResult> results = mapper.readerForListOf(ScreeningResult.class).readValue(node.get("results"));
            Instant updatedAt = Instant.parse(node.get("updated_at").asText());

            Map<String, Object> filterConfig = null;
            JsonNode filterConfigNode = node.get("filter_config");
            if (filterConfigNode != null && !filterConfigNode.isNull()) {
                filterConfig = mapper.convertValue(filterConfigNode, new TypeReference<HashMap<String, Object>>() {});
            }

            return ScreenerExecutionResult.builder()
                    .screenerId(screenerId)
                    .screenerName(screenerName)
                    .executionTimeMs(executionTimeMs)
                    .resultsFound(resultsFound)
                    .results(results)
                    .filterConfig(filterConfig)
                    .updatedAt(updatedAt)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse screener result: " + e.getMessage(), e);
        }
    }
}
