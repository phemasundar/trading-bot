package com.hemasundar.pojos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * Deserialized API response wrapper for historical and upcoming corporate earnings calendar events.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EarningsCalendarResponse {

    private List<EarningCalendar> earningsCalendar;

    /**
     * Single earnings release record including date, session timing, and EPS/revenue estimates.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EarningCalendar {
        private LocalDate date;
        private String epsActual;
        private String epsEstimate;
        private String hour;
        private Integer quarter;
        private String revenueActual;
        private Long revenueEstimate;
        private String symbol;
        private Integer year;
    }
}
