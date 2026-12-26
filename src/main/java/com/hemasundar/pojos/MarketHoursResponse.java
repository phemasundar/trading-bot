package com.hemasundar.pojos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.hemasundar.utils.JavaUtils;
import lombok.Data;
import org.apache.commons.collections4.CollectionUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Data Transfer Object representing the JSON response from Schwab's {@code /v1/markets} endpoint,
 * including helper logic to evaluate current session status.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MarketHoursResponse {

    private Map<String, MarketData> equity;
    private Map<String, MarketData> option;

    /**
     * Resolves the current session state ({@code OPEN}, {@code PRE_MARKET},
     * {@code POST_MARKET}, or {@code CLOSED}) for a given {@link MarketData} entry.
     *
     * @param data market hours data for a specific asset class (e.g., {@code EQ} or {@code EQO})
     * @return resolved market session state string
     */
    public static String resolveMarketStatus(MarketData data) {
        if (data == null || data.getSessionHours() == null) {
            return data != null && Boolean.TRUE.equals(data.getIsOpen()) ? "OPEN" : "CLOSED";
        }
        OffsetDateTime now = OffsetDateTime.now(JavaUtils.APP_ZONE);
        SessionHours sh = data.getSessionHours();

        if (isWithinWindows(now, sh.getRegularMarket())) {
            return "OPEN";
        }
        if (isWithinWindows(now, sh.getPreMarket())) {
            return "PRE_MARKET";
        }
        if (isWithinWindows(now, sh.getPostMarket())) {
            return "POST_MARKET";
        }
        return "CLOSED";
    }

    /** Returns true if {@code now} falls in any window (start inclusive, end exclusive); malformed windows are ignored. */
    private static boolean isWithinWindows(OffsetDateTime now, List<TimeWindow> windows) {
        if (CollectionUtils.isEmpty(windows)) {
            return false;
        }
        for (TimeWindow w : windows) {
            try {
                OffsetDateTime start = OffsetDateTime.parse(w.getStart());
                OffsetDateTime end = OffsetDateTime.parse(w.getEnd());
                if (!now.isBefore(start) && now.isBefore(end)) {
                    return true;
                }
            } catch (Exception ignored) {
                // Ignore malformed session windows
            }
        }
        return false;
    }

    /** Market hours entry for one product (e.g. equity or option), including open flag and session windows. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MarketData {
        private String date;
        private String marketType;
        private String exchange;
        private String category;
        private String product;
        private String productName;

        @JsonProperty("isOpen")
        private Boolean isOpen;

        private SessionHours sessionHours;
    }

    /** Pre-market, regular and post-market session windows. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SessionHours {
        private List<TimeWindow> preMarket;
        private List<TimeWindow> regularMarket;
        private List<TimeWindow> postMarket;
    }

    /** Session window with ISO-8601 offset date-time {@code start} and {@code end}. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TimeWindow {
        private String start;
        private String end;
    }
}
