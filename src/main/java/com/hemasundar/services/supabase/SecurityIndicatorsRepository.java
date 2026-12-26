package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import com.hemasundar.technical.ScreeningResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Repository for storing and retrieving calculated security technical indicators in Supabase.
 * Indicator values and their evaluation configurations are bundled into structured JSONB columns
 * in {@code latest_security_indicators}, with 1 row per security.
 */
@Slf4j
@Component
public class SecurityIndicatorsRepository {
    private static final String SECURITY_INDICATORS_PATH = "/rest/v1/latest_security_indicators";
    private static final int BATCH_SIZE = 50;

    private final SupabaseClient client;
    private final IVDataRepository ivDataRepository;

    /**
     * Spring-injected constructor enabling automatic IV enrichment before persistence.
     *
     * @param client           Supabase REST client
     * @param ivDataRepository IV statistics repository
     */
    @Autowired
    public SecurityIndicatorsRepository(SupabaseClient client, IVDataRepository ivDataRepository) {
        this.client = client;
        this.ivDataRepository = ivDataRepository;
    }

    /**
     * Convenience constructor when IV enrichment is not required (e.g. isolated unit tests).
     *
     * @param client Supabase REST client
     */
    public SecurityIndicatorsRepository(SupabaseClient client) {
        this(client, null);
    }

    /**
     * Saves or updates calculated technical indicators for a collection of securities.
     * Bundles configs and values into indicator-specific JSONB columns.
     * Replaces existing rows on duplicate symbols using merge-duplicates upsert.
     *
     * @param results list of calculated screening results
     * @throws IOException if the Supabase request fails
     */
    public void saveSecurityIndicators(List<ScreeningResult> results) throws IOException {
        if (CollectionUtils.isEmpty(results)) {
            return;
        }
        if (ivDataRepository != null) {
            enrichWithIVData(results);
        }

        ObjectMapper mapper = client.getObjectMapper();
        String nowStr = Instant.now().toString();

        for (List<ScreeningResult> batch : ListUtils.partition(results, BATCH_SIZE)) {
            ArrayNode arrayNode = mapper.createArrayNode();
            for (ScreeningResult r : batch) {
                if (r == null || StringUtils.isBlank(r.getSymbol())) {
                    continue;
                }
                ObjectNode node = mapper.createObjectNode();
                node.put("symbol", r.getSymbol().toUpperCase());
                node.put("company_name", r.getCompanyName());
                node.put("current_price", r.getCurrentPrice());
                node.put("market_cap_b", r.getMarketCapB());

                // 1. RSI (Config + Values, keyed by config name)
                ObjectNode rsiContainer = mapper.createObjectNode();
                ObjectNode rsiDefault = mapper.createObjectNode();
                rsiDefault.put("period", 14);
                rsiDefault.put("oversoldThreshold", 30.0);
                rsiDefault.put("overboughtThreshold", 70.0);
                rsiDefault.put("value", r.getRsi());
                rsiDefault.put("previousValue", r.getPreviousRsi());
                rsiDefault.put("isOversold", r.isRsiOversold());
                rsiDefault.put("isOverbought", r.isRsiOverbought());
                rsiDefault.put("isBullishCrossover", r.isRsiBullishCrossover());
                rsiDefault.put("isBearishCrossover", r.isRsiBearishCrossover());
                rsiContainer.set("default", rsiDefault);
                node.set("rsi", rsiContainer);

                // 2. Bollinger Bands (Config + Values, keyed by config name)
                ObjectNode bbContainer = mapper.createObjectNode();
                ObjectNode bbDefault = mapper.createObjectNode();
                bbDefault.put("period", 20);
                bbDefault.put("stdDev", 2.0);
                bbDefault.put("lower", r.getBollingerLower());
                bbDefault.put("middle", r.getBollingerMiddle());
                bbDefault.put("upper", r.getBollingerUpper());
                bbDefault.put("priceTouchingLower", r.isPriceTouchingLowerBand());
                bbDefault.put("priceTouchingUpper", r.isPriceTouchingUpperBand());
                bbContainer.set("default", bbDefault);
                node.set("bollinger", bbContainer);

                // 3. Moving Averages (SMAs and EMAs)
                ObjectNode maContainer = mapper.createObjectNode();
                maContainer.set("sma", r.getMaValues() != null ? mapper.valueToTree(r.getMaValues()) : mapper.createObjectNode());
                maContainer.set("ema", r.getEmaValues() != null ? mapper.valueToTree(r.getEmaValues()) : mapper.createObjectNode());
                node.set("moving_averages", maContainer);

                // 4. Volume (Current volume and Volume SMAs)
                ObjectNode volContainer = mapper.createObjectNode();
                volContainer.put("currentVolume", r.getVolume());
                volContainer.set("sma", r.getVolumeMaValues() != null ? mapper.valueToTree(r.getVolumeMaValues()) : mapper.createObjectNode());
                node.set("volume", volContainer);

                // 5. Volatility (ATR and Historical Volatility Rank)
                ObjectNode volaContainer = mapper.createObjectNode();
                if (r.getAtr() != null) {
                    ObjectNode atrNode = mapper.createObjectNode();
                    atrNode.put("period", 14);
                    atrNode.put("value", r.getAtr());
                    volaContainer.set("atr", atrNode);
                }
                if (r.getHistoricalVolatilityRank() != null) {
                    ObjectNode hvNode = mapper.createObjectNode();
                    hvNode.put("period", 20);
                    hvNode.put("hvRank", r.getHistoricalVolatilityRank());
                    volaContainer.set("historicalVolatility", hvNode);
                }
                if (r.getIvPercentile() != null || r.getIvRank() != null || r.getCurrentIV() != null || r.getIvDays() != null) {
                    ObjectNode ivNode = mapper.createObjectNode();
                    if (r.getIvPercentile() != null) ivNode.put("ivPercentile", r.getIvPercentile());
                    if (r.getIvRank() != null) ivNode.put("ivRank", r.getIvRank());
                    if (r.getCurrentIV() != null) ivNode.put("currentIV", r.getCurrentIV());
                    if (r.getIvDays() != null) ivNode.put("recordCount", r.getIvDays());
                    volaContainer.set("impliedVolatility", ivNode);
                }
                node.set("volatility", volaContainer);

                // Summaries
                String summary = r.getAllTechnicalIndicatorsSummary() != null
                        ? r.getAllTechnicalIndicatorsSummary()
                        : r.getFormattedSummary();
                node.put("indicators_summary", summary);
                node.put("updated_at", nowStr);

                arrayNode.add(node);
            }

            if (arrayNode.isEmpty()) {
                continue;
            }

            try {
                String payload = mapper.writeValueAsString(arrayNode);
                SupabaseResponse response = client.post(
                        SECURITY_INDICATORS_PATH, "resolution=merge-duplicates", payload);

                int statusCode = response.statusCode();
                if (statusCode != 200 && statusCode != 201) {
                    log.error("Failed to save security indicators batch of {} records: {}. Body: {}",
                            batch.size(), statusCode, StringUtils.defaultString(response.body()));
                } else {
                    log.debug("Successfully saved/updated indicators for {} securities in Supabase", arrayNode.size());
                }
            } catch (Exception e) {
                log.error("Failed to save security indicators batch of {} records: {}", batch.size(), e.getMessage());
            }
        }
    }

