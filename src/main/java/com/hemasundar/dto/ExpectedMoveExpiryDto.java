package com.hemasundar.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Single option expiration entry stored in {@code public.latest_expected_moves.expirations}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ExpectedMoveExpiryDto {

    private String expiryDate;
    private int dte;
    private String expirationType;
    private boolean valid;
    private double spotPrice;
    private double upsideMove;
    private double downsideMove;
    private double upperBound;
    private double lowerBound;
    private double upsideMovePct;
    private double downsideMovePct;
    private double upperBound2Sigma;
    private double lowerBound2Sigma;
    private boolean lognormal;
    private String tierUsed;
    private String tierLabel;
    private String reason;
    private Double atmStrike;
    private Double atmStraddleMid;
    private Double atmIvPct;
    private boolean crossesEarnings;
}
