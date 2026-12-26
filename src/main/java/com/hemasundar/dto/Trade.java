package com.hemasundar.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import com.hemasundar.options.models.LongCallLeap;
import com.hemasundar.options.models.TradeSetup;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

/**
 * Represents a single trade opportunity found by a strategy.
 * Contains common fields and per-leg details for strategy-specific display.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Trade {

    /**
     * Stock symbol (e.g., "AAPL")
     */
    private String symbol;

    /**
     * Strategy type (e.g., "LONG_CALL_LEAP")
     */
    private String strategyType;

    /**
     * Cost savings percentage comparing option route vs buying stock.
     */
    private Double costSavingsPercent;

    /**
     * Company full name
     */
    private String companyName;

    /**
     * Current underlying stock price
     */
    private double underlyingPrice;

    /**
     * Option expiration date (YYYY-MM-DD)
     */
    private String expiryDate;

    /**
     * Date when this trade was found/recorded (YYYY-MM-DD)
     */
    private String foundDate;

    /**
     * Days to expiration
     */
    private int dte;

    /**
     * Individual legs of the trade (BUY/SELL actions with strikes, deltas,
     * premiums).
     * Number of legs varies by strategy type.
     */
    private List<TradeLegDTO> legs;

    /**
     * Breakeven CAGR representing the annualized return rate needed to reach
     * breakeven.
     * Optional metric not available on all strategies.
     */
    private Double breakevenCAGR;

    /**
     * Net credit received (positive) or debit paid (negative)
     */
    private double netCredit;

    /**
     * Maximum potential loss
     */
    private double maxLoss;

    /**
     * Return on risk percentage
     */
    private double returnOnRisk;

    /**
     * Return on risk CAGR percentage (annualized return on risk)
     */
    private Double returnOnRiskCAGR;

    /**
     * Breakeven price for the underlying
     */
    private double breakEvenPrice;

    /**
     * Breakeven as percentage from current price
     */
    private double breakEvenPercent;

    /**
     * Upper breakeven price (for strategies like BWB, Iron Condor)
     */
    private double upperBreakEvenPrice;

    /**
     * Upper breakeven as percentage from current price
     */
    private double upperBreakEvenPercent;

    /**
     * Expected Move lower 1-sigma price boundary
     */
    private Double expectedMoveLowerPrice;

    /**
     * Expected Move upper 1-sigma price boundary
     */
    private Double expectedMoveUpperPrice;

    /**
     * Expected Move upside dollar move from spot price
     */
    private Double expectedMoveUpsideDollars;

    /**
     * Expected Move downside dollar move from spot price
     */
    private Double expectedMoveDownsideDollars;

    /**
     * Expected Move upside move as percentage of spot price
     */
    private Double expectedMoveUpsidePct;

    /**
     * Expected Move downside move as percentage of spot price
     */
    private Double expectedMoveDownsidePct;

    /**
     * Active waterfall tier label used to compute Expected Move (e.g. "Tier 1", "Tier 2", "Tier 3", "LEAPS")
     */
    private String expectedMoveTier;

    /**
     * Diagnostic reason explaining why this Expected Move tier was selected (e.g. fallback cause)
     */
    private String expectedMoveReason;

    /**
     * Net extrinsic value of the strategy
     */
    private double netExtrinsicValue;

    /**
     * Annualized net extrinsic value as percentage of max loss (risk capital)
     */
    private double annualizedNetExtrinsicValueToCapitalPercentage;

    /**
     * Full trade details text (matching Telegram format) for expandable view.
     */
    private String tradeDetails;

    /**
     * Technical indicators summary calculated during strategy execution.
     */
    private String techIndicators;

    /**
     * Converts a {@link TradeSetup} to a {@link Trade} DTO without an external company name lookup.
     *
     * @param setup  the {@link TradeSetup} from strategy execution
     * @param symbol stock symbol to assign
     * @return {@link Trade} DTO ready for persistence/display
     */
    public static Trade fromTradeSetup(TradeSetup setup, String symbol) {
        return fromTradeSetup(setup, symbol, null);
    }

    /**
     * Converts a {@link TradeSetup} to a {@link Trade} DTO with an optional resolved company name.
     *
     * @param setup       the {@link TradeSetup} from strategy execution
     * @param symbol      stock symbol to assign
     * @param companyName optional company description (nullable)
     * @return {@link Trade} DTO ready for persistence/display
     */
    public static Trade fromTradeSetup(TradeSetup setup, String symbol, String companyName) {
        List<TradeLegDTO> legDTOs = setup.getLegs().stream()
                .map(leg -> TradeLegDTO.builder()
                        .action(leg.getAction())
                        .optionType(leg.getOptionType())
                        .quantity(leg.getQuantity())
                        .strike(leg.getStrike())
                        .delta(leg.getDelta())
                        .premium(leg.getPremium())
                        .optionData(leg.getOptionData())
                        .build())
                .toList();

        StringBuilder details = new StringBuilder();
        for (TradeLegDTO leg : legDTOs) {
            String qtyStr = leg.getQuantity() > 1 ? leg.getQuantity() + "x " : "";
            details.append(leg.getAction()).append(" ")
                    .append(qtyStr)
                    .append(String.format("%.0f", leg.getStrike())).append(" ")
                    .append(leg.getOptionType())
                    .append(" (δ ").append(String.format("%.2f", leg.getDelta())).append(")")
                    .append(" → $").append(String.format("%.2f", leg.getPremium()))
                    .append("\n");
        }

        double netAmount = setup.getNetCredit();
        if (netAmount >= 0) {
            details.append("Credit: $").append(String.format("%.0f", netAmount));
        } else {
            details.append("Debit: $").append(String.format("%.0f", -netAmount));
        }
        details.append(" | Max Loss: $").append(String.format("%.0f", setup.getMaxLoss()));

        double ror = setup.getReturnOnRisk();
        if (ror > 0) {
            details.append(" | RoR: ").append(String.format("%.2f", ror)).append("%");
        }

        details.append("\nBE: $").append(String.format("%.2f", setup.getBreakEvenPrice()))
                .append(" (").append(String.format("%.2f", setup.getBreakEvenPercentage())).append("%)");

        double upperBE = setup.getUpperBreakEvenPrice();
        if (upperBE > 0 && Math.abs(upperBE - setup.getBreakEvenPrice()) > 0.01) {
            details.append(" | Upper BE: $").append(String.format("%.2f", upperBE))
                    .append(" (").append(String.format("%.2f", setup.getUpperBreakEvenPercentage()))
                    .append("%)");
        }

        Double cagr = setup.getBreakevenCAGR();
        if (cagr != null) {
            details.append(" [CAGR: ").append(String.format("%.2f", cagr)).append("%]");
        }

        ExpectedMoveResult em = setup.getExpectedMove();
        Double emLower = null;
        Double emUpper = null;
        Double emUpside = null;
        Double emDownside = null;
        Double emUpsidePct = null;
        Double emDownsidePct = null;
        String emTier = null;
        String emReason = null;

        if (em != null && em.isValid()) {
            emLower = em.getLowerBound();
            emUpper = em.getUpperBound();
            emUpside = em.getUpsideMove();
            emDownside = em.getDownsideMove();
            emUpsidePct = em.getUpsideMovePct();
            emDownsidePct = em.getDownsideMovePct();
            emTier = em.getTierUsed() != null ? em.getTierUsed().getShortLabel() : "EM";
            emReason = StringUtils.isNotBlank(em.getReason()) ? em.getReason().trim() : null;

            details.append("\nEM (1σ, ").append(emTier).append("): $")
                    .append(String.format("%.2f", emLower))
                    .append(" – $").append(String.format("%.2f", emUpper));
            if (em.isLognormal()) {
                details.append(" (-$").append(String.format("%.2f", emDownside))
                        .append(" / +$").append(String.format("%.2f", emUpside))
                        .append(", -").append(String.format("%.2f", emDownsidePct))
                        .append("% / +").append(String.format("%.2f", emUpsidePct)).append("%)");
            } else {
                details.append(" (±$").append(String.format("%.2f", emUpside))
                        .append(" / ±").append(String.format("%.2f", emUpsidePct)).append("%)");
            }
            if (emReason != null) {
                details.append("\nEM tier selection notes: ").append(emReason);
            }
        }

        Double costSavings = setup.getCostSavingsPercent();
        String strategyType = setup.getStrategyType();
        if (setup instanceof LongCallLeap leap) {
            if (costSavings == null) {
                costSavings = leap.getCostSavingsPercent();
            }
            if (strategyType == null) {
                strategyType = "LONG_CALL_LEAP";
            }
            double costOpt = leap.getFinalCostOfOption();
            double costStock = leap.getFinalCostOfBuying();
            double diffPct = costSavings != null ? costSavings : (costStock > 0 ? ((costStock - costOpt) / costStock) * 100 : 0);
            details.append("\nCost (Opt/Stock): $").append(String.format("%.2f", costOpt))
                    .append(" / $").append(String.format("%.2f", costStock))
                    .append(" (").append(String.format("%.1f", diffPct)).append("% cheaper)");
        }

        // Output Net Extrinsic Value for everything using
        // getAnnualizedNetExtrinsicValueToCapitalPercentage
        // (excluding single-leg buying if it's already represented somehow, but
        // generally helpful)
        if (setup.getNetExtrinsicValue() != 0) {
            details.append("\nNet Extrinsic (Annualized to price): $").append(String.format("%.2f", setup.getNetExtrinsicValue()))
                    .append(" (").append(String.format("%.2f", setup.getAnnualizedNetExtrinsicValueToCapitalPercentage()))
                    .append("%)");
        }

        return Trade.builder()
                .companyName(companyName)
                .symbol(symbol)
                .strategyType(strategyType)
                .costSavingsPercent(costSavings)
                .underlyingPrice(setup.getCurrentPrice())
                .expiryDate(setup.getExpiryDate())
                .dte(setup.getDaysToExpiration())
                .legs(legDTOs)
                .netCredit(setup.getNetCredit())
                .maxLoss(setup.getMaxLoss())
                .returnOnRisk(setup.getReturnOnRisk())
                .returnOnRiskCAGR(setup.getReturnOnRiskCAGR())
                .breakEvenPrice(setup.getBreakEvenPrice())
                .breakEvenPercent(setup.getBreakEvenPercentage())
                .upperBreakEvenPrice(setup.getUpperBreakEvenPrice())
                .upperBreakEvenPercent(setup.getUpperBreakEvenPercentage())
                .expectedMoveLowerPrice(emLower)
                .expectedMoveUpperPrice(emUpper)
                .expectedMoveUpsideDollars(emUpside)
                .expectedMoveDownsideDollars(emDownside)
                .expectedMoveUpsidePct(emUpsidePct)
                .expectedMoveDownsidePct(emDownsidePct)
                .expectedMoveTier(emTier)
                .expectedMoveReason(emReason)
                .breakevenCAGR(setup.getBreakevenCAGR())
                .netExtrinsicValue(setup.getNetExtrinsicValue())
                .annualizedNetExtrinsicValueToCapitalPercentage(setup.getAnnualizedNetExtrinsicValueToCapitalPercentage())
                .tradeDetails(details.toString())
                .build();
    }

    /**
     * Deterministically reconstructs the human-readable {@code tradeDetails} summary
     * from this trade's persisted numeric, leg, breakeven, and Expected Move fields.
     * Used when hydrating compacted {@code historical_trades} rows that omit {@code tradeDetails}.
     *
     * @return formatted multi-line trade summary
     */
    public String buildSummaryDetails() {
        StringBuilder details = new StringBuilder();
        if (legs != null) {
            for (TradeLegDTO leg : legs) {
                if (leg == null) {
                    continue;
                }
                String qtyStr = leg.getQuantity() > 1 ? leg.getQuantity() + "x " : "";
                details.append(leg.getAction()).append(" ")
                        .append(qtyStr)
                        .append(String.format("%.0f", leg.getStrike())).append(" ")
                        .append(leg.getOptionType())
                        .append(" (δ ").append(String.format("%.2f", leg.getDelta())).append(")")
                        .append(" → $").append(String.format("%.2f", leg.getPremium()))
                        .append("\n");
            }
        }

        if (netCredit >= 0) {
            details.append("Credit: $").append(String.format("%.0f", netCredit));
        } else {
            details.append("Debit: $").append(String.format("%.0f", -netCredit));
        }
        details.append(" | Max Loss: $").append(String.format("%.0f", maxLoss));

        if (returnOnRisk > 0) {
            details.append(" | RoR: ").append(String.format("%.2f", returnOnRisk)).append("%");
        }

        details.append("\nBE: $").append(String.format("%.2f", breakEvenPrice))
                .append(" (").append(String.format("%.2f", breakEvenPercent)).append("%)");

        if (upperBreakEvenPrice > 0 && Math.abs(upperBreakEvenPrice - breakEvenPrice) > 0.01) {
            details.append(" | Upper BE: $").append(String.format("%.2f", upperBreakEvenPrice))
                    .append(" (").append(String.format("%.2f", upperBreakEvenPercent))
                    .append("%)");
        }

        if (breakevenCAGR != null) {
            details.append(" [CAGR: ").append(String.format("%.2f", breakevenCAGR)).append("%]");
        }

        if (expectedMoveLowerPrice != null && expectedMoveUpperPrice != null) {
            String tier = StringUtils.defaultIfBlank(expectedMoveTier, "EM");
            details.append("\nEM (1σ, ").append(tier).append("): $")
                    .append(String.format("%.2f", expectedMoveLowerPrice))
                    .append(" – $").append(String.format("%.2f", expectedMoveUpperPrice));
            if (expectedMoveUpsideDollars != null && expectedMoveDownsideDollars != null
                    && Math.abs(expectedMoveUpsideDollars - expectedMoveDownsideDollars) > 0.01) {
                details.append(" (-$").append(String.format("%.2f", expectedMoveDownsideDollars))
                        .append(" / +$").append(String.format("%.2f", expectedMoveUpsideDollars));
                if (expectedMoveDownsidePct != null && expectedMoveUpsidePct != null) {
                    details.append(", -").append(String.format("%.2f", expectedMoveDownsidePct))
                            .append("% / +").append(String.format("%.2f", expectedMoveUpsidePct)).append("%");
                }
                details.append(")");
            } else if (expectedMoveUpsideDollars != null) {
                details.append(" (±$").append(String.format("%.2f", expectedMoveUpsideDollars));
                if (expectedMoveUpsidePct != null) {
                    details.append(" / ±").append(String.format("%.2f", expectedMoveUpsidePct)).append("%");
                }
                details.append(")");
            }
            if (StringUtils.isNotBlank(expectedMoveReason)) {
                details.append("\nEM tier selection notes: ").append(expectedMoveReason.trim());
            }
        }

        if (costSavingsPercent != null) {
            details.append("\nCost Savings: ").append(String.format("%.1f", costSavingsPercent)).append("% cheaper");
        }

        if (netExtrinsicValue != 0) {
            details.append("\nNet Extrinsic (Annualized to price): $").append(String.format("%.2f", netExtrinsicValue))
                    .append(" (").append(String.format("%.2f", annualizedNetExtrinsicValueToCapitalPercentage))
                    .append("%)");
        }

        return details.toString();
    }
}
