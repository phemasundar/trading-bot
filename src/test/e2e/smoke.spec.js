const { test, expect } = require('@playwright/test');
const { mockBaseApis } = require('./helpers/mock-api');

test.describe('Trading Bot App Shell & Security E2E', () => {
    test('login page renders without 500s on favicon or static assets', async ({ page }) => {
        const assetErrors = [];
        page.on('response', res => {
            if (res.status() >= 500 || (res.url().includes('.css') && res.status() >= 400)) {
                assetErrors.push(`${res.status()} ${res.url()}`);
            }
        });

        await mockBaseApis(page, { authenticated: false });
        await page.goto('/login.html');
        await expect(page.locator('#btn-google')).toBeVisible();

        const icoRes = await page.request.get('/favicon.ico');
        expect(icoRes.status()).toBe(204);

        const cssRes = await page.request.get('/style.css');
        expect(cssRes.status()).toBe(200);
        expect(cssRes.headers()['cache-control']).toContain('no-cache');
        expect(cssRes.headers()['cache-control']).toContain('private');

        expect(assetErrors).toEqual([]);
    });

    test('unauthenticated user visiting dashboard is redirected to login', async ({ page }) => {
        await mockBaseApis(page, { authenticated: false });
        await page.goto('/index.html');
        await expect(page).toHaveURL(/\/login\.html/);
        await expect(page.locator('#btn-google')).toBeVisible();
    });

    test('strict CSP enforcement serves Content-Security-Policy header with zero CSP violations on login', async ({ browser, baseURL }) => {
        const context = await browser.newContext({ baseURL, bypassCSP: false });
        const page = await context.newPage();
        const cspErrors = [];
        page.on('pageerror', err => cspErrors.push(err.message));
        page.on('console', msg => {
            if (msg.type() === 'error' && msg.text().toLowerCase().includes('content security policy')) {
                cspErrors.push(msg.text());
            }
        });

        await page.route('/api/auth/config', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ supabaseUrl: 'https://example.supabase.co', supabaseAnonKey: 'anon' })
        }));

        const response = await page.goto('/login.html');
        expect(response.headers()['content-security-policy']).toContain("script-src 'self' https://cdn.jsdelivr.net");
        await expect(page.locator('#btn-google')).toBeVisible();
        expect(cspErrors).toEqual([]);
        await context.close();
    });

    test('theme toggle switches dark/light mode and persists across reload', async ({ page }) => {
        const consoleErrors = [];
        page.on('console', msg => {
            if (msg.type() === 'error') consoleErrors.push(msg.text());
        });

        await mockBaseApis(page);
        await page.goto('/index.html');
        await expect(page).toHaveURL(/\/index\.html/);
        await expect(page.locator('#strategy-section')).toBeAttached();

        await page.locator('#theme-toggle').click();
        await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');

        await page.reload();
        await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
        expect(consoleErrors).toEqual([]);
    });

    test('READONLY role suppresses admin controls, restricts sidebar, and redirects away from restricted pages', async ({ page }) => {
        await mockBaseApis(page, {
            role: 'READONLY',
            allowedPages: ['/', '/index.html', '/screeners.html']
        });

        await page.goto('/index.html');
        await expect(page.locator('.role-badge.readonly')).toBeVisible();
        await expect(page.locator('#execute-btn')).toBeHidden();
        await expect(page.locator('.sidebar a[href="/execute.html"]')).toBeHidden();
        await expect(page.locator('.sidebar a[href="/logs.html"]')).toBeHidden();
        await expect(page.locator('.sidebar a[href="/screeners.html"]')).toBeVisible();

        await page.goto('/execute.html');
        await expect(page).not.toHaveURL(/\/execute\.html/);
    });

    test('sidebar navigation navigates cleanly across core pages', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/index.html');
        await expect(page.locator('.sidebar')).toBeVisible();

        await page.locator('.sidebar a[href="/screeners.html"]').click();
        await expect(page).toHaveURL(/\/screeners\.html/);

        await page.locator('.sidebar a[href="/config.html"]').click();
        await expect(page).toHaveURL(/\/config\.html/);
    });
});
