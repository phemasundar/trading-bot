package com.hemasundar.options.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.MathExpressionEvaluator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.apache.commons.collections4.CollectionUtils;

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
@JsonIgnoreProperties(ignoreUnknown = true)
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

    /**
     * Evaluates configured math expression conditions against the given option leg.
     *
     * @param leg option leg to validate
     * @return {@code true} if the leg passes all expressions (or if no expressions are configured)
     */
    public boolean passes(OptionChainResponse.OptionData leg) {
        return passesExpressions(leg);
    }

    /**
     * Evaluates configured math expression conditions against this leg.
     *
     * @param leg option leg to validate
     * @return {@code true} if leg passes all expressions (or if no expressions are configured)
     */
    public boolean passesExpressions(OptionChainResponse.OptionData leg) {
        if (leg == null) {
            return false;
        }
        if (CollectionUtils.isEmpty(filterExpressions)) {
            return true;
        }
        return MathExpressionEvaluator.evaluateAll(
                filterExpressions,
                var -> OptionFilterValueResolver.resolveLegValue(leg, var));
    }

    /**
     * Null-safe leg filter evaluation helper.
     *
     * @param filter optional {@link LegFilter} (may be {@code null})
     * @param leg    option leg to validate
     * @return {@code true} if {@code filter} is {@code null} or the leg passes all expressions
     */
    public static boolean passes(LegFilter filter, OptionChainResponse.OptionData leg) {
        return filter == null || filter.passes(leg);
    }
}
