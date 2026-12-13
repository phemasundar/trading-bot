const fs = require('fs');
const path = require('path');
const { test, expect } = require('@playwright/test');
const {
    mockBaseApis,
    SAMPLE_STRATEGY_RESULTS,
    SAMPLE_SCREENER_RESULTS
} = require('./helpers/mock-api');
const { collectMobileLayoutAudit } = require('./helpers/mobile-layout-audit');

const REPORT_PATH = path.resolve(__dirname, '../../../test-results/mobile-audit-report.json');

function recordReport(report) {
    fs.mkdirSync(path.dirname(REPORT_PATH), { recursive: true });
    let existing = { generatedAt: new Date().toISOString(), viewport: { width: 390, height: 844 }, reports: [] };
    if (fs.existsSync(REPORT_PATH)) {
        try {
            existing = JSON.parse(fs.readFileSync(REPORT_PATH, 'utf8'));
        } catch {
            // Reset corrupted report file
        }
    }
    const reports = Array.isArray(existing.reports) ? existing.reports : [];
    const idx = reports.findIndex(r => r.label === report.label);
    if (idx >= 0) {
        reports[idx] = report;
    } else {
        reports.push(report);
    }
    fs.writeFileSync(REPORT_PATH, JSON.stringify({
        generatedAt: new Date().toISOString(),
        viewport: { width: 390, height: 844 },
        totalScenarios: reports.length,
        reports
    }, null, 2));
}

async function mockRichDashboard(page) {
    await mockBaseApis(page);
    await page.route('/api/strategies', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([
            { index: 0, name: 'Weekly Put Credit Spread', termType: 'Short Term' },
            { index: 1, name: 'Long Call LEAPs', termType: 'Long Term' }
        ])
    }));
    await page.route('/api/results*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(SAMPLE_STRATEGY_RESULTS)
    }));
    await page.route('/api/iv-rank*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
            currentIV: 34.5,
            ivRank: 62.0,
            ivPercentile: 71.2,
            minIV: 20.0,
            maxIV: 50.0
        })
    }));
}

