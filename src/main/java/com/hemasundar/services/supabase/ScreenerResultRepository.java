package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.technical.TechnicalScreener.ScreeningResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Repository for persisting and retrieving latest technical screener results
 * in Supabase ({@code latest_screener_results}).
 */
@Log4j2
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
        try {
            ObjectMapper mapper = client.getObjectMapper();
            ObjectNode payloadNode = mapper.createObjectNode();
            payloadNode.put("screener_id", result.getScreenerId());
            payloadNode.put("screener_name", result.getScreenerName());
            payloadNode.put("execution_time_ms", result.getExecutionTimeMs());
            payloadNode.put("results_found", result.getResultsFound());
            payloadNode.set("results", mapper.valueToTree(result.getResults()));
            payloadNode.put("updated_at", Instant.now().toString());

            String payload = mapper.writeValueAsString(payloadNode);
            SupabaseResponse response = client.post(
                    LATEST_SCREENER_RESULTS_PATH, "resolution=merge-duplicates", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 201) {
                log.debug("Successfully saved screener result: {} finding {} stocks",
                        result.getScreenerId(), result.getResultsFound());
            } else {
                throw new IOException(String.format(
                        "Failed to save screener result: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to save screener result: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves all latest screener results from Supabase ordered most recent first.
     *
     * @return list of latest {@link ScreenerExecutionResult} entries
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<ScreenerExecutionResult> getAllLatestScreenerResults() throws IOException {
        try {
            SupabaseResponse response = client.get(
                    LATEST_SCREENER_RESULTS_PATH + "?select=*&order=updated_at.desc");

            int statusCode = response.statusCode();
            if (statusCode == 200) {
                String body = StringUtils.defaultString(response.body());
                if (StringUtils.isEmpty(body) || "[]".equals(body)) {
                    log.debug("No screener results found in database");
                    return Collections.emptyList();
                }

                ObjectMapper mapper = client.getObjectMapper();
                JsonNode arrayNode = mapper.readTree(body);
                List<ScreenerExecutionResult> results = new ArrayList<>();
                for (JsonNode node : arrayNode) {
                    results.add(parseScreenerResult(mapper, node));
                }

                log.debug("Retrieved {} screener results from database", results.size());
                return results;
            }
            throw new IOException(String.format(
                    "Failed to retrieve screener results: %d. Body: %s",
                    statusCode, StringUtils.defaultString(response.body())));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve screener results: " + e.getMessage(), e);
        }
    }

    private ScreenerExecutionResult parseScreenerResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String screenerId = node.get("screener_id").asText();
            String screenerName = node.get("screener_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int resultsFound = node.get("results_found").asInt();

            List<ScreeningResult> results = mapper.readerForListOf(ScreeningResult.class).readValue(node.get("results"));
            Instant updatedAt = Instant.parse(node.get("updated_at").asText());

            return ScreenerExecutionResult.builder()
                    .screenerId(screenerId)
                    .screenerName(screenerName)
                    .executionTimeMs(executionTimeMs)
                    .resultsFound(resultsFound)
                    .results(results)
                    .updatedAt(updatedAt)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse screener result: " + e.getMessage(), e);
        }
    }
}
