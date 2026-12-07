package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.technical.TechnicalScreener.ScreeningResult;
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
 * Repository for storing, updating, retrieving, and deleting custom manual
 * technical screener executions in Supabase ({@code custom_screener_results}).
 */
@Slf4j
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
        ObjectNode payloadNode = buildPayloadNode(client.getObjectMapper(), result, securities, requestParams, false);
        SupabaseClient.postJson(client, CUSTOM_SCREENER_RESULTS_PATH, "return=minimal", payloadNode, "save custom screener result");
        log.debug("Saved custom screener result: {} with {} results",
                result.getScreenerName(), result.getResultsFound());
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
        ObjectNode payloadNode = buildPayloadNode(client.getObjectMapper(), result, securities, requestParams, true);
        if (SupabaseClient.patchByIdOrInsert(client, CUSTOM_SCREENER_RESULTS_PATH, id, payloadNode,
                "custom screener result", () -> saveCustomScreenerResult(result, securities, requestParams))) {
            log.debug("Updated custom screener result: id={} {} with {} results",
                    id, result.getScreenerName(), result.getResultsFound());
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
        List<ScreenerExecutionResult> results = SupabaseClient.getList(
                client,
                CUSTOM_SCREENER_RESULTS_PATH + "?order=created_at.desc&limit=" + limit,
                "custom screener executions",
                this::parseCustomScreenerResult);
        log.debug("Retrieved {} custom screener execution results from database", results.size());
        return results;
    }

    /**
     * Deletes a custom screener execution result by its database ID.
     *
     * @param id database primary key
     * @throws IOException if the Supabase delete request fails
     */
    public void deleteCustomScreenerExecution(String id) throws IOException {
        SupabaseClient.deleteById(client, CUSTOM_SCREENER_RESULTS_PATH, id, "custom screener result");
        log.debug("Deleted custom screener result with id={}", id);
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
