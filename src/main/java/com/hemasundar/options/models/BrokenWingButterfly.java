package com.hemasundar.options.models;

import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.List;

/**
 * Trade setup model representing a three-leg Call Broken Wing Butterfly position
 * with asymmetric wings and computed upside/downside risk metrics.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrokenWingButterfly implements TradeSetup {
    private OptionChainResponse.OptionData leg1LongCall; // Buy 1 Call (Lower Strike)
    private OptionChainResponse.OptionData leg2ShortCalls; // Sell 2 Calls (Middle Strike)
    private OptionChainResponse.OptionData leg3LongCall; // Buy 1 Call (Higher Strike, Protection)

    private double lowerWingWidth; // (Leg2 Strike - Leg1 Strike) * 100
    private double upperWingWidth; // (Leg3 Strike - Leg2 Strike) * 100
    private double totalDebit;
    private double maxLossUpside; // (Upper Wing Width − Lower Wing Width) + Debit Paid
    private double maxLossDownside; // Debit Paid
    private double maxLoss; // Max of Upside & Downside
    private double returnOnRisk;
    private double currentPrice; // Underlying stock price
    private double breakEvenPrice;
    private double breakEvenPercentage;
    private double upperBreakEvenPrice;
    private double upperBreakEvenPercentage;
    private double upperBreakEvenDelta;
    private ExpectedMoveResult expectedMove;

    @Override
    public double getNetCredit() {
        // This is a debit strategy, return negative debit
        return -totalDebit;
    }

    @Override
    public double getNetExtrinsicValue() {
        double longExtrinsic = leg1LongCall.getExtrinsicValue() + leg3LongCall.getExtrinsicValue();
        double shortExtrinsic = leg2ShortCalls.getExtrinsicValue() * 2;
        return longExtrinsic - shortExtrinsic;
    }

    @Override
    public String getExpiryDate() {
        return leg1LongCall != null ? leg1LongCall.getExpirationDate() : null;
    }

    @Override
    public int getDaysToExpiration() {
        return leg1LongCall != null ? leg1LongCall.getDaysToExpiration() : 0;
    }

    @Override
    public List<TradeLeg> getLegs() {
        return List.of(
                TradeLeg.builder()
                        .action("BUY")
                        .optionType("CALL")
                        .strike(leg1LongCall.getStrikePrice())
                        .delta(leg1LongCall.getDelta())
                        .premium(leg1LongCall.getMark())
                        .optionData(leg1LongCall)
                        .build(),
                TradeLeg.builder()
                        .action("SELL")
                        .quantity(2)
                        .optionType("CALL")
                        .strike(leg2ShortCalls.getStrikePrice())
                        .delta(leg2ShortCalls.getDelta())
                        .premium(leg2ShortCalls.getMark())
                        .optionData(leg2ShortCalls)
                        .build(),
                TradeLeg.builder()
                        .action("BUY")
                        .optionType("CALL")
                        .strike(leg3LongCall.getStrikePrice())
                        .delta(leg3LongCall.getDelta())
                        .premium(leg3LongCall.getMark())
                        .optionData(leg3LongCall)
                        .build());
    }

}
