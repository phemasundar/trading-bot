package com.hemasundar.dto;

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
    private List<Integer> strategyIndices;
    private List<Integer> screenerIndices;
}
