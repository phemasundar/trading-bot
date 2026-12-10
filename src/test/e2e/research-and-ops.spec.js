const { test, expect } = require('@playwright/test');
const { mockBaseApis } = require('./helpers/mock-api');

test.describe('Research & Ops Pages E2E', () => {
    test('config page renders strategies, securities, and screeners sections with collapsible accordions', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/config', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                optionsStrategies: [{
                    alias: 'Weekly PCS',
                    strategyType: 'PUT_CREDIT_SPREAD',
                    enabled: true,
                    securitiesFile: 'portfolio.yaml',
                    filter: { targetDTE: 30, conditions: ['MAX_LOSS <= 500'] }
                }],
                technicalScreeners: [{
                    alias: 'Oversold Scan',
                    screenerType: 'RSI_OVERSOLD',
                    enabled: false,
                    securities: 'AAPL, NVDA'
                }]
            })
        }));
        await page.route('/api/securities', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                'portfolio.yaml': ['AAPL', 'MSFT']
            })
        }));

        await page.goto('/config.html');
        const container = page.locator('#config-container');
        await expect(container).toContainText('Options Strategies');
        await expect(container).toContainText('Securities');
        await expect(container).toContainText('Technical Screeners');
        await expect(container).toContainText('Weekly PCS');
        await expect(container).toContainText('portfolio.yaml');
        await expect(container).toContainText('Oversold Scan');

        const firstCard = container.locator('.config-card').first();
        await firstCard.locator('.config-card-header').click();
        await expect(firstCard.locator('.config-card-body')).toHaveClass(/open/);
    });

    test('logs page displays grouped filter logs, handles SSE live status, and clears logs', async ({ page }) => {
        await mockBaseApis(page);

        let cleared = false;
        await page.route('/api/filter-logs', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify(cleared ? [] : [{
                strategyName: 'Put Credit Spread',
                symbol: 'NVDA',
                expiry: '2026-12-18',
                filterStage: 'DTE >= 25',
                tradesIn: 10,
                tradesOut: 4
            }])
        }));
        await page.route('/api/filter-logs/clear', route => {
            cleared = true;
            return route.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
        });
        await page.route('/api/events/stream', route => route.fulfill({
            status: 200,
            contentType: 'text/event-stream',
            body: [
                'event: status\ndata: {"running":true,"currentTask":"Put Credit Spread","alerts":[]}\n\n',
                'event: status\ndata: {"running":false,"currentTask":"","alerts":[]}\n\n'
            ].join('')
        }));

        await page.goto('/logs.html');
        await expect(page.locator('#logsContainer')).toContainText('Put Credit Spread');
        await expect(page.locator('#executionBadge')).toHaveClass(/hidden/);

        await page.locator('button[data-action="clear-logs"]').click();
        await expect.poll(() => cleared).toBe(true);
        await expect(page.locator('#logsEmpty')).toBeVisible();
    });

    test('securities page renders indicator chips, expands groups, filters by search, and toggles all blocks', async ({ page }) => {
        await mockBaseApis(page);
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
                    symbols: ['AAPL', 'NVDA']
                },
                {
                    id: '2_watchlist',
                    fileName: '2_watchlist.yaml',
                    displayName: 'Watchlist',
                    symbolCount: 1,
                    symbols: ['MSFT']
                }
            ])
        }));
        await page.route('/api/securities/data', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                AAPL: { symbol: 'AAPL', companyName: 'Apple Inc.', currentPrice: 225.4, rsi: 42.1 },
                NVDA: { symbol: 'NVDA', companyName: 'NVIDIA Corp.', currentPrice: 138.5, rsi: 28.4 },
                MSFT: { symbol: 'MSFT', companyName: 'Microsoft Corp.', currentPrice: 430.0, rsi: 55.0 }
            })
        }));

        await page.goto('/securities.html');
        await expect(page.locator('#chip-rsi')).toHaveText('RSI (14): < 30 / > 70');
        await expect(page.locator('#grid-1_portfolio')).toContainText('AAPL');
        await expect(page.locator('#grid-1_portfolio')).toContainText('NVDA');

        await page.locator('#securities-global-search').fill('NVDA');
        await expect(page.locator('#clear-search-btn')).toBeVisible();
        await expect(page.locator('#grid-1_portfolio')).toContainText('NVDA');
        await expect(page.locator('#grid-1_portfolio')).not.toContainText('AAPL');

        await page.locator('#clear-search-btn').click();
        await expect(page.locator('#securities-global-search')).toHaveValue('');
        await expect(page.locator('#grid-1_portfolio')).toContainText('AAPL');

        await expect(page.locator('#toggle-all-text')).toHaveText('Expand All');
        await page.locator('#btn-toggle-all-blocks').click();
        await expect(page.locator('#toggle-all-text')).toHaveText('Collapse All');
    });

    test('securities page opens Expected Move modal from card trigger, switches filters/rows, and closes', async ({ page }) => {
        await mockBaseApis(page);
        const nowIso = new Date().toISOString();
        const futureWeekly = new Date(Date.now() + 7 * 86400000).toISOString().slice(0, 10);
        const futureMonthly = new Date(Date.now() + 28 * 86400000).toISOString().slice(0, 10);
        const futureLeaps = new Date(Date.now() + 450 * 86400000).toISOString().slice(0, 10);

        await page.route('/api/securities/filter-config', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ filters: {} })
        }));
        await page.route('/api/securities/groups*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                id: '1_portfolio',
                fileName: '1_portfolio.yaml',
                displayName: 'Portfolio',
                symbolCount: 2,
                symbols: ['NVDA', 'AAPL']
            }])
        }));
        await page.route('/api/securities/data', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                NVDA: { symbol: 'NVDA', companyName: 'NVIDIA Corporation', currentPrice: 138.45, rsi: 48.0, expectedMoveUpdatedAt: nowIso },
                AAPL: { symbol: 'AAPL', companyName: 'Apple Inc.', currentPrice: 225.4, rsi: 42.1 }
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

        await page.goto('/securities.html');
        await expect(page.locator('#grid-1_portfolio')).toContainText('EM: Not Calculated');
        const emTrigger = page.locator('button[data-action="open-expected-move"][data-symbol="NVDA"]');
        await expect(emTrigger).toBeVisible();
        await emTrigger.click();

        const modal = page.locator('#expectedMoveModal');
        await expect(modal).toBeVisible();
        await expect(modal).toContainText('NVIDIA Corporation');
        await expect(modal.locator('.em-spotlight-date')).toHaveText(futureMonthly);
        await expect(modal).toContainText('Crosses Earnings');

        await modal.locator('button[data-filter-type="LEAPS"]').click();
        await expect(modal.locator('.em-spotlight-date')).toHaveText(futureLeaps);
        await expect(modal).toContainText('-$47.25 / +$71.70');

        await modal.locator('button[data-filter-type="ALL"]').click();
        await modal.locator(`tr[data-expiry-date="${futureWeekly}"]`).click();
        await expect(modal.locator('.em-spotlight-date')).toHaveText(futureWeekly);

        await modal.locator('button[data-action="close-modal"]').click();
        await expect(modal).toBeHidden();
    });

    test('earnings calendar renders current-month events, navigates months, and shows day detail table', async ({ page }) => {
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
        await expect(page.locator('#cal-month-label')).not.toBeEmpty();
        const initialTitle = await page.locator('#cal-month-label').textContent();

        await page.locator('#cal-next').click();
        await expect(page.locator('#cal-month-label')).not.toHaveText(initialTitle);
        await page.locator('#cal-prev').click();
        await expect(page.locator('#cal-month-label')).toHaveText(initialTitle);
        await page.locator('#cal-next').click();
        await page.locator('#cal-today').click();
        await expect(page.locator('#cal-month-label')).toHaveText(initialTitle);

        const eventDay = page.locator('.cal-day', { hasText: 'AAPL' }).first();
        await expect(eventDay).toBeVisible();
        await eventDay.click();

        await expect(page.locator('#cal-detail-panel')).toBeVisible();
        await expect(page.locator('#cal-detail-body')).toContainText('AAPL');
        await expect(page.locator('#cal-detail-body')).toContainText('GOOG');
    });
});
