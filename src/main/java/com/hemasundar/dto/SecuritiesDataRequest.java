package com.hemasundar.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request payload for fetching calculated technical indicators for a list of symbols.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SecuritiesDataRequest {
    @Size(max = 500, message = "Cannot request more than 500 symbols")
    private List<@NotBlank(message = "Symbol must not be blank") @Size(max = 16, message = "Symbol must not exceed 16 characters") String> symbols;
}
