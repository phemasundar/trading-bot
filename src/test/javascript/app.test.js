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
    loadResults,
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
    loadStrategies,
    showFilterHelp,
    showTechFilterHelp,
    showScreenerTypeHelp,
    loadFilterDescriptions,
    initAuth,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    checkCustomScreenerExecutionStatus,
    logout
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();


describe('App Utility Functions', () => {
    test('formatMarketCap should format billions correctly', () => {
        expect(formatMarketCap(1.5)).toBe('$1.50B');
        expect(formatMarketCap(0.5)).toBe('$0.50B');
        expect(formatMarketCap(null)).toBe('-');
        expect(formatMarketCap(undefined)).toBe('-');
    });

    test('formatLargeNumber should format numbers appropriately', () => {
        expect(formatLargeNumber(1500000000)).toBe('1500.0M');
        expect(formatLargeNumber(1500000)).toBe('1.5M');
        expect(formatLargeNumber(1500)).toBe('1.5K');
        expect(formatLargeNumber(null)).toBe('-');
    });

    test('formatCompanyName should truncate and format names', () => {
        expect(formatCompanyName('Apple Inc.')).toBe('Apple Inc.');
        expect(formatCompanyName('A very long company name that exceeds the limit')).toBe('A very lon...');
        expect(formatCompanyName(null)).toBe('-');
    });

    test('formatDuration should handle milliseconds', () => {
        expect(formatDuration(1500)).toBe('1.5s');
        expect(formatDuration(0)).toBeNull();
    });

    test('timeAgo should calculate relative time', () => {
        const now = new Date();
        const tenSecondsAgo = new Date(now.getTime() - 10000);
        const oneHourAgo = new Date(now.getTime() - 3600000);
        
        expect(timeAgo(tenSecondsAgo.toISOString())).toBe('Just now');
        expect(timeAgo(oneHourAgo.toISOString())).toMatch(/1h|60m/); // Depends on exact rounding
    });
});

describe('DOM and String Utilities', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        delete window.location;
        window.location = { href: '', assign: jest.fn() };
        jest.restoreAllMocks();
    });

    afterEach(() => {
        jest.useRealTimers();
    });

    test('escapeAttr should escape HTML entities', () => {
        expect(escapeAttr('<script>alert("xss & \'")</script>'))
            .toBe('&lt;script&gt;alert(&quot;xss &amp; &#39;&quot;)&lt;/script&gt;');
        expect(escapeAttr(null)).toBe('');
    });

    test('toggleSidebar should toggle open class', () => {
        document.body.innerHTML = '<div class="sidebar"></div>';
        toggleSidebar();
        expect(document.querySelector('.sidebar').classList.contains('open')).toBe(true);
        toggleSidebar();
        expect(document.querySelector('.sidebar').classList.contains('open')).toBe(false);
    });

    test('showToast should render success toast and auto-dismiss', () => {
        jest.useFakeTimers();
        showToast('Operation successful', 'success');
        const toast = document.querySelector('.toast');
        expect(toast).not.toBeNull();
        expect(toast.classList.contains('toast-success')).toBe(true);
        expect(toast.textContent).toBe('Operation successful');
        
        jest.advanceTimersByTime(3500);
        expect(document.querySelector('.toast-success')).toBeNull(); // it removes itself
        jest.useRealTimers();
    });

    test('showToast should render error toast that persists', () => {
        showToast('Operation failed', 'error');
        const toast = document.querySelector('.toast');
        expect(toast).not.toBeNull();
        expect(toast.classList.contains('toast-error')).toBe(true);
        expect(toast.innerHTML).toContain('Operation failed');
        expect(toast.innerHTML).toContain('<button'); // has dismiss button
        
        jest.advanceTimersByTime(5000);
        expect(document.querySelector('.toast')).not.toBeNull(); // does not auto-dismiss
    });

    test('renderGreeksPills should render HTML based on greeks data', () => {
        const greeks = { delta: 'positive', gamma: 'negative', theta: 'neutral' };
        const html = renderGreeksPills(greeks);
        expect(html).toContain('greek-positive');
        expect(html).toContain('greek-negative');
        expect(html).toContain('greek-neutral');
        expect(renderGreeksPills(null)).toBe('');
    });
});

