package com.hemasundar.dto;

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
    private String strategyType;
    private String securitiesFile; // e.g., "portfolio, top100"
    private String securities;     // e.g., "AAPL, MSFT, GOOG"
    private String alias;
    private Integer maxTradesToSend;
    private Map<String, Object> filter;
    private Map<String, Object> technicalFilters;
    private Long customResultId;
}
