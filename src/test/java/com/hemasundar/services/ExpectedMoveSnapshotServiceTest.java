package com.hemasundar.services;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.dto.ExpectedMoveExpiryDto;
import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.ExpirationDateKey;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.services.supabase.ExpectedMoveRepository;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.utils.OptionChainCache;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ExpectedMoveSnapshotServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-10-27T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ExpectedMoveRepository expectedMoveRepository;

    @Mock
    private IVDataRepository ivDataRepository;

    @Mock
    private QuotesCache quotesCache;

    @Mock
    private FinnHubAPIs finnHubAPIs;

    private ExpectedMoveSnapshotService service;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        service = new ExpectedMoveSnapshotService(expectedMoveRepository, ivDataRepository, quotesCache, finnHubAPIs, FIXED_CLOCK);
    }

    @Test
    public void testBuildSnapshot_CoversWeeklyMonthlyEarningsAndLeaps2Sigma() throws IOException {
        when(ivDataRepository.getIVStats("NVDA")).thenReturn(Map.of(
                "currentIV", 45.0,
                "ivRank", 38.4,
                "ivPercentile", 44.1,
                "recordCount", 252
        ));

        EarningCalendar nextEarn = new EarningCalendar();
        nextEarn.setDate(LocalDate.of(2026, 11, 18));
        EarningsCalendarResponse earnResp = new EarningsCalendarResponse();
        earnResp.setEarningsCalendar(List.of(nextEarn));
        when(finnHubAPIs.getEarningsByTicker(eq("NVDA"), any(LocalDate.class))).thenReturn(earnResp);

        OptionChainResponse chain = buildSampleChain("NVDA", 100.0);

        ExpectedMoveSnapshotDto snapshot = service.buildSnapshot("nvda", chain);
        Assert.assertNotNull(snapshot);
        Assert.assertEquals(snapshot.getSymbol(), "NVDA");
        Assert.assertEquals(snapshot.getSpotPrice(), 100.0);
        Assert.assertEquals(snapshot.getCurrentIv(), 45.0);
        Assert.assertEquals(snapshot.getIvRank(), 38.4);
        Assert.assertEquals(snapshot.getIvPercentile(), 44.1);
        Assert.assertEquals(snapshot.getIvDays(), Integer.valueOf(252));
        Assert.assertEquals(snapshot.getNextEarningsDate(), "2026-11-18");
        Assert.assertEquals(snapshot.getExpirations().size(), 3);

        // 1. Weekly before earnings (2026-11-06)
        ExpectedMoveExpiryDto weekly = snapshot.getExpirations().get(0);
        Assert.assertEquals(weekly.getExpiryDate(), "2026-11-06");
        Assert.assertEquals(weekly.getExpirationType(), "WEEKLY");
        Assert.assertFalse(weekly.isCrossesEarnings());
        Assert.assertTrue(weekly.isValid());
        Assert.assertEquals(weekly.getTierUsed(), "TIER_1_FIVE_STRIKE_BLEND");
        Assert.assertEquals(weekly.getAtmStrike(), 100.0);
        Assert.assertEquals(weekly.getAtmStraddleMid(), 6.0);
        Assert.assertEquals(weekly.getAtmIvPct(), 42.0);
        Assert.assertEquals(weekly.getUpperBound2Sigma(), Math.round((100.0 + 2.0 * weekly.getUpsideMove()) * 100.0) / 100.0);

        // 2. Monthly crossing earnings (2026-11-20)
        ExpectedMoveExpiryDto monthly = snapshot.getExpirations().get(1);
        Assert.assertEquals(monthly.getExpiryDate(), "2026-11-20");
        Assert.assertEquals(monthly.getExpirationType(), "MONTHLY");
        Assert.assertTrue(monthly.isCrossesEarnings());
        Assert.assertTrue(monthly.isValid());

        // 3. LEAPS lognormal (> 365 DTE: 2028-01-21)
        ExpectedMoveExpiryDto leaps = snapshot.getExpirations().get(2);
        Assert.assertEquals(leaps.getExpiryDate(), "2028-01-21");
        Assert.assertEquals(leaps.getExpirationType(), "LEAPS");
        Assert.assertTrue(leaps.isLognormal());
        Assert.assertEquals(leaps.getTierUsed(), "LEAPS_LOGNORMAL");
        Assert.assertTrue(leaps.getUpperBound2Sigma() > leaps.getUpperBound());
        Assert.assertTrue(leaps.getLowerBound2Sigma() < leaps.getLowerBound());
        Assert.assertTrue(leaps.getUpsideMove() > leaps.getDownsideMove());
    }

    @Test
    public void testCaptureAndPersistForBatch_OnlyUsesAlreadyCachedChains() throws IOException {
        OptionChainCache cache = mock(OptionChainCache.class);
        OptionChainResponse chain = buildSampleChain("NVDA", 100.0);

        when(cache.isCached("NVDA")).thenReturn(true);
        when(cache.isCached("UNCACHED")).thenReturn(false);
        when(cache.get("NVDA")).thenReturn(chain);
        when(ivDataRepository.getIVStats("NVDA")).thenReturn(Map.of("currentIV", 40.0));

        service.captureAndPersistForBatch(List.of("NVDA", "UNCACHED"), cache);

        verify(cache, never()).get("UNCACHED");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ExpectedMoveSnapshotDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(expectedMoveRepository).saveExpectedMoveSnapshots(captor.capture());
        Assert.assertEquals(captor.getValue().size(), 1);
        Assert.assertEquals(captor.getValue().get(0).getSymbol(), "NVDA");
    }

    @Test
    public void testCaptureAndPersistForBatch_SwallowsDbErrors() throws IOException {
        OptionChainCache cache = mock(OptionChainCache.class);
        OptionChainResponse chain = buildSampleChain("AAPL", 100.0);

        when(cache.isCached("AAPL")).thenReturn(true);
        when(cache.get("AAPL")).thenReturn(chain);
        doThrow(new IOException("DB timeout")).when(expectedMoveRepository).saveExpectedMoveSnapshots(anyList());

        service.captureAndPersistForBatch(List.of("AAPL"), cache);
        verify(expectedMoveRepository).saveExpectedMoveSnapshots(anyList());
    }

    @Test
    public void testBuildSnapshot_NullOrInvalidInputsReturnNull() {
        Assert.assertNull(service.buildSnapshot("", null));
        OptionChainResponse empty = new OptionChainResponse();
        empty.setSymbol("XYZ");
        empty.setUnderlyingPrice(100.0);
        Assert.assertNull(service.buildSnapshot("XYZ", empty));

        OptionChainResponse zeroSpot = buildSampleChain("ZERO", 0.0);
        Assert.assertNull(service.buildSnapshot("ZERO", zeroSpot));
    }

    @Test
    public void testClassifyExpirationType_CoversAllBranches() {
        Assert.assertEquals(
                ExpirationCycleClassifier.classifyExpirationType(400, "W", LocalDate.of(2028, 1, 21)),
                "LEAPS");
        Assert.assertEquals(
                ExpirationCycleClassifier.classifyExpirationType(30, "S", LocalDate.of(2026, 11, 20)),
                "MONTHLY");
        Assert.assertEquals(
                ExpirationCycleClassifier.classifyExpirationType(30, "W", LocalDate.of(2026, 11, 20)),
                "WEEKLY");
        // Fallback 3rd Friday check when Schwab type is absent
        Assert.assertEquals(
                ExpirationCycleClassifier.classifyExpirationType(24, null, LocalDate.of(2026, 11, 20)),
                "MONTHLY");
        Assert.assertEquals(
                ExpirationCycleClassifier.classifyExpirationType(10, null, LocalDate.of(2026, 11, 6)),
                "WEEKLY");
    }

    private OptionChainResponse buildSampleChain(String symbol, double spot) {
        OptionChainResponse chain = new OptionChainResponse();
        chain.setSymbol(symbol);
        chain.setUnderlyingPrice(spot);
        chain.setVolatility(40.0);

        Map<ExpirationDateKey, Map<String, List<OptionData>>> calls = new LinkedHashMap<>();
        Map<ExpirationDateKey, Map<String, List<OptionData>>> puts = new LinkedHashMap<>();

        // Past expiry should be skipped
        addExpiry(calls, puts, "2026-10-20", -7, "W", spot, 1.0, 35.0);
        // Upcoming weekly
        addExpiry(calls, puts, "2026-11-06", 10, "W", spot, 3.0, 42.0);
        // Upcoming monthly crossing earnings
        addExpiry(calls, puts, "2026-11-20", 24, "S", spot, 5.0, 50.0);
        // LEAPS (> 365 DTE)
        addExpiry(calls, puts, "2028-01-21", 451, "S", spot, 18.0, 44.0);

        chain.setCallExpDateMap(calls);
        chain.setPutExpDateMap(puts);
        return chain;
    }

    private void addExpiry(
            Map<ExpirationDateKey, Map<String, List<OptionData>>> calls,
            Map<ExpirationDateKey, Map<String, List<OptionData>>> puts,
            String date, int dte, String expType, double spot, double atmLegMid, double iv) {
        ExpirationDateKey key = new ExpirationDateKey(date, dte);
        Map<String, List<OptionData>> callStrikes = new LinkedHashMap<>();
        Map<String, List<OptionData>> putStrikes = new LinkedHashMap<>();

        double[] strikes = {spot - 2, spot - 1, spot, spot + 1, spot + 2};
        for (double k : strikes) {
            double intrinsicCall = Math.max(0.0, spot - k);
            double intrinsicPut = Math.max(0.0, k - spot);
            double dist = Math.abs(k - spot);
            double ext = Math.max(0.4, atmLegMid - (dist * 0.5));
            double cMid = intrinsicCall + ext;
            double pMid = intrinsicPut + ext;

            OptionData c = makeOption("CALL", k, cMid - 0.05, cMid + 0.05, iv, date, dte, expType);
            OptionData p = makeOption("PUT", k, pMid - 0.05, pMid + 0.05, iv, date, dte, expType);
            callStrikes.put(String.valueOf(k), List.of(c));
            putStrikes.put(String.valueOf(k), List.of(p));
        }

        calls.put(key, callStrikes);
        puts.put(key, putStrikes);
    }

    private OptionData makeOption(
            String putCall, double strike, double bid, double ask, double iv,
            String date, int dte, String expType) {
        OptionData opt = new OptionData();
        opt.setPutCall(putCall);
        opt.setStrikePrice(strike);
        opt.setBid(Math.max(0.10, bid));
        opt.setAsk(Math.max(0.12, ask));
        opt.setMark((opt.getBid() + opt.getAsk()) / 2.0);
        opt.setVolatility(iv);
        opt.setExpirationDate(date);
        opt.setDaysToExpiration(dte);
        opt.setExpirationType(expType);
        return opt;
    }
}
