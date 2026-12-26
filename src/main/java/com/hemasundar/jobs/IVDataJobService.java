package com.hemasundar.jobs;

import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.config.properties.SupabaseConfig;
import com.hemasundar.pojos.IVDataPoint;
import com.hemasundar.services.IVDataCollector;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.services.supabase.SecurityIndicatorsRepository;
import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TelegramUtils;
import com.hemasundar.utils.WikipediaSecuritiesFetcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Batch job service collecting 30-day constant-maturity implied volatility across all
 * tracked and index securities and persisting daily records to Supabase.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class IVDataJobService {

    private final Optional<IVDataRepository> ivDataRepository;

    private final Optional<SecurityIndicatorsRepository> securityIndicatorsRepository;

    private final SupabaseConfig supabaseConfig;

    private final ThinkOrSwimAPIs thinkOrSwimAPIs;

    private final TelegramUtils telegramUtils;

    private final IVDataCollector ivDataCollector;

    private final SchwabApiExecutor schwabApiExecutor;

    private final WikipediaSecuritiesFetcher wikipediaFetcher;

    private Set<String> allSecurities;

    private int successCount = 0;
    private int failCount = 0;
    private int skipCount = 0;
    private int totalCount = 0;
    private List<String> failedSymbols = new ArrayList<>();
    private List<String> skippedSymbols = new ArrayList<>();

    /**
     * Executes end-to-end IV collection with one retry pass for transient failures,
     * updates cached security indicators, and dispatches a Telegram summary report.
     */
    public void runIVDataCollection() {
        log.info("=".repeat(80));
        log.info("IV DATA COLLECTION - SETUP");
        log.info("=".repeat(80));

        if (ivDataRepository.isPresent()) {
            log.info("✓ Supabase IV repository via Spring Bean active");
        } else {
            log.error("✗ Supabase bean not available");
            throw new IllegalStateException("Supabase bean not available for IV data collection");
        }

        allSecurities = loadAllSecurities();
        log.info("Loaded {} unique securities", allSecurities.size());

        executeCollection();
        refreshCachedIVIndicators();
        sendTelegramSummary();

        int effectiveTotal = totalCount - skipCount;
        double successRate = effectiveTotal > 0 ? (double) successCount / effectiveTotal * 100.0 : 100.0;
        if (successCount == 0 && effectiveTotal > 0) {
            log.error("IV Data Collection completely failed: 0 of {} optionable symbols succeeded", effectiveTotal);
            throw new IllegalStateException(String.format("IV Data Collection failed: 0 of %d symbols succeeded", effectiveTotal));
        }

        if (failCount > 0 && successRate < 90.0) {
            String formattedRate = String.format("%.1f", successRate);
            log.error("IV Data Collection finished with unacceptably low success rate {}% ({} failed): {}",
                    formattedRate, failCount, failedSymbols);
            throw new IllegalStateException(String.format("IV Data Collection failed with success rate %s%% (%d failed symbols: %s)",
                    formattedRate, failCount, failedSymbols));
        }

        if (failCount > 0) {
            log.warn("IV Data Collection completed with high success rate {}%, but {} symbol(s) failed: {}",
                    String.format("%.1f", successRate), failCount, failedSymbols);
        }
    }

    /**
     * Resets run counters, collects IV data for all securities, and retries failed symbols once after a 2s pause.
     */
    private void executeCollection() {
        totalCount = allSecurities.size();
        successCount = 0;
        failCount = 0;
        skipCount = 0;
        failedSymbols = new ArrayList<>();
        skippedSymbols = new ArrayList<>();

        List<String> symbolList = new ArrayList<>(allSecurities);
        processSymbols(symbolList);

        // Retry failed symbols once with a short delay if any failed
        if (!failedSymbols.isEmpty()) {
            List<String> toRetry = new ArrayList<>(failedSymbols);
            log.info("Retrying {} failed symbol(s) after 2s pause...", toRetry.size());
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            failCount -= toRetry.size();
            failedSymbols.clear();
            processSymbols(toRetry);
        }
    }

    /**
     * Collects IV data points for the symbols in parallel and classifies each as skipped (no options), failed, or saved.
     * Saves successes to Supabase in a batch, falling back to per-record upserts if the batch fails.
     *
     * @param symbols symbols to process; results are matched to symbols by index
     */
    private void processSymbols(List<String> symbols) {
        List<IVDataPoint> results = schwabApiExecutor.executeParallel(
                symbols,
                symbol -> ivDataCollector.collectIVDataPoint(symbol)
        );

        List<IVDataPoint> pointsToUpsert = new ArrayList<>();

        for (int i = 0; i < symbols.size(); i++) {
            String symbol = symbols.get(i);
            IVDataPoint dataPoint = results.get(i);

            if (dataPoint != null && dataPoint.isNoOptions()) {
                log.debug("[{}] ⏭ Skipped - no options available", symbol);
                skipCount++;
                skippedSymbols.add(symbol);
            } else if (dataPoint != null && (dataPoint.getAtmPutIV() != null || dataPoint.getAtmCallIV() != null)) {
                pointsToUpsert.add(dataPoint);
            } else {
                failCount++;
                failedSymbols.add(symbol);
            }
        }

        if (!pointsToUpsert.isEmpty()) {
            if (ivDataRepository.isPresent()) {
                try {
                    ivDataRepository.get().upsertIVDataBatch(pointsToUpsert);
                    successCount += pointsToUpsert.size();
                    log.info("✓ Batch-saved {} IV records to Supabase", pointsToUpsert.size());
                } catch (Exception e) {
                    log.error("Error batch-saving IV records to Supabase: {}. Falling back to individual records.", e.getMessage());
                    for (IVDataPoint dp : pointsToUpsert) {
                        try {
                            ivDataRepository.get().upsertIVData(dp);
                            successCount++;
                        } catch (Exception ex) {
                            log.error("[{}] Error saving individual IV record to Supabase: {}", dp.getSymbol(), ex.getMessage());
                            failCount++;
                            failedSymbols.add(dp.getSymbol());
                        }
                    }
                }
            } else {
                successCount += pointsToUpsert.size();
            }
        }
    }

    /**
     * Updates IV metrics in the cached security indicators for all loaded securities.
     * No-op when the repository is unavailable; failures are logged and not propagated.
     */
    private void refreshCachedIVIndicators() {
        if (securityIndicatorsRepository.isEmpty() || CollectionUtils.isEmpty(allSecurities)) {
            return;
        }
        try {
            log.info("Refreshing IV metrics in cached security indicators for {} securities...", allSecurities.size());
            securityIndicatorsRepository.get().updateSecurityIndicatorsIV(allSecurities);
        } catch (Exception e) {
            log.warn("Failed to refresh IV metrics in cached security indicators: {}", e.getMessage());
        }
    }

    /**
     * Sends an HTML Telegram summary of the run: totals, success rate, skipped and failed symbols, and timestamp.
     */
    private void sendTelegramSummary() {
        StringBuilder message = new StringBuilder();
        message.append("📊 <b>IV Data Collection Complete</b>\n\n");

        double successRate = totalCount > 0 ? (double) successCount / totalCount * 100 : 0;
        String statusEmoji = successRate >= 90 ? "✅" : successRate >= 70 ? "⚠️" : "❌";

        message.append(statusEmoji).append(" <b>Summary:</b>\n");
        message.append("├ Total Symbols: <code>").append(totalCount).append("</code>\n");
        message.append("├ Successful: <code>").append(successCount).append("</code>");
        if (totalCount > 0) {
            message.append(" (<code>").append(String.format("%.1f%%", successRate)).append("</code>)");
        }
        message.append("\n");

        if (skipCount > 0) {
            message.append("├ Skipped (no options): <code>").append(skipCount).append("</code>\n");
        }

        if (failCount > 0) {
            message.append("└ Failed: <code>").append(failCount).append("</code>\n");
            message.append("\n❌ <b>Failed Symbols:</b>\n");
            message.append("<code>").append(String.join(", ", failedSymbols)).append("</code>\n");
        } else {
            message.append("└ Failed: <code>0</code> 🎉\n");
        }

        if (skipCount > 0) {
            message.append("\n⏭ <b>Skipped Symbols (no options):</b>\n");
            message.append("<code>").append(String.join(", ", skippedSymbols)).append("</code>\n");
        }

        message.append("\n📅 Date: <code>").append(LocalDate.now(JavaUtils.APP_ZONE)).append("</code>");
        message.append("\n🕐 Time: <code>")
                .append(LocalTime.now(JavaUtils.APP_ZONE).format(DateTimeFormatter.ofPattern("HH:mm:ss")))
                .append("</code>");

        telegramUtils.sendMessage(message.toString());
    }

    /**
     * Builds the ordered, de-duplicated universe of symbols from SPY and QQQ constituents plus all securities YAML files.
     * Individual source failures are logged and skipped.
     *
     * @return the set of symbols to collect IV data for
     */
    Set<String> loadAllSecurities() {
        Set<String> securities = new LinkedHashSet<>();
        
        try {
            log.debug("Fetching SPY securities for IV Data Collection...");
            securities.addAll(wikipediaFetcher.fetch("SPY"));
        } catch (Exception e) {
            log.error("Error loading SPY securities: {}", e.getMessage());
        }

        try {
            log.debug("Fetching QQQ securities for IV Data Collection...");
            securities.addAll(wikipediaFetcher.fetch("QQQ"));
        } catch (Exception e) {
            log.error("Error loading QQQ securities: {}", e.getMessage());
        }

        File securitiesDir = FilePaths.securitiesDirectory.toFile();

        if (!securitiesDir.exists() || !securitiesDir.isDirectory())
            return securities;

        File[] yamlFiles = securitiesDir.listFiles((dir, name) -> name.endsWith(".yaml"));
        if (yamlFiles == null)
            return securities;

        for (File file : yamlFiles) {
            try {
                Map<?, ?> yamlData = JavaUtils.convertYamlToPojo(Files.readString(file.toPath()), Map.class);
                if (yamlData != null && yamlData.get("securities") instanceof List<?> fileSecurities) {
                    fileSecurities.stream()
                            .filter(Objects::nonNull)
                            .map(Object::toString)
                            .map(SecuritiesResolver::normalizeSymbol)
                            .filter(StringUtils::isNotBlank)
                            .forEach(securities::add);
                }
            } catch (Exception e) {
                log.error("Error loading securities from {}: {}", file.getName(), e.getMessage());
            }
        }
        return securities;
    }
}
