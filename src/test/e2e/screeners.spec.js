const { test, expect } = require('@playwright/test');
const { mockBaseApis, SAMPLE_SCREENER_RESULTS } = require('./helpers/mock-api');

test.describe('Technical Screeners & Custom Execute Screener E2E', () => {
    test('screeners dashboard selects screeners, executes selected, renders standard and drop tables, and filters by ticker', async ({ page }) => {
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

        let capturedExecutePayload = null;
        await page.route('/api/execute', async route => {
            capturedExecutePayload = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Screener execution started' })
            });
        });

        await page.goto('/screeners.html');
        await expect(page).toHaveURL(/\/screeners\.html/);
        await expect(page.locator('#screener-count-badge')).toHaveText('(2)');

        await page.locator('button[data-action="select-all-screeners"][data-selected="true"]').click();
        await page.locator('#execute-btn').click();
        await expect.poll(() => capturedExecutePayload).not.toBeNull();
        expect(capturedExecutePayload.strategyIndices).toEqual([]);
        expect(capturedExecutePayload.screenerIndices).toEqual([0, 1]);

        await expect(page.locator('#screener-results-container')).toContainText('RSI Oversold');
        await expect(page.locator('#screener-results-container')).toContainText('52-Week High Drop');
        await expect(page.locator('#screener-results-container')).toContainText('AAPL');
        await expect(page.locator('#screener-results-container')).toContainText('TSLA');

        await page.locator('#screeners-filter-text').fill('TSLA');
        await page.locator('#screeners-filter-btn').click();
        await expect(page.locator('#screeners-filter-summary')).toContainText('1 match');
    });

    test('execute screener page populates defaults per screener type, validates empty tickers, and submits custom screener', async ({ page }) => {
        await mockBaseApis(page);

        let capturedScreenerPayload = null;
        await page.route('/api/execute/custom-screener', async route => {
            capturedScreenerPayload = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Custom screener started' })
            });
        });

        await page.goto('/execute-screener.html');
        await expect(page.locator('#screener-type')).toBeVisible();

        await page.locator('[data-tech-filters] .card-header').click();

        await page.locator('#screener-type').selectOption('BELOW_200_DAY_SMA');
        await expect(page.locator('#ma-conditions .condition-row')).toHaveCount(1);

        await page.locator('#screener-type').selectOption('PRICE_DROP');
        await expect(page.locator('#sc-priceDropRules-group')).toBeVisible();
        await expect(page.locator('#sc-lookbackDays-group')).toBeVisible();
        await expect(page.locator('#priceDrop-conditions .condition-row')).toHaveCount(1);

        await page.locator('#screener-type').selectOption('ATR');
        await expect(page.locator('#atr-conditions .condition-row')).toHaveCount(1);

        await page.locator('#screener-type').selectOption('VOLATILITY');
        await expect(page.locator('#hv-conditions .condition-row')).toHaveCount(1);

        await page.locator('button[data-action="execute-custom-screener"]').click();
        await expect(page.locator('.toast.toast-error')).toBeVisible();
        expect(capturedScreenerPayload).toBeNull();

        await page.locator('#screener-securities-input').fill('AAPL, MSFT');
        await page.locator('button[data-action="execute-custom-screener"]').click();
        await expect.poll(() => capturedScreenerPayload).not.toBeNull();
        expect(capturedScreenerPayload.screenerType).toBe('VOLATILITY');
        expect(capturedScreenerPayload.securities).toBe('AAPL, MSFT');
    });

    test('execute screener page Load, in-place Execute, and Delete modal lifecycle', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results/custom/screeners*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                screenerId: '201',
                screenerName: 'Saved RSI',
                resultsFound: 0,
                results: [],
                filterConfig: {
                    screenerType: 'RSI_OVERSOLD',
                    securities: 'NVDA'
                }
            }])
        }));

        let capturedScreenerPayload = null;
        await page.route('/api/execute/custom-screener', async route => {
            capturedScreenerPayload = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Custom screener started' })
            });
        });

        let deletedId = null;
        await page.route('/api/results/custom/screeners/*', async route => {
            if (route.request().method() === 'DELETE') {
                deletedId = route.request().url().split('/').pop();
                await route.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
                return;
            }
            await route.fallback();
        });

        await page.goto('/execute-screener.html');
        const loadBtn = page.locator('button[data-action="load-screener-filters-from-result"]').first();
        await expect(loadBtn).toBeVisible();
        await loadBtn.click();

        await expect(page.locator('#screener-type')).toHaveValue('RSI_OVERSOLD');
        await expect(page.locator('#screener-securities-input')).toHaveValue('NVDA');

        await page.locator('button[data-action="reexecute-custom-screener"]').first().click();
        await expect.poll(() => capturedScreenerPayload).not.toBeNull();
        expect(String(capturedScreenerPayload.customResultId)).toBe('201');

        await page.locator('button[data-action="confirm-delete-custom-screener"]').first().click();
        const confirmOverlay = page.locator('.delete-confirm-overlay');
        await expect(confirmOverlay).toBeVisible();
        await confirmOverlay.locator('#confirm-delete-btn').click();

        await expect.poll(() => deletedId).toBe('201');
        await expect(page.locator('#screener-custom-results .card')).toHaveCount(0);
    });

    test('execute screener page surfaces HTTP 400 validation error toast on fail-fast backend rejection', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/execute/custom-screener', route => route.fulfill({
            status: 400,
            contentType: 'application/json',
            body: JSON.stringify({ error: "Unsupported technical filter: 'VOLUME'" })
        }));

        await page.goto('/execute-screener.html');
        await page.locator('#screener-type').selectOption('ATR');
        await page.locator('#screener-securities-input').fill('AAPL');
        await page.locator('button[data-action="execute-custom-screener"]').click();
        await expect(page.locator('.toast.toast-error')).toContainText("Unsupported technical filter: 'VOLUME'");
    });
});
