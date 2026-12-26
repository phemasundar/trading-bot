package com.hemasundar.technical;

import com.hemasundar.pojos.PriceHistoryResponse;
import lombok.experimental.UtilityClass;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBarSeriesBuilder;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Utility class for technical indicator calculations and indicator variable parsing.
 */
@UtilityClass
public class TechnicalIndicatorUtils {

    /**
     * Builds a BarSeries from price history response for use with ta4j indicators.
     *
     * @param symbol   The stock symbol (used as series name)
     * @param response The price history response containing OHLCV candle data
     * @return BarSeries ready for technical analysis
     */
    public static BarSeries buildBarSeries(String symbol, PriceHistoryResponse response) {
        BarSeries series = new BaseBarSeriesBuilder().withName(symbol).build();

        if (response == null || CollectionUtils.isEmpty(response.getCandles())) {
            return series;
        }

        for (PriceHistoryResponse.CandleData candle : response.getCandles()) {
            ZonedDateTime endTime = ZonedDateTime.ofInstant(
                    Instant.ofEpochMilli(candle.getDatetime()),
                    ZoneId.of("America/New_York"));

            series.addBar(
                    Duration.ofDays(1),
                    endTime,
                    candle.getOpen(),
                    candle.getHigh(),
                    candle.getLow(),
                    candle.getClose(),
                    candle.getVolume());
        }

        return series;
    }

    /**
     * Extracts the lookback period (in trading days) from high or drop-from-high
     * indicator variable names such as {@code HIGH_20D}, {@code HIGH252},
     * {@code PRICE_DROP_FROM_HIGH_20D}, or {@code ATR_DROP_FROM_HIGH_252D}.
     *
     * @param variable raw variable name
     * @return parsed positive period, or {@code null} if not a high-period variable
     */
    public static Integer extractHighPeriod(String variable) {
        if (StringUtils.isBlank(variable)) {
            return null;
        }
        String key = variable.trim().toUpperCase();
        try {
            if (key.startsWith("ATR_DROP_FROM_HIGH_")) {
                return parsePeriodToken(key.substring(19), true);
            }
            if (key.startsWith("PRICE_DROP_FROM_HIGH_")) {
                return parsePeriodToken(key.substring(21), true);
            }
            if (key.startsWith("HIGH_")) {
                return parsePeriodToken(key.substring(5), true);
            }
            if (key.startsWith("HIGH")) {
                return parsePeriodToken(key.substring(4), false);
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }

    /**
     * Parses a numeric period token, optionally stripping a trailing {@code D} (days) suffix.
     *
     * @throws NumberFormatException if the remaining token is not an integer
     */
    private static Integer parsePeriodToken(String token, boolean allowDaySuffix) {
        String clean = allowDaySuffix && token.endsWith("D")
                ? token.substring(0, token.length() - 1)
                : token;
        return Integer.parseInt(clean);
    }
}
