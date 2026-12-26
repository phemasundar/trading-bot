package com.hemasundar.options.expectedmove;

import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import org.apache.commons.lang3.StringUtils;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static com.hemasundar.options.expectedmove.OptionChainQuoteValidator.formatContractFailures;
import static com.hemasundar.options.expectedmove.OptionChainQuoteValidator.formatStrike;
import static com.hemasundar.options.expectedmove.OptionChainQuoteValidator.midPrice;

/**
 * Computes the 1-standard-deviation (~68.2% probability) Expected Move price boundaries for a
 * given underlying option chain and expiration date using the 3-Tier Waterfall + LEAPS engine:
 * <ol>
 *   <li><b>LEAPS Regime</b> ({@code minutesToExp > 525,600}, i.e., {@code DTE > 365}):
 *       Geometric lognormal model driven by saved 1Y ATM {@code currentIV} from {@code IVDataRepository}.</li>
 *   <li><b>Tier 1</b> ({@code 1 <= DTE <= 365}): Institutional 5-strike symmetric blend
 *       ({@code 60% ATM Straddle + 30% 1st OTM Strangle + 10% 2nd OTM Strangle}).</li>
 *   <li><b>Tier 2</b> ({@code 0DTE} or fallback): {@code 0.85 * ATM Straddle}.</li>
 *   <li><b>Tier 3</b> (Quote-degraded fallback): Annualized IV linear model using
 *       {@code IVDataRepository} {@code currentIV} first, falling back to {@code chain.getVolatility()}.</li>
 *   <li><b>Terminal Circuit Breaker</b>: Returns an invalid {@link ExpectedMoveResult} when all tiers fail.</li>
 * </ol>
 */
public class ExpectedMoveCalculator {

    public static final double MINUTES_PER_DAY = OptionChainQuoteValidator.MINUTES_PER_DAY;
    public static final double MINUTES_PER_YEAR = 525_600.0;
    public static final double STRIKE_SPACING_TOLERANCE = 0.001;
    public static final double SPOT_TIE_TOLERANCE = OptionChainQuoteValidator.SPOT_TIE_TOLERANCE;
    public static final double MAX_EQUITY_RELATIVE_SPREAD = OptionChainQuoteValidator.MAX_EQUITY_RELATIVE_SPREAD;
    public static final double TIER_1_MIN_BID = 0.05;
    public static final double TIER_1_MAX_SPREAD_PCT = 0.15;
    public static final double TIER_1_SANITY_CAP_MULTIPLIER = 1.05;
    public static final double TIER_1_MAX_EARNINGS_DAYS = 10.0;
    public static final double TIER_2_MIN_BID = 0.01;
    public static final double TIER_2_MAX_SPREAD_PCT = 0.25;
    public static final double TIER_2_STRADDLE_FACTOR = 0.85;
    public static final double INTRINSIC_PARITY_TOLERANCE = OptionChainQuoteValidator.INTRINSIC_PARITY_TOLERANCE;
    public static final double MAX_VALID_DECIMAL_IV = 10.0;

    private final OptionChainQuoteValidator quoteValidator;

    /**
     * Creates an {@link ExpectedMoveCalculator} backed by the system UTC clock.
     */
    public ExpectedMoveCalculator() {
        this(Clock.systemUTC());
    }

    /**
     * Creates an {@link ExpectedMoveCalculator} using an explicit {@link Clock} for
     * deterministic DTE-to-expiration time calculations in tests.
     *
     * @param clock time source, defaulting to {@link Clock#systemUTC()} when {@code null}
     */
    public ExpectedMoveCalculator(Clock clock) {
        this.quoteValidator = new OptionChainQuoteValidator(clock);
    }

