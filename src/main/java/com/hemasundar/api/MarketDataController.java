package com.hemasundar.api;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.utils.AuthErrorUtils;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * REST controller exposing live U.S. market session status, stock quotes, and 1-year IV Rank lookups.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MarketDataController {

    private static final String CACHE_CONTROL_NO_STORE = "no-cache, no-store, must-revalidate";

    private final ThinkOrSwimAPIs thinkOrSwimAPIs;
    private final ExecutionStateTracker stateTracker;
    private final AuthErrorUtils authErrorUtils;
    private final Optional<IVDataRepository> ivDataRepository;

    /**
     * Fetches live session status for U.S. Equity and Options markets.
     *
     * @return map containing {@code equityStatus} and {@code optionsStatus}
     */
    @GetMapping("/market-status")
    public ResponseEntity<Map<String, String>> getMarketStatus() {
        try {
            MarketHoursResponse hours = thinkOrSwimAPIs.getMarketHours();
            String equityStatus = hours.getEquity() != null && hours.getEquity().containsKey("EQ")
                    ? MarketHoursResponse.resolveMarketStatus(hours.getEquity().get("EQ"))
                    : "CLOSED";
            String optionsStatus = hours.getOption() != null && hours.getOption().containsKey("EQO")
                    ? MarketHoursResponse.resolveMarketStatus(hours.getOption().get("EQO"))
                    : "CLOSED";

            return ResponseEntity.ok(Map.of("equityStatus", equityStatus, "optionsStatus", optionsStatus));
        } catch (Exception e) {
            log.error("Failed to fetch market hours", e);
            if (authErrorUtils.isAuthError(e)) {
                stateTracker.addAlert(ExecutionAlert.Severity.ERROR, "Market Status", AlertMessages.AUTH_FAILED);
            } else {
                stateTracker.addAlert(ExecutionAlert.Severity.WARNING, "Market Status",
                        String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
            }
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", StringUtils.defaultString(e.getMessage()),
                            "equityStatus", "CLOSED",
                            "optionsStatus", "CLOSED"));
        }
    }

    /**
     * Returns today's intraday price quote snapshot for a comma-separated list of ticker symbols.
     *
     * @param symbols comma-separated stock ticker symbols
     * @return list of per-symbol price/change quote maps
     */
    @GetMapping("/quotes")
    public ResponseEntity<List<Map<String, Object>>> getQuotes(@RequestParam String symbols) {
        if (StringUtils.isBlank(symbols)) {
            throw new IllegalArgumentException("symbols parameter is required");
        }
        List<String> symbolList = Arrays.stream(symbols.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();

        if (symbolList.isEmpty()) {
            throw new IllegalArgumentException("No valid symbols provided");
        }

        Map<String, QuotesResponse.QuoteData> quoteMap = thinkOrSwimAPIs.getQuotes(symbolList, "quote", null);
        List<Map<String, Object>> response = new ArrayList<>();
        for (String symbol : symbolList) {
            String normalizedSymbol = SecuritiesResolver.normalizeSymbol(symbol);
            QuotesResponse.QuoteData data = quoteMap.getOrDefault(normalizedSymbol, quoteMap.get(symbol));
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("symbol", symbol);
            if (data != null && data.getQuote() != null) {
                QuotesResponse.Quote q = data.getQuote();
                entry.put("lastPrice", q.getLastPrice());
                entry.put("netChange", q.getNetChange());
                entry.put("netPercentChange", q.getNetPercentChange());
            } else {
                entry.put("lastPrice", null);
                entry.put("netChange", null);
                entry.put("netPercentChange", null);
            }
            response.add(entry);
        }
        return ResponseEntity.ok()
                .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                .body(response);
    }

    /**
     * Returns current IV Rank, IV Percentile, and historical IV statistics for a symbol.
     *
     * @param symbol ticker symbol
     * @return IV metrics map or HTTP 204 when insufficient historical records exist
     * @throws IOException if querying Supabase fails
     */
    @GetMapping("/iv-rank")
    public ResponseEntity<?> getIVRank(@RequestParam String symbol) throws IOException {
        if (ivDataRepository.isEmpty()) {
            return ResponseEntity.status(503).body(Map.of("error", "Supabase is not configured"));
        }
        IVDataRepository repo = ivDataRepository.get();
        String normalizedSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        Double ivRank = repo.getIVRank(normalizedSymbol);
        if (ivRank == null) {
            return ResponseEntity.noContent().build();
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("symbol", normalizedSymbol);
        response.put("ivRank", Math.round(ivRank * 10.0) / 10.0);
        response.putAll(repo.getIVStats(normalizedSymbol));
        return ResponseEntity.ok(response);
    }
}
