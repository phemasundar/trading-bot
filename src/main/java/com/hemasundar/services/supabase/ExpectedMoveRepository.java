package com.hemasundar.services.supabase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hemasundar.dto.ExpectedMoveExpiryDto;
import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.services.supabase.SupabaseClient.SupabaseResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Repository for storing and retrieving pre-calculated multi-expiry Expected Move snapshots
 * in Supabase table {@code public.latest_expected_moves} (1 row per symbol).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpectedMoveRepository {

    private static final String EXPECTED_MOVES_PATH = "/rest/v1/latest_expected_moves";
    private static final int UPSERT_BATCH_SIZE = 50;
    private static final int QUERY_BATCH_SIZE = 100;

    private final SupabaseClient client;

    /**
     * Upserts a batch of Expected Move snapshots into {@code latest_expected_moves}.
     * Deduplicates symbols within the batch and emits uniform JSON keys for PostgREST.
     *
     * @param snapshots list of calculated snapshots to persist
     * @throws IOException if JSON serialization or HTTP transport fails
     */
    public void saveExpectedMoveSnapshots(List<ExpectedMoveSnapshotDto> snapshots) throws IOException {
        if (CollectionUtils.isEmpty(snapshots)) {
            return;
        }

        // Deduplicate by uppercase symbol within the batch, keeping the latest snapshot
        Map<String, ExpectedMoveSnapshotDto> deduped = new LinkedHashMap<>();
        for (ExpectedMoveSnapshotDto snapshot : snapshots) {
            if (snapshot != null && StringUtils.isNotBlank(snapshot.getSymbol())) {
                deduped.put(snapshot.getSymbol().trim().toUpperCase(), snapshot);
            }
        }
        if (deduped.isEmpty()) {
            return;
        }

        ObjectMapper mapper = client.getObjectMapper();
        String nowStr = Instant.now().toString();
        List<ExpectedMoveSnapshotDto> uniqueList = new ArrayList<>(deduped.values());

        for (List<ExpectedMoveSnapshotDto> batch : ListUtils.partition(uniqueList, UPSERT_BATCH_SIZE)) {
            ArrayNode arrayNode = mapper.createArrayNode();
            for (ExpectedMoveSnapshotDto s : batch) {
                ObjectNode node = mapper.createObjectNode();
                node.put("symbol", s.getSymbol().trim().toUpperCase());
                node.put("spot_price", s.getSpotPrice());
                putNullableDouble(node, "current_iv", s.getCurrentIv());
                putNullableDouble(node, "iv_rank", s.getIvRank());
                putNullableDouble(node, "iv_percentile", s.getIvPercentile());
                if (s.getIvDays() != null) {
                    node.put("iv_days", s.getIvDays());
                } else {
                    node.putNull("iv_days");
                }
                if (StringUtils.isNotBlank(s.getNextEarningsDate())) {
                    node.put("next_earnings_date", s.getNextEarningsDate().trim());
                } else {
                    node.putNull("next_earnings_date");
                }
                List<ExpectedMoveExpiryDto> expirations = s.getExpirations() != null
                        ? s.getExpirations()
                        : Collections.emptyList();
                node.set("expirations", mapper.valueToTree(expirations));
                node.put("updated_at", StringUtils.isNotBlank(s.getUpdatedAt()) ? s.getUpdatedAt() : nowStr);
                arrayNode.add(node);
            }

            try {
                String payload = mapper.writeValueAsString(arrayNode);
                SupabaseResponse response = client.post(
                        EXPECTED_MOVES_PATH + "?on_conflict=symbol",
                        "resolution=merge-duplicates,return=minimal",
                        payload);

                int statusCode = response.statusCode();
                if (statusCode != 200 && statusCode != 201 && statusCode != 204) {
                    log.error("Failed to save Expected Move snapshots batch of {} records: {}. Body: {}",
                            batch.size(), statusCode, StringUtils.defaultString(response.body()));
                } else {
                    log.debug("Persisted Expected Move snapshots for {} symbols in Supabase", batch.size());
                }
            } catch (Exception e) {
                log.error("Error saving Expected Move snapshots batch of {} records: {}",
                        batch.size(), e.getMessage());
            }
        }
    }

    /**
     * Fetches the pre-calculated Expected Move snapshot for a single ticker symbol.
     *
     * @param symbol ticker symbol (case-insensitive)
     * @return optional snapshot if present in {@code latest_expected_moves}
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public Optional<ExpectedMoveSnapshotDto> getExpectedMoveSnapshot(String symbol) throws IOException {
        if (StringUtils.isBlank(symbol)) {
            return Optional.empty();
        }
        String normSym = symbol.trim().toUpperCase();
        String encoded = URLEncoder.encode(normSym, StandardCharsets.UTF_8);

        try {
            SupabaseResponse response = client.get(
                    EXPECTED_MOVES_PATH + "?symbol=eq." + encoded + "&select=*&limit=1");

            if (response.statusCode() != 200) {
                throw new IOException(String.format(
                        "Failed to retrieve Expected Move snapshot for %s: %d - %s",
                        normSym, response.statusCode(), StringUtils.defaultString(response.body())));
            }

            String body = StringUtils.defaultString(response.body());
            if (body.isEmpty() || "[]".equals(body)) {
                return Optional.empty();
            }

            ObjectMapper mapper = client.getObjectMapper();
            JsonNode arrayNode = mapper.readTree(body);
            if (!arrayNode.isArray() || arrayNode.isEmpty()) {
                return Optional.empty();
            }
            return Optional.ofNullable(mapJsonToSnapshot(mapper, arrayNode.get(0)));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to fetch Expected Move snapshot for " + normSym + ": " + e.getMessage(), e);
        }
    }

    /**
     * Fetches a lightweight map of {@code symbol -> updated_at} timestamps for a batch of symbols
     * so Security cards can indicate Expected Move availability without loading JSONB payloads.
     *
     * @param symbols ticker symbols to check
     * @return map of uppercase symbol to ISO {@code updated_at} timestamp
     * @throws IOException if the Supabase request or JSON parsing fails
     */
    public Map<String, String> getExpectedMoveUpdatedAtForSymbols(Collection<String> symbols) throws IOException {
        if (CollectionUtils.isEmpty(symbols)) {
            return Collections.emptyMap();
        }

        List<String> normalized = symbols.stream()
                .filter(StringUtils::isNotBlank)
                .map(s -> s.trim().toUpperCase())
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, String> result = new HashMap<>();
        ObjectMapper mapper = client.getObjectMapper();

        for (List<String> chunk : ListUtils.partition(normalized, QUERY_BATCH_SIZE)) {
            String inFilter = String.join(",", chunk.stream()
                    .map(s -> URLEncoder.encode(s, StandardCharsets.UTF_8))
                    .toList());
            try {
                SupabaseResponse response = client.get(
                        EXPECTED_MOVES_PATH + "?symbol=in.(" + inFilter + ")&select=symbol,updated_at");

                if (response.statusCode() != 200) {
                    throw new IOException(String.format(
                            "Failed to retrieve Expected Move availability: %d - %s",
                            response.statusCode(), StringUtils.defaultString(response.body())));
                }

                String body = StringUtils.defaultString(response.body());
                if (body.isEmpty() || "[]".equals(body)) {
                    continue;
                }

                JsonNode arrayNode = mapper.readTree(body);
                for (JsonNode node : arrayNode) {
                    String sym = node.path("symbol").asText(null);
                    String updatedAt = node.hasNonNull("updated_at") ? node.get("updated_at").asText() : null;
                    if (StringUtils.isNotBlank(sym) && StringUtils.isNotBlank(updatedAt)) {
                        result.put(sym.toUpperCase(), updatedAt);
                    }
                }
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Failed to fetch Expected Move availability: " + e.getMessage(), e);
            }
        }
        return result;
    }

    /**
     * Maps a Supabase {@code latest_expected_moves} JSON row into an {@link ExpectedMoveSnapshotDto}.
     *
     * @param mapper Jackson mapper used to deserialize the nested {@code expirations} array
     * @param node   JSON row returned by PostgREST
     * @return populated snapshot DTO, or {@code null} if {@code node} is {@code null}
     */
    private ExpectedMoveSnapshotDto mapJsonToSnapshot(ObjectMapper mapper, JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        List<ExpectedMoveExpiryDto> expirations = Collections.emptyList();
        JsonNode expNode = node.path("expirations");
        if (expNode.isArray()) {
            expirations = mapper.convertValue(expNode, new TypeReference<List<ExpectedMoveExpiryDto>>() {});
        }
        return ExpectedMoveSnapshotDto.builder()
                .symbol(node.path("symbol").asText(null))
                .spotPrice(node.path("spot_price").asDouble(0.0))
                .currentIv(node.hasNonNull("current_iv") ? node.get("current_iv").asDouble() : null)
                .ivRank(node.hasNonNull("iv_rank") ? node.get("iv_rank").asDouble() : null)
                .ivPercentile(node.hasNonNull("iv_percentile") ? node.get("iv_percentile").asDouble() : null)
                .ivDays(node.hasNonNull("iv_days") ? node.get("iv_days").asInt() : null)
                .nextEarningsDate(node.hasNonNull("next_earnings_date") ? node.get("next_earnings_date").asText() : null)
                .expirations(expirations)
                .updatedAt(node.hasNonNull("updated_at") ? node.get("updated_at").asText() : null)
                .build();
    }

    /**
     * Writes a finite numeric value to {@code node} under {@code field}, or JSON {@code null}
     * when {@code value} is {@code null}, {@code NaN}, or infinite.
     *
     * @param node  target JSON object
     * @param field property name to set
     * @param value numeric value to serialize (nullable)
     */
    private void putNullableDouble(ObjectNode node, String field, Double value) {
        if (value != null && !Double.isNaN(value) && !Double.isInfinite(value)) {
            node.put(field, value);
        } else {
            node.putNull(field);
        }
    }
}
