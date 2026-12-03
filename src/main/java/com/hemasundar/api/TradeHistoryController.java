package com.hemasundar.api;

import com.hemasundar.dto.Trade;
import com.hemasundar.services.history.TradeHistoryService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for strategy historical trade lookups and similarity matching.
 */
@RestController
@RequestMapping("/api/strategies/history")
@RequiredArgsConstructor
public class TradeHistoryController {

    private final TradeHistoryService tradeHistoryService;

    /**
     * Request payload for fetching similar historical trades.
     */
    @Data
    public static class SimilarTradesRequest {
        private String strategyId;
        private Trade trade;
        private Integer limit;
    }

    /**
     * Fetches historical trades similar to the provided candidate trade.
     *
     * @param request payload containing {@code strategyId}, target {@link Trade}, and optional max result limit
     * @return list of matching historical {@link Trade} records
     */
    @PostMapping("/similar-trades")
    public ResponseEntity<List<Trade>> getSimilarTrades(@RequestBody(required = false) SimilarTradesRequest request) {
        if (request == null || request.getTrade() == null) {
            throw new IllegalArgumentException("Request must include valid trade details");
        }

        int maxResults = request.getLimit() != null && request.getLimit() > 0 ? request.getLimit() : 20;
        List<Trade> matches = tradeHistoryService.findSimilarTrades(
                request.getStrategyId(),
                request.getTrade(),
                maxResults);

        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(matches);
    }
}
