package com.hemasundar.services;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.dto.ExpectedMoveExpiryDto;
import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.options.expectedmove.ExpectedMoveCalculator;
import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import com.hemasundar.options.expectedmove.ExpectedMoveTier;
import com.hemasundar.options.expectedmove.OptionChainQuoteValidator;
import com.hemasundar.options.expectedmove.StrikeRow;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.ExpirationDateKey;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.OptionChainCache;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Computes and persists pre-calculated multi-expiry Expected Move snapshots into
 * {@code public.latest_expected_moves} using option chains already fetched during
 * option strategy executions (zero extra Schwab API calls).
 */
@Slf4j
@Service
public class ExpectedMoveSnapshotService {

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");
    private static final int LEAPS_DTE_THRESHOLD = 365;
    private static final double MAX_REASONABLE_IV_PCT = 1000.0;

    private final SupabaseService supabaseService;
    private final QuotesCache quotesCache;
    private final FinnHubAPIs finnHubAPIs;
    private final ExpectedMoveCalculator expectedMoveCalculator;
    private final OptionChainQuoteValidator quoteValidator;
    private final Clock clock;

    /**
     * Spring-injected constructor using the system UTC clock.
     */
    @Autowired
    public ExpectedMoveSnapshotService(
            SupabaseService supabaseService,
            QuotesCache quotesCache,
            FinnHubAPIs finnHubAPIs) {
        this(supabaseService, quotesCache, finnHubAPIs, Clock.systemUTC());
    }

    /**
     * Constructor with an explicit {@link Clock} for deterministic unit testing.
     */
    ExpectedMoveSnapshotService(
            SupabaseService supabaseService,
            QuotesCache quotesCache,
            FinnHubAPIs finnHubAPIs,
            Clock clock) {
        this.supabaseService = supabaseService;
        this.quotesCache = quotesCache;
        this.finnHubAPIs = finnHubAPIs;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.expectedMoveCalculator = new ExpectedMoveCalculator(this.clock);
        this.quoteValidator = new OptionChainQuoteValidator(this.clock);
    }

    /**
     * Captures Expected Move snapshots across all upcoming expirations for every symbol in
     * {@code symbols} whose option chain is already cached in {@code cache}, then batch-upserts
     * them to Supabase. Never triggers additional Schwab API fetches and never throws on DB errors.
     *
     * @param symbols symbols in the completed micro-batch
     * @param cache   active execution {@link OptionChainCache}
     */
    public void captureAndPersistForBatch(List<String> symbols, OptionChainCache cache) {
        if (CollectionUtils.isEmpty(symbols) || cache == null || supabaseService == null) {
            return;
        }

        List<ExpectedMoveSnapshotDto> snapshots = new ArrayList<>();
        for (String symbol : symbols) {
            if (StringUtils.isBlank(symbol) || !cache.isCached(symbol)) {
                continue;
            }
            try {
                OptionChainResponse chain = cache.get(symbol);
                ExpectedMoveSnapshotDto snapshot = buildSnapshot(symbol, chain);
                if (snapshot != null && CollectionUtils.isNotEmpty(snapshot.getExpirations())) {
                    snapshots.add(snapshot);
                }
            } catch (Exception e) {
                log.warn("[{}] Failed to build Expected Move snapshot: {}", symbol, e.getMessage());
            }
        }

        if (snapshots.isEmpty()) {
            return;
        }

        try {
            supabaseService.saveExpectedMoveSnapshots(snapshots);
            log.debug("Persisted Expected Move snapshots for {}/{} micro-batch symbols",
                    snapshots.size(), symbols.size());
        } catch (Exception e) {
            log.warn("Failed to persist Expected Move snapshots batch ({} symbols): {}",
                    snapshots.size(), e.getMessage());
        }
    }

