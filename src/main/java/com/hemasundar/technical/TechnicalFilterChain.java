package com.hemasundar.technical;

import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * Combines technical indicators with filter conditions for strategy evaluation.
 */
@Getter
public class TechnicalFilterChain {
    private final TechnicalIndicators indicators;
    private final TechFilterConditions conditions;
    private final List<TechnicalFilter> filters;

    /** Use {@link #of(TechnicalIndicators, TechFilterConditions)}. */
    private TechnicalFilterChain(TechnicalIndicators indicators, TechFilterConditions conditions) {
        this.indicators = indicators;
        this.conditions = conditions;
        this.filters = buildFilterList(indicators);
    }

    /**
     * Creates a TechnicalFilterChain from indicators and conditions.
     * This is the recommended way to create a filter chain.
     */
    public static TechnicalFilterChain of(TechnicalIndicators indicators, TechFilterConditions conditions) {
        return new TechnicalFilterChain(indicators, conditions);
    }

    /** Collects all configured filters (RSI, Bollinger, SMA, EMA) from the indicators. */
    private List<TechnicalFilter> buildFilterList(TechnicalIndicators indicators) {
        List<TechnicalFilter> list = new ArrayList<>();
        if (indicators == null) {
            return list;
        }
        if (indicators.getRsiFilter() != null) {
            list.add(indicators.getRsiFilter());
        }
        if (indicators.getBollingerFilter() != null) {
            list.add(indicators.getBollingerFilter());
        }
        if (indicators.getMaFilters() != null) {
            list.addAll(indicators.getMaFilters().values());
        }
        if (indicators.getEmaFilters() != null) {
            list.addAll(indicators.getEmaFilters().values());
        }
        return list;
    }

    /**
     * Returns a summary of all indicators and conditions in the chain.
     */
    public String getFiltersSummary() {
        StringBuilder sb = new StringBuilder("Technical Filter Chain:\n");
        sb.append("  Conditions: ").append(conditions != null ? conditions.getSummary() : "NOT SET").append("\n");
        sb.append("  Indicators:\n");
        for (TechnicalFilter filter : filters) {
            sb.append("    - ").append(filter.getFilterName()).append("\n");
        }
        return sb.toString();
    }
}
