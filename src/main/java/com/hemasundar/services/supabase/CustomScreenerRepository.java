package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.technical.TechnicalScreener.ScreeningResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository for storing, updating, retrieving, and deleting custom manual
 * technical screener executions in Supabase ({@code custom_screener_results}).
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class CustomScreenerRepository {
    private static final String CUSTOM_SCREENER_RESULTS_PATH = "/rest/v1/custom_screener_results";

    private final SupabaseClient client;

    /**
     * Saves a custom screener execution result along with the request parameters needed
     * to restore filters in the UI.
     *
     * @param result        the screener execution result
     * @param securities    list of scanned ticker symbols
     * @param requestParams original request parameters map
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveCustomScreenerResult(
            ScreenerExecutionResult result, List<String> securities, Map<String, Object> requestParams) throws IOException {
        try {
            ObjectMapper mapper = client.getObjectMapper();
            String payload = mapper.writeValueAsString(buildPayloadNode(mapper, result, securities, requestParams, false));
            SupabaseResponse response = client.post(CUSTOM_SCREENER_RESULTS_PATH, "return=minimal", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 201) {
                log.debug("Saved custom screener result: {} with {} results",
                        result.getScreenerName(), result.getResultsFound());
            } else {
                throw new IOException(String.format("Failed to save custom screener result: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to save custom screener result: " + e.getMessage(), e);
        }
    }

    /**
     * Updates an existing custom screener execution result in Supabase by its database ID,
     * falling back to an insert if the record no longer exists.
     *
     * @param id            record primary key to update
     * @param result        updated {@link ScreenerExecutionResult}
     * @param securities    list of scanned ticker symbols
     * @param requestParams original request parameters map
     * @throws IOException if serialization or the Supabase update request fails
     */
    public void updateCustomScreenerResult(
            Long id, ScreenerExecutionResult result, List<String> securities, Map<String, Object> requestParams) throws IOException {
        try {
            ObjectMapper mapper = client.getObjectMapper();
            String payload = mapper.writeValueAsString(buildPayloadNode(mapper, result, securities, requestParams, true));
            SupabaseResponse response = client.patch(
                    CUSTOM_SCREENER_RESULTS_PATH + "?id=eq." + id, "return=representation", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 204) {
                String responseBody = StringUtils.defaultString(response.body());
                if (responseBody.startsWith("[") && "[]".equals(responseBody.trim())) {
                    log.warn("Custom screener result id={} not found for update, falling back to insert", id);
                    saveCustomScreenerResult(result, securities, requestParams);
                } else {
                    log.debug("Updated custom screener result: id={} {} with {} results",
                            id, result.getScreenerName(), result.getResultsFound());
                }
            } else {
                throw new IOException(String.format("Failed to update custom screener result id=%d: %d. Body: %s",
                        id, statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to update custom screener result: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves the most recent custom screener execution results ordered newest-first.
     *
     * @param limit maximum number of rows to fetch
     * @return list of parsed {@link ScreenerExecutionResult} records
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<ScreenerExecutionResult> getRecentCustomScreenerExecutions(int limit) throws IOException {
        try {
            SupabaseResponse response = client.get(
                    CUSTOM_SCREENER_RESULTS_PATH + "?order=created_at.desc&limit=" + limit);

            int statusCode = response.statusCode();
            if (statusCode != 200) {
                throw new IOException("Failed to retrieve custom screener executions: " + statusCode);
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode rootArray = mapper.readTree(response.body());
            List<ScreenerExecutionResult> results = new ArrayList<>();
            for (JsonNode node : rootArray) {
                results.add(parseCustomScreenerResult(mapper, node));
            }

            log.debug("Retrieved {} custom screener execution results from database", results.size());
            return results;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve custom screener executions: " + e.getMessage(), e);
        }
    }

    /**
     * Deletes a custom screener execution result by its database ID.
     *
     * @param id database primary key
     * @throws IOException if the Supabase delete request fails
     */
    public void deleteCustomScreenerExecution(String id) throws IOException {
        try {
            SupabaseResponse response = client.delete(CUSTOM_SCREENER_RESULTS_PATH + "?id=eq." + id);
            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 204) {
                log.debug("Deleted custom screener result with id={}", id);
            } else {
                throw new IOException(String.format(
                        "Failed to delete custom screener result id=%s: %d. Body: %s",
                        id, statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to delete custom screener result: " + e.getMessage(), e);
        }
    }

    private ObjectNode buildPayloadNode(
            ObjectMapper mapper,
            ScreenerExecutionResult result,
            List<String> securities,
            Map<String, Object> requestParams,
            boolean includeCreatedAt) {
        ObjectNode payloadNode = mapper.createObjectNode();
        payloadNode.put("screener_name", result.getScreenerName());
        payloadNode.put("execution_time_ms", result.getExecutionTimeMs());
        payloadNode.put("results_found", result.getResultsFound());
        payloadNode.set("results", mapper.valueToTree(result.getResults()));

        if (MapUtils.isNotEmpty(requestParams)) {
            payloadNode.set("request_params", mapper.convertValue(requestParams, ObjectNode.class));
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

    private ScreenerExecutionResult parseCustomScreenerResult(ObjectMapper mapper, JsonNode node) throws IOException {
        try {
            String screenerName = node.get("screener_name").asText();
            long executionTimeMs = node.get("execution_time_ms").asLong();
            int resultsFound = node.get("results_found").asInt();

            List<ScreeningResult> results = mapper.readerForListOf(ScreeningResult.class).readValue(node.get("results"));
            Instant createdAt = Instant.parse(node.get("created_at").asText());

            Map<String, Object> requestParams = null;
            JsonNode requestParamsNode = node.get("request_params");
            if (requestParamsNode != null && !requestParamsNode.isNull()) {
                requestParams = mapper.convertValue(requestParamsNode, new TypeReference<HashMap<String, Object>>() {});
            }

            return ScreenerExecutionResult.builder()
                    .screenerId(String.valueOf(node.get("id").asLong()))
                    .screenerName(screenerName)
                    .executionTimeMs(executionTimeMs)
                    .resultsFound(resultsFound)
                    .results(results)
                    .updatedAt(createdAt)
                    .requestParams(requestParams)
                    .filterConfig(requestParams)
                    .build();
        } catch (Exception e) {
            throw new IOException("Failed to parse custom screener result: " + e.getMessage(), e);
        }
    }
}
