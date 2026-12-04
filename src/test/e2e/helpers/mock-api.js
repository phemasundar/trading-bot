const SAMPLE_STRATEGY_RESULTS = [
    {
        strategyId: 'pcs-short-term',
        strategyName: 'Weekly Put Credit Spread',
        strategyType: 'PUT_CREDIT_SPREAD',
        tradesFound: 2,
        updatedAt: '2026-12-02T10:00:00',
        executionTimeMs: 1250,
        filterConfig: {
            strategyType: 'PUT_CREDIT_SPREAD',
            termType: 'Short Term',
            securities: 'AAPL, NVDA',
            targetDTE: 30,
            conditions: ['DTE >= 21', 'DTE <= 45', 'MAX_LOSS <= 500']
        },
        trades: [
            {
                symbol: 'NVDA',
                companyName: 'NVIDIA Corp.',
                strategyType: 'PUT_CREDIT_SPREAD',
                underlyingPrice: 138.5,
                expiryDate: '2026-12-18',
                dte: 16,
                netCredit: 1.45,
                maxLoss: 355,
                returnOnRisk: 40.8,
                tradeDetails: 'NVDA Put Credit Spread 130/125\nNet Credit: $1.45',
                techIndicators: 'RSI(14): 48.2 | SMA50: 132.10',
                legs: [
                    {
                        action: 'SELL',
                        optionType: 'PUT',
                        strikePrice: 130,
                        quantity: 1,
                        optionData: {
                            strikePrice: 130,
                            bid: 2.35,
                            ask: 2.45,
                            mark: 2.40,
                            delta: -0.28,
                            impliedVolatility: 46.2,
                            openInterest: 4200,
                            volume: 850
                        }
                    },
                    {
                        action: 'BUY',
                        optionType: 'PUT',
                        strikePrice: 125,
                        quantity: 1,
                        optionData: {
                            strikePrice: 125,
                            bid: 0.90,
                            ask: 1.00,
                            mark: 0.95,
                            delta: -0.15,
                            impliedVolatility: 48.0,
                            openInterest: 2100,
                            volume: 410
                        }
                    }
                ]
            },
            {
                symbol: 'AAPL',
                companyName: 'Apple Inc.',
                strategyType: 'PUT_CREDIT_SPREAD',
                underlyingPrice: 225.4,
                expiryDate: '2026-12-26',
                dte: 24,
                netCredit: 1.25,
                maxLoss: 375,
                returnOnRisk: 33.3,
                tradeDetails: 'AAPL Put Credit Spread 215/210\nNet Credit: $1.25',
                techIndicators: 'RSI(14): 52.1 | SMA50: 220.00',
                legs: [
                    {
                        action: 'SELL',
                        optionType: 'PUT',
                        strikePrice: 215,
                        quantity: 1,
                        optionData: {
                            strikePrice: 215,
                            bid: 2.00,
                            ask: 2.10,
                            mark: 2.05,
                            delta: -0.24,
                            impliedVolatility: 26.4,
                            openInterest: 3100,
                            volume: 620
                        }
                    },
                    {
                        action: 'BUY',
                        optionType: 'PUT',
                        strikePrice: 210,
                        quantity: 1,
                        optionData: {
                            strikePrice: 210,
                            bid: 0.78,
                            ask: 0.82,
                            mark: 0.80,
                            delta: -0.13,
                            impliedVolatility: 27.1,
                            openInterest: 1900,
                            volume: 280
                        }
                    }
                ]
            }
        ]
    },
    {
        strategyId: 'leap-long-term',
        strategyName: 'Long Call LEAPs',
        strategyType: 'LONG_CALL_LEAP',
        tradesFound: 1,
        updatedAt: '2026-12-02T09:30:00',
        executionTimeMs: 980,
        filterConfig: {
            strategyType: 'LONG_CALL_LEAP',
            termType: 'Long Term',
            securities: 'MSFT',
            targetDTE: 365,
            conditions: ['DTE >= 300']
        },
        trades: [
            {
                symbol: 'MSFT',
                companyName: 'Microsoft Corp.',
                strategyType: 'LONG_CALL_LEAP',
                underlyingPrice: 430.0,
                expiryDate: '2027-12-17',
                dte: 380,
                netCredit: -115.5,
                maxLoss: 11550,
                returnOnRisk: 18.4,
                costSavingsPercent: 14.2,
                tradeDetails: 'MSFT Long Call LEAP 340C\nTotal Debit: $115.50',
                legs: [
                    {
                        action: 'BUY',
                        optionType: 'CALL',
                        strikePrice: 340,
                        quantity: 1
                    }
                ]
            }
        ]
    }
];

const SAMPLE_SCREENER_RESULTS = [
    {
        screenerId: 'scr-rsi-oversold',
        screenerName: 'RSI Oversold',
        resultsFound: 1,
        updatedAt: '2026-12-02T10:15:00',
        executionTimeMs: 420,
        filterConfig: {
            screenerType: 'RSI_OVERSOLD',
            securities: 'AAPL'
        },
        results: [
            {
                symbol: 'AAPL',
                companyName: 'Apple Inc.',
                currentPrice: 225.5,
                volume: 42000000,
                rsi: 27.4,
                bollingerLower: 224.0,
                bollingerUpper: 240.0,
                signalType: 'BULLISH',
                maValues: { 200: 210.25 }
            }
        ]
    },
    {
        screenerId: 'scr-52w-drop',
        screenerName: '52-Week High Drop',
        resultsFound: 1,
        updatedAt: '2026-12-02T10:15:00',
        executionTimeMs: 390,
        filterConfig: {
            screenerType: 'HIGH_52W_DROP',
            securities: 'TSLA'
        },
        results: [
            {
                symbol: 'TSLA',
                companyName: 'Tesla Inc.',
                currentPrice: 210.0,
                referencePrice: 278.15,
                dropPercent: 24.5,
                volume: 45000000,
                dropType: '52W High'
            }
        ]
    }
];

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

    // Fallback catch-all (registered first so specific mocks registered after take precedence in LIFO order)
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
    await page.route('/api/results/screeners*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/results/custom*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/results/custom/screeners*', route => route.fulfill({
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
        body: JSON.stringify({})
    }));
    await page.route('/api/securities/groups*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/filter-logs', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/iv-rank*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({})
    }));
    await page.route('/api/quotes/today-performance*', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({})
    }));
    await page.route('/api/learning/strategies', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
    await page.route('/api/learning/greeks', route => route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([])
    }));
}

module.exports = {
    SAMPLE_STRATEGY_RESULTS,
    SAMPLE_SCREENER_RESULTS,
    mockSupabaseAuth,
    mockBaseApis
};
