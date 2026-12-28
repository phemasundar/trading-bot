package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.hemasundar.technical.MathExpression;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable filter for a single option leg backed by unified mathematical expression conditions.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LegFilter {

    /**
     * Canonical YAML leg property name (e.g. {@code shortLeg}, {@code longLeg},
     * {@code putShortLeg}, {@code callShortLeg}, {@code longCall}, {@code leg1Long}).
     */
    private String legName;

    /**
     * Mathematical expression conditions for this leg (e.g. {@code ["DELTA <= 0.2", "OPEN_INTEREST >= 500"]}).
     */
    private List<String> conditions;

    @JsonIgnore
    @Builder.Default
    private List<MathExpression> filterExpressions = new ArrayList<>();
}