    /**
     * Retrieves all saved security indicators from Supabase.
     *
     * @return list of parsed {@link ScreeningResult} indicator records
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public List<ScreeningResult> getAllSecurityIndicators() throws IOException {
        try {
            SupabaseResponse response = client.get(SECURITY_INDICATORS_PATH + "?select=*&order=symbol.asc");

            if (response.statusCode() != 200) {
                throw new IOException(String.format(
                        "Failed to retrieve security indicators: %d - %s",
                        response.statusCode(), StringUtils.defaultString(response.body())));
            }

            String body = StringUtils.defaultString(response.body());
            if (body.isEmpty() || "[]".equals(body)) {
                return Collections.emptyList();
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode arrayNode = mapper.readTree(body);
            List<ScreeningResult> results = new ArrayList<>();
            for (JsonNode node : arrayNode) {
                ScreeningResult res = mapJsonToScreeningResult(mapper, node);
                if (res != null) {
                    results.add(res);
                }
            }
            return results;
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Failed to fetch all security indicators: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves saved security indicators for a specified set of ticker symbols.
     *
     * @param symbols ticker symbols to fetch
     * @return map of uppercase ticker symbol to parsed {@link ScreeningResult}
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public Map<String, ScreeningResult> getSecurityIndicatorsForSymbols(Collection<String> symbols) throws IOException {
        if (CollectionUtils.isEmpty(symbols)) {
            return Collections.emptyMap();
        }

        try {
            String inFilter = String.join(",", symbols.stream().map(String::toUpperCase).toList());
            SupabaseResponse response = client.get(
                    SECURITY_INDICATORS_PATH + "?symbol=in.(" + inFilter + ")&select=*");

            if (response.statusCode() != 200) {
                throw new IOException(String.format(
                        "Failed to retrieve security indicators for symbols: %d - %s",
                        response.statusCode(), StringUtils.defaultString(response.body())));
            }

            String body = StringUtils.defaultString(response.body());
            if (body.isEmpty() || "[]".equals(body)) {
                return Collections.emptyMap();
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode arrayNode = mapper.readTree(body);
            Map<String, ScreeningResult> map = new HashMap<>();
            for (JsonNode node : arrayNode) {
                ScreeningResult res = mapJsonToScreeningResult(mapper, node);
                if (res != null && res.getSymbol() != null) {
                    map.put(res.getSymbol().toUpperCase(), res);
                }
            }
            return map;
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Failed to fetch security indicators for symbols: " + e.getMessage(), e);
        }
    }

    /**
     * Refreshes and caches IV metrics into {@code latest_security_indicators} for the specified symbols.
     *
     * @param symbols collection of stock tickers
     * @throws IOException if Supabase API calls fail
     */
    public void updateSecurityIndicatorsIV(Collection<String> symbols) throws IOException {
        if (CollectionUtils.isEmpty(symbols)) {
            return;
        }
        Map<String, ScreeningResult> existing = getSecurityIndicatorsForSymbols(symbols);
        if (MapUtils.isNotEmpty(existing)) {
            List<ScreeningResult> toUpdate = new ArrayList<>(existing.values());
            saveSecurityIndicators(toUpdate);
            log.debug("Refreshed IV metrics in latest_security_indicators for {} securities", toUpdate.size());
        }
    }

