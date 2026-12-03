package com.hemasundar.options.models;

import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.List;

/**
 * Trade setup model representing a two-leg Bull Put Credit Spread
 * (short higher-strike put paired with a long lower-strike protective put).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PutCreditSpread implements TradeSetup {
    private OptionChainResponse.OptionData shortPut;
    private OptionChainResponse.OptionData longPut;
    private double netCredit;
    private double maxLoss;
    private double breakEvenPrice;
    private double breakEvenPercentage;
    private double returnOnRisk;
    private double currentPrice; // Underlying stock price
    private ExpectedMoveResult expectedMove;

    @Override
    public double getNetExtrinsicValue() {
        return longPut.getExtrinsicValue() - shortPut.getExtrinsicValue();
    }

    @Override
    public String getExpiryDate() {
        return shortPut != null ? shortPut.getExpirationDate() : null;
    }

    @Override
    public int getDaysToExpiration() {
        return shortPut != null ? shortPut.getDaysToExpiration() : 0;
    }

    @Override
    public List<TradeLeg> getLegs() {
        return List.of(
                TradeLeg.builder()
                        .action("SELL")
                        .optionType("PUT")
                        .strike(shortPut.getStrikePrice())
                        .delta(shortPut.getDelta())
                        .premium(shortPut.getMark())
                        .optionData(shortPut)
                        .build(),
                TradeLeg.builder()
                        .action("BUY")
                        .optionType("PUT")
                        .strike(longPut.getStrikePrice())
                        .delta(longPut.getDelta())
                        .premium(longPut.getMark())
                        .optionData(longPut)
                        .build());
    }

}
