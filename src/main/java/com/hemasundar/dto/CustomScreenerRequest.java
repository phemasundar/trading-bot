package com.hemasundar.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.Map;

/**
 * Request body for POST /api/execute/custom-screener.
 * Allows the UI to run a one-off technical screener with custom conditions
 * without modifying strategies-config.json.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CustomScreenerRequest {

    /** The screener type enum name, e.g. "RSI_BB_BULLISH_CROSSOVER". */
    @NotBlank(message = "screenerType is required")
    @Size(max = 64, message = "screenerType must not exceed 64 characters")
    String screenerType;

    /** Optional friendly label for the result card. */
    @Size(max = 100, message = "alias must not exceed 100 characters")
    String alias;

    /** Named securities file(s), comma-separated, e.g. "portfolio, top100". */
    String securitiesFile;

    /** Inline ticker list, comma-separated, e.g. "AAPL, MSFT". */
    String securities;

    // ── Technical Filters ──────────────────────────────────────────

    /** 
     * Flexible map of technical filters matching the UI payload structure.
     * e.g., { "RSI": { "condition": { "type": "OVERSOLD" } }, "VOLUME": { "conditions": [ ">= 1000000" ] } }
     */
    Map<String, Object> technicalFilters;

    /**
     * Optional database ID of existing custom screener result to re-execute in place.
     */
    @Positive(message = "customResultId must be positive")
    Long customResultId;
}

