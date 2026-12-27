package com.hemasundar.technical;

import lombok.Builder;
import lombok.Data;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.SMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

/**
 * Moving Average technical filter.
 * Can be configured for any period (e.g., 20-day, 50-day SMA).
 */
@Data
@Builder
public class MovingAverageFilter implements TechnicalFilter {

    private final int period;

    /**
     * Calculates the current Simple Moving Average value.
     *
     * @param series The price data series
     * @return Current SMA value
     */
    public double getCurrentSMA(BarSeries series) {
        ClosePriceIndicator closePrice = new ClosePriceIndicator(series);
        SMAIndicator sma = new SMAIndicator(closePrice, period);
        return sma.getValue(series.getEndIndex()).doubleValue();
    }

    @Override
    public String getFilterName() {
        return String.format("SMA(%d)", period);
    }
}
