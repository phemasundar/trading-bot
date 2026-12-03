package com.hemasundar.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Value;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;
import java.util.Map;

/**
 * Request payload for {@code POST /api/execute/custom} carrying ad-hoc strategy filters,
 * technical filter overrides, ticker universe selection, and optional in-place update ID.
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class CustomExecuteRequest {
    @NotBlank(message = "strategyType is required")
    @Size(max = 64, message = "strategyType must not exceed 64 characters")
    private String strategyType;
    private String securitiesFile; // e.g., "portfolio, top100"
    private String securities;     // e.g., "AAPL, MSFT, GOOG"
    @Size(max = 100, message = "alias must not exceed 100 characters")
    private String alias;
    @Positive(message = "maxTradesToSend must be positive")
    private Integer maxTradesToSend;
    private Map<String, Object> filter;
    private Map<String, Object> technicalFilters;
    @Positive(message = "customResultId must be positive")
    private Long customResultId;
}
