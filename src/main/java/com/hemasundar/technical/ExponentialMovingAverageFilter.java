package com.hemasundar.technical;

import lombok.Builder;
import lombok.Data;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.EMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

/**
 * Exponential Moving Average technical filter.
 * Can be configured for any period (e.g., 20-day, 50-day EMA).
 */
@Data
@Builder
public class ExponentialMovingAverageFilter implements TechnicalFilter {

    private final int period;

    /**
     * Calculates the current Exponential Moving Average value.
     *
     * @param series The price data series
     * @return Current EMA value
     */
    public double getCurrentEMA(BarSeries series) {
        ClosePriceIndicator closePrice = new ClosePriceIndicator(series);
        EMAIndicator ema = new EMAIndicator(closePrice, period);
        return ema.getValue(series.getEndIndex()).doubleValue();
    }

    @Override
    public String getFilterName() {
        return String.format("EMA(%d)", period);
    }
}
