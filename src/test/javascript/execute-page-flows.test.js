const {
    formatMarketCap,
    formatLargeNumber,
    formatDuration,
    timeAgo,
    formatCompanyName,
    toggleSidebar,
    escapeAttr,
    showToast,
    renderGreeksPills,
    formatLegs,
    formatBreakeven,
    formatExpiryDate,
    escapeHtmlContent,
    decodeAttr,
    formatRevenue,
    formatHourBadge,
    rsiValue,
    buildTradeTable,
    buildResultCard,
    renderTermGroups,
    toggleCard,
    handleTableSort,
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable,
    renderFilterGrid,
    renderTechFiltersGrid,
    renderFundamentalFiltersGrid,
    showErrorPanel,
    dismissErrorPanel,
    dismissSingleAlert,
    startTimer,
    stopTimer,
    API,
    injectUserInfo,
    loadOptionsStrategies,
    loadOptionsResults,
    setDashboardBusy,
    showInfo,
    checkExecutionStatus,
    executeSelected,
    cancelExecution,
    toggleSection,
    selectAll,
    selectAllScreeners,
    loadScreenerStrategies,
    loadScreenerResults,
    initExecutePage,
    initConfigPage,
    initDashboard,
    showDashboardFilterBar,
    hideDashboardFilterBar,
    resetDashboardFilter,
    onFilterColumnChange,
    getDashboardItemValue,
    matchesDashboardFilter,
    applyDashboardFilter,
    clearDashboardFilter,
    checkScreenerExecutionStatus,
    executeScreenersSelected,
    STRATEGY_TYPES,
    checkCustomExecutionStatus,
    renderStrategyTemplates,
    loadTemplateParams,
    loadFiltersFromResult,
    fillTechFiltersForm,
    renderSpecificFilters,
    executeCustom,
    loadCustomResults,
    renderConfig,
    renderInternalFilterGrid,
    fetchAndRenderMarketStatus,
    loadLogs,
    clearLogs,
    renderLogGroups,
    renderLogSymbolGroups,
    renderLogSymbolContent,
    renderLogFilterRow,
    toggleLogGroup,
    SCREENER_TYPE_META,
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult,
    executeCustomScreener,
    getTechnicalFiltersFromDOM,
    loadCustomScreenerResults,
    initEarningsCalendar,
    renderCalendar,
    calNavigate,
    calGoToday,
    onDayClick,
    formatDateKey,
    createDayCell,
    confirmDeleteCustomResult,
    deleteCustomResult,
    deleteCustomScreenerResult,
    renderOptionDataTable,
    initTradeRowClicks,
    showFilterHelp,
    showTechFilterHelp,
    showScreenerTypeHelp,
    loadFilterDescriptions,
    initAuth,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    checkCustomScreenerExecutionStatus,
    appState,
    CardStore,
    logout
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();


const domActions = require('../../main/resources/static/js/core/dom-actions');
const executionStream = require('../../main/resources/static/js/core/execution-stream');


describe('Execute Strategy Configuration', () => {
    beforeEach(() => {
            });
    test('STRATEGY_TYPES should generate valid filter schemas', () => {
        expect(STRATEGY_TYPES.length).toBeGreaterThan(0);
        expect(STRATEGY_TYPES[0].value).toBeDefined();
    });

    test('checkCustomExecutionStatus should handle running status', async () => {
        document.body.innerHTML = '<div id="custom-progress"></div>';

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            running: true,
            currentTask: 'Custom Strategy',
            startTimeMs: Date.now() - 1000
        });

        await checkCustomExecutionStatus();

        expect(document.getElementById('custom-progress').className).toContain('active');
    });

    test('renderStrategyTemplates should render config cards into container', async () => {
        document.body.innerHTML = '<div id="strategy-templates"></div>';

        appState.appConfig = {
            optionsStrategies: [
                { name: 'My Iron Condor', strategyType: 'IRON_CONDOR', enabled: true }
            ]
        };

        await renderStrategyTemplates('IRON_CONDOR');

        const container = document.getElementById('strategy-templates');
        expect(container.innerHTML).toContain('Configured Templates');
        expect(container.innerHTML).toContain('My Iron Condor');
        expect(container.innerHTML).toContain('pill-enabled');
    });

    test('loadTemplateParams should fill inputs from strategy JSON', () => {
        document.body.innerHTML = `
            <input id="alias-input">
            <input id="securities-input">
            <input id="securities-file-input">
            <input data-filter="minDTE">
        `;

        const strategy = {
            alias: 'Test Strategy',
            securities: 'AAPL, MSFT',
            filter: { minDTE: 30 }
        };

        loadTemplateParams(escapeAttr(JSON.stringify(strategy)));

        expect(document.getElementById('alias-input').value).toContain('Test Strategy (Custom)');
        expect(document.getElementById('securities-input').value).toBe('AAPL, MSFT');
        expect(document.querySelector('[data-filter="minDTE"]').value).toBe('30');
    });

    test('loadFiltersFromResult should fill inputs from result dataset button', () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="IRON_CONDOR">Iron Condor</option></select>
            <input id="alias-input">
            <input id="securities-input">
            <input data-filter="targetDTE">
        `;

        const filterConfig = {
            strategyType: 'IRON_CONDOR',
            targetDTE: 45,
            securities: ['SPY']
        };

        CardStore.setFilterConfig('ic-card', filterConfig);
        CardStore.setCardName('ic-card', 'Iron Condor Strategy');
        const btn = document.createElement('button');
        btn.dataset.cardId = 'ic-card';

        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toBe('Iron Condor Strategy');
        expect(document.getElementById('securities-input').value).toBe('SPY');
        expect(document.querySelector('[data-filter="targetDTE"]').value).toBe('45');
    });

    test('fillTechFiltersForm should set technical filter inputs in DOM', () => {
        document.body.innerHTML = `
            <input data-tech-filter="RSI" data-tech-field="condition">
            <input data-tech-filter="RSI" data-tech-field="period">
        `;

        const techFilters = {
            RSI: {
                condition: 'LESS_THAN',
                config: { period: 14 }
            }
        };

        fillTechFiltersForm(techFilters);

        expect(document.querySelector('[data-tech-filter="RSI"][data-tech-field="condition"]').value).toBe('LESS_THAN');
        expect(document.querySelector('[data-tech-filter="RSI"][data-tech-field="period"]').value).toBe('14');
    });

    test('renderSpecificFilters should populate specific filters for selected strategy type', () => {
        document.body.innerHTML = '<div id="specific-filters"></div>';

        renderSpecificFilters('IRON_CONDOR');

        const container = document.getElementById('specific-filters');
        expect(container.innerHTML).toContain('Iron Condor Specific Leg Filters');
        expect(container.innerHTML).toContain('putShortLeg-conditions');
        expect(container.innerHTML).toContain('Put Short Leg Conditions');
    });

    test('executeCustom should post custom strategy execution body', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="IRON_CONDOR" selected>Iron Condor</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="My Custom Execution">
            <input data-filter="targetDTE" value="45" type="number">
            <div id="custom-progress"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Custom execution started' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'IRON_CONDOR',
            securities: 'AAPL',
            alias: 'My Custom Execution',
            filter: expect.objectContaining({ targetDTE: 45 })
        }));
    });

    test('loadCustomResults should fetch and render custom execution cards', async () => {
        document.body.innerHTML = '<div id="custom-results"></div>';

        const mockCustomResults = [
            { strategyName: 'Custom Iron Condor', trades: [] }
        ];

        jest.spyOn(API, 'get').mockResolvedValueOnce(mockCustomResults);

        await loadCustomResults();

        const container = document.getElementById('custom-results');
        expect(container.querySelector('.card')).not.toBeNull();
    });
});

describe('Custom Execution and Strategy Templates', () => {
    test('checkCustomExecutionStatus should activate progress container when running', async () => {
        document.body.innerHTML = '<div id="custom-progress"></div>';

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            running: true,
            currentTask: 'Strategy 1',
            startTimeMs: Date.now()
        });

        await checkCustomExecutionStatus();

        const progress = document.getElementById('custom-progress');
        expect(progress.className).toContain('active');
    });

    test('renderStrategyTemplates should render template chips when strategies match', async () => {
        document.body.innerHTML = '<div id="strategy-templates"></div>';

        appState.appConfig = {
            optionsStrategies: [
                { strategyType: 'BULL_PUT_SPREAD', name: 'Conservative Bull Put' }
            ]
        };

        await renderStrategyTemplates('BULL_PUT_SPREAD');

        const container = document.getElementById('strategy-templates');
        expect(container.innerHTML).toContain('Conservative Bull Put');
    });
});

describe('Template and Result Filter Loading', () => {
    test('loadTemplateParams should populate form inputs from JSON strategy', () => {
        document.body.innerHTML = `
            <input id="alias-input" />
            <input id="securities-input" />
            <input id="securities-file-input" />
            <input data-filter="minDelta" />
        `;

        const strategy = {
            alias: 'My Spread',
            securities: 'AAPL, MSFT',
            filter: { minDelta: 0.20 }
        };

        const jsonStr = escapeAttr(JSON.stringify(strategy));
        loadTemplateParams(jsonStr);

        expect(document.getElementById('alias-input').value).toContain('My Spread');
        expect(document.getElementById('securities-input').value).toBe('AAPL, MSFT');
        expect(document.querySelector('[data-filter="minDelta"]').value).toBe('0.2');
    });

    test('loadFiltersFromResult should populate form inputs from CardStore via button data-card-id', () => {
        CardStore.setFilterConfig('test-card-bps', { strategyType: 'BULL_PUT_SPREAD', minDelta: 0.15 });
        CardStore.setCardName('test-card-bps', 'Bull Put Spread Test');
        document.body.innerHTML = `
            <select id="strategy-type">
                <option value="BULL_PUT_SPREAD">Bull Put Spread</option>
            </select>
            <div id="specific-filters"></div>
            <div id="strategy-templates"></div>
            <input id="alias-input" />
            <input data-filter="minDelta" />
            <button id="test-btn" data-card-id="test-card-bps"></button>
        `;

        const btn = document.getElementById('test-btn');
        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toBe('Bull Put Spread Test');
    });
});

describe('Custom Execution Submission', () => {
    test('executeCustom should submit form data to /api/execute/custom', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="BULL_PUT_SPREAD" selected>Bull Put</option></select>
            <input id="securities-input" value="AAPL, MSFT" />
            <input id="securities-file-input" value="" />
            <input id="alias-input" value="My Test Run" />
            <div id="custom-progress"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Submitted successfully' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'BULL_PUT_SPREAD',
            securities: 'AAPL, MSFT',
            alias: 'My Test Run'
        }));
    });
});

describe('Execute Strategy Page Initialization', () => {
    test('initExecutePage should populate strategy dropdown and attach listeners', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"></select>
            <div id="custom-results"></div>
            <div id="custom-progress"></div>
            <div id="market-status-bar"></div>
            <div id="strategy-templates"></div>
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

        jest.spyOn(API, 'get').mockImplementation(url => {
            if (url === '/api/auth/status') return Promise.resolve({ authenticated: true });
            if (url === '/api/config/descriptions') return Promise.resolve({});
            if (url === '/api/results/custom') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: false });
            if (url === '/api/market/status') return Promise.resolve({ state: 'open' });
            return Promise.resolve({});
        });

        await initExecutePage();

        const select = document.getElementById('strategy-type');
        expect(select.children.length).toBeGreaterThan(0);
    });

    test('renderStrategyTemplates should display matching strategy cards', async () => {
        document.body.innerHTML = '<div id="strategy-templates"></div>';

        appState.appConfig = {
            optionsStrategies: [
                { strategyType: 'BULL_PUT_SPREAD', name: 'Bull Put 1', enabled: true }
            ]
        };

        await renderStrategyTemplates('BULL_PUT_SPREAD');

        const container = document.getElementById('strategy-templates');
        expect(container.innerHTML).toContain('Bull Put 1');
    });
});

describe('Template Parameters Loader', () => {
    test('loadTemplateParams should set alias, securities, and filter inputs', () => {
        document.body.innerHTML = `
            <input id="alias-input" />
            <input id="securities-input" />
            <input id="securities-file-input" />
            <input data-filter="minDelta" />
            <input id="earnings-conditions-input" data-filter="earningsFilters.conditions" />
            <select id="earnings-preset-select">
                <option value="DAYS_TO_NEXT_EARNINGS >= DTE">No Earnings</option>
            </select>
        `;

        const strategy = {
            alias: 'Bull Put Template',
            securities: 'AAPL, SPY',
            filter: {
                minDelta: 0.15,
                earningsFilters: {
                    conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE']
                }
            }
        };

        const jsonStr = escapeAttr(JSON.stringify(strategy));
        loadTemplateParams(jsonStr);

        expect(document.getElementById('alias-input').value).toBe('Bull Put Template (Custom)');
        expect(document.getElementById('securities-input').value).toBe('AAPL, SPY');
        expect(document.querySelector('[data-filter="minDelta"]').value).toBe('0.15');
        expect(document.querySelector('[data-filter="earningsFilters.conditions"]').value).toBe('DAYS_TO_NEXT_EARNINGS >= DTE');
        expect(document.getElementById('earnings-preset-select').value).toBe('DAYS_TO_NEXT_EARNINGS >= DTE');
    });
});

describe('Execution History Filters Loader', () => {
    test('loadFiltersFromResult should fill strategy form from result JSON', () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="BULL_PUT_SPREAD">Bull Put</option></select>
            <input id="alias-input" />
            <input id="securities-input" />
            <input id="securities-file-input" />
            <input data-filter="minDelta" />
        `;

        const filterConfig = {
            strategyType: 'BULL_PUT_SPREAD',
            securities: ['AAPL', 'MSFT'],
            minDelta: 0.2
        };

        CardStore.setFilterConfig('my-strat-card', filterConfig);
        CardStore.setCardName('my-strat-card', 'My Strategy');
        const btn = document.createElement('button');
        btn.dataset.cardId = 'my-strat-card';

        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toBe('My Strategy');
        expect(document.getElementById('securities-input').value).toBe('AAPL, MSFT');
        expect(document.querySelector('[data-filter="minDelta"]').value).toBe('0.2');
    });
});

describe('Custom Strategy Execution Payload', () => {
    test('executeCustom should assemble form inputs into payload and POST to API', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="BULL_PUT_SPREAD" selected>Bull Put</option></select>
            <input id="alias-input" value="My Run" />
            <input id="securities-file-input" value="" />
            <input id="securities-input" value="AAPL, TSLA" />
            <input data-filter="minDelta" value="0.25" type="number" />
            <div id="custom-progress"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Custom execution started' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'BULL_PUT_SPREAD',
            alias: 'My Run',
            securities: 'AAPL, TSLA'
        }));
    });
});
