const {
    openExpectedMoveModal,
    setExpectedMoveFilter,
    selectExpectedMoveExpiry,
    clearExpectedMoveCache,
    getTodayMarketDate,
    computeCalendarDte,
    isSnapshotStale,
    formatCalculatedTimestamp,
    formatNextEarnings,
    formatMoveDisplay,
    formatTierFullLabel,
    computeSpectrumLayout,
    prepareActiveExpirations,
    selectDefaultExpiry,
    API
} = require('../../main/resources/static/app');

function makeFutureDate(daysAhead) {
    const d = new Date(Date.now() + daysAhead * 86400000);
    return d.toISOString().slice(0, 10);
}

describe('Expected Move Modal Component', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        clearExpectedMoveCache();
        jest.restoreAllMocks();
    });

    test('pure helpers format DTE, staleness, timestamps, earnings, moves, tiers, and spectrum geometry', () => {
        expect(getTodayMarketDate(new Date('2026-10-27T16:00:00Z'))).toBe('2026-10-27');
        expect(computeCalendarDte('2026-10-27', '2026-11-20')).toBe(24);
        expect(computeCalendarDte('', '2026-11-20')).toBe(0);

        const nowMs = Date.parse('2026-10-27T20:00:00Z');
        expect(isSnapshotStale('2026-10-27T18:00:00Z', nowMs)).toBe(false);
        expect(isSnapshotStale('2026-10-25T18:00:00Z', nowMs)).toBe(true);
        expect(isSnapshotStale('not-a-date', nowMs)).toBe(false);
        expect(isSnapshotStale(null, nowMs)).toBe(false);

        const sameDay = formatCalculatedTimestamp('2026-10-27T19:45:00Z', new Date('2026-10-27T20:00:00Z'));
        expect(sameDay).toContain('Today,');
        const olderDay = formatCalculatedTimestamp('2026-10-20T19:45:00Z', new Date('2026-10-27T20:00:00Z'));
        expect(olderDay).toContain('Oct 20');
        expect(formatCalculatedTimestamp(null)).toBe('Unknown');
        expect(formatCalculatedTimestamp('bad')).toBe('bad');

        expect(formatNextEarnings('2026-11-18', '2026-10-27')).toBe('Nov 18, 2026 (22d)');
        expect(formatNextEarnings('2026-10-01', '2026-10-27')).toBe('None scheduled');
        expect(formatNextEarnings(null, '2026-10-27')).toBe('None scheduled');

        expect(formatMoveDisplay({ valid: false })).toBe('Unavailable');
        expect(formatMoveDisplay({
            valid: true, upsideMove: 13.2, downsideMove: 13.2, upsideMovePct: 9.53, downsideMovePct: 9.53, lognormal: false
        })).toBe('±$13.20 (±9.53%)');
        expect(formatMoveDisplay({
            valid: true, upsideMove: 71.7, downsideMove: 47.25, upsideMovePct: 51.8, downsideMovePct: 34.1, lognormal: true
        })).toBe('-$47.25 / +$71.70 (-34.1% / +51.8%)');

        expect(formatTierFullLabel({ tierUsed: 'TIER_1_FIVE_STRIKE_BLEND' })).toContain('5-Strike Blend');
        expect(formatTierFullLabel({ tierUsed: 'TIER_2_ATM_STRADDLE' })).toContain('0.85x Straddle');
        expect(formatTierFullLabel({ tierUsed: 'TIER_3_IV_LINEAR' })).toContain('IV Linear');
        expect(formatTierFullLabel({ tierUsed: 'LEAPS_LOGNORMAL' })).toContain('Lognormal');
        expect(formatTierFullLabel({ tierUsed: 'CIRCUIT_BREAKER', tierLabel: 'Unavailable' })).toBe('Unavailable');

        const symLayout = computeSpectrumLayout({
            valid: true, spotPrice: 100, lowerBound: 90, upperBound: 110, lowerBound2Sigma: 80, upperBound2Sigma: 120
        });
        expect(symLayout).toEqual({ s1LeftPct: 25, s1WidthPct: 50, spotPct: 50 });

        const leapsLayout = computeSpectrumLayout({
            valid: true, spotPrice: 100, lowerBound: 70, upperBound: 142.86, lowerBound2Sigma: 49, upperBound2Sigma: 204.08
        });
        expect(leapsLayout.spotPct).toBeLessThan(40);
        expect(computeSpectrumLayout({ valid: false })).toEqual({ s1LeftPct: 25, s1WidthPct: 50, spotPct: 50 });
    });

    test('prepareActiveExpirations hides expired dates and selectDefaultExpiry targets ~30 DTE', () => {
        const { activeExpirations, hiddenExpiredCount } = prepareActiveExpirations([
            { expiryDate: '2026-10-20', valid: true },
            { expiryDate: '2026-11-06', valid: true },
            { expiryDate: '2026-11-20', valid: true },
            { expiryDate: '2028-01-21', valid: true }
        ], '2026-10-27');

        expect(hiddenExpiredCount).toBe(1);
        expect(activeExpirations).toHaveLength(3);
        expect(selectDefaultExpiry(activeExpirations)).toBe('2026-11-20');
        expect(selectDefaultExpiry([])).toBeNull();
    });

    test('openExpectedMoveModal renders Spotlight, spectrum bar, table, filters, row click, and caches snapshot', async () => {
        const expPast = makeFutureDate(-5);
        const expWeekly = makeFutureDate(7);
        const expMonthly = makeFutureDate(28);
        const expLeaps = makeFutureDate(450);
        const freshUpdatedAt = new Date().toISOString();

        const snapshot = {
            symbol: 'NVDA',
            spotPrice: 138.45,
            currentIv: 46.2,
            ivRank: 38.4,
            ivPercentile: 44.1,
            ivDays: 252,
            nextEarningsDate: makeFutureDate(20),
            updatedAt: freshUpdatedAt,
            expirations: [
                {
                    expiryDate: expPast, dte: 0, expirationType: 'WEEKLY', valid: true,
                    spotPrice: 138.45, upsideMove: 4.0, downsideMove: 4.0,
                    upperBound: 142.45, lowerBound: 134.45, upsideMovePct: 2.89, downsideMovePct: 2.89,
                    upperBound2Sigma: 146.45, lowerBound2Sigma: 130.45,
                    tierUsed: 'TIER_1_FIVE_STRIKE_BLEND', tierLabel: 'Tier 1'
                },
                {
                    expiryDate: expWeekly, dte: 7, expirationType: 'WEEKLY', valid: true,
                    spotPrice: 138.45, upsideMove: 5.55, downsideMove: 5.55,
                    upperBound: 144.0, lowerBound: 132.9, upsideMovePct: 4.01, downsideMovePct: 4.01,
                    upperBound2Sigma: 149.55, lowerBound2Sigma: 127.35,
                    tierUsed: 'TIER_1_FIVE_STRIKE_BLEND', tierLabel: 'Tier 1',
                    reason: 'Tier 1 5-strike blend (60/30/10)',
                    atmStrike: 138.0, atmStraddleMid: 6.50, atmIvPct: 41.8, crossesEarnings: false
                },
                {
                    expiryDate: expMonthly, dte: 28, expirationType: 'MONTHLY', valid: true,
                    spotPrice: 138.45, upsideMove: 13.20, downsideMove: 13.20,
                    upperBound: 151.65, lowerBound: 125.25, upsideMovePct: 9.53, downsideMovePct: 9.53,
                    upperBound2Sigma: 164.85, lowerBound2Sigma: 112.05,
                    tierUsed: 'TIER_1_FIVE_STRIKE_BLEND', tierLabel: 'Tier 1',
                    reason: 'Tier 1 5-strike blend (60/30/10)',
                    atmStrike: 138.0, atmStraddleMid: 14.10, atmIvPct: 52.4, crossesEarnings: true
                },
                {
                    expiryDate: expLeaps, dte: 450, expirationType: 'LEAPS', valid: true,
                    spotPrice: 138.45, upsideMove: 71.70, downsideMove: 47.25,
                    upperBound: 210.15, lowerBound: 91.20, upsideMovePct: 51.79, downsideMovePct: 34.13,
                    upperBound2Sigma: 319.00, lowerBound2Sigma: 60.08, lognormal: true,
                    tierUsed: 'LEAPS_LOGNORMAL', tierLabel: 'LEAPS',
                    reason: 'LEAPS geometric lognormal model',
                    atmStrike: 140.0, atmStraddleMid: null, atmIvPct: null, crossesEarnings: true
                }
            ]
        };

        API.get = jest.fn().mockResolvedValueOnce(snapshot);

        await openExpectedMoveModal('NVDA', 'NVIDIA Corporation', freshUpdatedAt);

        expect(API.get).toHaveBeenCalledWith('/api/securities/NVDA/expected-moves');
        const modal = document.getElementById('expectedMoveModal');
        expect(modal).not.toBeNull();
        expect(modal.textContent).toContain('NVIDIA Corporation');
        expect(modal.textContent).toContain('$138.45');
        expect(modal.textContent).toContain('Crosses Earnings');
        expect(modal.textContent).toContain('1 expired date hidden');
        expect(modal.textContent).toContain('All (3)');
        expect(modal.textContent).toContain('Weekly (1)');
        expect(modal.textContent).toContain('Monthly (1)');
        expect(modal.textContent).toContain('LEAPS (1)');
        // Default selection is closest to 30 DTE (expMonthly)
        expect(modal.querySelector('.em-spotlight-date').textContent).toBe(expMonthly);

        // Switching filter to LEAPS auto-selects LEAPS row and formats asymmetric move
        setExpectedMoveFilter('LEAPS');
        expect(modal.querySelector('.em-spotlight-date').textContent).toBe(expLeaps);
        expect(modal.textContent).toContain('-$47.25 / +$71.70');
        expect(modal.textContent).toContain('46.2% (1Y)');

        // Switching back to ALL and selecting weekly row updates spotlight
        setExpectedMoveFilter('ALL');
        selectExpectedMoveExpiry(expWeekly);
        expect(modal.querySelector('.em-spotlight-date').textContent).toBe(expWeekly);

        // Re-opening with identical updatedAt uses cache without calling API again
        await openExpectedMoveModal('NVDA', 'NVIDIA Corporation', freshUpdatedAt);
        expect(API.get).toHaveBeenCalledTimes(1);
    });

    test('openExpectedMoveModal displays stale badge and handles all-expired, 404/error states cleanly', async () => {
        const staleUpdatedAt = new Date(Date.now() - 48 * 60 * 60 * 1000).toISOString();
        API.get = jest.fn().mockResolvedValueOnce({
            symbol: 'OLD',
            spotPrice: 50.0,
            updatedAt: staleUpdatedAt,
            expirations: [
                { expiryDate: makeFutureDate(-10), dte: 0, expirationType: 'WEEKLY', valid: true }
            ]
        });

        await openExpectedMoveModal('OLD', 'Old Corp', staleUpdatedAt);
        const modal = document.getElementById('expectedMoveModal');
        expect(modal.textContent).toContain('Stale (>24h)');
        expect(modal.textContent).toContain('have expired');

        API.get = jest.fn().mockRejectedValueOnce(new Error('No Expected Move snapshot available for MISS'));
        await openExpectedMoveModal('MISS', 'Missing Corp');
        expect(document.getElementById('expectedMoveModal').textContent).toContain('No Expected Move snapshot available for MISS');
    });
});