describe('API and Auth Functions', () => {
    let originalFetch;

    beforeEach(() => {
        originalFetch = global.fetch;
        global.fetch = jest.fn();
        API._accessToken = 'test-token';
    });

    afterEach(() => {
        global.fetch = originalFetch;
    });

    test('API.get should perform successful GET request', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: true,
            status: 200,
            json: async () => ({ success: true })
        });
        
        const data = await API.get('/api/test');
        expect(global.fetch).toHaveBeenCalledWith('/api/test', expect.objectContaining({
            method: 'GET',
            headers: expect.objectContaining({
                'Authorization': 'Bearer test-token'
            })
        }));
        expect(data).toEqual({ success: true });
    });

    test('API.post should perform successful POST request with body', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: true,
            status: 200,
            json: async () => ({ created: true })
        });
        
        const data = await API.post('/api/test', { name: 'test' });
        expect(global.fetch).toHaveBeenCalledWith('/api/test', expect.objectContaining({
            method: 'POST',
            body: JSON.stringify({ name: 'test' })
        }));
        expect(data).toEqual({ created: true });
    });

    test('API request should handle 401/403 unauthorized and throw Unauthorized', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: false,
            status: 401,
            json: async () => ({ error: 'Token expired' })
        });
        
        await expect(API.get('/api/test')).rejects.toThrow('Unauthorized');
        expect(localStorage.getItem('authError')).toBe('Token expired');
    });

    test('API request should handle 503 Service Unavailable', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: false,
            status: 503
        });
        
        await expect(API.get('/api/test')).rejects.toThrow('Service unavailable');
    });

    test('injectUserInfo should update sidebar DOM with user info', () => {
        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-brand">Brand</div>
            </div>
        `;
        
        const user = {
            email: 'test@example.com',
            user_metadata: {
                full_name: 'Test User',
                avatar_url: 'http://example.com/avatar.jpg'
            }
        };
        
        injectUserInfo(user);
        
        const sidebar = document.querySelector('.sidebar');
        expect(sidebar.querySelector('.user-info')).not.toBeNull();
        expect(sidebar.querySelector('img').src).toBe('http://example.com/avatar.jpg');
        expect(sidebar.innerHTML).toContain('Test User');
        expect(sidebar.querySelector('.nav-link-logout')).not.toBeNull();
    });
});

describe('Dashboard Page Functions', () => {
    let originalFetch;

    beforeEach(() => {
        originalFetch = global.fetch;
        global.fetch = jest.fn();
        jest.restoreAllMocks();
        // Setup global helpers used in app.js
        window.resetDashboardFilter = jest.fn();
        window.showDashboardFilterBar = jest.fn();
        window.hideDashboardFilterBar = jest.fn();
        window.fetchAndInjectTodayPerformance = jest.fn();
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

        expect(window.currentExecutionTaskName).toBe('Running Strategy 1');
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

        expect(API.post).toHaveBeenCalledWith('/api/execute', {
            strategyIndices: [0],
            screenerIndices: [2]
        });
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

        expect(matchesDashboardFilter(item, 'ticker', 'ms')).toBe(true);
        expect(matchesDashboardFilter(item, 'ticker', 'aapl')).toBe(false);

        expect(matchesDashboardFilter(item, 'expiry', '2026-05-01', 'before')).toBe(true);
        expect(matchesDashboardFilter(item, 'expiry', '2026-04-01', 'before')).toBe(false);
        expect(matchesDashboardFilter(item, 'expiry', '2026-04-01', 'after')).toBe(true);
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

        window.tradeDataMap['card1'] = [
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

        expect(window.currentExecutionTaskName).toBe('Screener Task');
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

describe('Execute Strategy Configuration', () => {
    beforeEach(() => {
        window.scrollTo = jest.fn();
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

        window.appConfig = {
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

        const btn = document.createElement('button');
        btn.dataset.filterConfig = escapeAttr(JSON.stringify(filterConfig));
        btn.dataset.strategyName = 'Iron Condor Strategy';

        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toBe('Iron Condor Strategy (Reload)');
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

describe('Market Status and Execution Logs', () => {
    test('fetchAndRenderMarketStatus should fetch status and append badge to main-content', async () => {
        document.body.innerHTML = '<div class="main-content"></div>';

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            equityStatus: 'OPEN',
            optionsStatus: 'OPEN'
        });

        await fetchAndRenderMarketStatus();

        const badge = document.querySelector('.market-status-container');
        expect(badge).not.toBeNull();
        expect(badge.textContent).toContain('Equity: OPEN');
        expect(badge.textContent).toContain('Options: OPEN');
    });

    test('loadLogs should fetch filter-logs and call renderLogGroups', async () => {
        document.body.innerHTML = `
            <div id="logsContainer"></div>
            <div id="logsEmpty" style="display: flex;"></div>
        `;

        const mockLogs = [
            { strategyName: 'Iron Condor', symbol: 'AAPL', filterName: 'Min Delta', inputCount: 10, outputCount: 5 }
        ];

        jest.spyOn(API, 'get').mockResolvedValueOnce(mockLogs);

        await loadLogs();

        expect(document.getElementById('logsEmpty').style.display).toBe('none');
        expect(document.getElementById('logsContainer').innerHTML).toContain('Iron Condor');
    });

    test('clearLogs should invoke clear endpoint and reload logs', async () => {
        document.body.innerHTML = `
            <div id="logsContainer"></div>
            <div id="logsEmpty"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({});
        jest.spyOn(API, 'get').mockResolvedValueOnce([]);

        await clearLogs();

        expect(API.post).toHaveBeenCalledWith('/api/filter-logs/clear');
    });

    test('renderLogFilterRow should render table row with flow bar and percentage', () => {
        const entry = { filterStage: 'Min Delta', tradesIn: 10, tradesOut: 5 };
        const row = renderLogFilterRow(entry);
        expect(row).toContain('Min Delta');
        expect(row).toContain('50%');
        expect(row).toContain('-5');
    });

    test('toggleLogGroup should toggle open class on body and arrow', () => {
        document.body.innerHTML = `
            <div id="test-group"></div>
            <div id="arrow-test-group"></div>
        `;

        toggleLogGroup('test-group');

        expect(document.getElementById('test-group').className).toContain('open');
        expect(document.getElementById('arrow-test-group').className).toContain('open');
    });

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

