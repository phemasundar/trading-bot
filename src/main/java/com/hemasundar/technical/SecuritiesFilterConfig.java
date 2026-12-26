package com.hemasundar.technical;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Configuration model for securities screen technical analysis filters.
 * Mapped from {@code securities-filters.yml}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class SecuritiesFilterConfig {

    private FilterSettings filters;

    /** Returns whitelisted SMA lookback periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedSmaPeriods() {
        return filters != null && filters.getMovingAverages() != null && filters.getMovingAverages().getPeriods() != null
                ? filters.getMovingAverages().getPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted EMA lookback periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedEmaPeriods() {
        return filters != null && filters.getExponentialMovingAverages() != null && filters.getExponentialMovingAverages().getPeriods() != null
                ? filters.getExponentialMovingAverages().getPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted Volume SMA lookback periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedVolumeSmaPeriods() {
        return filters != null && filters.getVolume() != null && filters.getVolume().getSmaPeriods() != null
                ? filters.getVolume().getSmaPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted High/Drop lookback periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedHighPeriods() {
        return filters != null && filters.getHighs() != null && filters.getHighs().getPeriods() != null
                ? filters.getHighs().getPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted RSI periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedRsiPeriods() {
        return filters != null && filters.getRsi() != null
                ? filters.getRsi().getAllowedPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted Bollinger Band periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedBollingerPeriods() {
        return filters != null && filters.getBollinger() != null
                ? filters.getBollinger().getAllowedPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted ATR periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedAtrPeriods() {
        return filters != null && filters.getVolatility() != null
                ? filters.getVolatility().getAllowedAtrPeriods() : Collections.emptyList();
    }

    /** Returns whitelisted Historical Volatility periods from {@code securities-filters.yml}. */
    public List<Integer> getAllowedHvPeriods() {
        return filters != null && filters.getVolatility() != null
                ? filters.getVolatility().getAllowedHvPeriods() : Collections.emptyList();
    }

    /**
     * Converts this filter configuration into a universal TechnicalIndicators instance.
     */
    public TechnicalIndicators toUniversalTechnicalIndicators() {
        TechnicalIndicators.TechnicalIndicatorsBuilder builder = TechnicalIndicators.builder();

        if (filters != null) {
            // RSI
            if (filters.getRsi() != null && filters.getRsi().isEnabled()) {
                builder.rsiFilter(RSIFilter.builder()
                        .period(filters.getRsi().getPeriod())
                        .oversoldThreshold(filters.getRsi().getOversold())
                        .overboughtThreshold(filters.getRsi().getOverbought())
                        .build());
            }

            // Bollinger
            if (filters.getBollinger() != null && filters.getBollinger().isEnabled()) {
                builder.bollingerFilter(BollingerBandsFilter.builder()
                        .period(filters.getBollinger().getPeriod())
                        .standardDeviations(filters.getBollinger().getStdDev())
                        .build());
            }

            // SMAs
            if (filters.getMovingAverages() != null && filters.getMovingAverages().isEnabled()
                    && filters.getMovingAverages().getPeriods() != null) {
                Map<Integer, MovingAverageFilter> maMap = new HashMap<>();
                for (Integer p : filters.getMovingAverages().getPeriods()) {
                    maMap.put(p, MovingAverageFilter.builder().period(p).build());
                }
                builder.maFilters(maMap);
            }

            // EMAs
            if (filters.getExponentialMovingAverages() != null && filters.getExponentialMovingAverages().isEnabled()
                    && filters.getExponentialMovingAverages().getPeriods() != null) {
                Map<Integer, ExponentialMovingAverageFilter> emaMap = new HashMap<>();
                for (Integer p : filters.getExponentialMovingAverages().getPeriods()) {
                    emaMap.put(p, ExponentialMovingAverageFilter.builder().period(p).build());
                }
                builder.emaFilters(emaMap);
            }

            // Dollar Volume
            if (filters.getVolume() != null && filters.getVolume().isEnabled()) {
                builder.dollarVolumeFilter(DollarVolumeFilter.builder().build());
            }

            // ATR
            if (filters.getVolatility() != null && filters.getVolatility().isEnabled()) {
                builder.atrFilter(AverageTrueRangeFilter.builder().period(filters.getVolatility().getAtrPeriod()).build());
            }
        }

        return builder.build();
    }

    /**
     * Converts this filter configuration into a universal TechFilterConditions instance.
     */
    public TechFilterConditions toUniversalTechFilterConditions() {
        List<MathExpression> exprs = new ArrayList<>();

        if (filters != null) {
            // Volume SMAs
            if (filters.getVolume() != null && filters.getVolume().isEnabled()
                    && filters.getVolume().getSmaPeriods() != null) {
                for (Integer p : filters.getVolume().getSmaPeriods()) {
                    exprs.add(MathExpression.builder()
                            .leftVariable("VOLUME_SMA" + p)
                            .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                            .rightVariable("0")
                            .build());
                }
            }

            // Highs
            if (filters.getHighs() != null && filters.getHighs().isEnabled()
                    && filters.getHighs().getPeriods() != null) {
                for (Integer p : filters.getHighs().getPeriods()) {
                    exprs.add(MathExpression.builder()
                            .leftVariable("HIGH_" + p + "D")
                            .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                            .rightVariable("0")
                            .build());
                    exprs.add(MathExpression.builder()
                            .leftVariable("HIGH" + p)
                            .operator(RelationalOperator.GREATER_THAN_OR_EQUAL)
                            .rightVariable("0")
                            .build());
                }
            }
        }

        int hv = (filters != null && filters.getVolatility() != null) ? filters.getVolatility().getHvPeriod() : 20;

        return TechFilterConditions.builder()
                .filterExpressions(exprs)
                .hvPeriod(hv)
                .build();
    }

    /**
     * Per-indicator filter settings (RSI, Bollinger, moving averages, EMAs, volume, volatility, highs) loaded from {@code securities-filters.yml}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FilterSettings {
        private RsiConfig rsi;
        private BollingerConfig bollinger;

        @JsonProperty("moving_averages")
        private MovingAveragesConfig movingAverages;

        @JsonProperty("exponential_moving_averages")
        private EmaConfig exponentialMovingAverages;

        private VolumeConfig volume;
        private VolatilityConfig volatility;
        private HighsConfig highs;
    }

    /**
     * RSI indicator settings: enabled flag, default period, extra whitelisted periods and oversold/overbought thresholds.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RsiConfig {
        private boolean enabled;
        private int period;
        private List<Integer> periods;
        private double oversold;
        private double overbought;

        /**
         * Returns the distinct whitelisted RSI periods: the default {@code period} (if positive) followed by {@code periods}.
         *
         * @return ordered, de-duplicated list of allowed periods (never {@code null})
         */
        public List<Integer> getAllowedPeriods() {
            Set<Integer> set = new LinkedHashSet<>();
            if (period > 0) set.add(period);
            if (periods != null) set.addAll(periods);
            return new ArrayList<>(set);
        }
    }

    /**
     * Bollinger Bands settings: enabled flag, default period, extra whitelisted periods and standard-deviation multiplier.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BollingerConfig {
        private boolean enabled;
        private int period;
        private List<Integer> periods;
        private double stdDev;

        /**
         * Returns the distinct whitelisted Bollinger periods: the default {@code period} (if positive) followed by {@code periods}.
         *
         * @return ordered, de-duplicated list of allowed periods (never {@code null})
         */
        public List<Integer> getAllowedPeriods() {
            Set<Integer> set = new LinkedHashSet<>();
            if (period > 0) set.add(period);
            if (periods != null) set.addAll(periods);
            return new ArrayList<>(set);
        }
    }

    /**
     * Rolling-high settings: enabled flag and whitelisted look-back periods (e.g. 5/20/252 days).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class HighsConfig {
        private boolean enabled;
        private List<Integer> periods;
    }

    /** Simple moving average settings: enabled flag and whitelisted SMA periods. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MovingAveragesConfig {
        private boolean enabled;
        private List<Integer> periods;
    }

    /** Exponential moving average settings: enabled flag and whitelisted EMA periods. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EmaConfig {
        private boolean enabled;
        private List<Integer> periods;
    }

    /** Volume indicator settings: enabled flag and whitelisted volume SMA periods. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class VolumeConfig {
        private boolean enabled;

        @JsonProperty("sma_periods")
        private List<Integer> smaPeriods;
    }

    /**
     * Volatility indicator settings: enabled flag plus default and extra whitelisted ATR and historical-volatility (HV) periods.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class VolatilityConfig {
        private boolean enabled;

        @JsonProperty("atr_period")
        private int atrPeriod;

        @JsonProperty("atr_periods")
        private List<Integer> atrPeriods;

        @JsonProperty("hv_period")
        private int hvPeriod;

        @JsonProperty("hv_periods")
        private List<Integer> hvPeriods;

        /**
         * Returns the distinct whitelisted ATR periods: {@code atrPeriod} (if positive) followed by {@code atrPeriods}.
         *
         * @return ordered, de-duplicated list of allowed ATR periods (never {@code null})
         */
        public List<Integer> getAllowedAtrPeriods() {
            Set<Integer> set = new LinkedHashSet<>();
            if (atrPeriod > 0) set.add(atrPeriod);
            if (atrPeriods != null) set.addAll(atrPeriods);
            return new ArrayList<>(set);
        }

        /**
         * Returns the distinct whitelisted historical-volatility periods: {@code hvPeriod} (if positive) followed by {@code hvPeriods}.
         *
         * @return ordered, de-duplicated list of allowed HV periods (never {@code null})
         */
        public List<Integer> getAllowedHvPeriods() {
            Set<Integer> set = new LinkedHashSet<>();
            if (hvPeriod > 0) set.add(hvPeriod);
            if (hvPeriods != null) set.addAll(hvPeriods);
            return new ArrayList<>(set);
        }
    }
}
