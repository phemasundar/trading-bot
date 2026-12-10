package com.hemasundar.services;

import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.pojos.IVDataPoint;
import com.hemasundar.services.supabase.*;
import com.hemasundar.technical.ScreeningResult;
import lombok.extern.slf4j.Slf4j;

import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service to interact with Supabase REST API for storing IV data and strategy
 * execution results.
 * This class acts as a facade, delegating to specific repositories.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupabaseService {
    private final SupabaseClient client;
    private final IVDataRepository ivDataRepository;
    private final StrategyResultRepository strategyResultRepository;
    private final ScreenerResultRepository screenerResultRepository;
    private final CustomExecutionRepository customExecutionRepository;
    private final CustomScreenerRepository customScreenerRepository;
    private final SecurityIndicatorsRepository securityIndicatorsRepository;
    private final ExpectedMoveRepository expectedMoveRepository;

    /**
     * Returns the minimum IV records threshold configured on {@link IVDataRepository}.
     */
    public int getMinIVRecords() {
        return ivDataRepository != null ? ivDataRepository.getMinIVRecords() : 0;
    }

    /**
     * Tests connection to Supabase by making a simple GET request.
     *
     * @return true if connection is successful
     * @throws IOException if connection fails
     */
    public boolean testConnection() throws IOException {
        return client.testConnection();
    }

    /**
     * Upserts (inserts or updates) a single IV data point to Supabase.
     */
    public void upsertIVData(IVDataPoint dataPoint) throws IOException {
        ivDataRepository.upsertIVData(dataPoint);
    }

    /**
     * Upserts a batch of IV data points to Supabase.
     */
    public void upsertIVDataBatch(List<IVDataPoint> dataPoints) throws IOException {
        ivDataRepository.upsertIVDataBatch(dataPoints);
    }

    /**
     * Computes the IV Rank for a symbol using up to 1 year of historical iv_data.
     * Returns null when data is insufficient (fail-open semantics).
     *
     * @param symbol stock ticker
     * @return IV Rank in [0, 100], or null if fewer than 20 data points are available
     * @throws IOException if the Supabase API call fails
     */
    public Double getIVRank(String symbol) throws IOException {
        return ivDataRepository.getIVRank(symbol);
    }

    /**
     * Computes the IV Percentile for a symbol using up to 1 year of historical iv_data.
     * Returns null when data is insufficient (fail-open semantics).
     *
     * @param symbol stock ticker
     * @return IV Percentile in [0, 100], or null if fewer than 20 data points are available
     * @throws IOException if the Supabase API call fails
     */
    public Double getIVPercentile(String symbol) throws IOException {
        return ivDataRepository.getIVPercentile(symbol);
    }

    /**
     * Retrieves the latest saved 30-day ATM Implied Volatility percentage for a symbol
     * when at least {@code minIVRecords} historical records exist in {@code public.iv_data}.
     *
     * @param symbol stock ticker
     * @return current IV percentage, or {@code null} if unavailable
     * @throws IOException if the Supabase API call fails
     */
    public Double getCurrentIV(String symbol) throws IOException {
        return ivDataRepository.getCurrentIV(symbol);
    }

    /**
     * Preloads IV statistics into memory for a batch of symbols in a single bulk RPC request.
     *
     * @param symbols collection of stock tickers
     */
    public void preloadIVStats(Collection<String> symbols) {
        ivDataRepository.preloadIVStats(symbols);
    }

    /**
     * Computes the IV statistics (including IV Rank and IV Percentile) for a symbol.
     *
     * @param symbol stock ticker
     * @return map of IV stats, or null if fewer than 20 data points are available
     * @throws IOException if the Supabase API call fails
     */
    public Map<String, Object> getIVStats(String symbol) throws IOException {
        return ivDataRepository.getIVStats(symbol);
    }

    /**
     * Computes IV statistics for multiple symbols in a single bulk RPC request to Supabase.
     *
     * @param symbols collection of stock tickers
     * @return map of uppercase symbol to IV stats map
     */
    public Map<String, Map<String, Object>> getIVStatsForSymbols(Collection<String> symbols) {
        return ivDataRepository.getIVStatsForSymbols(symbols);
    }

    /**
     * Clears the in-memory IV stats cache.
     */
    public void clearIVStatsCache() {
        ivDataRepository.clearIVStatsCache();
    }

    // ==================== Per-Strategy Result Persistence ====================

    /**
     * Saves or updates the latest result for a single strategy.
     */
    public void saveStrategyResult(StrategyResult result) throws IOException {
        strategyResultRepository.saveStrategyResult(result);
    }

    /**
     * Retrieves all latest strategy results from Supabase.
     */
    public List<StrategyResult> getAllLatestStrategyResults() throws IOException {
        return strategyResultRepository.getAllLatestStrategyResults();
    }

    // ==================== Per-Screener Result Persistence ====================

    /**
     * Saves or updates the latest result for a single technical screener.
     */
    public void saveScreenerResult(ScreenerExecutionResult result) throws IOException {
        screenerResultRepository.saveScreenerResult(result);
    }

    /**
     * Retrieves all latest screener results from Supabase.
     */
    public List<ScreenerExecutionResult> getAllLatestScreenerResults() throws IOException {
        return screenerResultRepository.getAllLatestScreenerResults();
    }

    // ==================== Custom Execution Results (Execute View) ====================

    /**
     * Saves a custom execution result to the dedicated table.
     */
    public void saveCustomExecutionResult(StrategyResult result,
            List<String> securities) throws IOException {
        customExecutionRepository.saveCustomExecutionResult(result, securities);
    }

    /**
     * Updates an existing custom execution result in Supabase by its database ID.
     */
    public void updateCustomExecutionResult(Long id, StrategyResult result,
            List<String> securities) throws IOException {
        customExecutionRepository.updateCustomExecutionResult(id, result, securities);
    }

    /**
     * Retrieves the most recent custom execution results.
     */
    public List<StrategyResult> getRecentCustomExecutions(int limit) throws IOException {
        return customExecutionRepository.getRecentCustomExecutions(limit);
    }

    /**
     * Deletes a custom execution result by its database ID.
     */
    public void deleteCustomExecution(String id) throws IOException {
        customExecutionRepository.deleteCustomExecution(id);
    }

    // ==================== Custom Screener Results ====================

    /**
     * Saves a custom screener execution result to the dedicated table.
     */
    public void saveCustomScreenerResult(ScreenerExecutionResult result,
            List<String> securities) throws IOException {
        customScreenerRepository.saveCustomScreenerResult(result, securities);
    }

    /**
     * Updates an existing custom screener execution result in Supabase by its database ID.
     */
    public void updateCustomScreenerResult(Long id, ScreenerExecutionResult result,
            List<String> securities) throws IOException {
        customScreenerRepository.updateCustomScreenerResult(id, result, securities);
    }

    /**
     * Retrieves the most recent custom screener execution results.
     */
    public List<ScreenerExecutionResult> getRecentCustomScreenerExecutions(int limit) throws IOException {
        return customScreenerRepository.getRecentCustomScreenerExecutions(limit);
    }

    /**
     * Deletes a custom screener execution result by its database ID.
     */
    public void deleteCustomScreenerExecution(String id) throws IOException {
        customScreenerRepository.deleteCustomScreenerExecution(id);
    }

    // ==================== Security Technical Indicators Persistence ====================

    /**
     * Saves or updates calculated technical indicators for a collection of securities.
     * Enriches them with IV metrics (IV Percentile, IV Rank, Current IV) so they are
     * pre-cached into Supabase latest_security_indicators.
     */
    public void saveSecurityIndicators(List<ScreeningResult> results) throws IOException {
        if (CollectionUtils.isNotEmpty(results)) {
            enrichWithIVData(results);
        }
        securityIndicatorsRepository.saveSecurityIndicators(results);
    }

    /**
     * Refreshes and caches IV metrics into latest_security_indicators table for the specified symbols.
     *
     * @param symbols collection of stock tickers
     * @throws IOException if Supabase API calls fail
     */
    public void updateSecurityIndicatorsIV(Collection<String> symbols) throws IOException {
        if (CollectionUtils.isEmpty(symbols)) {
            return;
        }
        Map<String, ScreeningResult> existing = securityIndicatorsRepository.getSecurityIndicatorsForSymbols(symbols);
        if (MapUtils.isNotEmpty(existing)) {
            List<ScreeningResult> toUpdate = new ArrayList<>(existing.values());
            enrichWithIVData(toUpdate);
            securityIndicatorsRepository.saveSecurityIndicators(toUpdate);
            log.debug("Refreshed IV metrics in latest_security_indicators for {} securities", toUpdate.size());
        }
    }

    /**
     * Retrieves all saved security indicators from latest_security_indicators table.
     */
    public List<ScreeningResult> getAllSecurityIndicators() throws IOException {
        return securityIndicatorsRepository.getAllSecurityIndicators();
    }

    /**
     * Retrieves saved security indicators for a specified set of ticker symbols.
     * All indicators (technical filters and IV values) are read directly from the
     * latest_security_indicators table with no on-the-fly calculations.
     */
    public Map<String, ScreeningResult> getSecurityIndicatorsForSymbols(
            Collection<String> symbols) throws IOException {
        return securityIndicatorsRepository.getSecurityIndicatorsForSymbols(symbols);
    }

    /**
     * Upserts pre-calculated multi-expiry Expected Move snapshots into {@code latest_expected_moves}.
     *
     * @param snapshots list of symbol Expected Move snapshots
     * @throws IOException if the Supabase request fails
     */
    public void saveExpectedMoveSnapshots(List<ExpectedMoveSnapshotDto> snapshots) throws IOException {
        expectedMoveRepository.saveExpectedMoveSnapshots(snapshots);
    }

    /**
     * Retrieves the saved Expected Move snapshot for a single symbol from {@code latest_expected_moves}.
     *
     * @param symbol ticker symbol
     * @return optional snapshot
     * @throws IOException if the Supabase request fails
     */
    public Optional<ExpectedMoveSnapshotDto> getExpectedMoveSnapshot(String symbol) throws IOException {
        return expectedMoveRepository.getExpectedMoveSnapshot(symbol);
    }

    /**
     * Retrieves a lightweight map of {@code symbol -> updated_at} timestamps from {@code latest_expected_moves}.
     *
     * @param symbols ticker symbols to inspect
     * @return map of uppercase symbol to ISO timestamp
     * @throws IOException if the Supabase request fails
     */
    public Map<String, String> getExpectedMoveUpdatedAtForSymbols(Collection<String> symbols) throws IOException {
        if (expectedMoveRepository == null) {
            return Collections.emptyMap();
        }
        return expectedMoveRepository.getExpectedMoveUpdatedAtForSymbols(symbols);
    }

    /**
     * Enriches a list of screening results with IV data (IV Percentile, IV Rank, Current IV).
     * Can be called externally to populate in-memory cached results with IV metrics.
     *
     * @param results list of ScreeningResult objects to enrich
     */
    public void enrichWithIVData(List<ScreeningResult> results) {
        if (CollectionUtils.isEmpty(results)) {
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
                        Map<String, Object> stats = ivStatsMap.get(res.getSymbol().toUpperCase());
                        applyStatsToResult(res, stats);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to enrich securities list with IV data: {}", e.getMessage());
        }
    }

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
}
