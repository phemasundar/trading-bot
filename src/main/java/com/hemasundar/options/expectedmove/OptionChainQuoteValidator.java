package com.hemasundar.options.expectedmove;

import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.ExpirationDateKey;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.pojos.QuotesResponse.Quote;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Validates underlying spot prices, option settlement horizons, paired strike grids,
 * and bid/ask quote hygiene guardrails prior to Expected Move computation.
 */
@Slf4j
public class OptionChainQuoteValidator {

    public static final double MINUTES_PER_DAY = 1_440.0;
    public static final double SPOT_TIE_TOLERANCE = 0.001;
    public static final double MAX_EQUITY_RELATIVE_SPREAD = 0.05;
    public static final double INTRINSIC_PARITY_TOLERANCE = 0.05;

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");
    private static final LocalTime SETTLEMENT_TIME = LocalTime.of(16, 0);

    private final Clock clock;

    /** Creates a validator backed by the system UTC clock. */
    public OptionChainQuoteValidator() {
        this(Clock.systemUTC());
    }

    /**
     * Creates a validator using an explicit {@link Clock} for deterministic DTE calculations.
     *
     * @param clock time source, defaulting to {@link Clock#systemUTC()} when {@code null}
     */
    public OptionChainQuoteValidator(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Pairs Call and Put contracts into strike-sorted {@link StrikeRow} entries for a single expiration.
     */
    public List<StrikeRow> buildStrikeRows(OptionChainResponse chain, String expiryDate) {
        if (chain == null || StringUtils.isBlank(expiryDate)) {
            return List.of();
        }
        String cleanDate = expiryDate.length() >= 10 ? expiryDate.substring(0, 10) : expiryDate;
        Map<String, List<OptionData>> callMap = chain.getOptionDataForASpecificExpiryDate(OptionType.CALL, cleanDate);
        Map<String, List<OptionData>> putMap = chain.getOptionDataForASpecificExpiryDate(OptionType.PUT, cleanDate);

        TreeMap<Long, OptionData> callsByScaledStrike = extractOptionsByScaledStrike(callMap);
        TreeMap<Long, OptionData> putsByScaledStrike = extractOptionsByScaledStrike(putMap);

        TreeMap<Long, Double> allStrikes = new TreeMap<>();
        callsByScaledStrike.forEach((k, v) -> allStrikes.put(k, v.getStrikePrice()));
        putsByScaledStrike.forEach((k, v) -> allStrikes.putIfAbsent(k, v.getStrikePrice()));

        List<StrikeRow> rows = new ArrayList<>(allStrikes.size());
        for (Map.Entry<Long, Double> entry : allStrikes.entrySet()) {
            long key = entry.getKey();
            rows.add(new StrikeRow(entry.getValue(), callsByScaledStrike.get(key), putsByScaledStrike.get(key)));
        }
        return rows;
    }

    /**
     * Resolves live underlying spot price preferring tight live {@code (bid + ask) / 2},
     * falling back to {@code mark}, {@code lastPrice}, or {@code chain.getUnderlyingPrice()}.
     */
    public double resolveSpotPrice(OptionChainResponse chain, QuoteData quoteData) {
        if (quoteData != null && quoteData.getQuote() != null) {
            Quote quote = quoteData.getQuote();
            Double bid = quote.getBidPrice();
            Double ask = quote.getAskPrice();
            if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
                double mid = (bid + ask) / 2.0;
                if ((ask - bid) / mid <= MAX_EQUITY_RELATIVE_SPREAD) {
                    return mid;
                }
            }
            if (quote.getMark() != null && quote.getMark() > 0.0) {
                return quote.getMark();
            }
            if (quote.getLastPrice() != null && quote.getLastPrice() > 0.0) {
                return quote.getLastPrice();
            }
            if (quote.getClosePrice() != null && quote.getClosePrice() > 0.0) {
                return quote.getClosePrice();
            }
        }

        if (chain != null) {
            if (chain.getUnderlying() instanceof Map<?, ?> map) {
                Double bid = extractPositiveNumber(map.get("bid"));
                Double ask = extractPositiveNumber(map.get("ask"));
                if (bid != null && ask != null && ask >= bid) {
                    double mid = (bid + ask) / 2.0;
                    if ((ask - bid) / mid <= MAX_EQUITY_RELATIVE_SPREAD) {
                        return mid;
                    }
                }
                for (String key : List.of("mark", "last", "close")) {
                    Double val = extractPositiveNumber(map.get(key));
                    if (val != null) {
                        return val;
                    }
                }
            }
            if (chain.getUnderlyingPrice() > 0.0) {
                return chain.getUnderlyingPrice();
            }
        }
        return 0.0;
    }

