package com.hemasundar.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.hemasundar.technical.ScreeningResult;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Result of a technical screener execution.
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class ScreenerExecutionResult {
    private String screenerId;
    private String screenerName;
    private long executionTimeMs;
    private int resultsFound;
    private List<ScreeningResult> results;
    private Instant updatedAt;

    /**
     * Filter configuration for this screener (parameters, target securities, technical/fundamental rules).
     * Persisted in JSONB column {@code filter_config} for both standard and custom screeners.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, Object> filterConfig;
}
