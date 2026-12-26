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


describe('Dashboard Page Functions', () => {
    let originalFetch;

    beforeEach(() => {
        originalFetch = global.fetch;
        global.fetch = jest.fn();
        jest.restoreAllMocks();
        appState.tradeDataMap = {};
        appState.activeDashboardFilters = {};
        appState.logSortColumn = null;
        appState.logSortAsc = true;
    });

    afterEach(() => {
        global.fetch = originalFetch;
    });

    test('setDashboardBusy should toggle DOM elements busy state', () => {
        document.body.innerHTML = `
            <button id="execute-btn"></button>
            <button id="stop-btn" style="display: none;"></button>
            <div id="progress-container" class="progress-container"></div>
        `;
        
        setDashboardBusy(true);
        expect(document.getElementById('execute-btn').disabled).toBe(true);
        expect(document.getElementById('stop-btn').style.display).toBe('inline-flex');
        expect(document.getElementById('progress-container').className).toContain('active');

        setDashboardBusy(false);
        expect(document.getElementById('execute-btn').disabled).toBe(false);
        expect(document.getElementById('stop-btn').style.display).toBe('none');
        expect(document.getElementById('progress-container').className).not.toContain('active');
    });

    test('loadOptionsStrategies should populate strategy checkboxes container', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"></div>
            <span id="strategy-count-badge"></span>
        `;
        
        const mockStrategies = [
            { index: 1, name: 'Iron Condor', termType: 'Short', securitiesFile: 'spy.txt', descriptionFile: 'ic.md' }
        ];
        
        jest.spyOn(API, 'get').mockResolvedValueOnce(mockStrategies);

        await loadOptionsStrategies();

        const container = document.getElementById('strategy-checkboxes');
        expect(container.innerHTML).toContain('Iron Condor - Short');
        expect(container.innerHTML).toContain('data-type="strategy"');
        expect(document.getElementById('strategy-count-badge').textContent).toBe('(1)');
    });

    test('loadOptionsResults should render empty state when no results', async () => {
        document.body.innerHTML = `<div id="results-container"></div>`;
        
        jest.spyOn(API, 'get').mockResolvedValueOnce([]);

        await loadOptionsResults();

        const container = document.getElementById('results-container');
        expect(container.innerHTML).toContain('No option strategy results yet');
    });

    test('loadOptionsResults should render option results using renderTermGroups', async () => {
        document.body.innerHTML = `<div id="results-container"></div>`;
        
        const mockResults = [
            { strategyName: 'Strat 1', trades: [] }
        ];
        
        jest.spyOn(API, 'get').mockResolvedValueOnce(mockResults);

        await loadOptionsResults();

        const container = document.getElementById('results-container');
        expect(container.querySelector('.term-group')).not.toBeNull();
    });

    test('checkExecutionStatus should trigger startTimer and startPolling when running', async () => {
        jest.spyOn(API, 'get').mockResolvedValueOnce({
            running: true,
            currentTask: 'Running Strategy 1',
            startTimeMs: Date.now() - 10000,
            alerts: [{ severity: 'WARNING', message: 'Test Warn' }]
        });

        document.body.innerHTML = '<div id="elapsed-text"></div>';

        await checkExecutionStatus();

        expect(appState.currentExecutionTaskName).toBe('Running Strategy 1');
        expect(document.getElementById('error-panel')).not.toBeNull();
    });

    test('showInfo should create modal overlay and fetch description file', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: true,
            text: async () => '## Strategy Overview\nThis is a test strategy.'
        });

        await showInfo(null, 'ic.md', 'Iron Condor Strategy');

        const overlay = document.querySelector('.info-modal-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.innerHTML).toContain('Iron Condor Strategy');
        expect(overlay.innerHTML).toContain('This is a test strategy.');

        // Clean up DOM
        overlay.remove();
    });

    test('executeSelected should post selected strategy indices', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes">
                <input type="checkbox" value="0" checked>
                <input type="checkbox" value="1">
            </div>
            <div id="screener-checkboxes">
                <input type="checkbox" value="2" checked>
            </div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Execution started' });

        await executeSelected();

        expect(API.post).toHaveBeenCalledWith('/api/execute', { strategyIndices: [0] });
    });

    test('executeSelected should toast error if nothing is selected', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"><input type="checkbox" value="0"></div>
            <div id="screener-checkboxes"></div>
        `;

        const postSpy = jest.spyOn(API, 'post');

        await executeSelected();

        expect(postSpy).not.toHaveBeenCalled();
    });

    test('cancelExecution should post cancel request', async () => {
        jest.spyOn(API, 'post').mockResolvedValueOnce({ success: true });

        await cancelExecution();

        expect(API.post).toHaveBeenCalledWith('/api/cancel');
    });

    test('toggleSection, selectAll, and selectAllScreeners should manipulate checkbox DOM', () => {
        document.body.innerHTML = `
            <div id="sec1"></div>
            <div id="arrow-sec1"></div>
            <div id="strategy-section"></div>
            <div id="arrow-strategy-section"></div>
            <div id="strategy-checkboxes">
                <input type="checkbox">
                <input type="checkbox">
            </div>
            <div id="screener-section"></div>
            <div id="arrow-screener-section"></div>
            <div id="screener-checkboxes">
                <input type="checkbox">
            </div>
        `;

        toggleSection('sec1');
        expect(document.getElementById('sec1').classList.contains('open')).toBe(true);

        selectAll(true);
        const stratCbs = document.querySelectorAll('#strategy-checkboxes input');
        expect(stratCbs[0].checked).toBe(true);
        expect(stratCbs[1].checked).toBe(true);
        expect(document.getElementById('strategy-section').classList.contains('open')).toBe(true);

        selectAllScreeners(true);
        const scrCbs = document.querySelectorAll('#screener-checkboxes input');
        expect(scrCbs[0].checked).toBe(true);
        expect(document.getElementById('screener-section').classList.contains('open')).toBe(true);
    });

    test('loadScreenerStrategies should populate screener checkboxes container', async () => {
        document.body.innerHTML = `
            <div id="screener-checkboxes"></div>
            <span id="screener-count-badge"></span>
        `;
        
        const mockScreeners = [
            { index: 0, name: 'Dip Buyer' }
        ];
        
        jest.spyOn(API, 'get').mockResolvedValueOnce(mockScreeners);

        await loadScreenerStrategies();

        const container = document.getElementById('screener-checkboxes');
        expect(container.innerHTML).toContain('Dip Buyer');
        expect(document.getElementById('screener-count-badge').textContent).toBe('(1)');
    });

    test('loadScreenerResults should render screener cards', async () => {
        document.body.innerHTML = `<div id="screener-results-container"></div>`;
        
        const mockScreenerResults = [
            { screenerId: 's1', screenerName: 'RSI Screener', results: [] }
        ];
        
        jest.spyOn(API, 'get').mockResolvedValueOnce(mockScreenerResults);

        await loadScreenerResults();

        const container = document.getElementById('screener-results-container');
        expect(container.querySelector('.card')).not.toBeNull();
        expect(container.innerHTML).toContain('RSI Screener');
    });

    test('showDashboardFilterBar and hideDashboardFilterBar should toggle bar display', () => {
        document.body.innerHTML = `
            <div id="options-filter-bar" style="display: none;"></div>
        `;

        showDashboardFilterBar('options');
        expect(document.getElementById('options-filter-bar').style.display).toBe('');

        hideDashboardFilterBar('options');
        expect(document.getElementById('options-filter-bar').style.display).toBe('none');
    });

    test('resetDashboardFilter should reset inputs and buttons to clean state', () => {
        document.body.innerHTML = `
            <select id="options-filter-column"><option value="ticker">Ticker</option><option value="expiry">Expiry</option></select>
            <input id="options-filter-text" value="some text" style="display: none;">
            <div id="options-filter-date-group" style="display: flex;"></div>
            <input id="options-filter-date" value="2026-04-17">
            <button id="options-filter-btn" style="display: none;"></button>
            <button id="options-filter-clear" style="display: block;"></button>
            <div id="options-filter-summary">Filtered</div>
        `;

        resetDashboardFilter('options');

        expect(document.getElementById('options-filter-column').value).toBe('ticker');
        expect(document.getElementById('options-filter-text').value).toBe('');
        expect(document.getElementById('options-filter-text').style.display).toBe('inline-block');
        expect(document.getElementById('options-filter-date-group').style.display).toBe('none');
        expect(document.getElementById('options-filter-date').value).toBe('');
        expect(document.getElementById('options-filter-btn').style.display).toBe('inline-block');
        expect(document.getElementById('options-filter-clear').style.display).toBe('none');
        expect(document.getElementById('options-filter-summary').innerHTML).toBe('');
    });

    test('onFilterColumnChange should display date group when expiry is selected', () => {
        jest.useFakeTimers();
        document.body.innerHTML = `
            <select id="options-filter-column"><option value="expiry" selected>Expiry</option></select>
            <input id="options-filter-text" style="display: inline-block;">
            <div id="options-filter-date-group" style="display: none;"></div>
            <button id="options-filter-btn" style="display: none;"></button>
            <button id="options-filter-clear" style="display: block;"></button>
            <div id="options-filter-summary">Summary</div>
        `;

        onFilterColumnChange('options');

        expect(document.getElementById('options-filter-text').style.display).toBe('none');
        expect(document.getElementById('options-filter-date-group').style.display).toBe('');
        expect(document.getElementById('options-filter-btn').style.display).toBe('');
    });

    test('getDashboardItemValue should return formatted lowercase ticker or YYYY-MM-DD date', () => {
        const tradeItem = { symbol: 'AAPL', expiryDate: '2026-04-17T20:00:00.000+00:00' };

        expect(getDashboardItemValue(tradeItem, 'ticker')).toBe('aapl');
        expect(getDashboardItemValue(tradeItem, 'expiry')).toBe('2026-04-17');
    });

    test('matchesDashboardFilter should match ticker substring and expiry date before/after', () => {
        const item = { symbol: 'MSFT', expiryDate: '2026-04-17' };

        expect(matchesDashboardFilter({ item, columnKey: 'ticker', filterValue: 'ms' })).toBe(true);
        expect(matchesDashboardFilter({ item, columnKey: 'ticker', filterValue: 'aapl' })).toBe(false);

        expect(matchesDashboardFilter({ item, columnKey: 'expiry', filterValue: '2026-05-01', dateMode: 'before' })).toBe(true);
        expect(matchesDashboardFilter({ item, columnKey: 'expiry', filterValue: '2026-04-01', dateMode: 'before' })).toBe(false);
        expect(matchesDashboardFilter({ item, columnKey: 'expiry', filterValue: '2026-04-01', dateMode: 'after' })).toBe(true);
    });

    test('applyDashboardFilter should filter trade rows in DOM and update match count', () => {
        document.body.innerHTML = `
            <select id="options-filter-column"><option value="ticker" selected>Ticker</option></select>
            <input id="options-filter-text" value="AAPL">
            <button id="options-filter-clear" style="display: none;"></button>
            <div id="options-filter-summary"></div>
            <div id="results-container">
                <div class="card">
                    <div class="card-header" data-target="card1"></div>
                    <div id="content-card1">
                        <table>
                            <tbody>
                                <tr class="trade-row" data-symbol="AAPL"><td><strong>AAPL</strong></td></tr>
                                <tr class="trade-row" data-symbol="MSFT"><td><strong>MSFT</strong></td></tr>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        `;

        appState.tradeDataMap['card1'] = [
            { symbol: 'AAPL' },
            { symbol: 'MSFT' }
        ];

        applyDashboardFilter('options');

        const rows = document.querySelectorAll('.trade-row');
        expect(rows[0].classList.contains('filter-match')).toBe(true);
        expect(rows[1].classList.contains('filter-hidden')).toBe(true);

        const summary = document.getElementById('options-filter-summary');
        expect(summary.innerHTML).toContain('1 match');
    });

    test('clearDashboardFilter should reset input values and restore hidden rows', () => {
        document.body.innerHTML = `
            <input id="options-filter-text" value="AAPL">
            <button id="options-filter-clear" style="display: block;"></button>
            <div id="options-filter-summary">1 match</div>
            <div id="results-container">
                <div class="card">
                    <div class="card-header" data-target="card1"></div>
                    <div id="content-card1" class="open">
                        <table>
                            <tbody>
                                <tr class="trade-row filter-hidden"><td>AAPL</td></tr>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        `;

        clearDashboardFilter('options');

        expect(document.getElementById('options-filter-text').value).toBe('');
        expect(document.getElementById('options-filter-clear').style.display).toBe('none');
        expect(document.getElementById('options-filter-summary').innerHTML).toBe('');
        expect(document.querySelector('.trade-row').classList.contains('filter-hidden')).toBe(false);
    });

    test('checkScreenerExecutionStatus should trigger startTimer when running', async () => {
        jest.spyOn(API, 'get').mockResolvedValueOnce({
            running: true,
            currentTask: 'Screener Task',
            startTimeMs: Date.now() - 5000,
            alerts: []
        });

        document.body.innerHTML = '<div id="elapsed-text"></div>';

        await checkScreenerExecutionStatus();

        expect(appState.currentExecutionTaskName).toBe('Screener Task');
    });

    test('executeScreenersSelected should post selected screener indices', async () => {
        document.body.innerHTML = `
            <div id="screener-checkboxes">
                <input type="checkbox" value="5" checked>
            </div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Screeners started' });

        await executeScreenersSelected();

        expect(API.post).toHaveBeenCalledWith('/api/execute', {
            strategyIndices: [],
            screenerIndices: [5]
        });
    });
});

describe('Screener Type Visibility Extra', () => {
    test('onScreenerTypeChange should adjust drop rule input visibility', () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="PRICE_DROP" selected>Price Drop</option></select>
            <div id="sc-priceDropRules-group" style="display: none;"></div>
            <div id="sc-lookbackDays-group" style="display: none;"></div>
        `;

        onScreenerTypeChange();

        expect(document.getElementById('sc-priceDropRules-group').style.display).toBe('');
        expect(document.getElementById('sc-lookbackDays-group').style.display).toBe('');
    });
});

describe('Dashboard Page Initialization', () => {
    test('initDashboard should fetch strategies, results, status, and market status', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"></div>
            <div id="results-container"></div>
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

        jest.spyOn(API, 'get').mockImplementation(url => {
            if (url === '/api/config/descriptions') return Promise.resolve({});
            if (url === '/api/strategies') return Promise.resolve([{ name: 'Strategy 1', enabled: true }]);
            if (url === '/api/results') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: false });
            if (url === '/api/market/status') return Promise.resolve({ state: 'open' });
            return Promise.resolve({});
        });

        await initDashboard();

        expect(document.getElementById('strategy-checkboxes').innerHTML).toContain('Strategy 1');
    });
});
