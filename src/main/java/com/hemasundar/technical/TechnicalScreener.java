package com.hemasundar.technical;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.VolatilityCalculator;
import com.hemasundar.cache.PriceHistoryCache;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ta4j.core.BarSeries;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.strategies.FilterStage;
import com.hemasundar.services.FilterLogStore;
import lombok.Getter;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.ta4j.core.indicators.SMAIndicator;
import org.ta4j.core.indicators.helpers.HighestValueIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import org.ta4j.core.indicators.helpers.HighPriceIndicator;

/**
 * Technical stock screener that filters stocks based on technical criteria
 * and prints all indicator values for matching stocks.
 */
@Slf4j
@Component
public class TechnicalScreener {

    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final SchwabApiExecutor schwabApiExecutor;
    private final VolatilityCalculator volatilityCalculator;
    @Getter
    private final PriceHistoryCache priceHistoryCache;
    @Getter
    private final QuotesCache quotesCache;
    @Getter
    private final TechnicalIndicatorCache technicalIndicatorCache;
    @Getter
    private final FilterLogStore filterLogStore;

    @Autowired
    public TechnicalScreener(
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            SchwabApiExecutor schwabApiExecutor,
            VolatilityCalculator volatilityCalculator,
            PriceHistoryCache priceHistoryCache,
            QuotesCache quotesCache,
            TechnicalIndicatorCache technicalIndicatorCache,
            FilterLogStore filterLogStore) {
        this.thinkOrSwimAPIs = thinkOrSwimAPIs;
        this.schwabApiExecutor = schwabApiExecutor;
        this.volatilityCalculator = volatilityCalculator;
        this.priceHistoryCache = priceHistoryCache != null ? priceHistoryCache : new PriceHistoryCache();
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
        this.filterLogStore = filterLogStore != null ? filterLogStore : new FilterLogStore();
    }

