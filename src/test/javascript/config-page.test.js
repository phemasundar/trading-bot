const {
    initConfigPage,
    renderConfig,
    renderInternalFilterGrid,
    escapeAttr,
    API
} = require('../../main/resources/static/app');

describe('Config Page Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
    });

    test('initConfigPage populates container with strategy and securities configs', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });
        window.supabase = {
            createClient: () => ({
                auth: {
                    getSession: () => Promise.resolve({ data: { session: { access_token: 'tok' } } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const mockConfig = {
            optionsStrategies: [
                {
                    strategyType: 'PUT_CREDIT_SPREAD',
                    alias: 'Short PCS',
                    enabled: true,
                    descriptionFile: 'pcs.md',
                    filter: { minDTE: 30, maxDTE: 45 },
                    technicalFilters: {},
                    securitiesFile: 'tech.txt'
                }
            ],
            technicalScreeners: [
                {
                    screenerType: 'RSI_BB_BULLISH_CROSSOVER',
                    alias: 'RSI Bull',
                    enabled: false
                }
            ]
        };

        const mockSecurities = {
            'tech.txt': ['AAPL', 'MSFT']
        };

        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/config') return Promise.resolve(mockConfig);
            if (url === '/api/securities') return Promise.resolve(mockSecurities);
            if (url === '/api/market-status') return Promise.resolve({ equityStatus: 'OPEN' });
            return Promise.resolve({});
        });

        document.body.innerHTML = '<div id="config-container"></div>';

        await initConfigPage();
        const container = document.getElementById('config-container');
        expect(container.innerHTML).toContain('Short PCS');
        expect(container.innerHTML).toContain('tech.txt');
        expect(container.innerHTML).toContain('AAPL, MSFT');
    });

    test('renderInternalFilterGrid handles primitives, nested objects, and arrays', () => {
        const filter = {
            minDTE: 30,
            shortLeg: { minDelta: 0.15 },
            relaxationPriority: ['maxCAGRForBreakEven', 'maxOptionPricePercent']
        };

        const html = renderInternalFilterGrid(filter);
        expect(html).toContain('Min D T E');
        expect(html).toContain('Short Leg');
        expect(html).toContain('Relaxation Priority');
    });
});

describe('Config Viewer Functions', () => {
    test('renderInternalFilterGrid should generate HTML grid for scalar and nested filter properties', () => {
        const filter = {
            targetDTE: 45,
            ignoreEarnings: true,
            legs: {
                minDelta: 0.15
            }
        };

        const html = renderInternalFilterGrid(filter);

        expect(html).toContain('Target D T E');
        expect(html).toContain('45');
        expect(html).toContain('Yes');
        expect(html).toContain('Legs');
        expect(html).toContain('Min Delta');
    });

    test('renderConfig should render strategy cards and securities cards into container', () => {
        const container = document.createElement('div');
        const config = {
            optionsStrategies: [
                { alias: 'My Bullish Strategy', strategyType: 'PUT_CREDIT_SPREAD', enabled: true }
            ],
            technicalScreeners: [
                { alias: 'RSI Watchlist', screenerType: 'RSI', enabled: false }
            ]
        };
        const securitiesMaps = {
            'watch.txt': ['AAPL', 'GOOGL']
        };

        renderConfig(config, container, securitiesMaps);

        expect(container.innerHTML).toContain('Options Strategies');
        expect(container.innerHTML).toContain('My Bullish Strategy');
        expect(container.innerHTML).toContain('Securities');
        expect(container.innerHTML).toContain('watch.txt');
        expect(container.innerHTML).toContain('Technical Screeners');
        expect(container.innerHTML).toContain('RSI Watchlist');
    });
});

describe('Config Renderer', () => {
    test('renderConfig should append section headings and config cards', () => {
        const container = document.createElement('div');
        const config = {
            optionsStrategies: [
                {
                    alias: 'Bull Spread',
                    strategyType: 'BULL_PUT_SPREAD',
                    enabled: true,
                    securities: 'AAPL, MSFT'
                }
            ]
        };
        const securitiesMaps = {
            'default.txt': ['AAPL', 'MSFT']
        };

        renderConfig(config, container, securitiesMaps);

        expect(container.innerHTML).toContain('Options Strategies');
        expect(container.innerHTML).toContain('Bull Spread');
        expect(container.innerHTML).toContain('Securities');
        expect(container.innerHTML).toContain('default.txt');
    });
});

describe('Internal Filter Grid Extra', () => {
    test('renderInternalFilterGrid should render config items and nested objects', () => {
        const filter = {
            maxLoss: 500,
            allowEarnings: true,
            shortLeg: { minDelta: 0.2 },
            sortPriority: ['ror', 'delta']
        };

        const html = renderInternalFilterGrid(filter);

        expect(html).toContain('Max Loss');
        expect(html).toContain('Short Leg');
        expect(html).toContain('Min Delta');
        expect(html).toContain('Sort Priority');
    });

});

describe('Config Viewer Page Initialization', () => {
    test('initConfigPage should fetch config and render options/screener configurations', async () => {
        document.body.innerHTML = `
            <div id="config-container"></div>
            <div id="market-status-bar"></div>
        `;

        global.fetch = jest.fn().mockResolvedValue({
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({
                        data: { session: { access_token: 'fake-token', user: { email: 'test@test.com' } } }
                    }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const mockConfig = {
            optionsStrategies: [
                { strategyType: 'BULL_PUT_SPREAD', name: 'Bull Put Strategy', enabled: true }
            ],
            technicalScreeners: [
                { screenerType: 'RSI_OVERSOLD', alias: 'RSI Screener', enabled: true }
            ]
        };

        jest.spyOn(API, 'get').mockImplementation(url => {
            if (url === '/api/config/descriptions') return Promise.resolve({});
            if (url === '/api/config') return Promise.resolve(mockConfig);
            if (url === '/api/securities') return Promise.resolve({});
            if (url === '/api/market/status') return Promise.resolve({ state: 'open' });
            return Promise.resolve({});
        });

        await initConfigPage();

        const container = document.getElementById('config-container');
        expect(container.innerHTML).toContain('BULL_PUT_SPREAD');
        expect(container.innerHTML).toContain('RSI Screener');
    });
});