    /**
     * Evaluates the full Expected Move waterfall for a single expiration date on an option chain.
     *
     * @param chain              option chain response for the symbol
     * @param expiryDate         expiration date string ({@code YYYY-MM-DD})
     * @param quoteData          cached underlying equity quote (nullable)
     * @param savedCurrentIvPct  saved 30-day ATM currentIV percentage from {@code IVDataRepository} (nullable)
     * @param daysToNextEarnings calendar days to next upcoming earnings event (nullable)
     * @return structured {@link ExpectedMoveResult}
     */
    public ExpectedMoveResult calculateExpectedMoveWaterfall(
            OptionChainResponse chain,
            String expiryDate,
            QuoteData quoteData,
            Double savedCurrentIvPct,
            Double daysToNextEarnings) {

        if (chain == null || StringUtils.isBlank(expiryDate)) {
            return ExpectedMoveResult.circuitBreaker(0.0, "Missing option chain or expiration date");
        }

        double spotPrice = quoteValidator.resolveSpotPrice(chain, quoteData);
        if (spotPrice <= 0.0 || Double.isNaN(spotPrice) || Double.isInfinite(spotPrice)) {
            return ExpectedMoveResult.circuitBreaker(0.0, "Invalid underlying spot price");
        }

        double minutesToExp = quoteValidator.computeMinutesToExp(chain, expiryDate);
        if (minutesToExp <= 0.0) {
            return ExpectedMoveResult.circuitBreaker(spotPrice, "Expiration has already passed");
        }

        List<StrikeRow> strikeRows = quoteValidator.buildStrikeRows(chain, expiryDate);
        if (strikeRows.isEmpty()) {
            return ExpectedMoveResult.circuitBreaker(spotPrice, "No option strikes available for expiry " + expiryDate);
        }

        Double savedIvDecimal = normalizeIvToDecimal(savedCurrentIvPct);
        String fallbackReasonPrefix = "";

        // Branch A: LEAPS Regime (DTE > 365 days -> minutesToExp > 525,600)
        if (minutesToExp > MINUTES_PER_YEAR) {
            if (savedIvDecimal != null) {
                double years = minutesToExp / MINUTES_PER_YEAR;
                double sigmaSqrtT = savedIvDecimal * Math.sqrt(years);
                double upperBound = spotPrice * Math.exp(sigmaSqrtT);
                double lowerBound = spotPrice * Math.exp(-sigmaSqrtT);
                double upsideMove = upperBound - spotPrice;
                double downsideMove = spotPrice - lowerBound;

                return ExpectedMoveResult.builder()
                        .valid(true)
                        .spotPrice(spotPrice)
                        .upsideMove(upsideMove)
                        .downsideMove(downsideMove)
                        .upperBound(upperBound)
                        .lowerBound(lowerBound)
                        .upsideMovePct((upsideMove / spotPrice) * 100.0)
                        .downsideMovePct((downsideMove / spotPrice) * 100.0)
                        .lognormal(true)
                        .tierUsed(ExpectedMoveTier.LEAPS_LOGNORMAL)
                        .reason(String.format("LEAPS geometric lognormal model (DTE > 365, saved currentIV %.1f%%)",
                                savedIvDecimal * 100.0))
                        .build();
            }
            fallbackReasonPrefix = "LEAPS skipped: saved currentIV unavailable; ";
        }

        int atmIdx = quoteValidator.findAtmIndex(strikeRows, spotPrice);

        // Branch B: Tier 1 (1 to 365 DTE -> 1,440 <= minutesToExp <= 525,600)
        if (minutesToExp >= MINUTES_PER_DAY && minutesToExp <= MINUTES_PER_YEAR) {
            ExpectedMoveResult tier1Result = tryTier1FiveStrikeBlend(
                    strikeRows, atmIdx, spotPrice, daysToNextEarnings);
            if (tier1Result.isValid()) {
                return tier1Result;
            }
            fallbackReasonPrefix = tier1Result.getReason() + "; ";
        }

        // Branch C: Tier 2 (0DTE primary or fallback from LEAPS / Tier 1)
        if (atmIdx >= 0 && atmIdx < strikeRows.size()) {
            StrikeRow atmRow = strikeRows.get(atmIdx);
            List<String> tier2Failures = new ArrayList<>(2);
            quoteValidator.validateNamedContract(tier2Failures, "ATM Call", atmRow, atmRow.call(),
                    spotPrice, true, TIER_2_MIN_BID, TIER_2_MAX_SPREAD_PCT);
            quoteValidator.validateNamedContract(tier2Failures, "ATM Put", atmRow, atmRow.put(),
                    spotPrice, false, TIER_2_MIN_BID, TIER_2_MAX_SPREAD_PCT);
            if (tier2Failures.isEmpty()) {
                double straddleMid = midPrice(atmRow.call()) + midPrice(atmRow.put());
                double em = TIER_2_STRADDLE_FACTOR * straddleMid;
                String tier2Reason = minutesToExp < MINUTES_PER_DAY
                        ? "0DTE primary 0.85x ATM straddle"
                        : fallbackReasonPrefix + "Fallback to Tier 2 (0.85x ATM straddle)";
                return buildSymmetricResult(spotPrice, em, ExpectedMoveTier.TIER_2_ATM_STRADDLE, tier2Reason);
            }
            fallbackReasonPrefix += "Tier 2 skipped: " + formatContractFailures(tier2Failures) + "; ";
        }

        // Branch D: Tier 3 (Quote-degraded fallback -> IVDataRepository currentIV first, then chain.volatility)
        Double tier3IvDecimal = savedIvDecimal != null
                ? savedIvDecimal
                : normalizeIvToDecimal(chain.getVolatility());
        String ivSource = savedIvDecimal != null ? "saved currentIV" : "chain volatility";

        if (tier3IvDecimal != null) {
            double effectiveMinutes = Math.max(minutesToExp, 1.0);
            double em = spotPrice * tier3IvDecimal * Math.sqrt(effectiveMinutes / MINUTES_PER_YEAR);
            return buildSymmetricResult(
                    spotPrice,
                    em,
                    ExpectedMoveTier.TIER_3_IV_LINEAR,
                    String.format("%sTier 3 annualized IV linear model (%s %.1f%%)",
                            fallbackReasonPrefix, ivSource, tier3IvDecimal * 100.0));
        }

        // Terminal Circuit Breaker
        return ExpectedMoveResult.circuitBreaker(
                spotPrice,
                fallbackReasonPrefix + "Tier 3 skipped: saved currentIV and chain volatility unavailable");
    }