    /**
     * Computes exact minutes remaining until standard US option settlement (16:00 America/New_York)
     * on the given expiration date.
     */
    public double computeMinutesToExp(OptionChainResponse chain, String expiryDate) {
        String cleanDate = expiryDate.length() >= 10 ? expiryDate.substring(0, 10) : expiryDate.trim();
        Integer chainDte = findChainDaysToExpiry(chain, cleanDate);
        try {
            LocalDate expiryLocalDate = LocalDate.parse(cleanDate);
            ZonedDateTime nowEt = ZonedDateTime.now(clock.withZone(MARKET_ZONE));
            ZonedDateTime settlementEt = ZonedDateTime.of(expiryLocalDate, SETTLEMENT_TIME, MARKET_ZONE);

            if (expiryLocalDate.isBefore(nowEt.toLocalDate()) && chainDte != null && chainDte > 0) {
                return chainDte * MINUTES_PER_DAY;
            }
            return Duration.between(nowEt, settlementEt).toSeconds() / 60.0;
        } catch (Exception e) {
            log.warn("Could not parse expiry date '{}' for minutesToExp; falling back to chain DTE", expiryDate);
            return chainDte != null ? chainDte * MINUTES_PER_DAY : -1.0;
        }
    }

    /**
     * Validates an individual option contract against two-sided market, penny-tick bid floor,
     * relative bid-ask spread cap, and intrinsic value parity guardrails.
     */
    public boolean isValidContract(
            OptionData contract,
            double spotPrice,
            boolean isCall,
            double minBid,
            double maxSpreadPct) {

        return validateContract(contract, spotPrice, isCall, minBid, maxSpreadPct) == null;
    }

    /**
     * Validates an individual option contract and returns a concise diagnostic description of the
     * failed guardrail (or {@code null} if all checks pass).
     */
    public String validateContract(
            OptionData contract,
            double spotPrice,
            boolean isCall,
            double minBid,
            double maxSpreadPct) {

        if (contract == null) {
            return "missing contract";
        }
        double bid = contract.getBid();
        double ask = contract.getAsk();
        if (bid <= 0.0 || bid < minBid) {
            return String.format("bid $%.2f < min $%.2f", bid, minBid);
        }
        if (ask < bid) {
            return String.format("inverted quote (bid $%.2f > ask $%.2f)", bid, ask);
        }
        double mid = (bid + ask) / 2.0;
        if (mid <= 0.0) {
            return String.format("non-positive mid $%.2f", mid);
        }
        double relativeSpread = (ask - bid) / mid;
        if (relativeSpread > maxSpreadPct + 1e-9) {
            return String.format("spread %.1f%% > max %.0f%% ($%.2f/$%.2f)",
                    relativeSpread * 100.0, maxSpreadPct * 100.0, bid, ask);
        }
        double intrinsic = isCall
                ? Math.max(0.0, spotPrice - contract.getStrikePrice())
                : Math.max(0.0, contract.getStrikePrice() - spotPrice);
        if ((mid + INTRINSIC_PARITY_TOLERANCE + 1e-9) < intrinsic) {
            return String.format("mid $%.2f + $%.2f < intrinsic $%.2f",
                    mid, INTRINSIC_PARITY_TOLERANCE, intrinsic);
        }
        return null;
    }

    /**
     * Validates a labeled strike contract and appends any failure message to {@code failures}.
     */
    public void validateNamedContract(
            List<String> failures,
            String label,
            StrikeRow row,
            OptionData contract,
            double spotPrice,
            boolean isCall,
            double minBid,
            double maxSpreadPct) {

        String err = validateContract(contract, spotPrice, isCall, minBid, maxSpreadPct);
        if (err != null) {
            failures.add(String.format("%s $%s (%s)", label, formatStrike(row.strike()), err));
        }
    }

