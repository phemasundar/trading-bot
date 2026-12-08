const {
    renderCardActionButtons,
    updateExecuteAllButtonState,
    executeAllCustomCards,
    buildResultCard,
    renderTermGroups,
    computeTermDteRange,
    confirmDeleteCustomResult,
    deleteCustomResult,
    confirmDeleteCustomScreenerResult,
    promptDeleteCustomScreenerResult,
    deleteCustomScreenerResult,
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable,
    buildTradeTable,
    handleTableSort,
    AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS,
    getTradeColumns,
    getTradeCostSavings,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    renderOptionDataTable,
    formatExpectedMoveDetail,
    initTradeRowClicks,
    showTradeHistoryModal,
    formatTechFilterValue,
    renderFilterGrid,
    renderTechFiltersGrid,
    renderFundamentalFiltersGrid,
    initDashboard,
    loadOptionsStrategies,
    loadOptionsResults,
    checkExecutionStatus,
    executeSelected,
    cancelExecution,
    fetchAndRenderMarketStatus,
    createFilterBarConfig,
    handleFilterInputKeydown,
    renderResultsFilterBar,
    initResultsFilterBars,
    showDashboardFilterBar,
    hideDashboardFilterBar,
    resetDashboardFilter,
    onFilterColumnChange,
    getDashboardItemValue,
    matchesDashboardFilter,
    applyDashboardFilter,
    clearDashboardFilter,
    updateToggleAllTermsButtonState,
    toggleAllTermGroups,
    toggleCard,
    toggleSection,
    selectAll,
    selectAllScreeners,
    setDashboardBusy,
    appState,
    CardStore,
    API
} = require('../../main/resources/static/app');
const domActions = require('../../main/resources/static/js/core/dom-actions');
const executionStream = require('../../main/resources/static/js/core/execution-stream');

Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();


