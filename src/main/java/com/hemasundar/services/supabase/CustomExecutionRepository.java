package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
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
     * @param result custom strategy execution result
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveCustomExecutionResult(StrategyResult result) throws IOException {
        try {
            ObjectNode payloadNode = ExecutionResultCodecs.buildStrategyPayload(
                    client.getObjectMapper(), result, false, null);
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
     * @param id     primary key of the existing custom result row
     * @param result updated {@link StrategyResult}
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void updateCustomExecutionResult(Long id, StrategyResult result) throws IOException {
        try {
            ObjectNode payloadNode = ExecutionResultCodecs.buildStrategyPayload(
                    client.getObjectMapper(), result, false, "created_at");
            if (SupabaseClient.patchByIdOrInsert(client, CUSTOM_EXECUTION_RESULTS_PATH, id, payloadNode,
                    "custom execution result", () -> saveCustomExecutionResult(result))) {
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
                (mapper, node) -> ExecutionResultCodecs.parseStrategyResult(mapper, node, true, "custom execution result"));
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
}