describe('Earnings Calendar Functions', () => {
    test('initEarningsCalendar and calendar navigation should render grid', async () => {
        document.body.innerHTML = `
            <div id="cal-month-label"></div>
            <div id="cal-grid">
                <div>Sun</div><div>Mon</div><div>Tue</div><div>Wed</div><div>Thu</div><div>Fri</div><div>Sat</div>
            </div>
        `;

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            events: {
                '2026-08-15': [{ symbol: 'AAPL', title: 'Q3 Earnings' }]
            }
        });

        await initEarningsCalendar();

        expect(document.getElementById('cal-month-label').textContent).toBeTruthy();
        expect(document.getElementById('cal-grid').children.length).toBeGreaterThan(7);

        calNavigate(1);
        expect(document.getElementById('cal-month-label').textContent).toBeTruthy();

        calGoToday();
        expect(document.getElementById('cal-month-label').textContent).toBeTruthy();
    });

    test('formatDateKey should format date to YYYY-MM-DD', () => {
        const d = new Date(2026, 7, 9); // Month is 0-indexed (August)
        expect(formatDateKey(d)).toBe('2026-08-09');
    });

    test('onDayClick should display earnings detail panel for clicked day', () => {
        document.body.innerHTML = `
            <div id="cal-detail-panel" style="display: none;"></div>
            <div id="cal-detail-date"></div>
            <div id="cal-detail-body"></div>
        `;

        const dateStr = '2026-08-09';
        const date = new Date(2026, 7, 9);

        onDayClick(dateStr, date);

        expect(document.getElementById('cal-detail-panel').style.display).toBe('block');
        expect(document.getElementById('cal-detail-body').innerHTML).toContain('No events on this day');
    });
});

