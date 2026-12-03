const { test, expect } = require('@playwright/test');

async function mockSupabaseAuth(page, {
    authenticated = true,
    role = 'ADMIN',
    allowedPages = []
} = {}) {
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
        body: JSON.stringify({ role, allowedPages })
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
        body: JSON.stringify({
            role: authOptions.role || 'ADMIN',
            allowedPages: authOptions.allowedPages || []
        })
    }));
    await page.route('/api/config/columns', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({})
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

    test('READONLY role suppresses admin controls and restricts sidebar navigation', async ({ page }) => {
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
    });

    test('execute strategy page wires earnings preset, condition builder, Load, and in-place Execute', async ({ page }) => {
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

        await page.goto('/execute.html');
        await expect(page).toHaveURL(/\/execute\.html/);
        await expect(page.locator('#strategy-type')).toBeVisible();
        await expect(page.locator('#earnings-preset-select')).toBeAttached();

        const loadBtn = page.locator('button[data-action="load-filters-from-result"]').first();
        await expect(loadBtn).toBeVisible();
        await loadBtn.click();
        await expect(page.locator('#securities-input')).toHaveValue('AAPL');

        const execBtn = page.locator('button[data-action="reexecute-custom-strategy"]').first();
        await execBtn.click();
        await expect.poll(() => capturedCustomExecuteBody).not.toBeNull();
        expect(String(capturedCustomExecuteBody.customResultId)).toBe('101');
    });

    test('logs page handles SSE live status and log stream updates cleanly', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/filter-logs', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                strategyName: 'Put Credit Spread',
                symbol: 'NVDA',
                expiry: '2026-12-18',
                filterStage: 'DTE >= 25',
                tradesIn: 10,
                tradesOut: 4
            }])
        }));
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
    });

    test('research pages (securities and earnings calendar) render groups and month navigation', async ({ page }) => {
        await mockBaseApis(page);
        await page.route('/api/securities/filter-config', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ filters: { rsi: { enabled: true, period: 14, oversold: 30, overbought: 70 } } })
        }));
        await page.route('/api/securities/groups', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify([{
                id: '1_portfolio',
                fileName: '1_portfolio.yaml',
                displayName: 'Portfolio',
                symbolCount: 1,
                symbols: ['AAPL']
            }])
        }));
        await page.route('/api/securities/data', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
                AAPL: { symbol: 'AAPL', companyName: 'Apple Inc.', currentPrice: 225.4, rsi: 42.1 }
            })
        }));

        await page.goto('/securities.html');
        await expect(page.locator('#securities-groups-container')).toContainText('Portfolio');
        await expect(page.locator('#securities-groups-container')).toContainText('AAPL');

        await page.route('/api/earnings-calendar', route => route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ lastUpdated: '2026-12-01T10:00:00', events: {} })
        }));
        await page.goto('/earnings-calendar.html');
        await expect(page.locator('#cal-month-label')).not.toBeEmpty();
        const initialTitle = await page.locator('#cal-month-label').textContent();
        await page.locator('#cal-next').click();
        await expect(page.locator('#cal-month-label')).not.toHaveText(initialTitle);
        await page.locator('#cal-today').click();
        await expect(page.locator('#cal-month-label')).toHaveText(initialTitle);
    });

    test('screeners page renders controls and stop button cleanly', async ({ page }) => {
        await mockBaseApis(page);
        await page.goto('/screeners.html');
        await expect(page).toHaveURL(/\/screeners\.html/);
        await expect(page.locator('#screener-checkboxes')).toBeVisible();
        await expect(page.locator('#stop-btn')).toBeAttached();
    });
});
