package com.hemasundar.services;

import com.hemasundar.options.expectedmove.OptionChainQuoteValidator;
import com.hemasundar.options.expectedmove.StrikeRow;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import lombok.experimental.UtilityClass;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * Classifies option expiration cycles ({@code LEAPS}, {@code MONTHLY}, {@code WEEKLY})
 * and extracts ATM straddle mid-prices and blended implied volatilities from option-chain rows.
 */
@UtilityClass
public class ExpirationCycleClassifier {

    private static final int LEAPS_DTE_THRESHOLD = 365;
    private static final double MAX_REASONABLE_IV_PCT = 1000.0;

    /**
     * Computes the ATM straddle mid-price (call mid + put mid) for the supplied strike row.
     *
     * @param atmRow nearest ATM strike row
     * @return rounded straddle mid-price, or {@code null} when quotes are incomplete
     */
    public static Double computeAtmStraddleMid(StrikeRow atmRow) {
        if (atmRow == null || atmRow.call() == null || atmRow.put() == null) {
            return null;
        }
        double callMid = OptionChainQuoteValidator.midPrice(atmRow.call());
        double putMid = OptionChainQuoteValidator.midPrice(atmRow.put());
        if (callMid <= 0.0 || putMid <= 0.0) {
            return null;
        }
        return round2(callMid + putMid);
    }

    /**
     * Computes the average ATM implied volatility percentage across call and put quotes.
     *
     * @param atmRow nearest ATM strike row
     * @return rounded blended ATM IV percentage, or {@code null} if unavailable
     */
    public static Double computeBlendedAtmIv(StrikeRow atmRow) {
        if (atmRow == null) {
            return null;
        }
        Double callIv = validIvPct(atmRow.call());
        Double putIv = validIvPct(atmRow.put());
        if (callIv != null && putIv != null) {
            return round2((callIv + putIv) / 2.0);
        }
        if (callIv != null) {
            return round2(callIv);
        }
        return putIv != null ? round2(putIv) : null;
    }

    /**
     * Extracts the raw Schwab expiration-type code from the ATM row or first available strike row.
     *
     * @param atmRow nearest ATM strike row
     * @param rows   all strike rows for the expiration
     * @return trimmed Schwab expiration type code, or {@code null} if absent
     */
    public static String extractRawExpirationType(StrikeRow atmRow, List<StrikeRow> rows) {
        if (atmRow != null) {
            String atmCode = firstNonBlankType(atmRow);
            if (atmCode != null) {
                return atmCode;
            }
        }
        if (CollectionUtils.isNotEmpty(rows)) {
            for (StrikeRow row : rows) {
                String code = firstNonBlankType(row);
                if (code != null) {
                    return code;
                }
            }
        }
        return null;
    }

    /**
     * Classifies an expiration cycle into {@code LEAPS}, {@code MONTHLY}, or {@code WEEKLY}.
     *
     * @param dte           days to expiration
     * @param rawSchwabType optional Schwab expiration type code
     * @param expiryDate    calendar expiration date
     * @return normalized cycle classification string
     */
    public static String classifyExpirationType(int dte, String rawSchwabType, LocalDate expiryDate) {
        if (dte > LEAPS_DTE_THRESHOLD) {
            return "LEAPS";
        }
        if (StringUtils.isNotBlank(rawSchwabType)) {
            String code = rawSchwabType.trim().toUpperCase();
            if ("S".equals(code) || "M".equals(code) || "R".equals(code)) {
                return "MONTHLY";
            }
            if ("W".equals(code)) {
                return "WEEKLY";
            }
        }
        return isThirdFridayMonthly(expiryDate) ? "MONTHLY" : "WEEKLY";
    }

    /**
     * Rounds a floating-point value to 2 decimal places, returning {@code 0.0} for non-finite inputs.
     */
    public static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * Rounds a floating-point value to 4 decimal places, returning {@code 0.0} for non-finite inputs.
     */
    public static double round4(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.round(value * 10_000.0) / 10_000.0;
    }

    /** Returns the option's IV percentage, or {@code null} if it is null, non-finite, non-positive or above {@code MAX_REASONABLE_IV_PCT}. */
    private static Double validIvPct(OptionData opt) {
        if (opt == null) {
            return null;
        }
        double iv = opt.getVolatility();
        if (Double.isNaN(iv) || Double.isInfinite(iv) || iv <= 0.0 || iv > MAX_REASONABLE_IV_PCT) {
            return null;
        }
        return iv;
    }

    /** Returns the trimmed expiration type from the row's call, else put; {@code null} if neither has one. */
    private static String firstNonBlankType(StrikeRow row) {
        if (row.call() != null && StringUtils.isNotBlank(row.call().getExpirationType())) {
            return row.call().getExpirationType().trim();
        }
        if (row.put() != null && StringUtils.isNotBlank(row.put().getExpirationType())) {
            return row.put().getExpirationType().trim();
        }
        return null;
    }

    /** Heuristic monthly check: third Friday (day 15-21), or the preceding Thursday (day 14-20) when Friday is a holiday. */
    private static boolean isThirdFridayMonthly(LocalDate date) {
        if (date == null) {
            return false;
        }
        int dom = date.getDayOfMonth();
        DayOfWeek dow = date.getDayOfWeek();
        return (dow == DayOfWeek.FRIDAY && dom >= 15 && dom <= 21)
                || (dow == DayOfWeek.THURSDAY && dom >= 14 && dom <= 20);
    }
}