    /**
     * Finds the strike index nearest to {@code spotPrice}, breaking exact midpoint ties by
     * choosing the strike with the tighter combined Call + Put dollar bid-ask spread.
     */
    public int findAtmIndex(List<StrikeRow> rows, double spotPrice) {
        if (CollectionUtils.isEmpty(rows)) {
            return -1;
        }
        int bestIdx = 0;
        double bestDistance = Math.abs(rows.get(0).strike() - spotPrice);
        double bestCombinedSpread = combinedDollarSpread(rows.get(0));

        for (int i = 1; i < rows.size(); i++) {
            StrikeRow row = rows.get(i);
            double distance = Math.abs(row.strike() - spotPrice);
            double spread = combinedDollarSpread(row);

            if (distance < bestDistance - SPOT_TIE_TOLERANCE) {
                bestIdx = i;
                bestDistance = distance;
                bestCombinedSpread = spread;
            } else if (Math.abs(distance - bestDistance) <= SPOT_TIE_TOLERANCE && spread < bestCombinedSpread) {
                bestIdx = i;
                bestDistance = distance;
                bestCombinedSpread = spread;
            }
        }
        return bestIdx;
    }

    /** Summarizes failed contract checks into a compact single-line diagnostic. */
    public static String formatContractFailures(List<String> failures) {
        if (failures.size() <= 2) {
            return String.join(", ", failures);
        }
        return failures.get(0) + " + " + (failures.size() - 1) + " other contracts";
    }

    /** Formats option strike prices cleanly without trailing zero noise on integers. */
    public static String formatStrike(double strike) {
        if (Math.abs(strike - Math.rint(strike)) < 1e-6) {
            return String.valueOf(Math.round(strike));
        }
        return String.format("%.2f", strike);
    }

    /** Computes midpoint price of a valid option contract. */
    public static double midPrice(OptionData contract) {
        return (contract.getBid() + contract.getAsk()) / 2.0;
    }

    /**
     * Sums the call and put bid-ask spreads of a strike row in dollars.
     *
     * @return combined spread, or {@link Double#POSITIVE_INFINITY} if either side is missing or has an invalid quote
     */
    private static double combinedDollarSpread(StrikeRow row) {
        if (row.call() == null || row.put() == null) {
            return Double.POSITIVE_INFINITY;
        }
        if (row.call().getBid() <= 0.0 || row.call().getAsk() < row.call().getBid()
                || row.put().getBid() <= 0.0 || row.put().getAsk() < row.put().getBid()) {
            return Double.POSITIVE_INFINITY;
        }
        return (row.call().getAsk() - row.call().getBid()) + (row.put().getAsk() - row.put().getBid());
    }

    /**
     * Indexes the first contract of each strike by strike price scaled to an integer (x10,000) to avoid
     * floating-point key mismatches; the first contract wins on duplicates.
     *
     * @return strike-ordered map, empty if the input is empty
     */
    private static TreeMap<Long, OptionData> extractOptionsByScaledStrike(Map<String, List<OptionData>> strikeMap) {
        TreeMap<Long, OptionData> result = new TreeMap<>();
        if (MapUtils.isEmpty(strikeMap)) {
            return result;
        }
        for (List<OptionData> list : strikeMap.values()) {
            if (CollectionUtils.isNotEmpty(list) && list.get(0) != null) {
                OptionData opt = list.get(0);
                long scaledKey = Math.round(opt.getStrikePrice() * 10_000.0);
                result.putIfAbsent(scaledKey, opt);
            }
        }
        return result;
    }

    /**
     * Looks up the days-to-expiry for an expiration date in the chain's call/put maps.
     *
     * @return days to expiry, or null if the date is not present
     */
    private static Integer findChainDaysToExpiry(OptionChainResponse chain, String cleanExpiryDate) {
        return Stream.of(chain.getCallExpDateMap(), chain.getPutExpDateMap())
                .filter(MapUtils::isNotEmpty)
                .flatMap(m -> m.keySet().stream())
                .filter(k -> cleanExpiryDate.equals(k.getDate()))
                .map(ExpirationDateKey::getDaysToExpiry)
                .findFirst()
                .orElse(null);
    }

    /** Returns the value as a double if it is a positive {@link Number}; otherwise null. */
    private static Double extractPositiveNumber(Object raw) {
        if (raw instanceof Number num && num.doubleValue() > 0.0) {
            return num.doubleValue();
        }
        return null;
    }
}
