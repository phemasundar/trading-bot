package com.hemasundar.technical;

import lombok.Getter;
import lombok.extern.log4j.Log4j2;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Combines technical indicators with filter conditions for strategy evaluation.
 * 
 * Usage pattern:
 * 
 * <pre>
 * // Step 1: Define indicators (WHAT to measure)
 * TechnicalIndicators indicators = TechnicalIndicators.builder()
 *         .rsiFilter(RSIFilter.builder().period(14).oversoldThreshold(30.0).overboughtThreshold(70.0).build())
 *         .bollingerFilter(BollingerBandsFilter.builder().period(20).standardDeviations(2.0).build())
 *         .dollarVolumeFilter(DollarVolumeFilter.builder().minDollarVolume(50_000_000.0).build())
 *         .build();
 * 
 * // Step 2: Define conditions (WHAT CONDITIONS to look for)
 * FilterConditions oversoldConditions = FilterConditions.builder()
 *         .rsiCondition(RSICondition.OVERSOLD)
 *         .bollingerCondition(BollingerCondition.LOWER_BAND)
 *         .build();
 * 
 * // Step 3: Combine into filter chain
 * TechnicalFilterChain filterChain = TechnicalFilterChain.of(indicators, oversoldConditions);
 * </pre>
 */
@Log4j2
@Getter
public class TechnicalFilterChain {
    private final TechnicalIndicators indicators;
    private final TechFilterConditions conditions;
    private final List<TechnicalFilter> filters;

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

    /**
     * Alternative builder pattern for backward compatibility.
     */
    public static TechnicalFilterChainBuilder builder() {
        return new TechnicalFilterChainBuilder();
    }

    private List<TechnicalFilter> buildFilterList(TechnicalIndicators indicators) {
        List<TechnicalFilter> list = new ArrayList<>();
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
        if (indicators.getDollarVolumeFilter() != null) {
            list.add(indicators.getDollarVolumeFilter());
        }
        return list;
    }

    /** Returns the configured RSI indicator settings, or {@code null} if absent. */
    public RSIFilter getRsiFilter() {
        return indicators != null ? indicators.getRsiFilter() : null;
    }

    /** Returns the configured Bollinger Bands indicator settings, or {@code null} if absent. */
    public BollingerBandsFilter getBollingerFilter() {
        return indicators != null ? indicators.getBollingerFilter() : null;
    }

    /** Returns the configured Dollar Volume settings, or {@code null} if absent. */
    public DollarVolumeFilter getDollarVolumeFilter() {
        return indicators != null ? indicators.getDollarVolumeFilter() : null;
    }

    /** Returns the configured RSI condition enum, or {@code null} if absent. */
    public RSICondition getRsiCondition() {
        return conditions != null ? conditions.getRsiCondition() : null;
    }

    /** Returns the configured Bollinger Band condition enum, or {@code null} if absent. */
    public BollingerCondition getBollingerCondition() {
        return conditions != null ? conditions.getBollingerCondition() : null;
    }

    /** Returns the map of configured SMA filters keyed by lookback period. */
    public Map<Integer, MovingAverageFilter> getMaFilters() {
        return indicators != null ? indicators.getMaFilters() : null;
    }

    /** Returns the map of configured EMA filters keyed by lookback period. */
    public Map<Integer, ExponentialMovingAverageFilter> getEmaFilters() {
        return indicators != null ? indicators.getEmaFilters() : null;
    }

    /**
     * Gets a specific filter by its class type.
     */
    @SuppressWarnings("unchecked")
    public <T extends TechnicalFilter> T getFilter(Class<T> filterClass) {
        return filters.stream()
                .filter(filterClass::isInstance)
                .map(f -> (T) f)
                .findFirst()
                .orElse(null);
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

    /**
     * Builder class for backward compatibility.
     */
    public static class TechnicalFilterChainBuilder {
        private RSIFilter rsiFilter;
        private BollingerBandsFilter bollingerFilter;
        private DollarVolumeFilter dollarVolumeFilter;
        private RSICondition rsiCondition;
        private BollingerCondition bollingerCondition;

        public TechnicalFilterChainBuilder withRSI(RSIFilter rsiFilter) {
            this.rsiFilter = rsiFilter;
            return this;
        }

        public TechnicalFilterChainBuilder withBollingerBands(BollingerBandsFilter bbFilter) {
            this.bollingerFilter = bbFilter;
            return this;
        }

        public TechnicalFilterChainBuilder withDollarVolume(DollarVolumeFilter dollarVolumeFilter) {
            this.dollarVolumeFilter = dollarVolumeFilter;
            return this;
        }

        public TechnicalFilterChainBuilder rsiCondition(RSICondition condition) {
            this.rsiCondition = condition;
            return this;
        }

        public TechnicalFilterChainBuilder bollingerCondition(BollingerCondition condition) {
            this.bollingerCondition = condition;
            return this;
        }

        public TechnicalFilterChain build() {
            TechnicalIndicators indicators = TechnicalIndicators.builder()
                    .rsiFilter(rsiFilter)
                    .bollingerFilter(bollingerFilter)
                    .dollarVolumeFilter(dollarVolumeFilter)
                    .build();

            TechFilterConditions conditions = TechFilterConditions.builder()
                    .rsiCondition(rsiCondition)
                    .bollingerCondition(bollingerCondition)
                    .build();

            return new TechnicalFilterChain(indicators, conditions);
        }
    }
}