describe('Legacy Strategy and Screener Loaders', () => {
    test('loadStrategies should fetch strategies and screeners and render checkbox items', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"></div>
            <div id="screener-checkboxes"></div>
            <span id="strategy-count-badge"></span>
            <span id="screener-count-badge"></span>
        `;

        jest.spyOn(API, 'get')
            .mockResolvedValueOnce([{ index: 0, name: 'Bull Put Spread', termType: 'SHORT_TERM' }])
            .mockResolvedValueOnce([{ index: 0, name: 'RSI Oversold' }]);

        await loadStrategies();

        expect(document.getElementById('strategy-checkboxes').innerHTML).toContain('Bull Put Spread');
        expect(document.getElementById('screener-checkboxes').innerHTML).toContain('RSI Oversold');
        expect(document.getElementById('strategy-count-badge').textContent).toBe('(1)');
        expect(document.getElementById('screener-count-badge').textContent).toBe('(1)');
    });
});

describe('initAuth Function', () => {
    test('initAuth should initialize Supabase client and return true when authenticated', async () => {
        delete window.location;
        window.location = { href: '' };

        global.fetch = jest.fn().mockResolvedValueOnce({
            json: jest.fn().mockResolvedValueOnce({
                supabaseUrl: 'https://example.supabase.co',
                supabaseAnonKey: 'mock-key'
            })
        });

        const mockSession = {
            access_token: 'mock-access-token',
            user: { email: 'user@example.com' }
        };

        global.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({ data: { session: mockSession } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const result = await initAuth();
        expect(result).toBe(true);
        expect(API._accessToken).toBe('mock-access-token');
    });

    test('initAuth should redirect to login and return false when session is null', async () => {
        delete window.location;
        window.location = { href: '' };

        global.fetch = jest.fn().mockResolvedValueOnce({
            json: jest.fn().mockResolvedValueOnce({
                supabaseUrl: 'https://example.supabase.co',
                supabaseAnonKey: 'mock-key'
            })
        });

        global.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({ data: { session: null } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const result = await initAuth();
        expect(result).toBe(false);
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

        window.appConfig = {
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

    test('loadFiltersFromResult should populate form inputs from button dataset', () => {
        document.body.innerHTML = `
            <select id="strategy-type">
                <option value="BULL_PUT_SPREAD">Bull Put Spread</option>
            </select>
            <div id="specific-filters"></div>
            <div id="strategy-templates"></div>
            <input id="alias-input" />
            <input data-filter="minDelta" />
            <button id="test-btn" data-filter-config="${escapeAttr(JSON.stringify({ minDelta: 0.15 }))}" data-strategy-name="Bull Put Spread Test"></button>
        `;

        const btn = document.getElementById('test-btn');
        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toBe('Bull Put Spread Test (Reload)');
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

describe('Internal Filter Grid & Log Symbol Content', () => {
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

    test('renderLogSymbolContent should render collapsible log expiry blocks', () => {
        const otherEntries = [
            { filterStage: 'DTE Check', tradesIn: 10, tradesOut: 8 }
        ];
        const byExpiry = {
            '2026-08-21': [
                { filterStage: 'Generated Candidates', tradesIn: 20, tradesOut: 20 },
                { filterStage: 'Delta Filter', tradesIn: 20, tradesOut: 12 }
            ]
        };

        const html = renderLogSymbolContent(otherEntries, byExpiry, 'bull-put', 'aapl', new Set());

        expect(html).toContain('Expiry: 2026-08-21');
        expect(html).toContain('Delta Filter');
        expect(html).toContain('Other (symbol-level)');
    });
});

describe('Earnings Calendar Grid & Navigation', () => {
    test('initEarningsCalendar and renderCalendar should fetch events and render day cells', async () => {
        document.body.innerHTML = `
            <span id="cal-month-label"></span>
            <div id="cal-grid">
                <div>Sun</div><div>Mon</div><div>Tue</div><div>Wed</div><div>Thu</div><div>Fri</div><div>Sat</div>
            </div>
            <div id="cal-detail-panel" style="display:none">
                <div id="cal-detail-title"></div>
                <div id="cal-detail-body"></div>
            </div>
        `;

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            events: {
                '2026-08-15': [
                    { symbol: 'AAPL', time: 'bmo', quarter: 'Q3', epsEstimate: 1.5, revenueEstimate: 90000000000 }
                ]
            }
        });

        await initEarningsCalendar();

        const label = document.getElementById('cal-month-label');
        expect(label.textContent).toContain('2026');

        const grid = document.getElementById('cal-grid');
        expect(grid.children.length).toBeGreaterThan(7);
    });

    test('calNavigate and calGoToday should adjust current month and re-render grid', () => {
        document.body.innerHTML = `
            <span id="cal-month-label"></span>
            <div id="cal-grid">
                <div>Sun</div><div>Mon</div><div>Tue</div><div>Wed</div><div>Thu</div><div>Fri</div><div>Sat</div>
            </div>
        `;

        renderCalendar();
        const initialLabel = document.getElementById('cal-month-label').textContent;

        calNavigate(1);
        const nextLabel = document.getElementById('cal-month-label').textContent;
        expect(nextLabel).not.toBe(initialLabel);

        calGoToday();
        const todayLabel = document.getElementById('cal-month-label').textContent;
        expect(todayLabel).toBe(initialLabel);
    });

    test('formatDateKey should format JS date object to YYYY-MM-DD string', () => {
        const d = new Date(2026, 7, 15); // Aug 15, 2026
        expect(formatDateKey(d)).toBe('2026-08-15');
    });

    test('onDayClick should open detail panel when day cell is clicked', () => {
        document.body.innerHTML = `
            <div id="cal-detail-panel" style="display:none">
                <div id="cal-detail-date"></div>
                <div id="cal-detail-title"></div>
                <div id="cal-detail-body"></div>
            </div>
        `;

        onDayClick('2026-08-15', new Date(2026, 7, 15));

        const panel = document.getElementById('cal-detail-panel');
        expect(panel.style.display).toBe('block');
    });
});

describe('Log Sorting & Polling', () => {
    test('handleLogSort should toggle sort state and update window properties', () => {
        const mockEvent = { stopPropagation: jest.fn() };
        handleLogSort('filterStage', mockEvent);

        expect(window.logSortColumn).toBe('filterStage');
        expect(window.logSortAsc).toBe(true);

        handleLogSort('filterStage', mockEvent);
        expect(window.logSortAsc).toBe(false);

        handleLogSort('filterStage', mockEvent);
        expect(window.logSortColumn).toBeNull();
    });

    test('loadLogs and clearLogs should fetch and manage filter logs', async () => {
        document.body.innerHTML = `
            <div id="logsContainer"></div>
            <div id="logsEmpty" style="display:none"></div>
        `;

        const mockLogs = [
            { strategyName: 'Bull Put Spread', symbol: 'AAPL', filterStage: 'Delta Filter', tradesIn: 10, tradesOut: 6 }
        ];

        jest.spyOn(API, 'get').mockResolvedValueOnce(mockLogs);
        await loadLogs();

        const container = document.getElementById('logsContainer');
        expect(container.innerHTML).toContain('Bull Put Spread');
        expect(container.innerHTML).toContain('AAPL');

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Logs cleared' });
        jest.spyOn(API, 'get').mockResolvedValueOnce([]);

        await clearLogs();
        expect(document.getElementById('logsEmpty').style.display).toBe('flex');
    });
});

describe('Legacy loadResults Execution', () => {
    test('loadResults should fetch both options and screener results and populate containers', async () => {
        document.body.innerHTML = `
            <div id="results-container"></div>
            <div id="screener-results-container"></div>
        `;

        const optionResults = [
            { strategyName: 'Bull Put Spread', expirationDate: '2026-08-21', candidateTrades: [] }
        ];
        const screenerResults = [
            { screenerType: 'RSI_OVERSOLD', matches: [] }
        ];

        jest.spyOn(API, 'get').mockImplementation(url => {
            if (url === '/api/results') return Promise.resolve(optionResults);
            if (url === '/api/results/screeners') return Promise.resolve(screenerResults);
            return Promise.resolve([]);
        });

        await loadResults();

        expect(document.getElementById('results-container').children.length).toBeGreaterThan(0);
        expect(document.getElementById('screener-results-container').children.length).toBe(1);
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

        window.appConfig = {
            optionsStrategies: [
                { strategyType: 'BULL_PUT_SPREAD', name: 'Bull Put 1', enabled: true }
            ]
        };

        await renderStrategyTemplates('BULL_PUT_SPREAD');

        const container = document.getElementById('strategy-templates');
        expect(container.innerHTML).toContain('Bull Put 1');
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

        const btn = document.createElement('button');
        btn.dataset.filterConfig = escapeAttr(JSON.stringify(filterConfig));
        btn.dataset.strategyName = escapeAttr('My Strategy');

        loadFiltersFromResult(btn);

        expect(document.getElementById('alias-input').value).toContain('My Strategy (Reload)');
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

describe('Time and Duration Formatters', () => {
    test('timeAgo should format minutes and hours correctly', () => {
        const fiveMinsAgo = new Date(Date.now() - 5 * 60 * 1000).toISOString();
        expect(timeAgo(fiveMinsAgo)).toBe('5m ago');

        const twoHoursAgo = new Date(Date.now() - 2 * 3600 * 1000).toISOString();
        expect(timeAgo(twoHoursAgo)).toBe('2h ago');
    });

    test('formatDuration should format ms, seconds, and minutes', () => {
        expect(formatDuration(412)).toBe('412ms');
        expect(formatDuration(5300)).toBe('5.3s');
        expect(formatDuration(125000)).toBe('2.1m');
        expect(formatDuration(0)).toBeNull();
    });
});

describe('Auth & Logout Deep Coverage', () => {
    test('logout should sign out from supabase', async () => {
        const signOutSpy = jest.fn().mockResolvedValue({ error: null });
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({
                        data: { session: { access_token: 'fake-token', user: { email: 'test@test.com' } } }
                    }),
                    signOut: signOutSpy,
                    onAuthStateChange: jest.fn()
                }
            })
        };
        await initAuth();
        await logout();
        expect(signOutSpy).toHaveBeenCalled();
    });

    test('initAuth should return false when fetch or session fails', async () => {
        global.fetch = jest.fn().mockRejectedValueOnce(new Error('Config fetch failed'));
        const res = await initAuth();
        expect(res).toBe(false);
    });

    test('onAuthStateChange listener should update API token on TOKEN_REFRESHED', async () => {
        let authStateCallback;
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({
                        data: { session: { access_token: 'old-token', user: { email: 'user@test.com' } } }
                    }),
                    onAuthStateChange: jest.fn().mockImplementation(cb => { authStateCallback = cb; })
                }
            })
        };
        global.fetch = jest.fn().mockResolvedValue({
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });

        await initAuth();
        expect(authStateCallback).toBeDefined();

        // Trigger TOKEN_REFRESHED
        authStateCallback('TOKEN_REFRESHED', { access_token: 'new-token' });
        expect(API._accessToken).toBe('new-token');

        // Trigger SIGNED_OUT
        authStateCallback('SIGNED_OUT', null);
    });
});