    /**
     * Normalizes an implied volatility percentage (e.g. {@code 32.5} for {@code 32.5%}) to decimal form
     * ({@code 0.325}), rejecting non-positive, non-finite, or corrupted values.
     */
    public static Double normalizeIvToDecimal(Double ivPercent) {
        if (ivPercent == null || Double.isNaN(ivPercent) || Double.isInfinite(ivPercent) || ivPercent <= 0.0) {
            return null;
        }
        double decimal = ivPercent / 100.0;
        return decimal <= MAX_VALID_DECIMAL_IV ? decimal : null;
    }

    /**
     * Tier 1: blends ATM straddle (60%), first OTM strangle (30%) and second OTM strangle (10%) after
     * checking earnings proximity, strike spacing, quote quality and a 1.05x straddle sanity cap.
     *
     * @return a valid symmetric result, or a circuit-breaker result describing why Tier 1 was skipped
     */
    private ExpectedMoveResult tryTier1FiveStrikeBlend(
            List<StrikeRow> rows,
            int atmIdx,
            double spotPrice,
            Double daysToNextEarnings) {

        if (daysToNextEarnings != null && daysToNextEarnings <= TIER_1_MAX_EARNINGS_DAYS) {
            return ExpectedMoveResult.circuitBreaker(spotPrice,
                    String.format("Tier 1 skipped: earnings within 10 days (%.0fd <= 10d)", daysToNextEarnings));
        }
        if (atmIdx < 2 || atmIdx + 2 >= rows.size()) {
            return ExpectedMoveResult.circuitBreaker(spotPrice,
                    String.format("Tier 1 skipped: fewer than 2 strikes on each side of ATM (atmIdx=%d of %d strikes)",
                            atmIdx, rows.size()));
        }

        double expectedStep = rows.get(atmIdx - 1).strike() - rows.get(atmIdx - 2).strike();
        if (expectedStep <= 0.0) {
            return ExpectedMoveResult.circuitBreaker(spotPrice, "Tier 1 skipped: invalid strike step");
        }
        for (int i = atmIdx - 1; i < atmIdx + 2; i++) {
            double step = rows.get(i + 1).strike() - rows.get(i).strike();
            if (Math.abs(step - expectedStep) > STRIKE_SPACING_TOLERANCE) {
                return ExpectedMoveResult.circuitBreaker(spotPrice,
                        String.format("Tier 1 skipped: non-uniform strike spacing ($%s vs $%s)",
                                formatStrike(step), formatStrike(expectedStep)));
            }
        }

        StrikeRow atmRow = rows.get(atmIdx);
        StrikeRow callWing1 = rows.get(atmIdx + 1);
        StrikeRow callWing2 = rows.get(atmIdx + 2);
        StrikeRow putWing1 = rows.get(atmIdx - 1);
        StrikeRow putWing2 = rows.get(atmIdx - 2);

        List<String> tier1Failures = new ArrayList<>(6);
        quoteValidator.validateNamedContract(tier1Failures, "ATM Call", atmRow, atmRow.call(), spotPrice, true, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        quoteValidator.validateNamedContract(tier1Failures, "ATM Put", atmRow, atmRow.put(), spotPrice, false, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        quoteValidator.validateNamedContract(tier1Failures, "1st OTM Call", callWing1, callWing1.call(), spotPrice, true, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        quoteValidator.validateNamedContract(tier1Failures, "1st OTM Put", putWing1, putWing1.put(), spotPrice, false, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        quoteValidator.validateNamedContract(tier1Failures, "2nd OTM Call", callWing2, callWing2.call(), spotPrice, true, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        quoteValidator.validateNamedContract(tier1Failures, "2nd OTM Put", putWing2, putWing2.put(), spotPrice, false, TIER_1_MIN_BID, TIER_1_MAX_SPREAD_PCT);
        if (!tier1Failures.isEmpty()) {
            return ExpectedMoveResult.circuitBreaker(spotPrice,
                    "Tier 1 skipped: " + formatContractFailures(tier1Failures));
        }

        double atmStraddle = midPrice(atmRow.call()) + midPrice(atmRow.put());
        double firstOtmStrangle = midPrice(callWing1.call()) + midPrice(putWing1.put());
        double secondOtmStrangle = midPrice(callWing2.call()) + midPrice(putWing2.put());

        double blendedEm = (0.60 * atmStraddle) + (0.30 * firstOtmStrangle) + (0.10 * secondOtmStrangle);
        double sanityCap = TIER_1_SANITY_CAP_MULTIPLIER * atmStraddle;
        if (blendedEm > sanityCap + 1e-9) {
            return ExpectedMoveResult.circuitBreaker(
                    spotPrice,
                    String.format("Tier 1 skipped: blended EM $%.2f exceeded 1.05x ATM straddle sanity cap ($%.2f)",
                            blendedEm, sanityCap));
        }

        return buildSymmetricResult(
                spotPrice,
                blendedEm,
                ExpectedMoveTier.TIER_1_FIVE_STRIKE_BLEND,
                "Tier 1 5-strike blend (60/30/10)");
    }

    /**
     * Builds a valid symmetric expected-move result around spot; the lower bound is floored at zero
     * and the downside move is adjusted accordingly.
     */
    private ExpectedMoveResult buildSymmetricResult(
            double spotPrice,
            double em,
            ExpectedMoveTier tier,
            String reason) {

        double upperBound = spotPrice + em;
        double lowerBound = Math.max(0.0, spotPrice - em);
        double actualDownsideMove = spotPrice - lowerBound;

        return ExpectedMoveResult.builder()
                .valid(true)
                .spotPrice(spotPrice)
                .upsideMove(em)
                .downsideMove(actualDownsideMove)
                .upperBound(upperBound)
                .lowerBound(lowerBound)
                .upsideMovePct((em / spotPrice) * 100.0)
                .downsideMovePct((actualDownsideMove / spotPrice) * 100.0)
                .lognormal(false)
                .tierUsed(tier)
                .reason(reason)
                .build();
    }
}
