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
