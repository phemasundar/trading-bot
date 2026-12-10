package com.hemasundar.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * Pre-calculated multi-expiry Expected Move snapshot for a single underlying ticker,
 * persisted in {@code public.latest_expected_moves}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ExpectedMoveSnapshotDto {

    private String symbol;
    private double spotPrice;
    private Double currentIv;
    private Double ivRank;
    private Double ivPercentile;
    private Integer ivDays;
    private String nextEarningsDate;

    @Builder.Default
    private List<ExpectedMoveExpiryDto> expirations = Collections.emptyList();

    private String updatedAt;
}
