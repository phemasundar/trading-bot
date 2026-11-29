package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.Trade;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.utils.TradeHashUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository for persisting and retrieving historical strategy trade records
 * from Supabase ({@code historical_trades}).
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class TradeHistoryRepository {
    private static final String HISTORICAL_TRADES_PATH = "/rest/v1/historical_trades";
    private static final ZoneId CDT_ZONE = ZoneId.of("America/Chicago");
    private static final ZoneId NY_ZONE = ZoneId.of("America/New_York");

    private final SupabaseClient client;

    /**
     * Upserts a collection of strategy execution trades into {@code historical_trades},
     * deduplicating by {@code trade_hash} so newer runs on the same day overwrite earlier records.
     *
     * @param trades          list of executed {@link Trade} candidates
     * @param strategyId      canonical strategy identifier
     * @param strategyName    human-readable strategy name
     * @param executionTimeMs execution timestamp/duration metric
     * @throws IOException if serialization or the Supabase HTTP request fails
     */
    public void saveHistoricalTrades(List<Trade> trades, String strategyId, String strategyName, long executionTimeMs) throws IOException {
        if (CollectionUtils.isEmpty(trades)) {
            return;
        }

        try {
            ObjectMapper mapper = client.getObjectMapper();
            ArrayNode payloadArray = mapper.createArrayNode();
            Map<String, ObjectNode> uniqueNodesByHash = new LinkedHashMap<>();

            for (Trade trade : trades) {
                if (trade == null || trade.getSymbol() == null) {
                    continue;
                }
                String hash = TradeHashUtil.generateTradeHash(strategyId, trade, executionTimeMs);

                ObjectNode node = mapper.createObjectNode();
                node.put("trade_hash", hash);
                node.put("strategy_id", strategyId);
                node.put("strategy_name", StringUtils.defaultIfBlank(strategyName, strategyId));
                node.put("symbol", trade.getSymbol().toUpperCase());
                node.put("expiry_date", StringUtils.defaultString(trade.getExpiryDate()));
                node.put("execution_time_ms", executionTimeMs);
                node.put("created_at", OffsetDateTime.now(CDT_ZONE).toString());
                node.set("trade_data", mapper.valueToTree(trade));

                uniqueNodesByHash.put(hash, node);
            }

            uniqueNodesByHash.values().forEach(payloadArray::add);
            if (payloadArray.isEmpty()) {
                return;
            }

            String payload = mapper.writeValueAsString(payloadArray);
            SupabaseResponse response = client.post(
                    HISTORICAL_TRADES_PATH + "?on_conflict=trade_hash", "resolution=merge-duplicates", payload);

            int statusCode = response.statusCode();
            if (statusCode == 200 || statusCode == 201) {
                log.debug("Successfully persisted {} historical trades for strategy: {}", payloadArray.size(), strategyId);
            } else {
                throw new IOException(String.format("Failed to save historical trades: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to save historical trades: " + e.getMessage(), e);
        }
    }

    /**
     * Finds historical trades matching {@code symbol} and {@code strategyId}, falling back to
     * symbol-only lookup when no strategy-specific matches exist.
     *
     * @param symbol     stock ticker symbol
     * @param strategyId strategy identifier
     * @param limit      maximum number of historical trades to retrieve
     * @return list of matching historical {@link Trade} entries
     * @throws IOException if querying Supabase fails
     */
    public List<Trade> findHistoricalTradesBySymbolAndStrategy(String symbol, String strategyId, int limit) throws IOException {
        if (StringUtils.isBlank(symbol)) {
            return Collections.emptyList();
        }

        List<Trade> trades = fetchHistoricalTradesFromSupabase(symbol, strategyId, limit);
        if (trades.isEmpty() && StringUtils.isNotBlank(strategyId)) {
            trades = fetchHistoricalTradesFromSupabase(symbol, null, limit);
        }
        return trades;
    }

    private List<Trade> fetchHistoricalTradesFromSupabase(String symbol, String strategyId, int limit) throws IOException {
        try {
            int fetchLimit = limit > 0 ? limit : 50;
            StringBuilder pathBuilder = new StringBuilder(HISTORICAL_TRADES_PATH)
                    .append("?symbol=eq.").append(URLEncoder.encode(symbol.trim().toUpperCase(), StandardCharsets.UTF_8))
                    .append("&select=*&order=created_at.desc&limit=").append(fetchLimit);

            if (StringUtils.isNotBlank(strategyId)) {
                pathBuilder.append("&strategy_id=eq.").append(URLEncoder.encode(strategyId.trim(), StandardCharsets.UTF_8));
            }

            SupabaseResponse response = client.get(pathBuilder.toString());
            int statusCode = response.statusCode();
            if (statusCode != 200) {
                throw new IOException(String.format("Failed to retrieve historical trades: %d. Body: %s",
                        statusCode, StringUtils.defaultString(response.body())));
            }

            String body = StringUtils.defaultString(response.body());
            if ("[]".equals(body) || StringUtils.isEmpty(body)) {
                return Collections.emptyList();
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode arrayNode = mapper.readTree(body);
            List<Trade> trades = new ArrayList<>();

            for (JsonNode node : arrayNode) {
                JsonNode tradeDataNode = node.get("trade_data");
                if (tradeDataNode != null && !tradeDataNode.isNull()) {
                    Trade trade = mapper.treeToValue(tradeDataNode, Trade.class);
                    backfillFoundDate(node, trade);
                    trades.add(trade);
                }
            }
            return trades;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve historical trades: " + e.getMessage(), e);
        }
    }

    private void backfillFoundDate(JsonNode node, Trade trade) {
        if (!isInvalidFoundDate(trade.getFoundDate())) {
            return;
        }
        if (node.hasNonNull("execution_time_ms") && node.get("execution_time_ms").asLong() > 86400000L) {
            trade.setFoundDate(Instant.ofEpochMilli(node.get("execution_time_ms").asLong())
                    .atZone(NY_ZONE).toLocalDate().toString());
        } else if (node.hasNonNull("created_at")) {
            String ca = node.get("created_at").asText();
            try {
                trade.setFoundDate(Instant.parse(ca).atZone(NY_ZONE).toLocalDate().toString());
            } catch (Exception e) {
                if (ca.length() >= 10 && !ca.startsWith("1969") && !ca.startsWith("1970") && !"null".equals(ca)) {
                    trade.setFoundDate(ca.substring(0, 10));
                }
            }
        }
        if ("1969-12-31".equals(trade.getFoundDate()) || "1970-01-01".equals(trade.getFoundDate())) {
            trade.setFoundDate(null);
        }
    }

    private boolean isInvalidFoundDate(String foundDate) {
        return StringUtils.isBlank(foundDate) || "1969-12-31".equals(foundDate) || "1970-01-01".equals(foundDate);
    }
}