    /**
     * Builds a complete multi-expiry {@link ExpectedMoveSnapshotDto} for one symbol from an
     * already-fetched {@link OptionChainResponse}.
     *
     * @param symbol underlying ticker symbol
     * @param chain  option chain response
     * @return snapshot DTO, or {@code null} when optionable chain or valid spot price is absent
     */
    public ExpectedMoveSnapshotDto buildSnapshot(String symbol, OptionChainResponse chain) {
        if (StringUtils.isBlank(symbol) || chain == null || !chain.hasOptions()) {
            return null;
        }

        String normSym = symbol.trim().toUpperCase();
        QuoteData quoteData = quotesCache != null ? quotesCache.get(normSym) : null;
        double spotPrice = quoteValidator.resolveSpotPrice(chain, quoteData);
        if (spotPrice <= 0.0 || Double.isNaN(spotPrice) || Double.isInfinite(spotPrice)) {
            return null;
        }

        Map<String, Object> ivStats = resolveIvStats(normSym);
        Double currentIv = extractDouble(ivStats, "currentIV");
        Double ivRank = extractDouble(ivStats, "ivRank");
        Double ivPercentile = extractDouble(ivStats, "ivPercentile");
        Integer ivDays = extractInteger(ivStats, "recordCount");

        LocalDate todayApp = LocalDate.now(clock.withZone(JavaUtils.APP_ZONE));
        LocalDate todayMarket = LocalDate.now(clock.withZone(MARKET_ZONE));
        LocalDate nextEarnings = resolveNextEarningsDate(normSym, todayApp);
        Double daysToNextEarnings = nextEarnings != null
                ? (double) Math.max(0L, ChronoUnit.DAYS.between(todayApp, nextEarnings))
                : null;

        TreeMap<LocalDate, String> sortedExpiries = collectUpcomingExpirations(chain, todayMarket);
        if (sortedExpiries.isEmpty()) {
            return null;
        }

        List<ExpectedMoveExpiryDto> expiryDtos = new ArrayList<>(sortedExpiries.size());
        for (Map.Entry<LocalDate, String> entry : sortedExpiries.entrySet()) {
            LocalDate expiryLocalDate = entry.getKey();
            String expiryDateStr = entry.getValue();
            int dte = (int) Math.max(0L, ChronoUnit.DAYS.between(todayMarket, expiryLocalDate));

            ExpectedMoveResult em = chain.computeIfAbsentExpectedMove(
                    expiryDateStr,
                    cleanExpiry -> expectedMoveCalculator.calculateExpectedMoveWaterfall(
                            chain, cleanExpiry, quoteData, currentIv, daysToNextEarnings));
            if (em == null) {
                continue;
            }

            List<StrikeRow> rows = quoteValidator.buildStrikeRows(chain, expiryDateStr);
            int atmIdx = quoteValidator.findAtmIndex(rows, spotPrice);
            StrikeRow atmRow = (atmIdx >= 0 && atmIdx < rows.size()) ? rows.get(atmIdx) : null;

            Double atmStrike = atmRow != null ? round2(atmRow.strike()) : null;
            Double atmStraddleMid = computeAtmStraddleMid(atmRow);
            Double atmIvPct = computeBlendedAtmIv(atmRow);
            String rawExpType = extractRawExpirationType(atmRow, rows);
            String cycleType = classifyExpirationType(dte, rawExpType, expiryLocalDate);

            double upper2Sigma = 0.0;
            double lower2Sigma = 0.0;
            if (em.isValid() && em.getSpotPrice() > 0.0) {
                if (em.isLognormal()) {
                    double upRatio = em.getUpperBound() / em.getSpotPrice();
                    double downRatio = em.getLowerBound() / em.getSpotPrice();
                    upper2Sigma = em.getSpotPrice() * upRatio * upRatio;
                    lower2Sigma = em.getSpotPrice() * downRatio * downRatio;
                } else {
                    upper2Sigma = em.getSpotPrice() + (2.0 * em.getUpsideMove());
                    lower2Sigma = Math.max(0.0, em.getSpotPrice() - (2.0 * em.getUpsideMove()));
                }
            }

            boolean crossesEarnings = nextEarnings != null
                    && !nextEarnings.isBefore(todayApp)
                    && !nextEarnings.isAfter(expiryLocalDate);

            ExpectedMoveTier tier = em.getTierUsed() != null ? em.getTierUsed() : ExpectedMoveTier.CIRCUIT_BREAKER;
            expiryDtos.add(ExpectedMoveExpiryDto.builder()
                    .expiryDate(expiryDateStr)
                    .dte(dte)
                    .expirationType(cycleType)
                    .valid(em.isValid())
                    .spotPrice(round2(em.getSpotPrice()))
                    .upsideMove(round2(em.getUpsideMove()))
                    .downsideMove(round2(em.getDownsideMove()))
                    .upperBound(round2(em.getUpperBound()))
                    .lowerBound(round2(em.getLowerBound()))
                    .upsideMovePct(round2(em.getUpsideMovePct()))
                    .downsideMovePct(round2(em.getDownsideMovePct()))
                    .upperBound2Sigma(round2(upper2Sigma))
                    .lowerBound2Sigma(round2(lower2Sigma))
                    .lognormal(em.isLognormal())
                    .tierUsed(tier.name())
                    .tierLabel(tier.getShortLabel())
                    .reason(em.getReason())
                    .atmStrike(atmStrike)
                    .atmStraddleMid(atmStraddleMid)
                    .atmIvPct(atmIvPct)
                    .crossesEarnings(crossesEarnings)
                    .build());
        }

        if (expiryDtos.isEmpty()) {
            return null;
        }

        return ExpectedMoveSnapshotDto.builder()
                .symbol(normSym)
                .spotPrice(round4(spotPrice))
                .currentIv(currentIv != null ? round2(currentIv) : null)
                .ivRank(ivRank != null ? round2(ivRank) : null)
                .ivPercentile(ivPercentile != null ? round2(ivPercentile) : null)
                .ivDays(ivDays)
                .nextEarningsDate(nextEarnings != null ? nextEarnings.toString() : null)
                .expirations(expiryDtos)
                .updatedAt(Instant.now(clock).toString())
                .build();
    }