    public TechnicalScreener(
            ThinkOrSwimAPIs thinkOrSwimAPIs,
            SchwabApiExecutor schwabApiExecutor,
            VolatilityCalculator volatilityCalculator) {
        this(thinkOrSwimAPIs, schwabApiExecutor, volatilityCalculator,
                new PriceHistoryCache(), new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    /**
     * Result object containing stock symbol and all technical values.
     */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ScreeningResult {
        private String companyName;
        private String symbol;
        private double currentPrice;
        private long volume;
        private double rsi;
        private double previousRsi;
        private double bollingerLower;
        private double bollingerMiddle;
        private double bollingerUpper;
        private String allTechnicalIndicatorsSummary;
        private String updatedAt;
        private Double atr;
        private Double volumeSmaShort;
        private Double volumeSmaLong;
        @Builder.Default
        private Map<Integer, Double> highValues = new HashMap<>();
        @Builder.Default
        private Map<Integer, Double> maValues = new HashMap<>();
        @Builder.Default
        private Map<Integer, Double> emaValues = new HashMap<>();

        /**
         * Volume SMA values keyed by period. Populated when volume SMA comparison
         * conditions are configured.
         */
        @Builder.Default
        private Map<Integer, Double> volumeMaValues = new HashMap<>();

        private boolean priceTouchingLowerBand;
        private boolean priceTouchingUpperBand;
        private boolean rsiOversold;
        private boolean rsiOverbought;
        private boolean rsiBullishCrossover;
        private boolean rsiBearishCrossover;
        private Double historicalVolatilityRank;

        /** Implied Volatility Percentile (0-100) computed from Supabase historical IV data. */
        private Double ivPercentile;

        /** Implied Volatility Rank (0-100) computed from Supabase historical IV data. */
        private Double ivRank;

        /** Current 30-day ATM implied volatility. */
        private Double currentIV;

        /** Number of historical IV records used for calculations (up to 1 year, ~252 trading days). */
        private Integer ivDays;

        // Price drop screener fields
        private double dropPercent;
        private double referencePrice;
        private String dropType; // INTRADAY, <N>D (multi-day), 52W_HIGH

        /** Market capitalisation in Billions (sharesOutstanding * lastPrice / 1e9). */
        private Double marketCapB;

        /**
         * Dollar trading volume (Current stock price * Volume).
         */
        public Double getDollarVolume() {
            return currentPrice * volume;
        }

        /**
         * Returns a concise plain-text summary of the screening result.
         * Used by both the Web UI (click-to-expand) and Telegram alerts.
         * This is the single source of truth for screener result formatting.
         */
        @JsonProperty("formattedSummary")
        public String getFormattedSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append("  💰 Price: $").append(String.format("%.2f", currentPrice)).append("\n");

            // Drop screener fields
            if (dropType != null && !dropType.isEmpty()) {
                sb.append("  📉 Drop: ").append(String.format("%.2f%%", dropPercent));
                sb.append(" (").append(dropType).append(")").append("\n");
                sb.append("  📌 Ref Price: $").append(String.format("%.2f", referencePrice)).append("\n");
            }

            // Volume
            sb.append("  📊 Volume: ").append(formatVolume(volume)).append("\n");

            // RSI Section
            sb.append("  📈 RSI: ").append(String.format("%.2f", rsi));
            sb.append(" (prev: ").append(String.format("%.2f", previousRsi)).append(")");
            if (rsiBullishCrossover) {
                sb.append(" ⬆️ CROSSOVER");
            } else if (rsiBearishCrossover) {
                sb.append(" ⬇️ CROSSOVER");
            } else if (rsiOversold) {
                sb.append(" 🔴 OVERSOLD");
            } else if (rsiOverbought) {
                sb.append(" 🟢 OVERBOUGHT");
            }
            sb.append("\n");

            // Bollinger Bands Section - Condensed
            sb.append("  📉 BB: ");
            if (priceTouchingLowerBand) {
                sb.append("TOUCHING LOWER");
            } else if (priceTouchingUpperBand) {
                sb.append("TOUCHING UPPER");
            } else {
                sb.append("INSIDE");
            }
            sb.append(" ($").append(String.format("%.2f", bollingerLower)).append(" - $")
                    .append(String.format("%.2f", bollingerUpper)).append(")\n");

            // Moving Averages Section - Condensed summary
            sb.append("  📊 SMAs: ");
            if (maValues != null && !maValues.isEmpty()) {
                List<String> maStrings = new ArrayList<>();
                maValues.forEach((period, value) -> {
                    maStrings.add(String.format("SMA%d($%.2f)", period, value));
                });
                sb.append(String.join(", ", maStrings));
            } else {
                sb.append("None");
            }
            sb.append("\n");

            // Exponential Moving Averages Section
            if (emaValues != null && !emaValues.isEmpty()) {
                sb.append("  📈 EMAs: ");
                List<String> emaStrings = new ArrayList<>();
                emaValues.forEach((period, value) -> {
                    emaStrings.add(String.format("EMA%d($%.2f)", period, value));
                });
                sb.append(String.join(", ", emaStrings));
                sb.append("\n");
            }

            // Historical Volatility Rank
            if (historicalVolatilityRank != null) {
                sb.append("  📈 HV Rank: ").append(String.format("%.1f", historicalVolatilityRank)).append("\n");
            }

            // Implied Volatility
            if (ivPercentile != null || ivRank != null || currentIV != null) {
                List<String> ivParts = new ArrayList<>();
                if (ivPercentile != null) ivParts.add(String.format("Percentile: %.1f%%", ivPercentile));
                if (ivRank != null) ivParts.add(String.format("Rank: %.1f%%", ivRank));
                if (currentIV != null) ivParts.add(String.format("ATM: %.1f%%", currentIV));
                sb.append("  📊 IV: ").append(String.join(", ", ivParts)).append("\n");
            }

            // Market Cap
            if (marketCapB != null) {
                sb.append("  🏢 Mkt Cap: ").append(formatMarketCap(marketCapB)).append("\n");
            }

            // ATR
            if (atr != null) {
                sb.append("  📏 ATR: ").append(String.format("%.2f", atr)).append("\n");
            }

            return sb.toString();
        }

        private String formatVolume(long volume) {
            if (volume >= 1_000_000) {
                return String.format("%.2fM", volume / 1_000_000.0);
            } else if (volume >= 1_000) {
                return String.format("%.2fK", volume / 1_000.0);
            }
            return String.valueOf(volume);
        }

        private String formatMarketCap(double capB) {
            if (capB >= 1_000.0) {
                return String.format("$%.2fT", capB / 1_000.0);
            } else if (capB >= 1.0) {
                return String.format("$%.2fB", capB);
            }
            return String.format("$%.0fM", capB * 1_000.0);
        }

        /**
         * Resolves a standardized indicator variable name to its numeric value.
         *
         * <p>
         * Supported variable names:
         * <ul>
         *   <li>{@code PRICE}, {@code CURRENT_PRICE} — current price</li>
         *   <li>{@code VOLUME} — current volume</li>
         *   <li>{@code DOLLAR_VOLUME} — current dollar volume (Current stock price * Volume)</li>
         *   <li>{@code RSI} — current RSI</li>
         *   <li>{@code PREVIOUS_RSI} — previous bar RSI</li>
         *   <li>{@code BB_LOWER}, {@code BB_MIDDLE}, {@code BB_UPPER} —
         *       Bollinger Bands</li>
         *   <li>{@code SMA<N>} — simple moving average for period N</li>
         *   <li>{@code VOLUME_SMA<N>} — volume SMA for period N</li>
         *   <li>{@code HIGH_<N>D} — Highest high price of the last N days</li>
         *   <li>{@code ATR_DROP_FROM_HIGH_<N>D} — Drop from N-day high measured in multiples of ATR</li>
         *   <li>{@code PRICE_DROP_FROM_HIGH_<N>D} — Dollar drop from N-day high</li>
         *   <li>{@code HV_RANK} — historical volatility rank</li>
         *   <li>{@code IV_PERCENTILE} — implied volatility percentile (0–100)</li>
         *   <li>{@code IV_RANK} — implied volatility rank (0–100)</li>
         *   <li>{@code CURRENT_IV} — current 30-day ATM implied volatility</li>
         *   <li>{@code DROP_PCT} — price drop percentage</li>
         *   <li>{@code ATR} — Average True Range</li>
         *   <li>{@code NATR} — Normalized Average True Range (percentage)</li>
         * </ul>
         *
         * @param variable variable name (case-insensitive)
         * @return resolved value, or null if unavailable
         */
        public Double getIndicatorValue(String variable) {
            if (variable == null) {
                return null;
            }
            String key = variable.trim().toUpperCase();
            return switch (key) {
                case "PRICE", "CURRENT_PRICE" -> currentPrice;
                case "DOLLAR_VOLUME" -> currentPrice * volume;
                case "RSI" -> rsi;
                case "PREVIOUS_RSI" -> previousRsi;
                case "BB_LOWER" -> bollingerLower;
                case "BB_MIDDLE" -> bollingerMiddle;
                case "BB_UPPER" -> bollingerUpper;
                case "HV_RANK" -> historicalVolatilityRank;
                case "IV_PERCENTILE" -> ivPercentile;
                case "IV_RANK" -> ivRank;
                case "CURRENT_IV" -> currentIV;
                case "DROP_PCT" -> dropPercent;
                case "MARKET_CAP_B" -> marketCapB;
                case "ATR" -> atr;
                case "NATR" -> (atr != null && currentPrice > 0) ? (atr / currentPrice) * 100 : null;
                default -> resolveMappedValue(key);
            };
        }

        private Double resolveMappedValue(String key) {
            if (key.startsWith("SMA")) {
                Integer period = parsePeriod(key.substring(3));
                if (period != null && maValues != null) {
                    return maValues.get(period);
                }
            }
            if (key.startsWith("EMA")) {
                Integer period = parsePeriod(key.substring(3));
                if (period != null && emaValues != null) {
                    return emaValues.get(period);
                }
            }
            if (key.startsWith("VOLUME_SMA")) {
                Integer period = parsePeriod(key.substring(10));
                if (period != null && volumeMaValues != null) {
                    return volumeMaValues.get(period);
                }
            }
            Integer highPeriod = TechnicalIndicatorUtils.extractHighPeriod(key);
            if (highPeriod != null && highValues != null) {
                if (key.startsWith("ATR_DROP_FROM_HIGH_")) {
                    if (atr != null && atr > 0) {
                        Double high = highValues.get(highPeriod);
                        if (high != null) {
                            return (high - currentPrice) / atr;
                        }
                    }
                } else if (key.startsWith("PRICE_DROP_FROM_HIGH_")) {
                    Double high = highValues.get(highPeriod);
                    if (high != null) {
                        return high - currentPrice;
                    }
                } else {
                    return highValues.get(highPeriod);
                }
            }
            return null;
        }

        private Integer parsePeriod(String suffix) {
            try {
                return Integer.parseInt(suffix);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        @Override
        public String toString() {
            String rsiStatus = rsiBullishCrossover ? "(BULLISH CROSSOVER ↑)"
                    : rsiOversold ? "(OVERSOLD)"
                            : "";
            StringBuilder maOutput = new StringBuilder();
            if (maValues != null && !maValues.isEmpty()) {
                maValues.forEach((period, value) -> {
                    maOutput.append(String.format("║   SMA(%d): %-13.2f %32s ║\n", period, value, ""));
                });
            } else {
                maOutput.append("║   None configured                                        ║\n");
            }

            return String.format(
                    "╔══════════════════════════════════════════════════════════╗\n" +
                            "║ %-56s ║\n" +
                            "╠══════════════════════════════════════════════════════════╣\n" +
                            "║ Current Price:        $%-33.2f ║\n" +
                            "╠══════════════════════════════════════════════════════════╣\n" +
                            "║ RSI (14):                                                ║\n" +
                            "║   Previous:           %-36.2f ║\n" +
                            "║   Current:            %-8.2f %-27s ║\n" +
                            "╠══════════════════════════════════════════════════════════╣\n" +
                            "║ Bollinger Bands:                                         ║\n" +
                            "║   Upper:              $%-33.2f ║\n" +
                            "║   Middle (SMA20):     $%-33.2f ║\n" +
                            "║   Lower:              $%-33.2f ║\n" +
                            "║   Price @ Lower:      %-35s ║\n" +
                            "╠══════════════════════════════════════════════════════════╣\n" +
                            "║ HV Rank:              %-33s ║\n" +
                            "╠══════════════════════════════════════════════════════════╣\n" +
                            "║ Moving Averages:                                         ║\n" +
                            "%s" +
                            "╚══════════════════════════════════════════════════════════╝",
                    symbol,
                    currentPrice,
                    previousRsi,
                    rsi, rsiStatus,
                    bollingerUpper,
                    bollingerMiddle,
                    bollingerLower,
                    priceTouchingLowerBand ? "YES ✓" : "NO",
                    historicalVolatilityRank != null ? String.format("%.1f", historicalVolatilityRank) : "N/A",
                    maOutput.toString().endsWith("\n") ? maOutput.substring(0, maOutput.length() - 1) : maOutput.toString());
        }
    }

    /**
     * Screens stocks against the given filter chain and optional fundamental conditions,
     * recording filter stages to FilterLogStore when strategyName is provided.
     *
     * @param symbols                List of stock symbols to screen
     * @param filterChain            Technical filter chain containing indicators and conditions
     * @param fundamentalConditions  Optional fundamental conditions (may be null)
     * @param alertCallback          Callback for reporting per-symbol API errors
     * @param strategyName           Optional strategy name for FilterLogStore logging (null to skip logging)
     * @return List of screening results for stocks matching all criteria
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            FundamentalFilterConditions fundamentalConditions,
            BiConsumer<String, String> alertCallback,
            String strategyName) {
        log.debug("\n{}", filterChain.getFiltersSummary());

        log.debug("Screening {} symbols in parallel", symbols.size());
        long screenT0 = System.currentTimeMillis();

        List<ScreeningResult> parallelResults = schwabApiExecutor.executeParallel(symbols, symbol -> {
            return analyzeStock(symbol, filterChain.getIndicators(), filterChain.getConditions());
        }, alertCallback);

        List<MathExpression> expressions = (filterChain != null && filterChain.getConditions() != null)
                ? filterChain.getConditions().getFilterExpressions()
                : Collections.emptyList();
        List<MathExpression> fundamentalExpressions = (fundamentalConditions != null)
                ? fundamentalConditions.getFilterExpressions()
                : Collections.emptyList();

        List<ScreeningResult> results = new ArrayList<>();
        for (int i = 0; i < symbols.size(); i++) {
            String symbol = symbols.get(i);
            ScreeningResult result = i < parallelResults.size() ? parallelResults.get(i) : null;

            if (result == null) {
                if (strategyName != null) {
                    filterLogStore.logFilter(strategyName, symbol, "Technical Data Error", 1, 0);
                }
                continue;
            }

            boolean passesAll = true;
            if (CollectionUtils.isNotEmpty(expressions)) {
                for (MathExpression expr : expressions) {
                    boolean passes = expr.evaluate(result::getIndicatorValue);
                    if (strategyName != null) {
                        String details = formatIndicatorExpressionDetails(expr, result);
                        filterLogStore.logSymbolFilter(strategyName, symbol, "Technical: " + expr, details, 1, passes ? 1 : 0);
                    }
                    if (!passes) {
                        passesAll = false;
                        break;
                    }
                }
            }

            if (passesAll && CollectionUtils.isNotEmpty(fundamentalExpressions)) {
                for (MathExpression expr : fundamentalExpressions) {
                    boolean passes = expr.evaluate(result::getIndicatorValue);
                    if (strategyName != null) {
                        String details = formatIndicatorExpressionDetails(expr, result);
                        filterLogStore.logSymbolFilter(strategyName, symbol, "Fundamental: " + expr, details, 1, passes ? 1 : 0);
                    }
                    if (!passes) {
                        passesAll = false;
                        break;
                    }
                }
            }

            if (passesAll && CollectionUtils.isEmpty(expressions) && CollectionUtils.isEmpty(fundamentalExpressions)) {
                if (strategyName != null) {
                    filterLogStore.logFilter(strategyName, symbol, FilterStage.TECHNICAL_FILTER.displayName(), 1, 1);
                }
            }

            if (passesAll) {
                results.add(result);
                log.debug("\n{}", result);
            }
        }

        log.info("Screening complete. Found {} stocks matching criteria.", results.size());
        return results;
    }

    /**
     * Screens {@code symbols} against technical indicators and fundamental conditions
     * without attaching a screener log prefix.
     *
     * @param symbols               list of stock tickers to evaluate
     * @param filterChain           technical indicator settings and filter expressions
     * @param fundamentalConditions optional fundamental filter conditions (nullable)
     * @param alertCallback         optional error notification callback
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            FundamentalFilterConditions fundamentalConditions,
            BiConsumer<String, String> alertCallback) {
        return screenStocks(symbols, filterChain, fundamentalConditions, alertCallback, null);
    }

    /**
     * Convenience overload without fundamental conditions or screener log prefix.
     *
     * @param symbols       list of stock tickers to evaluate
     * @param filterChain   technical indicator settings and filter expressions
     * @param alertCallback optional error notification callback
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(List<String> symbols, TechnicalFilterChain filterChain, BiConsumer<String, String> alertCallback) {
        return screenStocks(symbols, filterChain, null, alertCallback, null);
    }

    /**
     * Convenience overload without fundamental conditions.
     *
     * @param symbols       list of stock tickers to evaluate
     * @param filterChain   technical indicator settings and filter expressions
     * @param alertCallback optional error notification callback
     * @param screenerName  optional screener label for filter logging
     * @return list of matching {@link ScreeningResult} entries
     */
    public List<ScreeningResult> screenStocks(
            List<String> symbols,
            TechnicalFilterChain filterChain,
            BiConsumer<String, String> alertCallback,
            String strategyName) {
        return screenStocks(symbols, filterChain, null, alertCallback, strategyName);
    }

    /**
     * Analyzes a single stock and calculates all technical values.
     */
    public ScreeningResult analyzeStock(String symbol, TechnicalIndicators indicators, TechFilterConditions conditions) {
        // If a fully populated result is already in cache, use it immediately
        ScreeningResult cachedResult = technicalIndicatorCache.get(symbol);
        if (cachedResult != null) {
            ScreeningResult.ScreeningResultBuilder builder = cachedResult.toBuilder();
            builder.allTechnicalIndicatorsSummary(cachedResult.getFormattedSummary());
            
            // Filter RSI
            if (indicators.getRsiFilter() == null) {
                builder.rsi(0.0).previousRsi(0.0).rsiOversold(false).rsiOverbought(false)
                       .rsiBullishCrossover(false).rsiBearishCrossover(false);
            }
            
            // Filter Bollinger
            if (indicators.getBollingerFilter() == null) {
                builder.bollingerLower(0.0).bollingerMiddle(0.0).bollingerUpper(0.0)
                       .priceTouchingLowerBand(false).priceTouchingUpperBand(false);
            }
            
            // Filter MAs
            if (indicators.getMaFilters() != null) {
                Map<Integer, Double> filteredMa = new HashMap<>();
                for (Integer p : indicators.getMaFilters().keySet()) {
                    if (cachedResult.getMaValues() != null && cachedResult.getMaValues().containsKey(p)) {
                        filteredMa.put(p, cachedResult.getMaValues().get(p));
                    }
                }
                builder.maValues(filteredMa.isEmpty() ? null : filteredMa);
            } else {
                builder.maValues(null);
            }
            
            // Filter EMAs
            if (indicators.getEmaFilters() != null) {
                Map<Integer, Double> filteredEma = new HashMap<>();
                for (Integer p : indicators.getEmaFilters().keySet()) {
                    if (cachedResult.getEmaValues() != null && cachedResult.getEmaValues().containsKey(p)) {
                        filteredEma.put(p, cachedResult.getEmaValues().get(p));
                    }
                }
                builder.emaValues(filteredEma.isEmpty() ? null : filteredEma);
            } else {
                builder.emaValues(null);
            }
            
            return builder.build();
        }

        Integer hvPeriod = conditions != null ? conditions.getHvPeriod() : 20;
        PriceHistoryCache.HistoricalData cachedData = priceHistoryCache.getHistoricalData(symbol, thinkOrSwimAPIs);
        PriceHistoryResponse priceHistory = cachedData != null ? cachedData.getPriceHistory() : null;
        
        if (priceHistory == null) {
            return null;
        }

        Double hvRank = null;
        if (hvPeriod != null && hvPeriod > 0) {
            hvRank = volatilityCalculator.calculateHvRank(priceHistory, hvPeriod);
        }

        BarSeries series = TechnicalIndicatorUtils.buildBarSeries(symbol, priceHistory);
        if (series.getBarCount() == 0) {
            log.warn("[{}] No price history available", symbol);
            return null;
        }

        double currentPrice = series.getBar(series.getEndIndex()).getClosePrice().doubleValue();

        ScreeningResult.ScreeningResultBuilder builder = ScreeningResult.builder()
                .symbol(symbol)
                .currentPrice(currentPrice)
                .historicalVolatilityRank(hvRank);

        // RSI
        if (indicators.getRsiFilter() != null) {
            RSIFilter rsi = indicators.getRsiFilter();
            builder.rsi(rsi.getCurrentRSI(series))
                    .previousRsi(rsi.getPreviousRSI(series))
                    .rsiOversold(rsi.isOversold(series))
                    .rsiOverbought(rsi.isOverbought(series))
                    .rsiBullishCrossover(rsi.isBullishCrossover(series))
                    .rsiBearishCrossover(rsi.isBearishCrossover(series));
        }

        // Bollinger Bands
        if (indicators.getBollingerFilter() != null) {
            BollingerBandsFilter bb = indicators.getBollingerFilter();
            builder.bollingerLower(bb.getLowerBand(series))
                    .bollingerMiddle(bb.getMiddleBand(series))
                    .bollingerUpper(bb.getUpperBand(series))
                    .priceTouchingLowerBand(bb.isPriceTouchingLowerBand(series))
                    .priceTouchingUpperBand(bb.isPriceTouchingUpperBand(series));
        }

        // ATR
        if (indicators.getAtrFilter() != null) {
            builder.atr(indicators.getAtrFilter().getCurrentATR(series));
        }

        // Moving Averages
        if (indicators.getMaFilters() != null) {
            Map<Integer, Double> maValues = new HashMap<>();
            for (Map.Entry<Integer, MovingAverageFilter> entry : indicators.getMaFilters().entrySet()) {
                maValues.put(entry.getKey(), entry.getValue().getCurrentSMA(series));
            }
            builder.maValues(maValues);
        }

        // Exponential Moving Averages
        if (indicators.getEmaFilters() != null) {
            Map<Integer, Double> emaValues = new HashMap<>();
            for (Map.Entry<Integer, ExponentialMovingAverageFilter> entry : indicators.getEmaFilters().entrySet()) {
                emaValues.put(entry.getKey(), entry.getValue().getCurrentEMA(series));
            }
            builder.emaValues(emaValues);
        }

        // Volume
        builder.volume(series.getBar(series.getEndIndex()).getVolume().longValue());

        // Volume SMA calculation when any VOLUME_SMA<N> expression is configured
        if (conditions != null && conditions.getFilterExpressions() != null) {
            Set<Integer> volumeSmaPeriods = new LinkedHashSet<>();
            for (MathExpression expr : conditions.getFilterExpressions()) {
                Integer p = extractVolumeSmaPeriod(expr.getLeftVariable());
                if (p != null) {
                    volumeSmaPeriods.add(p);
                }
                p = extractVolumeSmaPeriod(expr.getRightVariable());
                if (p != null) {
                    volumeSmaPeriods.add(p);
                }
            }
            if (!volumeSmaPeriods.isEmpty()) {
                VolumeIndicator volumeInd = new VolumeIndicator(series);
                Map<Integer, Double> volumeMaValues = new HashMap<>();
                for (Integer period : volumeSmaPeriods) {
                    SMAIndicator sma = new SMAIndicator(volumeInd, period);
                    double value = sma.getValue(series.getEndIndex()).doubleValue();
                    volumeMaValues.put(period, value);
                    if (period <= 20) {
                        builder.volumeSmaShort(value);
                    }
                    if (period >= 50) {
                        builder.volumeSmaLong(value);
                    }
                }
                builder.volumeMaValues(volumeMaValues);
            }

            Set<Integer> highPeriods = new LinkedHashSet<>();
            for (MathExpression expr : conditions.getFilterExpressions()) {
                Integer p = TechnicalIndicatorUtils.extractHighPeriod(expr.getLeftVariable());
                if (p != null) {
                    highPeriods.add(p);
                }
                p = TechnicalIndicatorUtils.extractHighPeriod(expr.getRightVariable());
                if (p != null) {
                    highPeriods.add(p);
                }
            }
            if (!highPeriods.isEmpty()) {
                HighPriceIndicator highPrice = new HighPriceIndicator(series);
                Map<Integer, Double> highValuesMap = new HashMap<>();
                for (Integer period : highPeriods) {
                    HighestValueIndicator highest = new HighestValueIndicator(highPrice, period);
                    double value = highest.getValue(series.getEndIndex()).doubleValue();
                    highValuesMap.put(period, value);
                }
                builder.highValues(highValuesMap);
            }
        }

        // Market Cap
        QuotesResponse.QuoteData quoteData = quotesCache.get(symbol);
        if (quoteData == null && thinkOrSwimAPIs != null) {
            try {
                log.debug("Symbol {}: quoteData missing in cache, fetching on-demand", symbol);
                quoteData = thinkOrSwimAPIs.getQuote(symbol, null);
                if (quoteData != null) {
                    quotesCache.put(symbol, quoteData);
                }
            } catch (Exception e) {
                log.warn("Symbol {}: On-demand quote fetch failed: {}", symbol, e.getMessage());
            }
        }

        if (quoteData != null) {
            Double mcap = quoteData.getMarketCapB();
            if (mcap != null) {
                builder.marketCapB(mcap);
                log.debug("Symbol {}: Calculated Market Cap B: {}", symbol, mcap);
            } else {
                log.debug("Symbol {}: Market Cap data missing in quote", symbol);
            }
            if (quoteData.getReference() != null) {
                builder.companyName(quoteData.getReference().getDescription());
            }
        } else {
            log.debug("Symbol {}: quoteData is null", symbol);
        }

        return builder.build();
    }

    private static Integer extractVolumeSmaPeriod(String variable) {
        if (variable == null) {
            return null;
        }
        String key = variable.trim().toUpperCase();
        if (key.startsWith("VOLUME_SMA")) {
            try {
                return Integer.parseInt(key.substring(10));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private String formatIndicatorExpressionDetails(MathExpression expr, ScreeningResult result) {
        if (expr == null || result == null) return null;
        Double leftVal = result.getIndicatorValue(expr.getLeftVariable());
        if (leftVal == null) return null;
        String leftVar = expr.getLeftVariable().toUpperCase();
        String leftStr = String.format("%s: %.1f", leftVar, leftVal);

        String rightVar = expr.getRightVariable().trim().toUpperCase();
        try {
            double rightConst = Double.parseDouble(rightVar);
            return leftStr + " (target: " + String.format("%.1f", rightConst) + ")";
        } catch (NumberFormatException e) {
            Double rightVal = result.getIndicatorValue(rightVar);
            if (rightVal != null) {
                double scale = expr.getRightScale() != null ? expr.getRightScale() : 1.0;
                double offset = expr.getRightOffset() != null ? expr.getRightOffset() : 0.0;
                double target = (rightVal * scale) + offset;
                if (scale != 1.0 || offset != 0.0) {
                    return String.format("%s, %s: %.1f (target: %.1f)", leftStr, rightVar, rightVal, target);
                }
                return String.format("%s, %s: %.1f", leftStr, rightVar, rightVal);
            }
            return leftStr + ", " + rightVar + ": N/A";
        }
    }
}
