package com.hemasundar.options.models;

import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Trade setup model representing a four-leg Iron Condor position composed of
 * a {@link PutCreditSpread} and a {@link CallCreditSpread}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IronCondor implements TradeSetup {
    private PutCreditSpread putLeg;
    private CallCreditSpread callLeg;
    private double netCredit;
    private double maxLoss;
    private double returnOnRisk;
    private double lowerBreakEven;
    private double upperBreakEven;
    private double lowerBreakEvenPercentage;
    private double upperBreakEvenPercentage;
    private double currentPrice; // Underlying stock price
    private ExpectedMoveResult expectedMove;

    @Override
    public double getBreakEvenPrice() {
        return lowerBreakEven; // Return lower break-even as primary
    }

    @Override
    public double getBreakEvenPercentage() {
        return lowerBreakEvenPercentage;
    }

    @Override
    public double getUpperBreakEvenPrice() {
        return upperBreakEven;
    }

    @Override
    public double getUpperBreakEvenPercentage() {
        return upperBreakEvenPercentage;
    }

    @Override
    public double getNetExtrinsicValue() {
        // Net extrinsic = (Long Put + Long Call) extrinsic - (Short Put + Short Call)
        // extrinsic
        double longExtrinsic = putLeg.getLongPut().getExtrinsicValue() + callLeg.getLongCall().getExtrinsicValue();
        double shortExtrinsic = putLeg.getShortPut().getExtrinsicValue() + callLeg.getShortCall().getExtrinsicValue();
        return longExtrinsic - shortExtrinsic;
    }

    @Override
    public String getExpiryDate() {
        return putLeg != null && putLeg.getShortPut() != null
                ? putLeg.getShortPut().getExpirationDate()
                : null;
    }

    @Override
    public int getDaysToExpiration() {
        return putLeg != null && putLeg.getShortPut() != null
                ? putLeg.getShortPut().getDaysToExpiration()
                : 0;
    }

    @Override
    public List<TradeLeg> getLegs() {
        List<TradeLeg> legs = new ArrayList<>();
        // Put side
        legs.add(TradeLeg.builder()
                .action("SELL")
                .optionType("PUT")
                .strike(putLeg.getShortPut().getStrikePrice())
                .delta(putLeg.getShortPut().getDelta())
                .premium(putLeg.getShortPut().getMark())
                .optionData(putLeg.getShortPut())
                .build());
        legs.add(TradeLeg.builder()
                .action("BUY")
                .optionType("PUT")
                .strike(putLeg.getLongPut().getStrikePrice())
                .delta(putLeg.getLongPut().getDelta())
                .premium(putLeg.getLongPut().getMark())
                .optionData(putLeg.getLongPut())
                .build());
        // Call side
        legs.add(TradeLeg.builder()
                .action("SELL")
                .optionType("CALL")
                .strike(callLeg.getShortCall().getStrikePrice())
                .delta(callLeg.getShortCall().getDelta())
                .premium(callLeg.getShortCall().getMark())
                .optionData(callLeg.getShortCall())
                .build());
        legs.add(TradeLeg.builder()
                .action("BUY")
                .optionType("CALL")
                .strike(callLeg.getLongCall().getStrikePrice())
                .delta(callLeg.getLongCall().getDelta())
                .premium(callLeg.getLongCall().getMark())
                .optionData(callLeg.getLongCall())
                .build());
        return legs;
    }

}
