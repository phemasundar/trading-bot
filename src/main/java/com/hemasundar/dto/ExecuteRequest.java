package com.hemasundar.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.List;

/**
 * Request payload for {@code POST /api/execute} specifying zero-based strategy and screener indices to run.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ExecuteRequest {
    @Size(max = 100, message = "strategyIndices must not exceed 100 entries")
    private List<@NotNull(message = "Strategy index must not be null") @PositiveOrZero(message = "Strategy index must be >= 0") Integer> strategyIndices;

    @Size(max = 100, message = "screenerIndices must not exceed 100 entries")
    private List<@NotNull(message = "Screener index must not be null") @PositiveOrZero(message = "Screener index must be >= 0") Integer> screenerIndices;
}