    /**
     * Enriches a list of {@link ScreeningResult} instances with IV metrics
     * (IV Percentile, IV Rank, Current IV, and record count) from {@link IVDataRepository}.
     *
     * @param results list of screening results to enrich
     */
    public void enrichWithIVData(List<ScreeningResult> results) {
        if (ivDataRepository == null || CollectionUtils.isEmpty(results)) {
            return;
        }
        try {
            Set<String> symbols = results.stream()
                    .filter(Objects::nonNull)
                    .map(ScreeningResult::getSymbol)
                    .filter(StringUtils::isNotBlank)
                    .map(String::toUpperCase)
                    .collect(Collectors.toSet());

            Map<String, Map<String, Object>> ivStatsMap = ivDataRepository.getIVStatsForSymbols(symbols);
            if (MapUtils.isNotEmpty(ivStatsMap)) {
                for (ScreeningResult res : results) {
                    if (res != null && res.getSymbol() != null) {
                        applyStatsToResult(res, ivStatsMap.get(res.getSymbol().toUpperCase()));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to enrich securities list with IV data: {}", e.getMessage());
        }
    }

    /** Copies IV percentile, IV rank, current IV and record count from {@code stats} onto the result; no-op if either is null or empty. */
    private void applyStatsToResult(ScreeningResult res, Map<String, Object> stats) {
        if (res == null || stats == null || stats.isEmpty()) {
            return;
        }
        if (stats.get("ivPercentile") instanceof Number num) {
            res.setIvPercentile(num.doubleValue());
        }
        if (stats.get("ivRank") instanceof Number num) {
            res.setIvRank(num.doubleValue());
        }
        if (stats.get("currentIV") instanceof Number num) {
            res.setCurrentIV(num.doubleValue());
        }
        if (stats.get("recordCount") instanceof Number num) {
            res.setIvDays(num.intValue());
        }
    }

    /**
     * Maps a {@code latest_security_indicators} row to a {@link ScreeningResult}, unpacking RSI, Bollinger, moving averages, volume and volatility JSON columns.
     *
     * @return the result, or {@code null} if the row cannot be parsed
     */
    private ScreeningResult mapJsonToScreeningResult(ObjectMapper mapper, JsonNode node) {
        try {
            ScreeningResult.ScreeningResultBuilder builder = ScreeningResult.builder()
                    .symbol(node.path("symbol").asText(null))
                    .companyName(node.path("company_name").asText(null))
                    .currentPrice(node.path("current_price").asDouble(0.0))
                    .marketCapB(node.hasNonNull("market_cap_b") ? node.get("market_cap_b").asDouble() : null)
                    .allTechnicalIndicatorsSummary(node.path("indicators_summary").asText(null))
                    .updatedAt(node.hasNonNull("updated_at") ? node.get("updated_at").asText() : null);

            // Unpack RSI (supports multi-config, extracts default or first config)
            JsonNode rsiNode = node.path("rsi");
            if (!rsiNode.isMissingNode() && !rsiNode.isNull()) {
                JsonNode activeRsi = rsiNode.has("default") ? rsiNode.get("default") : (rsiNode.elements().hasNext() ? rsiNode.elements().next() : null);
                if (activeRsi != null) {
                    builder.rsi(activeRsi.path("value").asDouble(0.0))
                            .previousRsi(activeRsi.path("previousValue").asDouble(0.0))
                            .rsiOversold(activeRsi.path("isOversold").asBoolean(false))
                            .rsiOverbought(activeRsi.path("isOverbought").asBoolean(false))
                            .rsiBullishCrossover(activeRsi.path("isBullishCrossover").asBoolean(false))
                            .rsiBearishCrossover(activeRsi.path("isBearishCrossover").asBoolean(false));
                }
            }

            // Unpack Bollinger Bands
            JsonNode bbNode = node.path("bollinger");
            if (!bbNode.isMissingNode() && !bbNode.isNull()) {
                JsonNode activeBb = bbNode.has("default") ? bbNode.get("default") : (bbNode.elements().hasNext() ? bbNode.elements().next() : null);
                if (activeBb != null) {
                    builder.bollingerLower(activeBb.path("lower").asDouble(0.0))
                            .bollingerMiddle(activeBb.path("middle").asDouble(0.0))
                            .bollingerUpper(activeBb.path("upper").asDouble(0.0))
                            .priceTouchingLowerBand(activeBb.path("priceTouchingLower").asBoolean(false))
                            .priceTouchingUpperBand(activeBb.path("priceTouchingUpper").asBoolean(false));
                }
            }

            // Unpack Moving Averages
            JsonNode maNode = node.path("moving_averages");
            if (!maNode.isMissingNode() && !maNode.isNull()) {
                if (maNode.hasNonNull("sma")) {
                    Map<Integer, Double> smaMap = mapper.convertValue(maNode.get("sma"), new TypeReference<Map<Integer, Double>>() {});
                    builder.maValues(smaMap);
                }
                if (maNode.hasNonNull("ema")) {
                    Map<Integer, Double> emaMap = mapper.convertValue(maNode.get("ema"), new TypeReference<Map<Integer, Double>>() {});
                    builder.emaValues(emaMap);
                }
            }

            // Unpack Volume
            JsonNode volNode = node.path("volume");
            if (!volNode.isMissingNode() && !volNode.isNull()) {
                builder.volume(volNode.path("currentVolume").asLong(0L));
                if (volNode.hasNonNull("sma")) {
                    Map<Integer, Double> vmaMap = mapper.convertValue(volNode.get("sma"), new TypeReference<Map<Integer, Double>>() {});
                    builder.volumeMaValues(vmaMap);
                }
            }

            // Unpack Volatility (ATR and HV Rank)
            JsonNode volaNode = node.path("volatility");
            if (!volaNode.isMissingNode() && !volaNode.isNull()) {
                if (volaNode.path("atr").hasNonNull("value")) {
                    builder.atr(volaNode.path("atr").get("value").asDouble());
                }
                if (volaNode.path("historicalVolatility").hasNonNull("hvRank")) {
                    builder.historicalVolatilityRank(volaNode.path("historicalVolatility").get("hvRank").asDouble());
                }
                if (volaNode.path("impliedVolatility").hasNonNull("ivPercentile")) {
                    builder.ivPercentile(volaNode.path("impliedVolatility").get("ivPercentile").asDouble());
                }
                if (volaNode.path("impliedVolatility").hasNonNull("ivRank")) {
                    builder.ivRank(volaNode.path("impliedVolatility").get("ivRank").asDouble());
                }
                if (volaNode.path("impliedVolatility").hasNonNull("currentIV")) {
                    builder.currentIV(volaNode.path("impliedVolatility").get("currentIV").asDouble());
                }
                if (volaNode.path("impliedVolatility").hasNonNull("recordCount")) {
                    builder.ivDays(volaNode.path("impliedVolatility").get("recordCount").asInt());
                } else if (volaNode.path("impliedVolatility").hasNonNull("ivDays")) {
                    builder.ivDays(volaNode.path("impliedVolatility").get("ivDays").asInt());
                }
            }
            if (node.hasNonNull("iv_percentile")) {
                builder.ivPercentile(node.get("iv_percentile").asDouble());
            }
            if (node.hasNonNull("iv_rank")) {
                builder.ivRank(node.get("iv_rank").asDouble());
            }
            if (node.hasNonNull("current_iv")) {
                builder.currentIV(node.get("current_iv").asDouble());
            }
            if (node.hasNonNull("iv_days")) {
                builder.ivDays(node.get("iv_days").asInt());
            } else if (node.hasNonNull("record_count")) {
                builder.ivDays(node.get("record_count").asInt());
            }

            return builder.build();
        } catch (Exception e) {
            log.warn("Failed to parse security indicator row: {}", e.getMessage());
            return null;
        }
    }
}
