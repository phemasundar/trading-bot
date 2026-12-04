const { test, expect } = require('@playwright/test');
const { mockBaseApis } = require('./helpers/mock-api');

test.describe('Learning Center E2E', () => {
    test('option-strategies page filters by bias chips and search input', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/option-strategies.html');

        await expect(page.locator('#strategy-count-badge')).toHaveText('8 Strategies');
        await expect(page.locator('#strategies-grid .strategy-learning-card')).toHaveCount(8);

        await page.locator('.strategy-chip[data-bias="Bearish"]').click();
        await expect(page.locator('#strategy-count-badge')).toHaveText('1 Strategy');
        await expect(page.locator('#strategies-grid')).toContainText('Call Credit Spread');

        await page.locator('.strategy-chip[data-bias="ALL"]').click();
        await expect(page.locator('#strategy-count-badge')).toHaveText('8 Strategies');

        await page.locator('#strategy-search-input').fill('Iron Condor');
        await expect(page.locator('#strategy-count-badge')).toHaveText('1 Strategy');
        await expect(page.locator('#strategies-grid')).toContainText('Iron Condor');

        await page.locator('#clear-strategy-search').click();
        await expect(page.locator('#strategy-count-badge')).toHaveText('8 Strategies');
    });

    test('strategy-detail page renders markdown guide and wires Execute Strategy CTA', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/strategy-detail.html?strategy=strategies/put_credit_spread.md');

        const content = page.locator('#strategy-markdown-content');
        await expect(content.locator('h1, h2').first()).toBeVisible();
        await expect(content).toContainText('Put Credit Spread');
        await expect(page.locator('#execute-strategy-btn')).toHaveAttribute('href', '/execute.html?strategy=PUT_CREDIT_SPREAD');
    });

    test('option-greeks page filters by derivative order chips and search input', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/option-greeks.html');

        await expect(page.locator('#greek-count-badge')).toHaveText('8 Greeks');

        await page.locator('.strategy-chip[data-order="First-Order"]').click();
        await expect(page.locator('#greek-count-badge')).toHaveText('4 Greeks');

        await page.locator('.strategy-chip[data-order="ALL"]').click();
        await expect(page.locator('#greek-count-badge')).toHaveText('8 Greeks');

        await page.locator('#greek-search-input').fill('Gamma');
        await expect(page.locator('#greek-count-badge')).toHaveText('1 Greek');
        await expect(page.locator('#greeks-grid')).toContainText('Gamma');

        await page.locator('#clear-greek-search').click();
        await expect(page.locator('#greek-count-badge')).toHaveText('8 Greeks');
    });

    test('greek-detail page renders markdown guide and switcher dropdown', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/greek-detail.html?greek=delta');

        const content = page.locator('#greek-markdown-content');
        await expect(content.locator('h1, h2').first()).toBeVisible();
        await expect(content).toContainText('Delta');
        await expect(page.locator('#greek-select-switcher')).toHaveValue('delta');
    });

    test('volatility and expected-move pages render static markdown guides cleanly', async ({ page }) => {
        const consoleErrors = [];
        page.on('console', msg => {
            if (msg.type() === 'error') consoleErrors.push(msg.text());
        });

        await mockBaseApis(page);

        await page.goto('/volatility.html');
        await expect(page.locator('#volatility-markdown-content h1, #volatility-markdown-content h2').first()).toBeVisible();
        await expect(page.locator('#volatility-markdown-content')).toContainText('Volatility');

        await page.goto('/expected-move.html');
        await expect(page.locator('#expected-move-markdown-content h1, #expected-move-markdown-content h2').first()).toBeVisible();
        await expect(page.locator('#expected-move-markdown-content')).toContainText('Expected Move');

        expect(consoleErrors).toEqual([]);
    });
});