    private TreeMap<LocalDate, String> collectUpcomingExpirations(OptionChainResponse chain, LocalDate todayMarket) {
        TreeMap<LocalDate, String> expiries = new TreeMap<>();
        addExpirationsFromMap(chain.getCallExpDateMap(), todayMarket, expiries);
        addExpirationsFromMap(chain.getPutExpDateMap(), todayMarket, expiries);
        return expiries;
    }

    private void addExpirationsFromMap(
            Map<ExpirationDateKey, Map<String, List<OptionData>>> expMap,
            LocalDate todayMarket,
            TreeMap<LocalDate, String> target) {
        if (MapUtils.isEmpty(expMap)) {
            return;
        }
        for (ExpirationDateKey key : expMap.keySet()) {
            if (key == null || StringUtils.isBlank(key.getDate())) {
                continue;
            }
            String cleanDate = key.getDate().length() >= 10 ? key.getDate().substring(0, 10) : key.getDate().trim();
            try {
                LocalDate parsed = LocalDate.parse(cleanDate);
                if (!parsed.isBefore(todayMarket)) {
                    target.putIfAbsent(parsed, cleanDate);
                }
            } catch (Exception e) {
                log.debug("Skipping unparseable expiry date key: {}", key.getDate());
            }
        }
    }

    private Map<String, Object> resolveIvStats(String symbol) {
        if (supabaseService == null) {
            return Map.of();
        }
        try {
            Map<String, Object> stats = supabaseService.getIVStats(symbol);
            return stats != null ? stats : Map.of();
        } catch (Exception e) {
            log.debug("[{}] Could not resolve IV stats for Expected Move snapshot: {}", symbol, e.getMessage());
            return Map.of();
        }
    }

