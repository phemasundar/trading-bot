package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.expectedmove.ExpectedMoveCalculator;
import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import com.hemasundar.services.EarningsDataResolver;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.technical.ScreeningResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves symbol-level volatility metrics (single {@link IVDataRepository#getIVStats(String)} lookup)
 * and memoized 1-sigma {@link ExpectedMoveResult} calculations for option trading strategies.
 */
@Slf4j
final class StrategyVolatilityResolver {

    /** Utility class; not instantiable. */
    private StrategyVolatilityResolver() {
    }

    /**
     * Evaluates all symbol-level IV/HV volatility expressions using a single {@code getIVStats(symbol)} lookup.
     * Applies fail-open semantics whenever historical data is unavailable on either operand.
     *
     * @return {@code true} if the symbol passes all volatility expressions, {@code false} to skip the symbol
     */
    static boolean evaluateVolatilityExpressions(
            String strategyName,
            String symbol,
            List<MathExpression> ivExpressions,
            Optional<IVDataRepository> ivDataRepository,
            TechnicalIndicatorCache technicalIndicatorCache,
            FilterLogStore filterLogStore) {

        if (CollectionUtils.isEmpty(ivExpressions)) {
            return true;
        }

        Map<String, Object> stats = fetchIvStats(symbol, ivDataRepository);
        Map<String, Double> ivVars = new HashMap<>();
        putIfNumber(ivVars, "IV_RANK", stats.get("ivRank"));
        putIfNumber(ivVars, "IV_PERCENTILE", stats.get("ivPercentile"));
        putIfNumber(ivVars, "CURRENT_IV", stats.get("currentIV"));

        ScreeningResult cached = technicalIndicatorCache != null ? technicalIndicatorCache.get(symbol) : null;
        if (cached != null) {
            if (cached.getHistoricalVolatility() != null) {
                ivVars.put("HISTORICAL_VOLATILITY", cached.getHistoricalVolatility());
            }
            if (cached.getHistoricalVolatilityRank() != null) {
                ivVars.put("HV_RANK", cached.getHistoricalVolatilityRank());
            }
            if (cached.getCurrentIV() != null && !ivVars.containsKey("CURRENT_IV")) {
                ivVars.put("CURRENT_IV", cached.getCurrentIV());
            }
        }

        for (MathExpression expr : ivExpressions) {
            Double val = ivVars.get(expr.getLeftVariable().toUpperCase());
            boolean isRightMissing = false;
            try {
                Double.parseDouble(expr.getRightVariable().trim());
            } catch (NumberFormatException e) {
                isRightMissing = (ivVars.get(expr.getRightVariable().trim().toUpperCase()) == null);
            }
            String exprDetails = formatVolatilityExpressionDetails(expr, val, ivVars);
            if (val != null && !isRightMissing && !expr.evaluate(ivVars::get)) {
                log.debug("[{}] IV condition failed: {} (details: {}), skipping symbol", symbol, expr, exprDetails);
                filterLogStore.logSymbolFilter(strategyName, symbol, expr.toString(), exprDetails, 1, 0);
                return false;
            } else if (val != null && !isRightMissing) {
                filterLogStore.logSymbolFilter(strategyName, symbol, expr.toString(), exprDetails, 1, 1);
            }
        }
        return true;
    }

    /**
     * Resolves and memoizes the 1-sigma {@link ExpectedMoveResult} for {@code (chain, expiryDate)}.
     */
    static ExpectedMoveResult resolveExpectedMove(
            OptionChainResponse chain,
            String expiryDate,
            ExpectedMoveCalculator expectedMoveCalculator,
            QuotesCache quotesCache,
            FinnHubAPIs finnHubAPIs,
            Optional<IVDataRepository> ivDataRepository) {

        if (chain == null || StringUtils.isBlank(expiryDate)) {
            return null;
        }
        return chain.computeIfAbsentExpectedMove(expiryDate, cleanExpiry -> {
            String symbol = chain.getSymbol();
            QuoteData quoteData = (StringUtils.isNotBlank(symbol) && quotesCache != null)
                    ? quotesCache.get(symbol)
                    : null;
            Double savedCurrentIv = resolveCurrentIV(symbol, ivDataRepository);
            Double daysToNextEarnings = null;
            if (finnHubAPIs != null && StringUtils.isNotBlank(symbol)) {
                Map<String, Double> earningsVars = EarningsDataResolver.resolve(symbol, cleanExpiry, finnHubAPIs);
                daysToNextEarnings = earningsVars.get("DAYS_TO_NEXT_EARNINGS");
            }
            ExpectedMoveResult result = expectedMoveCalculator.calculateExpectedMoveWaterfall(
                    chain, cleanExpiry, quoteData, savedCurrentIv, daysToNextEarnings);
            if (result != null && result.isValid()) {
                log.debug("[{}] Expected Move [{}]: tier={}, bounds=[${} - ${}], reason={}",
                        symbol, cleanExpiry, result.getTierUsed(),
                        String.format("%.2f", result.getLowerBound()),
                        String.format("%.2f", result.getUpperBound()),
                        result.getReason());
            } else if (result != null) {
                log.warn("[{}] Expected Move unavailable [{}]: tier={}, reason={}",
                        symbol, cleanExpiry, result.getTierUsed(), result.getReason());
            }
            return result;
        });
    }

    /**
     * Fetches the cached IV stats map for {@code symbol} in a single repository lookup.
     */
    static Map<String, Object> fetchIvStats(String symbol, Optional<IVDataRepository> ivDataRepository) {
        if (StringUtils.isBlank(symbol) || ivDataRepository == null || ivDataRepository.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, Object> stats = ivDataRepository.get().getIVStats(symbol);
            return stats != null ? stats : Map.of();
        } catch (IllegalStateException e) {
            log.error("[{}] Configuration error fetching IV stats: {}", symbol, e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("[{}] Error fetching IV stats: {}, allowing trade (fail-open)", symbol, e.getMessage());
            return Map.of();
        }
    }

    /**
     * Resolves the latest saved 30-day ATM Current IV percentage from {@link IVDataRepository}.
     */
    static Double resolveCurrentIV(String symbol, Optional<IVDataRepository> ivDataRepository) {
        Map<String, Object> stats = fetchIvStats(symbol, ivDataRepository);
        return stats.get("currentIV") instanceof Number num ? num.doubleValue() : null;
    }

    /** Puts {@code value} into {@code target} as a double only when it is a {@link Number}. */
    private static void putIfNumber(Map<String, Double> target, String key, Object value) {
        if (value instanceof Number num) {
            target.put(key, num.doubleValue());
        }
    }

    /**
     * Builds the log-friendly detail string for a volatility expression, showing the left variable value and
     * the right variable value or target (after scale/offset); missing values render as {@code N/A}.
     */
    private static String formatVolatilityExpressionDetails(
            MathExpression expr, Double leftVal, Map<String, Double> ivVars) {
        if (expr == null) {
            return null;
        }
        String leftVar = expr.getLeftVariable().toUpperCase();
        String leftStr = leftVal != null ? String.format("%s: %.1f%%", leftVar, leftVal) : leftVar + ": N/A";
        String rightVar = expr.getRightVariable().trim().toUpperCase();
        try {
            double num = Double.parseDouble(rightVar);
            return leftStr + " (target: " + String.format("%.1f", num) + ")";
        } catch (NumberFormatException e) {
            Double rightVal = ivVars.get(rightVar);
            if (rightVal != null) {
                double scale = expr.getRightScale() != null ? expr.getRightScale() : 1.0;
                double offset = expr.getRightOffset() != null ? expr.getRightOffset() : 0.0;
                double target = (rightVal * scale) + offset;
                if (scale != 1.0 || offset != 0.0) {
                    return String.format("%s, %s: %.1f%% (target: %.1f%%)", leftStr, rightVar, rightVal, target);
                }
                return String.format("%s, %s: %.1f%%", leftStr, rightVar, rightVal);
            }
            return leftStr + ", " + rightVar + ": N/A";
        }
    }
}