async function mockRichSecurities(page) {
    await mockBaseApis(page);
    const nowIso = new Date().toISOString();
    const futureWeekly = new Date(Date.now() + 7 * 86400000).toISOString().slice(0, 10);
    const futureMonthly = new Date(Date.now() + 28 * 86400000).toISOString().slice(0, 10);
    const futureLeaps = new Date(Date.now() + 450 * 86400000).toISOString().slice(0, 10);

    await page.route('/api/securities/filter-config', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
            filters: {
                rsi: { enabled: true, period: 14, oversold: 30, overbought: 70 },
                bollinger: { period: 20, stdDev: 2.0 },
                moving_averages: { periods: [20, 50, 200] },
                exponential_moving_averages: { periods: [9, 21] },
                volume: { sma_periods: [20] },
                volatility: { atr_period: 14, hv_period: 20 }
            }
        })
    }));
    await page.route('/api/securities/groups*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([
            {
                id: '1_portfolio',
                fileName: '1_portfolio.yaml',
                displayName: 'Portfolio',
                symbolCount: 2,
                symbols: ['NVDA', 'AAPL']
            }
        ])
    }));
    await page.route('/api/securities/data', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
            NVDA: {
                symbol: 'NVDA',
                companyName: 'NVIDIA Corporation',
                currentPrice: 138.45,
                rsi: 28.4,
                bollingerLower: 132.1,
                bollingerUpper: 148.9,
                bollingerMiddle: 140.5,
                maValues: { 20: 140.5, 50: 135.2, 200: 118.6 },
                emaValues: { 9: 139.1, 21: 140.0 },
                volume: 42500000,
                avgVolume: { 20: 38000000 },
                atr: 4.85,
                hv: 46.2,
                expectedMoveUpdatedAt: nowIso
            },
            AAPL: {
                symbol: 'AAPL',
                companyName: 'Apple Inc.',
                currentPrice: 225.4,
                rsi: 42.1,
                maValues: { 20: 223.0, 50: 219.5, 200: 205.1 }
            }
        })
    }));
    await page.route('/api/securities/NVDA/expected-moves', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
            symbol: 'NVDA',
            spotPrice: 138.45,
            currentIv: 46.2,
            ivRank: 38.4,
            ivPercentile: 44.1,
            ivDays: 252,
            nextEarningsDate: new Date(Date.now() + 20 * 86400000).toISOString().slice(0, 10),
            updatedAt: nowIso,
            expirations: [
                {
                    expiryDate: futureWeekly, dte: 7, expirationType: 'WEEKLY', valid: true,
                    spotPrice: 138.45, upsideMove: 5.55, downsideMove: 5.55,
                    upperBound: 144.0, lowerBound: 132.9, upsideMovePct: 4.01, downsideMovePct: 4.01,
                    upperBound2Sigma: 149.55, lowerBound2Sigma: 127.35,
                    tierUsed: 'TIER_1_FIVE_STRIKE_BLEND', tierLabel: 'Tier 1',
                    reason: 'Tier 1 5-strike blend (60/30/10)',
                    atmStrike: 138.0, atmStraddleMid: 6.5, atmIvPct: 41.8, crossesEarnings: false
                },
                {
                    expiryDate: futureMonthly, dte: 28, expirationType: 'MONTHLY', valid: true,
                    spotPrice: 138.45, upsideMove: 13.2, downsideMove: 13.2,
                    upperBound: 151.65, lowerBound: 125.25, upsideMovePct: 9.53, downsideMovePct: 9.53,
                    upperBound2Sigma: 164.85, lowerBound2Sigma: 112.05,
                    tierUsed: 'TIER_1_FIVE_STRIKE_BLEND', tierLabel: 'Tier 1',
                    reason: 'Tier 1 5-strike blend (60/30/10)',
                    atmStrike: 138.0, atmStraddleMid: 14.1, atmIvPct: 52.4, crossesEarnings: true
                },
                {
                    expiryDate: futureLeaps, dte: 450, expirationType: 'LEAPS', valid: true,
                    spotPrice: 138.45, upsideMove: 71.7, downsideMove: 47.25,
                    upperBound: 210.15, lowerBound: 91.2, upsideMovePct: 51.79, downsideMovePct: 34.13,
                    upperBound2Sigma: 319.0, lowerBound2Sigma: 60.08, lognormal: true,
                    tierUsed: 'LEAPS_LOGNORMAL', tierLabel: 'LEAPS',
                    reason: 'LEAPS geometric lognormal model',
                    atmStrike: 140.0, atmStraddleMid: null, atmIvPct: null, crossesEarnings: true
                }
            ]
        })
    }));
}

function assertCleanMobileLayout(report, { expectZeroHScroll = false } = {}) {
    expect(report.layoutOverflowPx, `${report.label} has ${report.layoutOverflowPx}px horizontal layout overflow`).toBe(0);
    expect(report.overflowingElements, `${report.label} has elements extending past 390px viewport`).toEqual([]);
    expect(report.offscreenInteractive, `${report.label} has offscreen interactive controls`).toEqual([]);
    expect(report.dialogIssues, `${report.label} has overflowing modal dialogs`).toEqual([]);
    if (expectZeroHScroll) {
        expect(report.horizontalScrollContainerCount, `${report.label} still has horizontal scroll containers`).toBe(0);
    }
}

