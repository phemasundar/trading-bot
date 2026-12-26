package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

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
     * Saves a custom screener execution result along with its {@code filterConfig}
     * so the UI can display Filter Details and restore form filters.
     *
     * @param result the screener execution result (containing optional {@code filterConfig})
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveCustomScreenerResult(ScreenerExecutionResult result) throws IOException {
        ObjectNode payloadNode = ExecutionResultCodecs.buildScreenerPayload(
                client.getObjectMapper(), result, false, null);
        SupabaseClient.postJson(client, CUSTOM_SCREENER_RESULTS_PATH, "return=minimal", payloadNode, "save custom screener result");
        log.debug("Saved custom screener result: {} with {} results",
                result.getScreenerName(), result.getResultsFound());
    }

    /**
     * Updates an existing custom screener execution result in Supabase by its database ID,
     * falling back to an insert if the record no longer exists.
     *
     * @param id     record primary key to update
     * @param result updated {@link ScreenerExecutionResult}
     * @throws IOException if serialization or the Supabase update request fails
     */
    public void updateCustomScreenerResult(Long id, ScreenerExecutionResult result) throws IOException {
        ObjectNode payloadNode = ExecutionResultCodecs.buildScreenerPayload(
                client.getObjectMapper(), result, false, "created_at");
        if (SupabaseClient.patchByIdOrInsert(client, CUSTOM_SCREENER_RESULTS_PATH, id, payloadNode,
                "custom screener result", () -> saveCustomScreenerResult(result))) {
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
                (mapper, node) -> ExecutionResultCodecs.parseScreenerResult(mapper, node, true, "custom screener result"));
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
}
