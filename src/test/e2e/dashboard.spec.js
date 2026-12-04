const { test, expect } = require('@playwright/test');
const { mockBaseApis, SAMPLE_STRATEGY_RESULTS } = require('./helpers/mock-api');

test.describe('Options Dashboard E2E', () => {
    test('strategy selector checkboxes, Select All, Clear All, empty validation, and Execute Selected POST payload', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/strategies', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([
                { index: 0, name: 'PCS', termType: 'Short Term' },
                { index: 1, name: 'LEAP', termType: 'Long Term' }
            ])
        }));

        let capturedExecutePayload = null;
        await page.route('/api/execute', async route => {
            capturedExecutePayload = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Execution started for 1 items' })
            });
        });

        await page.goto('/index.html');
        await expect(page.locator('#strategy-count-badge')).toHaveText('(2)');

        await page.locator('[data-section-id="strategy-section"]').click();
        await expect(page.locator('#strategy-section')).toHaveClass(/open/);

        await page.locator('#execute-btn').click();
        await expect(page.locator('.toast.toast-error')).toBeVisible();
        expect(capturedExecutePayload).toBeNull();

        await page.locator('button[data-action="select-all-strategies"][data-selected="true"]').click();
        const checkboxes = page.locator('#strategy-checkboxes input[type="checkbox"]');
        await expect(checkboxes.nth(0)).toBeChecked();
        await expect(checkboxes.nth(1)).toBeChecked();

        await page.locator('button[data-action="select-all-strategies"][data-selected="false"]').click();
        await expect(checkboxes.nth(0)).not.toBeChecked();
        await expect(checkboxes.nth(1)).not.toBeChecked();

        await checkboxes.nth(0).check();
        await page.locator('#execute-btn').click();
        await expect.poll(() => capturedExecutePayload).not.toBeNull();
        expect(capturedExecutePayload.strategyIndices).toEqual([0]);
    });

    test('term-grouped results, Expand All/Collapse All, Filter Details toggle, and column sorting', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify(SAMPLE_STRATEGY_RESULTS)
        }));

        await page.goto('/index.html');
        await expect(page.locator('#term-actions-bar')).toBeVisible();
        await expect(page.locator('#results-container')).toContainText('Short Term');
        await expect(page.locator('#results-container')).toContainText('Long Term');

        await page.locator('#toggle-all-terms-btn').click();
        await expect(page.locator('#text-toggle-all-terms')).toHaveText('Collapse All');

        const shortTermCard = page.locator('#term-group-short-term .card').first();
        await shortTermCard.locator('.card-header').click();
        await expect(shortTermCard.locator('.card-content')).toHaveClass(/open/);
        await expect(shortTermCard).toContainText('AAPL');
        await expect(shortTermCard).toContainText('NVDA');

        await shortTermCard.locator('.filter-details-toggle').click();
        await expect(shortTermCard.locator('.filter-details-body')).toHaveClass(/open/);

        const tickerHeader = shortTermCard.locator('th[data-action="sort-table"][data-sort-key="ticker"]');
        await tickerHeader.click();
        await expect(tickerHeader).toHaveAttribute('aria-sort', 'ascending');
        await expect(shortTermCard.locator('tbody tr.trade-row').first()).toContainText('AAPL');

        await tickerHeader.click();
        await expect(tickerHeader).toHaveAttribute('aria-sort', 'descending');
        await expect(shortTermCard.locator('tbody tr.trade-row').first()).toContainText('NVDA');
    });

    test('results filter bar searches by ticker, displays match summary, and clears', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify(SAMPLE_STRATEGY_RESULTS)
        }));

        await page.goto('/index.html');
        await expect(page.locator('#options-filter-bar')).toBeVisible();

        await page.locator('#options-filter-text').fill('NVDA');
        await page.locator('#options-filter-btn').click();
        await expect(page.locator('#options-filter-summary')).toContainText('1 match');
        await expect(page.locator('tr.trade-row[data-symbol="NVDA"]')).not.toHaveClass(/filter-hidden/);
        await expect(page.locator('tr.trade-row[data-symbol="AAPL"]')).toHaveClass(/filter-hidden/);

        await page.locator('#options-filter-clear').click();
        await expect(page.locator('#options-filter-text')).toHaveValue('');
        await expect(page.locator('tr.trade-row[data-symbol="AAPL"]')).not.toHaveClass(/filter-hidden/);

        await page.locator('#options-filter-text').fill('ZZZZ');
        await page.locator('#options-filter-btn').click();
        await expect(page.locator('#options-filter-summary')).toContainText('No matches found');
    });

    test('trade row expands detail and IV panel, and history button opens/closes similar trades modal', async ({ page }) => {
        await mockBaseApis(page);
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
        await page.route('/api/strategies/history/similar-trades', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                symbol: 'NVDA',
                foundDate: '2026-11-15',
                strategyType: 'PUT_CREDIT_SPREAD',
                underlyingPrice: 135.0,
                expiryDate: '2026-12-18',
                dte: 33,
                netCredit: 1.5,
                maxLoss: 350,
                returnOnRisk: 42.8
            }])
        }));

        await page.goto('/index.html');
        await page.locator('#toggle-all-terms-btn').click();

        const shortTermCard = page.locator('#term-group-short-term .card').first();
        await shortTermCard.locator('.card-header').click();

        const firstRow = shortTermCard.locator('tbody tr.trade-row').first();
        await firstRow.click();
        const detailPanel = shortTermCard.locator('.trade-detail-panel');
        await expect(detailPanel).toBeVisible();
        await expect(detailPanel.locator('.iv-data-panel')).toContainText('62.0');

        await firstRow.click();
        await expect(shortTermCard.locator('.trade-detail-panel')).toHaveCount(0);

        await firstRow.locator('[data-action="show-trade-history"]').click();
        const historyModal = page.locator('#history-modal-overlay');
        await expect(historyModal).toBeVisible();
        await expect(historyModal.locator('#history-modal-body')).toContainText('2026-11-15');

        await historyModal.locator('button[data-action="close-modal"]').click();
        await expect(historyModal).toBeHidden();
    });
});