    private LocalDate resolveNextEarningsDate(String symbol, LocalDate todayApp) {
        if (finnHubAPIs == null) {
            return null;
        }
        try {
            EarningsCalendarResponse response = finnHubAPIs.getEarningsByTicker(symbol, todayApp.plusYears(1));
            List<EarningsCalendarResponse.EarningCalendar> events = response != null
                    ? response.getEarningsCalendar()
                    : null;
            if (CollectionUtils.isEmpty(events)) {
                return null;
            }
            return events.stream()
                    .map(EarningsCalendarResponse.EarningCalendar::getDate)
                    .filter(date -> date != null && !date.isBefore(todayApp))
                    .min(Comparator.naturalOrder())
                    .orElse(null);
        } catch (Exception e) {
            log.debug("[{}] Could not resolve next earnings date for Expected Move snapshot: {}", symbol, e.getMessage());
            return null;
        }
    }

    private Double computeAtmStraddleMid(StrikeRow atmRow) {
        if (atmRow == null || atmRow.call() == null || atmRow.put() == null) {
            return null;
        }
        double callMid = OptionChainQuoteValidator.midPrice(atmRow.call());
        double putMid = OptionChainQuoteValidator.midPrice(atmRow.put());
        if (callMid <= 0.0 || putMid <= 0.0) {
            return null;
        }
        return round2(callMid + putMid);
    }

    private Double computeBlendedAtmIv(StrikeRow atmRow) {
        if (atmRow == null) {
            return null;
        }
        Double callIv = validIvPct(atmRow.call());
        Double putIv = validIvPct(atmRow.put());
        if (callIv != null && putIv != null) {
            return round2((callIv + putIv) / 2.0);
        }
        if (callIv != null) {
            return round2(callIv);
        }
        return putIv != null ? round2(putIv) : null;
    }

    private Double validIvPct(OptionData opt) {
        if (opt == null) {
            return null;
        }
        double iv = opt.getVolatility();
        if (Double.isNaN(iv) || Double.isInfinite(iv) || iv <= 0.0 || iv > MAX_REASONABLE_IV_PCT) {
            return null;
        }
        return iv;
    }

    private String extractRawExpirationType(StrikeRow atmRow, List<StrikeRow> rows) {
        if (atmRow != null) {
            if (atmRow.call() != null && StringUtils.isNotBlank(atmRow.call().getExpirationType())) {
                return atmRow.call().getExpirationType().trim();
            }
            if (atmRow.put() != null && StringUtils.isNotBlank(atmRow.put().getExpirationType())) {
                return atmRow.put().getExpirationType().trim();
            }
        }
        if (CollectionUtils.isNotEmpty(rows)) {
            for (StrikeRow row : rows) {
                if (row.call() != null && StringUtils.isNotBlank(row.call().getExpirationType())) {
                    return row.call().getExpirationType().trim();
                }
                if (row.put() != null && StringUtils.isNotBlank(row.put().getExpirationType())) {
                    return row.put().getExpirationType().trim();
                }
            }
        }
        return null;
    }

    /**
     * Classifies an expiration cycle into {@code LEAPS}, {@code MONTHLY}, or {@code WEEKLY}.
     */
    static String classifyExpirationType(int dte, String rawSchwabType, LocalDate expiryDate) {
        if (dte > LEAPS_DTE_THRESHOLD) {
            return "LEAPS";
        }
        if (StringUtils.isNotBlank(rawSchwabType)) {
            String code = rawSchwabType.trim().toUpperCase();
            if ("S".equals(code) || "M".equals(code) || "R".equals(code)) {
                return "MONTHLY";
            }
            if ("W".equals(code)) {
                return "WEEKLY";
            }
        }
        return isThirdFridayMonthly(expiryDate) ? "MONTHLY" : "WEEKLY";
    }

    private static boolean isThirdFridayMonthly(LocalDate date) {
        if (date == null) {
            return false;
        }
        int dom = date.getDayOfMonth();
        DayOfWeek dow = date.getDayOfWeek();
        return (dow == DayOfWeek.FRIDAY && dom >= 15 && dom <= 21)
                || (dow == DayOfWeek.THURSDAY && dom >= 14 && dom <= 20);
    }

    private static Double extractDouble(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val instanceof Number num ? num.doubleValue() : null;
    }

    private static Integer extractInteger(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val instanceof Number num ? num.intValue() : null;
    }

    private static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round4(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}