describe('Dashboard Execution & Orchestrator Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.tableSortState = {};
        appState.tradeDataMap = {};
        appState.activeDashboardFilters = {};
        appState.cancellationRequested = false;
    });

    test('injectTodayPerformance should render net change from API data', async () => {
        document.body.innerHTML = `
            <div class="today-perf" data-symbol="AAPL"></div>
        `;

        API.get = jest.fn().mockResolvedValueOnce([
            { symbol: 'AAPL', netChange: 2.5, netPercentChange: 1.67 }
        ]);

        await injectTodayPerformance(['AAPL']);
        expect(document.querySelector('.today-perf').innerHTML).toContain('+$2.50');
    });

    test('toggleCard and toggleSection toggles open class', () => {
        document.body.innerHTML = `
            <div id="content-card-1"></div>
            <div id="arrow-card-1"></div>
            <div id="sec-1"></div>
            <div id="arrow-sec-1"></div>
        `;

        toggleCard('card-1');
        expect(document.getElementById('content-card-1').classList.contains('open')).toBe(true);

        toggleSection('sec-1');
        expect(document.getElementById('sec-1').classList.contains('open')).toBe(true);
    });

    test('selectAll and selectAllScreeners toggle checkboxes', () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes">
                <input type="checkbox" id="c1" data-type="strategy">
                <input type="checkbox" id="c2" data-type="strategy">
            </div>
            <div id="screener-checkboxes">
                <input type="checkbox" id="s1" data-type="screener">
            </div>
        `;

        selectAll(true);
        expect(document.getElementById('c1').checked).toBe(true);
        expect(document.getElementById('c2').checked).toBe(true);

        selectAllScreeners(true);
        expect(document.getElementById('s1').checked).toBe(true);
    });


    test('setDashboardBusy toggles busy state on buttons', () => {
        document.body.innerHTML = `
            <button id="execute-btn">Execute</button>
            <button id="cancel-btn"></button>
            <div id="progress-container"></div>
        `;

        setDashboardBusy(true);
        expect(document.getElementById('execute-btn').disabled).toBe(true);

        setDashboardBusy(false);
        expect(document.getElementById('execute-btn').disabled).toBe(false);
    });

    test('deleteCustomResult prompts confirmation and calls API.delete', async () => {
        document.body.innerHTML = '<div><div class="card">Card</div></div>';
        const card = document.querySelector('.card');
        API.delete = jest.fn().mockResolvedValueOnce({ success: true });

        confirmDeleteCustomResult('123', { stopPropagation: jest.fn(), target: card });
        const confirmBtn = document.getElementById('confirm-delete-btn');
        expect(confirmBtn).not.toBeNull();

        confirmBtn.click();
        await new Promise(resolve => setTimeout(resolve, 10));
        expect(API.delete).toHaveBeenCalledWith('/api/results/custom/123');
    });

    test('initDashboard populates strategy & screener checkboxes and results', async () => {
        global.fetch = jest.fn().mockImplementation(url => {
            if (url === '/api/auth/config') return Promise.resolve({ ok: true, json: () => Promise.resolve({ supabaseUrl: 'https://test.supabase.co', supabaseAnonKey: 'anon' }) });
            return Promise.resolve({ ok: true, json: () => Promise.resolve({}) });
        });
        window.supabase = {
            createClient: () => ({
                auth: {
                    getSession: () => Promise.resolve({ data: { session: { access_token: 'tok', user: { email: 'test@user.com' } } } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/strategies') return Promise.resolve([{ index: 0, name: 'Strategy 1', descriptionFile: 's1.md' }]);
            if (url === '/api/screeners') return Promise.resolve([{ index: 0, name: 'Screener 1', descriptionFile: 'sc1.md' }]);
            if (url === '/api/results/options' || url === '/api/results/screeners') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: false, alerts: [] });
            if (url === '/api/market-status') return Promise.resolve({ equityStatus: 'OPEN', optionsStatus: 'OPEN' });
            return Promise.resolve([]);
        });

        document.body.innerHTML = `
            <div class="main-content">
                <div class="sidebar"><div class="sidebar-brand">Brand</div></div>
                <div id="strategy-checkboxes"></div>
                <div id="screener-checkboxes"></div>
                <div id="results-container"></div>
                <span id="strategy-count-badge"></span>
                <span id="screener-count-badge"></span>
            </div>
        `;

        await initDashboard();
        expect(document.getElementById('strategy-checkboxes').innerHTML).toContain('Strategy 1');
    });

    test('checkExecutionStatus handles running status and alerts', async () => {
        API.get = jest.fn().mockResolvedValueOnce({
            running: true,
            currentTask: 'Execute All',
            startTimeMs: Date.now() - 10000,
            percent: 40
        });

        document.body.innerHTML = `
            <button id="execute-btn">Execute</button>
            <button id="cancel-btn"></button>
            <div id="progress-container"></div>
        `;

        await checkExecutionStatus();
        expect(document.getElementById('progress-container').className).toContain('active');
    });


    test('executeSelected submits selected strategies', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"><input type="checkbox" value="0" checked data-type="strategy"></div>
            <button id="execute-btn">Execute</button>
            <div id="progress-container"></div>
        `;

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });
        await executeSelected();
        expect(API.post).toHaveBeenCalledWith('/api/execute', { strategyIndices: [0] });
    });

    test('cancelExecution posts cancel command', async () => {
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Cancel requested' });
        await cancelExecution();
        expect(API.post).toHaveBeenCalledWith('/api/cancel');
    });

    test('fetchAndRenderMarketStatus renders open/closed badges', async () => {
        API.get = jest.fn().mockResolvedValueOnce({ equityStatus: 'OPEN', optionsStatus: 'CLOSED' });
        document.body.innerHTML = '<div class="main-content"><p class="page-subtitle">Subtitle</p><div class="content">Content</div></div>';

        await fetchAndRenderMarketStatus();
        expect(document.querySelector('.main-content').innerHTML).toContain('OPEN');
        expect(document.querySelector('.main-content').innerHTML).toContain('CLOSED');
        const container = document.querySelector('.market-status-container');
        expect(container).not.toBeNull();
        expect(document.querySelector('.page-subtitle').nextElementSibling).toBe(container);

        // Test reuse on second invocation
        API.get = jest.fn().mockResolvedValueOnce({ equityStatus: 'PRE_MARKET', optionsStatus: 'POST_MARKET' });
        await fetchAndRenderMarketStatus();
        expect(document.querySelectorAll('.market-status-container').length).toBe(1);
        expect(document.querySelector('.main-content').innerHTML).toContain('PRE MARKET');
    });


        describe('Execute All Common Orchestrator', () => {
        beforeEach(() => {
            document.body.innerHTML = '';
            jest.restoreAllMocks();
            appState.cancellationRequested = false;
        });

        test('updateExecuteAllButtonState toggles button and badge correctly', () => {
            document.body.innerHTML = `
                <button id="test-exec-all-btn" style="display:none;"></button>
                <span id="test-count-badge" style="display:none;"></span>
            `;

            updateExecuteAllButtonState({ btnId: 'test-exec-all-btn', countBadgeId: 'test-count-badge', count: 3 });
            const btn = document.getElementById('test-exec-all-btn');
            const badge = document.getElementById('test-count-badge');
            expect(btn.style.display).toBe('inline-flex');
            expect(badge.style.display).toBe('inline-block');
            expect(badge.textContent).toBe('3');

            updateExecuteAllButtonState({ btnId: 'test-exec-all-btn', countBadgeId: 'test-count-badge', count: 0 });
            expect(btn.style.display).toBe('none');
            expect(badge.style.display).toBe('none');

            // Gracefully handles missing elements
            expect(() => updateExecuteAllButtonState({ btnId: 'non-existent', countBadgeId: 'non-existent', count: 5 })).not.toThrow();
        });

        test('executeAllCustomCards aborts early if execution already in progress', async () => {
            const toastSpy = jest.spyOn(domActions, 'showToast').mockImplementation(() => {});
            await executeAllCustomCards({
                containerId: 'test-container',
                isProgressActiveFn: () => true
            });
            expect(toastSpy).toHaveBeenCalledWith('An execution is already in progress', 'info');
        });

        test('executeAllCustomCards handles missing container or empty cards', async () => {
            const toastSpy = jest.spyOn(domActions, 'showToast').mockImplementation(() => {});
            await executeAllCustomCards({
                containerId: 'non-existent-container'
            });

            document.body.innerHTML = '<div id="empty-container"></div>';
            await executeAllCustomCards({
                containerId: 'empty-container',
                cardBtnSelector: '.exec-btn',
                entityNamePlural: 'custom strategies'
            });
            expect(toastSpy).toHaveBeenCalledWith('No custom strategies to execute', 'info');
        });

        test('executeAllCustomCards collects requests via buildRequestFn, calls batch API, polls until complete, and reloads', async () => {
            document.body.innerHTML = `
                <button id="exec-all-btn">▶ Execute All</button>
                <div id="cards-container">
                    <div class="card">
                        <button class="exec-btn" data-result-id="strat-1">▶ Execute</button>
                    </div>
                    <div class="card">
                        <button class="exec-btn" data-result-id="strat-2">▶ Execute</button>
                    </div>
                </div>
            `;

            jest.spyOn(API, 'post').mockResolvedValue({ message: 'Batch started' });
            const startSpy = jest.spyOn(executionStream, 'startTimer').mockImplementation(() => {});
            const stopSpy = jest.spyOn(executionStream, 'stopTimer').mockImplementation(() => {});
            const pollSpy = jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValue();

            const buildRequestFn = jest.fn((card, btn) => ({ id: btn.dataset.resultId }));
            const reloadResultsFn = jest.fn().mockResolvedValue();
            const toastSpy = jest.spyOn(domActions, 'showToast').mockImplementation(() => {});

            await executeAllCustomCards({
                containerId: 'cards-container',
                executeAllBtnId: 'exec-all-btn',
                cardBtnSelector: '.exec-btn',
                batchApiEndpoint: '/api/execute/custom/batch',
                buildRequestFn,
                reloadResultsFn,
                entityNameSingular: 'custom strategy',
                entityNamePlural: 'custom strategies'
            });

            expect(buildRequestFn).toHaveBeenCalledTimes(2);
            expect(API.post).toHaveBeenCalledWith('/api/execute/custom/batch', [
                { id: 'strat-1' },
                { id: 'strat-2' }
            ]);
            expect(pollSpy).toHaveBeenCalled();
            expect(startSpy).toHaveBeenCalled();
            expect(stopSpy).toHaveBeenCalled();
            expect(reloadResultsFn).toHaveBeenCalledTimes(1);
            expect(toastSpy).toHaveBeenCalledWith('Batch execution of custom strategies completed!');

            const execAllBtn = document.getElementById('exec-all-btn');
            expect(execAllBtn.disabled).toBe(false);
            expect(execAllBtn.innerHTML).toBe('▶ Execute All');
        });

        test('executeAllCustomCards handles batch API error and re-enables buttons', async () => {
            document.body.innerHTML = `
                <button id="exec-all-btn">▶ Execute All</button>
                <div id="cards-container">
                    <div class="card">
                        <button class="exec-btn" data-result-id="strat-1">▶ Execute</button>
                    </div>
                </div>
            `;

            jest.spyOn(API, 'post').mockRejectedValue(new Error('Server unavailable'));

            const buildRequestFn = jest.fn(() => ({ id: 'strat-1' }));
            const reloadResultsFn = jest.fn();
            const toastSpy = jest.spyOn(domActions, 'showToast').mockImplementation(() => {});

            await executeAllCustomCards({
                containerId: 'cards-container',
                executeAllBtnId: 'exec-all-btn',
                cardBtnSelector: '.exec-btn',
                batchApiEndpoint: '/api/execute/custom/batch',
                buildRequestFn,
                reloadResultsFn,
                entityNamePlural: 'custom strategies'
            });

            expect(toastSpy).toHaveBeenCalledWith('Failed to start batch execution: Server unavailable', 'error');
            const execAllBtn = document.getElementById('exec-all-btn');
            expect(execAllBtn.disabled).toBe(false);
            expect(execAllBtn.innerHTML).toBe('▶ Execute All');
        });

        test('executeAllCustomCards handles empty requests from buildRequestFn', async () => {
            document.body.innerHTML = `
                <button id="exec-all-btn">▶ Execute All</button>
                <div id="cards-container">
                    <div class="card">
                        <button class="exec-btn">▶ Execute</button>
                    </div>
                </div>
            `;

            const buildRequestFn = jest.fn(() => null);
            const toastSpy = jest.spyOn(domActions, 'showToast').mockImplementation(() => {});

            await executeAllCustomCards({
                containerId: 'cards-container',
                executeAllBtnId: 'exec-all-btn',
                cardBtnSelector: '.exec-btn',
                batchApiEndpoint: '/api/execute/custom/batch',
                buildRequestFn,
                entityNamePlural: 'custom strategies'
            });

            expect(toastSpy).toHaveBeenCalledWith('No valid custom strategies found to execute', 'error');
        });
    });

});
