package com.hemasundar.utils;

import com.hemasundar.dto.Trade;
import com.hemasundar.dto.TradeLegDTO;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Utility for generating deterministic SHA-256 trade hashes for historical trade deduplication per day.
 * Uses leg action, optionType, strike, and quantity (along with Strategy, Ticker, Expiry, and Date).
 */
public class TradeHashUtil {

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");

    /** Prevents instantiation of this static utility class. */
    private TradeHashUtil() {
        // Utility class
    }

    /**
     * Generates a deterministic SHA-256 hex string for a trade opportunity based on trade setup details per day.
     *
     * @param strategyId      Strategy ID
     * @param trade           Trade DTO
     * @param executionTimeMs Execution timestamp in milliseconds
     * @return SHA-256 hash string unique per trade setup per calendar day
     */
    public static String generateTradeHash(String strategyId, Trade trade, long executionTimeMs) {
        long time = executionTimeMs > 0 ? executionTimeMs : System.currentTimeMillis();
        String dateStr = Instant.ofEpochMilli(time).atZone(MARKET_ZONE).toLocalDate().toString();
        return generateTradeHash(strategyId, trade, dateStr);
    }

    /**
     * Generates a deterministic SHA-256 hex string for a trade opportunity given a specific date string (YYYY-MM-DD).
     * Hashes on trade characteristics (Strategy ID, Symbol, Expiry, Leg Action/OptionType/Strike/Quantity, and Date).
     *
     * @param strategyId Strategy ID
     * @param trade      Trade DTO
     * @param dateStr    Execution date string (YYYY-MM-DD)
     * @return SHA-256 hash string
     */
    public static String generateTradeHash(String strategyId, Trade trade, String dateStr) {
        String date = dateStr != null ? dateStr : "";
        if (trade == null) {
            return sha256Hex(strategyId + ":" + date);
        }

        String symbol = trade.getSymbol() != null ? trade.getSymbol().toUpperCase() : "";
        String expiry = trade.getExpiryDate() != null ? trade.getExpiryDate() : "";

        String legsSummary = "";
        if (trade.getLegs() != null && !trade.getLegs().isEmpty()) {
            legsSummary = trade.getLegs().stream()
                    .map(TradeHashUtil::formatLegStructural)
                    .collect(Collectors.joining("|"));
        }

        String raw = String.format("%s:%s:%s:%s:%s", strategyId, symbol, expiry, legsSummary, date);
        return sha256Hex(raw);
    }

    /**
     * Returns the lowercase hex SHA-256 digest of {@code input} (UTF-8).
     *
     * @throws IllegalStateException if SHA-256 is unavailable
     */
    private static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * Formats a leg as {@code ACTION_TYPE_STRIKE_QTY} for hashing; returns an empty string for a {@code null} leg.
     */
    private static String formatLegStructural(TradeLegDTO leg) {
        if (leg == null) return "";
        return String.format(Locale.US, "%s_%s_%.2f_%d",
                leg.getAction() != null ? leg.getAction().toUpperCase() : "",
                leg.getOptionType() != null ? leg.getOptionType().toUpperCase() : "",
                leg.getStrike(),
                leg.getQuantity());
    }
}
