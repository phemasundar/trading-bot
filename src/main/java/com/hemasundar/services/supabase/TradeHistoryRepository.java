package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.Trade;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.utils.TradeHashUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Repository for persisting and retrieving historical strategy trade records
 * from Supabase ({@code historical_trades}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TradeHistoryRepository {
    private static final String HISTORICAL_TRADES_PATH = "/rest/v1/historical_trades";
    private static final ZoneId CDT_ZONE = ZoneId.of("America/Chicago");
    private static final Set<String> OMITTED_TOP_LEVEL_KEYS = Set.of("symbol", "expiryDate", "tradeDetails");
    private static final Set<String> OMITTED_OPTION_DATA_KEYS = Set.of(
            "quoteTimeInLong", "absDelta", "expirationType",
            "putCall", "strikePrice", "expirationDate",
            "daysToExpiration", "timeValue", "intrinsicValue");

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
                if (StringUtils.isBlank(trade.getFoundDate())) {
                    trade.setFoundDate(LocalDate.now(CDT_ZONE).toString());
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
                node.set("trade_data", buildCompactTradeDataNode(mapper, trade));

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

    /**
     * Queries {@code historical_trades} for a symbol (optionally filtered by strategy), newest first,
     * and hydrates each {@code trade_data} payload into a {@link Trade}, back-filling symbol, expiry and
     * trade details omitted by the compact storage format.
     *
     * @param symbol     ticker symbol
     * @param strategyId strategy ID filter, or blank for all strategies
     * @param limit      max rows; defaults to 50 when not positive
     * @return hydrated trades, empty if none found
     * @throws IOException if the request fails or returns a non-200 status
     */
    private List<Trade> fetchHistoricalTradesFromSupabase(String symbol, String strategyId, int limit) throws IOException {
        try {
            int fetchLimit = limit > 0 ? limit : 50;
            StringBuilder pathBuilder = new StringBuilder(HISTORICAL_TRADES_PATH)
                    .append("?symbol=eq.").append(URLEncoder.encode(symbol.trim().toUpperCase(), StandardCharsets.UTF_8))
                    .append("&select=symbol,expiry_date,trade_data,created_at&order=created_at.desc&limit=")
                    .append(fetchLimit);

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
                    if (trade != null) {
                        if (StringUtils.isBlank(trade.getSymbol()) && node.hasNonNull("symbol")) {
                            trade.setSymbol(node.get("symbol").asText());
                        }
                        if (StringUtils.isBlank(trade.getExpiryDate()) && node.hasNonNull("expiry_date")) {
                            trade.setExpiryDate(node.get("expiry_date").asText());
                        }
                        if (StringUtils.isBlank(trade.getTradeDetails())) {
                            trade.setTradeDetails(trade.buildSummaryDetails());
                        }
                        trades.add(trade);
                    }
                }
            }
            return trades;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve historical trades: " + e.getMessage(), e);
        }
    }

    /**
     * Builds a compacted {@code trade_data} JSONB payload by dropping nulls, redundant row-level
     * keys ({@code symbol}, {@code expiryDate}, {@code tradeDetails}), and duplicated option contract
     * metadata inside {@code legs[*].optionData}.
     */
    ObjectNode buildCompactTradeDataNode(ObjectMapper mapper, Trade trade) {
        ObjectNode root = mapper.valueToTree(trade);
        OMITTED_TOP_LEVEL_KEYS.forEach(root::remove);
        stripNullFields(root);

        JsonNode legsNode = root.get("legs");
        if (legsNode instanceof ArrayNode legsArray) {
            for (JsonNode legNode : legsArray) {
                if (legNode instanceof ObjectNode legObj) {
                    JsonNode optNode = legObj.get("optionData");
                    if (optNode instanceof ObjectNode optObj) {
                        OMITTED_OPTION_DATA_KEYS.forEach(optObj::remove);
                        stripNullFields(optObj);
                    }
                    stripNullFields(legObj);
                }
            }
        }
        return root;
    }

    /** Removes, in place, all direct fields of the node whose value is null or JSON null. */
    private void stripNullFields(ObjectNode node) {
        Iterator<Map.Entry<String, JsonNode>> it = node.fields();
        while (it.hasNext()) {
            JsonNode val = it.next().getValue();
            if (val == null || val.isNull()) {
                it.remove();
            }
        }
    }
}
