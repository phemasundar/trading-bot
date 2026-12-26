package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.StrategyResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Repository for persisting and querying latest options strategy execution results
 * in Supabase ({@code latest_strategy_results}).
 */
@Slf4j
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
            ObjectNode payloadNode = ExecutionResultCodecs.buildStrategyPayload(
                    client.getObjectMapper(), result, true, "updated_at");
            SupabaseClient.postJson(
                    client, LATEST_STRATEGY_RESULTS_PATH, "resolution=merge-duplicates", payloadNode, "save strategy result");
            log.debug("Successfully saved strategy result: {} with {} trades",
                    result.getStrategyId(), result.getTradesFound());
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
        List<StrategyResult> results = SupabaseClient.getList(
                client,
                LATEST_STRATEGY_RESULTS_PATH + "?select=*&order=updated_at.desc",
                "strategy results",
                (mapper, node) -> ExecutionResultCodecs.parseStrategyResult(mapper, node, false, "strategy result"));
        log.debug("Retrieved {} strategy results from database", results.size());
        return results;
    }
}
