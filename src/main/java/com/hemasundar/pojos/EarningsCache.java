package com.hemasundar.pojos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Serialized on-disk cache structure storing per-symbol earnings calendar entries and fetch timestamps.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EarningsCache {

    private String lastUpdated;

    @Builder.Default
    private Map<String, CacheEntry> cache = new HashMap<>();

    /**
     * Cached earnings events and last fetch timestamp for a single stock symbol.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CacheEntry {
        private String lastFetched;
        private List<EarningsCalendarResponse.EarningCalendar> earnings;
    }
}