test.describe('Mobile Viewport Layout Audit (390x844)', () => {

    test('login.html', async ({ page }) => {
        await mockBaseApis(page, { authenticated: false });
        await page.goto('/login.html');
        await expect(page.locator('#btn-google')).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'login.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('index.html (populated dashboard + expanded trade detail)', async ({ page }) => {
        await mockRichDashboard(page);
        await page.goto('/index.html');
        await expect(page.locator('#term-actions-bar')).toBeVisible();

        await page.locator('#toggle-all-terms-btn').click();
        const shortTermCard = page.locator('#term-group-short-term .card').first();
        await shortTermCard.locator('.card-header').click();
        await expect(shortTermCard.locator('.card-content')).toHaveClass(/open/);
        await shortTermCard.locator('tbody tr.trade-row').first().click();
        await expect(shortTermCard.locator('.trade-detail-panel')).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'index.html (expanded)');
        recordReport(report);
        assertCleanMobileLayout(report, { expectZeroHScroll: true });

        // Verify mobile bottom nav ('Options' active) and Option A mobile ledger sorting
        const bottomNav = page.locator('nav.mobile-bottom-nav');
        await expect(bottomNav).toBeVisible();
        await expect(bottomNav.locator('a.mobile-nav-item.active')).toContainText('Options');
        await expect(bottomNav.locator('a.mobile-nav-item.active')).toHaveAttribute('aria-current', 'page');

        const tickerSortPill = shortTermCard.locator('th.sort-header[data-sort-key="ticker"]');
        await expect(tickerSortPill).toBeVisible();
        await tickerSortPill.click();
        await expect(tickerSortPill).toHaveAttribute('aria-sort', 'ascending');
        await expect(shortTermCard.locator('tbody tr.trade-row').first()).toContainText('AAPL');

        // Verify 'More' opens the mobile bottom-sheet drawer
        await bottomNav.locator('button.mobile-nav-more').click();
        await expect(page.locator('.sidebar')).toHaveClass(/open/);
    });

    test('screeners.html (populated screener tables)', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/screeners', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([
                { index: 0, name: 'RSI Oversold' },
                { index: 1, name: '52-Week High Drop' }
            ])
        }));
        await page.route('/api/results/screeners*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify(SAMPLE_SCREENER_RESULTS)
        }));

        await page.goto('/screeners.html');
        await expect(page.locator('#screener-results-container')).toContainText('RSI Oversold');
        const firstScreenerCard = page.locator('#screener-results-container .card').first();
        if (await firstScreenerCard.locator('.card-header').count()) {
            await firstScreenerCard.locator('.card-header').click();
        }

        const report = await collectMobileLayoutAudit(page, 'screeners.html (expanded)');
        recordReport(report);
        assertCleanMobileLayout(report, { expectZeroHScroll: true });
    });

    test('execute.html (custom strategy form + saved card)', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results/custom*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                strategyId: '101',
                strategyName: 'Saved PCS',
                tradesFound: 2,
                trades: SAMPLE_STRATEGY_RESULTS[0].trades,
                filterConfig: {
                    strategyType: 'PUT_CREDIT_SPREAD',
                    securities: 'AAPL, NVDA',
                    targetDTE: 30,
                    conditions: ['MAX_LOSS <= 500']
                }
            }])
        }));

        await page.goto('/execute.html');
        await expect(page.locator('#strategy-type')).toBeVisible();
        await page.locator('#strategy-type').selectOption('PUT_CREDIT_SPREAD');
        await expect(page.locator('#specific-filters')).toContainText('Short Leg');
        await page.locator('[data-tech-filters] .card-header').click();
        const savedCardHeader = page.locator('#custom-results .card .card-header').first();
        if (await savedCardHeader.count()) {
            await savedCardHeader.click();
        }

        const report = await collectMobileLayoutAudit(page, 'execute.html (expanded)');
        recordReport(report);
        assertCleanMobileLayout(report, { expectZeroHScroll: true });
    });

    test('execute-screener.html (custom screener form + tech filters + saved card)', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results/custom/screeners*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                screenerId: '201',
                screenerName: 'Saved RSI',
                resultsFound: 1,
                results: SAMPLE_SCREENER_RESULTS[0].results,
                filterConfig: { screenerType: 'RSI_OVERSOLD', securities: 'NVDA' }
            }])
        }));

        await page.goto('/execute-screener.html');
        await expect(page.locator('#screener-type')).toBeVisible();
        await page.locator('[data-tech-filters] .card-header').click();
        await page.locator('#screener-type').selectOption('PRICE_DROP');
        await expect(page.locator('#priceDrop-conditions .condition-row')).toHaveCount(1);

        const report = await collectMobileLayoutAudit(page, 'execute-screener.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('securities.html (cards + open Expected Move modal)', async ({ page }) => {
        await mockRichSecurities(page);
        await page.goto('/securities.html');
        await expect(page.locator('#grid-1_portfolio')).toContainText('NVDA');

        const pageReport = await collectMobileLayoutAudit(page, 'securities.html (cards)');
        recordReport(pageReport);

        await page.locator('button[data-action="open-expected-move"][data-symbol="NVDA"]').click();
        await expect(page.locator('#expectedMoveModal')).toBeVisible();

        const modalReport = await collectMobileLayoutAudit(page, 'securities.html (Expected Move modal)');
        recordReport(modalReport);

        assertCleanMobileLayout(pageReport, { expectZeroHScroll: true });
        assertCleanMobileLayout(modalReport, { expectZeroHScroll: true });
    });

    test('earnings-calendar.html (calendar grid + open day detail panel)', async ({ page }) => {
        await mockBaseApis(page);
        const now = new Date();
        const year = now.getFullYear();
        const month = String(now.getMonth() + 1).padStart(2, '0');
        const midMonthDate = `${year}-${month}-15`;

        await page.route('/api/earnings-calendar', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                lastUpdated: '2026-12-01T10:00:00',
                events: {
                    [midMonthDate]: [
                        { symbol: 'AAPL', hour: 'amc', quarter: 4, year: 2026, epsEstimate: 2.15, revenueEstimate: 94000000000 },
                        { symbol: 'GOOGL', hour: 'bmo', quarter: 4, year: 2026, epsEstimate: 1.98, revenueEstimate: 86000000000 }
                    ]
                }
            })
        }));

        await page.goto('/earnings-calendar.html');
        const eventDay = page.locator('.cal-day', { hasText: 'AAPL' }).first();
        await expect(eventDay).toBeVisible();
        await eventDay.click();
        await expect(page.locator('#cal-detail-panel')).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'earnings-calendar.html');
        recordReport(report);
        assertCleanMobileLayout(report, { expectZeroHScroll: true });
    });

    test('logs.html (populated log tree)', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/filter-logs', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                strategyName: 'Weekly Put Credit Spread',
                symbol: 'NVDA',
                expiry: '2026-12-18',
                filterStage: 'DTE >= 25 AND RETURN_ON_RISK >= 15%',
                tradesIn: 10,
                tradesOut: 4
            }])
        }));

        await page.goto('/logs.html');
        await expect(page.locator('#logsContainer')).toContainText('Weekly Put Credit Spread');
        const strategyNode = page.locator('#logsContainer .log-strategy-header, #logsContainer .tree-header').first();
        if (await strategyNode.count()) {
            await strategyNode.click();
        }

        const report = await collectMobileLayoutAudit(page, 'logs.html (expanded)');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('config.html (expanded strategy & screener config)', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/config', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                optionsStrategies: [{
                    alias: 'Weekly Put Credit Spread',
                    strategyType: 'PUT_CREDIT_SPREAD',
                    enabled: true,
                    securitiesFile: 'portfolio.yaml',
                    filter: { targetDTE: 30, conditions: ['MAX_LOSS <= 500', 'RETURN_ON_RISK >= 15%'] }
                }],
                technicalScreeners: [{
                    alias: 'Oversold Scan',
                    screenerType: 'RSI_OVERSOLD',
                    enabled: true,
                    securities: 'AAPL, NVDA, MSFT'
                }]
            })
        }));
        await page.route('/api/securities', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ 'portfolio.yaml': ['AAPL', 'MSFT', 'NVDA'] })
        }));

        await page.goto('/config.html');
        const firstCard = page.locator('#config-container .config-card').first();
        await expect(firstCard).toBeVisible();
        await firstCard.locator('.config-card-header').click();
        await expect(firstCard.locator('.config-card-body')).toHaveClass(/open/);

        const report = await collectMobileLayoutAudit(page, 'config.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('option-strategies.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/option-strategies.html');
        await expect(page.locator('#strategies-grid .strategy-learning-card')).toHaveCount(8);

        const report = await collectMobileLayoutAudit(page, 'option-strategies.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('strategy-detail.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/strategy-detail.html?strategy=strategies/put_credit_spread.md');
        await expect(page.locator('#strategy-markdown-content h1, #strategy-markdown-content h2').first()).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'strategy-detail.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('option-greeks.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/option-greeks.html');
        await expect(page.locator('#greek-count-badge')).toHaveText('8 Greeks');

        const report = await collectMobileLayoutAudit(page, 'option-greeks.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('greek-detail.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/greek-detail.html?greek=delta');
        await expect(page.locator('#greek-markdown-content h1, #greek-markdown-content h2').first()).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'greek-detail.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('volatility.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/volatility.html');
        await expect(page.locator('#volatility-markdown-content h1, #volatility-markdown-content h2').first()).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'volatility.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });

    test('expected-move.html', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/expected-move.html');
        await expect(page.locator('#expected-move-markdown-content h1, #expected-move-markdown-content h2').first()).toBeVisible();

        const report = await collectMobileLayoutAudit(page, 'expected-move.html');
        recordReport(report);
        assertCleanMobileLayout(report);
    });
});
