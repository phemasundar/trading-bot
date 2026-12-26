package com.hemasundar.services;

import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.services.supabase.SecurityIndicatorsRepository;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechFilterConditions;
import com.hemasundar.technical.TechnicalIndicators;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * Service that loads the master indicator catalog from {@code securities-filters.yml},
 * pre-calculates indicators per symbol, and upserts snapshots into {@code latest_security_indicators}.
 */
@Service
@Slf4j
public class TechnicalIndicatorPreCalculationService {

    private final TechnicalScreener technicalScreener;
    private final SecuritiesResolver securitiesResolver;
    private final Optional<SecurityIndicatorsRepository> securityIndicatorsRepository;
    @Getter
    private final TechnicalIndicatorCache technicalIndicatorCache;

    /**
     * Spring-injected constructor.
     *
     * @param technicalScreener            screener used to evaluate indicators per symbol
     * @param securitiesResolver           loader for {@code securities-filters.yml}
     * @param securityIndicatorsRepository optional Supabase repository for indicator persistence
     * @param technicalIndicatorCache      shared in-memory indicator cache (created if null)
     */
    @Autowired
    public TechnicalIndicatorPreCalculationService(
            TechnicalScreener technicalScreener,
            SecuritiesResolver securitiesResolver,
            Optional<SecurityIndicatorsRepository> securityIndicatorsRepository,
            TechnicalIndicatorCache technicalIndicatorCache) {
        this.technicalScreener = technicalScreener;
        this.securitiesResolver = securitiesResolver;
        this.securityIndicatorsRepository = securityIndicatorsRepository;
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
    }

    /**
     * Pre-calculates all cataloged indicators from {@code securities-filters.yml} for each unique
     * uncached symbol, enriches with IV stats, and persists snapshots to Supabase.
     *
     * @param symbols       ticker symbols to pre-calculate
     * @param alertCallback optional callback invoked with {@code (context, errorMessage)} on failures
     */
    public void preCalculateAll(List<String> symbols, BiConsumer<String, String> alertCallback) {
        if (CollectionUtils.isEmpty(symbols)) {
            return;
        }

        log.debug("[TechnicalIndicatorPreCalculationService] Starting pre-calculation for {} symbols", symbols.size());
        long t0 = System.currentTimeMillis();

        SecuritiesFilterConfig filterConfig;
        try {
            filterConfig = securitiesResolver.loadSecuritiesFiltersConfig();
        } catch (Exception e) {
            log.error("Failed to load securities filters config for indicator pre-calculation", e);
            if (alertCallback != null) {
                alertCallback.accept("PreCalculation", "Failed to load securities-filters.yml: " + e.getMessage());
            }
            return;
        }

        if (filterConfig == null || filterConfig.getFilters() == null) {
            log.error("securities-filters.yml is missing or empty; skipping indicator pre-calculation");
            if (alertCallback != null) {
                alertCallback.accept("PreCalculation", "securities-filters.yml is missing or empty");
            }
            return;
        }

        TechnicalIndicators universalIndicators = filterConfig.toUniversalTechnicalIndicators();
        TechFilterConditions universalConditions = filterConfig.toUniversalTechFilterConditions();

        List<String> uncachedSymbols = symbols.stream()
                .distinct()
                .filter(symbol -> !technicalIndicatorCache.isCached(symbol))
                .collect(Collectors.toList());

        if (uncachedSymbols.isEmpty()) {
            log.debug("[TechnicalIndicatorPreCalculationService] All {} symbols already pre-calculated in memory", symbols.size());
            saveAllToSupabase(symbols);
            return;
        }

        uncachedSymbols.parallelStream().forEach(symbol -> {
            try {
                ScreeningResult result = technicalScreener.analyzeStock(symbol, universalIndicators, universalConditions);
                if (result != null) {
                    technicalIndicatorCache.put(symbol, result);
                }
            } catch (Exception e) {
                log.warn("[TechnicalIndicatorPreCalculationService] Failed to calculate indicators for {}: {}", symbol, e.getMessage());
                if (alertCallback != null) {
                    alertCallback.accept("PreCalculation: " + symbol, e.getMessage());
                }
            }
        });

        long t1 = System.currentTimeMillis();
        log.debug("[TechnicalIndicatorPreCalculationService] Pre-calculated {} symbols in {}ms", uncachedSymbols.size(), (t1 - t0));

        enrichCacheWithIVData(symbols);
        saveAllToSupabase(symbols);
    }

    /**
     * Enriches cached {@link ScreeningResult} objects with IV metrics (IV Percentile, IV Rank, Current IV)
     * from Supabase, making them available for unified volatility expressions.
     */
    private void enrichCacheWithIVData(List<String> symbols) {
        if (securityIndicatorsRepository == null || securityIndicatorsRepository.isEmpty() || CollectionUtils.isEmpty(symbols)) {
            return;
        }
        try {
            List<ScreeningResult> cached = symbols.stream()
                    .distinct()
                    .map(technicalIndicatorCache::get)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            if (!cached.isEmpty()) {
                securityIndicatorsRepository.get().enrichWithIVData(cached);
                log.debug("[TechnicalIndicatorPreCalculationService] Enriched {} cached results with IV data", cached.size());
            }
        } catch (Exception e) {
            log.warn("[TechnicalIndicatorPreCalculationService] Failed to enrich cache with IV data: {}", e.getMessage());
        }
    }

    /**
     * Collects cached {@link ScreeningResult} entries for {@code symbols} and batch-upserts them
     * to {@code latest_security_indicators} when the repository is configured.
     *
     * @param symbols ticker symbols whose cached results should be persisted
     */
    private void saveAllToSupabase(List<String> symbols) {
        if (securityIndicatorsRepository == null || securityIndicatorsRepository.isEmpty() || CollectionUtils.isEmpty(symbols)) {
            return;
        }
        List<ScreeningResult> resultsToSave = symbols.stream()
                .distinct()
                .map(technicalIndicatorCache::get)
                .filter(Objects::nonNull)
                .toList();

        if (!resultsToSave.isEmpty()) {
            try {
                securityIndicatorsRepository.get().saveSecurityIndicators(resultsToSave);
                log.debug("[TechnicalIndicatorPreCalculationService] Persisted {} security indicators to Supabase", resultsToSave.size());
            } catch (Exception e) {
                log.error("[TechnicalIndicatorPreCalculationService] Failed to persist security indicators to Supabase: {}", e.getMessage(), e);
            }
        }
    }
}
