package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ScreenerExecutionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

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
        ObjectNode payloadNode = ExecutionResultCodecs.buildScreenerPayload(
                client.getObjectMapper(), result, true, "updated_at");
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
                (mapper, node) -> ExecutionResultCodecs.parseScreenerResult(mapper, node, false, "screener result"));
        log.debug("Retrieved {} screener results from database", results.size());
        return results;
    }
}
