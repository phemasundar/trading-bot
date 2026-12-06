const { test, expect } = require('@playwright/test');
const { mockBaseApis } = require('./helpers/mock-api');

test.describe('Custom Execute Strategy E2E', () => {
    test('strategy type selection updates form, validates empty securities, and submits new custom execution', async ({ page }) => {
        await mockBaseApis(page);

        let capturedCustomExecuteBody = null;
        await page.route('/api/execute/custom', async route => {
            capturedCustomExecuteBody = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Started custom PCS' })
            });
        });

        await page.goto('/execute.html');
        await expect(page.locator('#strategy-type')).toBeVisible();
        await expect(page.locator('#earnings-preset-select')).toBeAttached();
        await expect(page.locator('#custom-results')).not.toContainText('Loading...');

        await page.locator('#strategy-type').selectOption('PUT_CREDIT_SPREAD');
        await expect(page.locator('#specific-filters')).toContainText('Short Leg');

        await page.locator('button[data-action="execute-custom"]').click();
        await expect(page.locator('.toast.toast-error')).toBeVisible();
        expect(capturedCustomExecuteBody).toBeNull();

        await page.locator('#securities-input').fill('AAPL, MSFT');
        await page.locator('button[data-action="execute-custom"]').click();

        await expect.poll(() => capturedCustomExecuteBody).not.toBeNull();
        expect(capturedCustomExecuteBody.strategyType).toBe('PUT_CREDIT_SPREAD');
        expect(capturedCustomExecuteBody.securities).toBe('AAPL, MSFT');
    });

    test('saved custom strategy card supports Load, in-place Execute, and Delete confirmation modal', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/results/custom*', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                strategyId: '101',
                strategyName: 'Saved PCS',
                tradesFound: 0,
                trades: [],
                filterConfig: {
                    strategyType: 'PUT_CREDIT_SPREAD',
                    securities: 'AAPL',
                    targetDTE: 30,
                    conditions: ['MAX_LOSS <= 500']
                }
            }])
        }));

        let capturedCustomExecuteBody = null;
        await page.route('/api/execute/custom', async route => {
            capturedCustomExecuteBody = route.request().postDataJSON();
            await route.fulfill({
                status: 200,
                contentType: 'application/json',
                body: JSON.stringify({ status: 'started', message: 'Started custom PCS' })
            });
        });

        let deletedId = null;
        await page.route('/api/results/custom/*', async route => {
            if (route.request().method() === 'DELETE') {
                deletedId = route.request().url().split('/').pop();
                await route.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
                return;
            }
            await route.fallback();
        });

        await page.goto('/execute.html');
        await expect(page).toHaveURL(/\/execute\.html/);

        const loadBtn = page.locator('button[data-action="load-filters-from-result"]').first();
        await expect(loadBtn).toBeVisible();
        await loadBtn.click();
        await expect(page.locator('#strategy-type')).toHaveValue('PUT_CREDIT_SPREAD');
        await expect(page.locator('#securities-input')).toHaveValue('AAPL');

        await page.locator('button[data-action="reexecute-custom-strategy"]').first().click();
        await expect.poll(() => capturedCustomExecuteBody).not.toBeNull();
        expect(String(capturedCustomExecuteBody.customResultId)).toBe('101');

        await page.locator('button[data-action="confirm-delete-custom-result"]').first().click();
        const confirmOverlay = page.locator('.delete-confirm-overlay');
        await expect(confirmOverlay).toBeVisible();
        await confirmOverlay.locator('#confirm-delete-btn').click();

        await expect.poll(() => deletedId).toBe('101');
        await expect(page.locator('#custom-results .card')).toHaveCount(0);
    });
});
