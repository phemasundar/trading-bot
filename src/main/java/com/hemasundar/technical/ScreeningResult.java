package com.hemasundar.technical;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Technical screening snapshot and calculated indicator values for a single security.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ScreeningResult {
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
    private Double historicalVolatility;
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

    /** ISO timestamp of the latest pre-calculated Expected Move snapshot for this symbol, if available. */
    private String expectedMoveUpdatedAt;

    /**
     * Returns {@code allTechnicalIndicatorsSummary} when populated, falling back to
     * {@link #getFormattedSummary()} for serializing a single canonical summary field.
     */
    public String getAllTechnicalIndicatorsSummary() {
        return allTechnicalIndicatorsSummary != null ? allTechnicalIndicatorsSummary : getFormattedSummary();
    }

    /**
     * Builds a concise plain-text summary of the screening result.
     * Used internally for Telegram alerts and to populate {@code allTechnicalIndicatorsSummary};
     * excluded from direct JSON serialization to avoid duplicate payload keys.
     */
    @JsonIgnore
    public String getFormattedSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("  💰 Price: $").append(String.format("%.2f", currentPrice)).append("\n");

        if (dropType != null && !dropType.isEmpty()) {
            sb.append("  📉 Drop: ").append(String.format("%.2f%%", dropPercent));
            sb.append(" (").append(dropType).append(")").append("\n");
            sb.append("  📌 Ref Price: $").append(String.format("%.2f", referencePrice)).append("\n");
        }

        sb.append("  📊 Volume: ").append(formatVolume(volume)).append("\n");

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

        sb.append("  📊 SMAs: ");
        if (maValues != null && !maValues.isEmpty()) {
            List<String> maStrings = new ArrayList<>();
            maValues.forEach((period, value) -> maStrings.add(String.format("SMA%d($%.2f)", period, value)));
            sb.append(String.join(", ", maStrings));
        } else {
            sb.append("None");
        }
        sb.append("\n");

        if (emaValues != null && !emaValues.isEmpty()) {
            sb.append("  📈 EMAs: ");
            List<String> emaStrings = new ArrayList<>();
            emaValues.forEach((period, value) -> emaStrings.add(String.format("EMA%d($%.2f)", period, value)));
            sb.append(String.join(", ", emaStrings));
            sb.append("\n");
        }

        if (historicalVolatility != null && historicalVolatilityRank != null) {
            sb.append("  📈 HV: ").append(String.format("%.1f%% (Rank: %.1f)", historicalVolatility, historicalVolatilityRank)).append("\n");
        } else if (historicalVolatility != null) {
            sb.append("  📈 HV: ").append(String.format("%.1f%%", historicalVolatility)).append("\n");
        } else if (historicalVolatilityRank != null) {
            sb.append("  📈 HV Rank: ").append(String.format("%.1f", historicalVolatilityRank)).append("\n");
        }

        if (ivPercentile != null || ivRank != null || currentIV != null) {
            List<String> ivParts = new ArrayList<>();
            if (ivPercentile != null) ivParts.add(String.format("Percentile: %.1f%%", ivPercentile));
            if (ivRank != null) ivParts.add(String.format("Rank: %.1f%%", ivRank));
            if (currentIV != null) ivParts.add(String.format("ATM: %.1f%%", currentIV));
            sb.append("  📊 IV: ").append(String.join(", ", ivParts)).append("\n");
        }

        if (marketCapB != null) {
            sb.append("  🏢 Mkt Cap: ").append(formatMarketCap(marketCapB)).append("\n");
        }

        if (atr != null) {
            sb.append("  📏 ATR: ").append(String.format("%.2f", atr)).append("\n");
        }

        return sb.toString();
    }

    /**
     * Formats a share volume with a K/M suffix (two decimals) when at least 1,000.
     *
     * @param volume share volume
     * @return human-readable volume
     */
    private String formatVolume(long volume) {
        if (volume >= 1_000_000) {
            return String.format("%.2fM", volume / 1_000_000.0);
        } else if (volume >= 1_000) {
            return String.format("%.2fK", volume / 1_000.0);
        }
        return String.valueOf(volume);
    }

    /**
     * Formats a market cap given in billions as a $T / $B / $M string.
     *
     * @param capB market capitalization in billions of dollars
     * @return human-readable market cap
     */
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
            case "HISTORICAL_VOLATILITY" -> historicalVolatility;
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

    /**
     * Resolves period-based indicator keys (SMA/EMA/VOLUME_SMA/N-day highs and drops from high) from the stored period maps.
     *
     * @param key upper-cased variable name, e.g. {@code SMA50} or {@code ATR_DROP_FROM_HIGH_20}
     * @return resolved value, or null if the key is unrecognized or the data is unavailable
     */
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

    /**
     * Parses an integer indicator period.
     *
     * @param suffix numeric period text
     * @return the period, or null if not a valid integer
     */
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
            maValues.forEach((period, value) ->
                    maOutput.append(String.format("║   SMA(%d): %-13.2f %32s ║\n", period, value, "")));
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
