const { test, expect } = require('@playwright/test');

async function mockSupabaseAuth(page, { authenticated = true, role = 'ADMIN' } = {}) {
    await page.addInitScript(({ isAuth }) => {
        const mockSession = isAuth
            ? {
                access_token: 'mock-e2e-token',
                user: {
                    email: 'e2e-test@local.dev',
                    user_metadata: { full_name: 'E2E Test User' }
                }
            }
            : null;

        const mockSupabase = {
            createClient: () => ({
                auth: {
                    getSession: async () => ({ data: { session: mockSession }, error: null }),
                    onAuthStateChange: () => ({ data: { subscription: { unsubscribe() {} } } }),
                    signInWithOAuth: async () => ({ data: {}, error: null }),
                    signOut: async () => ({ error: null })
                }
            })
        };

        // Keep mock active even after the SRI-verified CDN script assigns window.supabase
        Object.defineProperty(window, 'supabase', {
            configurable: true,
            get: () => mockSupabase,
            set: () => {}
        });
    }, { isAuth: authenticated });

    await page.route('/api/auth/role', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ role, allowedPages: [] })
    }));
}

async function mockBaseApis(page, authOptions = {}) {
    await mockSupabaseAuth(page, authOptions);

    // Fallback catch-all (registered first so specific mocks registered after take precedence)
    await page.route('/api/**', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({})
    }));

    await page.route('/api/auth/config', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ supabaseUrl: 'https://example.supabase.co', supabaseAnonKey: 'anon' })
    }));
    await page.route('/api/auth/role', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ role: authOptions.role || 'ADMIN', allowedPages: [] })
    }));
    await page.route('/api/config', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ optionsStrategies: [], technicalScreeners: [] })
    }));
    await page.route('/api/status', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ running: false, alerts: [] })
    }));
    await page.route('/api/events/stream', route => route.fulfill({
        status: 200,
        contentType: 'text/event-stream',
        body: 'event: status\ndata: {"running":false,"alerts":[]}\n\n'
    }));
    await page.route('/api/market-status', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ equityStatus: 'CLOSED', optionsStatus: 'CLOSED' })
    }));
    await page.route('/api/strategies/columns', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({})
    }));
    await page.route('/api/strategies', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/results*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/custom-executions*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/screeners/results*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/screeners', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/securities*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
}

test.describe('Trading Bot Smoke E2E', () => {
    test('login page renders without 500s on favicon or static assets', async ({ page }) => {
        const serverErrors = [];
        page.on('response', res => {
            if (res.status() >= 500) serverErrors.push(`${res.status()} ${res.url()}`);
        });

        await mockBaseApis(page, { authenticated: false });
        await page.goto('/login.html');
        await expect(page.locator('#btn-google')).toBeVisible();

        const icoRes = await page.request.get('/favicon.ico');
        expect(icoRes.status()).toBe(204);
        expect(serverErrors).toEqual([]);
    });

    test('dashboard ES modules boot theme toggle without redirecting to login', async ({ page }) => {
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
        expect(consoleErrors).toEqual([]);
    });

    test('execute strategy page wires earnings preset and condition builder', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/execute.html');
        await expect(page).toHaveURL(/\/execute\.html/);
        await expect(page.locator('#strategy-type')).toBeVisible();
        await expect(page.locator('#earnings-preset-select')).toBeAttached();
    });

    test('screeners page renders controls and stop button cleanly', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/screeners.html');
        await expect(page).toHaveURL(/\/screeners\.html/);
        await expect(page.locator('#screener-checkboxes')).toBeVisible();
        await expect(page.locator('#stop-btn')).toBeAttached();
    });
});
