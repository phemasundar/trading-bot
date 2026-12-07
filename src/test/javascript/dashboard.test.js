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
    loadStrategies,
    loadOptionsResults,
    loadResults,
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
    API
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();

describe('Dashboard & Table Rendering Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        window.tableSortState = {};
        window.tradeDataMap = {};
        window.activeDashboardFilters = {};
        global.fetch = jest.fn().mockResolvedValue({ ok: true, json: () => Promise.resolve([]) });
    });

    test('buildResultCard should render strategy card header, badge, and trade table', () => {
        const mockResult = {
            strategyId: 'pcs-1',
            strategyName: 'Short PCS',
            filterConfig: { minDTE: 30, maxDTE: 45, technicalFilters: 'OVERSOLD' },
            trades: [
                {
                    symbol: 'AAPL',
                    returnOnRisk: 15.5,
                    maxProfit: 75,
                    expirationDate: '2026-04-17',
                    optionType: 'PUT',
                    underlyingPrice: 150.0,
                    legs: [{ optionType: 'PUT', strikePrice: 145, delta: 0.20 }]
                }
            ]
        };

        const cardElement = buildResultCard(mockResult, 'Custom');
        expect(cardElement.innerHTML).toContain('Short PCS');
        expect(cardElement.innerHTML).toContain('Custom');
        expect(cardElement.innerHTML).toContain('AAPL');
        expect(cardElement.innerHTML).toContain('Min D T E');
        expect(cardElement.innerHTML).toContain('OVERSOLD');
    });

    test('buildResultCard on execute page should render Load, Execute, and Delete buttons for custom result', () => {
        document.body.innerHTML = '<select id="strategy-type"></select>';
        const mockResult = {
            strategyId: '123',
            strategyName: 'Custom PCS',
            filterConfig: { minDTE: 30 },
            trades: []
        };

        const card = buildResultCard(mockResult, 'Custom');
        expect(card.innerHTML).toContain('>⬆ Load</button>');
        expect(card.innerHTML).not.toContain('>Load Filters</button>');
        expect(card.innerHTML).not.toContain('>⬆ Load Filters</button>');
        expect(card.innerHTML).toContain('>▶ Execute</button>');
        expect(card.innerHTML).toContain('data-action="reexecute-custom-strategy"');
        expect(card.innerHTML).toContain('data-result-id="123"');
        expect(card.innerHTML).toContain('🗑 Delete');
    });

    test('buildScreenerCard on execute screener page should render Load, Execute, and Delete buttons identically to strategy cards', () => {
        document.body.innerHTML = '<select id="screener-type"></select>';
        const mockResult = {
            screenerId: '456',
            screenerName: 'Custom RSI Screener',
            requestParams: { screenerType: 'RSI_OVERSOLD' },
            results: []
        };

        const card = buildScreenerCard(mockResult, true);
        expect(card.innerHTML).toContain('>⬆ Load</button>');
        expect(card.innerHTML).toContain('data-action="load-screener-filters-from-result"');
        expect(card.innerHTML).not.toContain('>⬆ Load Filters</button>');
        expect(card.innerHTML).toContain('>▶ Execute</button>');
        expect(card.innerHTML).toContain('data-action="reexecute-custom-screener"');
        expect(card.innerHTML).toContain('🗑 Delete');
        expect(card.innerHTML).toContain('data-action="confirm-delete-custom-screener"');
        expect(card.innerHTML).toContain('data-result-id="456"');
    });

    test('renderCardActionButtons should handle margin assignment and attribute escaping', () => {
        const res = renderCardActionButtons({
            hasLoad: true,
            loadAction: 'do-load',
            hasExecute: true,
            executeAction: 'do-exec',
            hasDelete: true,
            deleteAction: 'do-del',
            dataAttrs: { 'data-test': 'val"1' }
        });
        expect(res.loadBtn).toContain('style="margin-left: auto;"');
        expect(res.loadBtn).toContain('data-test="val&quot;1"');
        expect(res.executeBtn).toContain('style="margin-left: 4px;"');
        expect(res.deleteBtn).toContain('style="margin-left: 4px;"');
    });

    test('buildScreenerCard should render technical screener card with table', () => {
        const mockScreenerResult = {
            screenerId: 'rsi-bb-1',
            screenerName: 'RSI Bullish Crossover',
            results: [
                { symbol: 'AAPL', currentPrice: 150.0, rsi: 28.5, marketCapB: 2500 }
            ]
        };

        const card = buildScreenerCard(mockScreenerResult);
        expect(card.innerHTML).toContain('RSI Bullish Crossover');
        expect(card.innerHTML).toContain('AAPL');
    });

    test('buildScreenerCard should render Filter Details section and support toggle when filterConfig present', () => {
        const mockScreenerResult = {
            screenerId: 'rsi-bb-1',
            screenerName: 'RSI Bullish Crossover',
            filterConfig: {
                screenerType: 'RSI_BB_BULLISH_CROSSOVER',
                technicalFilters: {
                    RSI: { condition: 'BULLISH_CROSSOVER' },
                    BOLLINGER_BAND: { condition: 'LOWER_BAND' }
                }
            },
            results: [
                { symbol: 'AAPL', currentPrice: 150.0, rsi: 28.5, marketCapB: 2500 }
            ]
        };

        const card = buildScreenerCard(mockScreenerResult);
        expect(card.innerHTML).toContain('Filter Details');
        expect(card.innerHTML).toContain('RSI BB Bullish Crossover');
        expect(card.innerHTML).toContain('Bullish Crossover (RSI ↑30)');

        const toggleBtn = card.querySelector('.filter-details-toggle');
        const bodyEl = card.querySelector('.filter-details-body');
        expect(toggleBtn).not.toBeNull();
        expect(bodyEl).not.toBeNull();
        expect(bodyEl.classList.contains('open')).toBe(false);

        toggleBtn.click();
        expect(bodyEl.classList.contains('open')).toBe(true);
        toggleBtn.click();
        expect(bodyEl.classList.contains('open')).toBe(false);
    });

    test('buildScreenerCard should resolve fallback filterConfig from window.appConfig if missing from result', () => {
        window.appConfig = {
            technicalScreeners: [
                {
                    screenerType: 'RSI_OVERSOLD',
                    alias: 'RSI Oversold Alert',
                    technicalFilters: {
                        RSI: { condition: 'OVERSOLD' }
                    }
                }
            ]
        };

        const mockResult = {
            screenerId: 'rsi-oversold',
            screenerName: 'RSI Oversold Alert',
            results: []
        };

        const card = buildScreenerCard(mockResult);
        expect(card.innerHTML).toContain('Filter Details');
        expect(card.innerHTML).toContain('RSI Oversold');
        expect(card.innerHTML).toContain('Oversold (&lt;30)');
    });

    test('buildDropScreenerTable should render multi-day price drop table', () => {
        const dropResults = [
            { symbol: 'TSLA', dropType: 'PERCENT_DROP', currentPrice: 200.0, dropPercent: 12.5, referencePrice: 228.5 }
        ];

        const html = buildDropScreenerTable(dropResults, 'drop-card');
        expect(html).toContain('TSLA');
        expect(html).toContain('12.50%');
    });

    test('handleTableSort should re-sort trade data map and re-render table', () => {
        document.body.innerHTML = `
            <div id="content-test-card">
                <div class="table-container"></div>
            </div>
        `;

        window.tradeDataMap['test-card'] = [
            { symbol: 'MSFT', returnOnRisk: 0.10 },
            { symbol: 'AAPL', returnOnRisk: 0.25 }
        ];

        handleTableSort('test-card', 'symbol');
        const content = document.querySelector('#content-test-card');
        expect(content.innerHTML).toContain('AAPL');
        expect(content.innerHTML).toContain('MSFT');
    });

    test('dashboard cross-table filter functionality', () => {
        document.body.innerHTML = `
            <input id="options-filter-text" value="AAPL">
            <select id="options-filter-column"><option value="ticker" selected>Ticker</option></select>
            <div id="options-filter-summary"></div>
            <div id="options-filter-clear" style="display:none"></div>
            <div id="results-container">
                <div class="card" id="card-1" data-symbol="AAPL">
                    <div class="card-arrow" id="arrow-card-1"></div>
                    <div class="card-content" id="content-card-1"></div>
                </div>
            </div>
        `;

        applyDashboardFilter('options');
        const summary = document.getElementById('options-filter-summary');
        expect(summary.textContent).toContain('match');

        clearDashboardFilter('options');
        expect(document.getElementById('options-filter-text').value).toBe('');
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

    test('renderFilterGrid and renderTechFiltersGrid format grids', () => {
        const filterHtml = renderFilterGrid({ minDTE: 30, maxDTE: 45 });
        expect(filterHtml).toContain('Min D T E');
        expect(filterHtml).toContain('30');

        const techHtml = renderTechFiltersGrid({ RSI: { condition: 'OVERSOLD' } });
        expect(techHtml).toContain('RSI');
        expect(techHtml).toContain('Oversold (<30)');
    });

    test('renderFundamentalFiltersGrid formats fundamental grid', () => {
        const fundHtml = renderFundamentalFiltersGrid({ MARKET_CAP: 'market_cap_b > 100' });
        expect(fundHtml).toContain('MARKET_CAP');
        expect(fundHtml).toContain('market_cap_b > 100');
    });

    test('formatTechFilterValue formats various indicator filter shapes without [object Object]', () => {
        // null/empty/primitives
        expect(formatTechFilterValue(null)).toBeNull();
        expect(formatTechFilterValue(undefined)).toBeNull();
        expect(formatTechFilterValue('')).toBeNull();
        expect(formatTechFilterValue(true)).toBe('Yes');
        expect(formatTechFilterValue(false)).toBe('No');
        expect(formatTechFilterValue('OVERSOLD')).toBe('OVERSOLD');
        expect(formatTechFilterValue(42)).toBe('42');

        // array of strings
        expect(formatTechFilterValue(['SMA50 >= SMA200', 'EMA9 >= EMA21'])).toBe('SMA50 >= SMA200, EMA9 >= EMA21');

        // indicator with config and conditions
        const hv = formatTechFilterValue({
            config: { period: 20 },
            conditions: ['HV_RANK >= 25']
        });
        expect(hv).toBe('HV_RANK >= 25 (Period: 20)');
        expect(hv).not.toContain('[object Object]');

        // indicator with condition and default config
        const rsiCross = formatTechFilterValue({
            config: 'default',
            condition: 'BULLISH_CROSSOVER'
        });
        expect(rsiCross).toBe('Bullish Crossover (RSI ↑30)');
        expect(rsiCross).not.toContain('[object Object]');

        // indicator with CUSTOM_RANGE condition object
        const rsiRange = formatTechFilterValue({
            condition: {
                type: 'CUSTOM_RANGE',
                min: 30,
                max: 70
            }
        });
        expect(rsiRange).toBe('Custom Range (30 - 70)');
        expect(rsiRange).not.toContain('[object Object]');

        // indicator with conditions containing object
        const volObj = formatTechFilterValue({
            conditions: [{ type: 'MIN_VOLUME', min: 1000000 }]
        });
        expect(volObj).toBe('MIN_VOLUME (min: 1000000)');
        expect(volObj).not.toContain('[object Object]');

        // indicator with lookbackDays and rules
        const priceDrop = formatTechFilterValue({
            lookbackDays: 5,
            rules: ['PRICE_DROP <= -3']
        });
        expect(priceDrop).toBe('PRICE_DROP <= -3 (Lookback: 5d)');
        expect(priceDrop).not.toContain('[object Object]');

        // arbitrary object fallback
        const customObj = formatTechFilterValue({ foo: 'bar', count: 10 });
        expect(customObj).toBe('foo: bar, count: 10');
        expect(customObj).not.toContain('[object Object]');
    });

    test('renderFilterGrid properly renders technicalFilters block without [object Object]', () => {
        const filterConfig = {
            minDTE: 30,
            maxDTE: 45,
            maxLossLimit: 2000,
            minReturnOnRisk: 24,
            shortLeg: {
                maxDelta: 0.2,
                minOpenInterest: 500
            },
            technicalFilters: {
                HISTORICAL_VOLATILITY: {
                    config: { period: 20 },
                    conditions: ['HV_RANK >= 25']
                },
                RSI: {
                    config: 'default',
                    condition: 'BULLISH_CROSSOVER'
                },
                BOLLINGER_BAND: {
                    config: 'default',
                    condition: 'LOWER_BAND'
                },
                VOLUME: {
                    conditions: ['VOLUME >= 1000000']
                }
            },
            technicalFilterSummary: 'RSI: BULLISH_CROSSOVER | BB: LOWER_BAND | HV_RANK >= 25'
        };

        const html = renderFilterGrid(filterConfig);

        // Technical Filters section should exist
        expect(html).toContain('🔬 Technical Filters');
        expect(html).toContain('Historical Volatility');
        expect(html).toContain('HV_RANK >= 25 (Period: 20)');
        expect(html).toContain('RSI');
        expect(html).toContain('Bullish Crossover (RSI ↑30)');
        expect(html).toContain('Bollinger Band');
        expect(html).toContain('At/below lower band');
        expect(html).toContain('Volume Rules');
        expect(html).toContain('VOLUME >= 1000000');

        // Duplicate summary item in rootHtml should be omitted when detailed technicalFilters exists
        expect(html).not.toContain('<span class="config-item-label" style="color:var(--accent)">🔬 Tech Filters</span>');

        // CRITICAL: MUST NEVER contain [object Object]
        expect(html).not.toContain('[object Object]');
    });

    test('renderFilterGrid skips technicalFilterSummary without rendering fallback', () => {
        const filterConfig = {
            minDTE: 30,
            technicalFilterSummary: 'RSI: BULLISH_CROSSOVER | BB: LOWER_BAND'
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).not.toContain('Tech Filters');
        expect(html).not.toContain('RSI: BULLISH_CROSSOVER');
    });

    test('renderFilterGrid renders string preset for technicalFilters', () => {
        const filterConfig = {
            minDTE: 30,
            technicalFilters: 'oversold'
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).toContain('🔬 Tech Filters (Preset)');
        expect(html).toContain('oversold');
        expect(html).not.toContain('[object Object]');
    });

    test('renderFilterGrid skips earningsFilterExpressions and displays earningsFilters cleanly', () => {
        const filterConfig = {
            minDTE: 25,
            maxDTE: 70,
            earningsFilterExpressions: [
                {
                    operator: 'GREATER_THAN_OR_EQUAL',
                    rightScale: 1,
                    leftVariable: 'DAYS_TO_NEXT_EARNINGS',
                    rightVariable: 'DTE'
                }
            ],
            earningsFilters: {
                conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE']
            }
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).not.toContain('Earnings Filter Expressions');
        expect(html).not.toContain('operator:');
        expect(html).toContain('📅 Earnings Filters');
        expect(html).toContain('DAYS_TO_NEXT_EARNINGS >= DTE');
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

    test('executeSelected submits selected strategies and screeners', async () => {
        document.body.innerHTML = `
            <div id="strategy-checkboxes"><input type="checkbox" value="0" checked data-type="strategy"></div>
            <div id="screener-checkboxes"><input type="checkbox" value="1" checked data-type="screener"></div>
            <button id="execute-btn">Execute</button>
            <div id="progress-container"></div>
        `;

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });
        await executeSelected();
        expect(API.post).toHaveBeenCalledWith('/api/execute', { strategyIndices: [0], screenerIndices: [1] });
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

    test('buildTradeTable renders History column and history icon button', () => {
        const trades = [{ symbol: 'AAPL', returnOnRisk: 12.5, maxLoss: 100, expiryDate: '2026-09-18', dte: 30 }];
        const html = buildTradeTable(trades, 'card-pcs');
        expect(html).toContain('<th>History</th>');
        expect(html).toContain('btn-history-icon');
        expect(html).toContain('🕒');
    });

    test('showTradeHistoryModal renders modal and displays empty state when no historical matches', async () => {
        API.post = jest.fn().mockResolvedValueOnce([]);
        const trade = { symbol: 'AAPL', expiryDate: '2026-09-18' };

        showTradeHistoryModal('pcs-123', trade);
        expect(document.getElementById('history-modal-overlay')).not.toBeNull();
        expect(document.getElementById('historyModal').innerHTML).toContain('AAPL');

        await new Promise(resolve => setTimeout(resolve, 20));
        expect(API.post).toHaveBeenCalledWith('/api/strategies/history/similar-trades', { strategyId: 'pcs', trade: trade, limit: 20 });
        expect(document.getElementById('history-modal-body').innerHTML).toContain('No matching historical trades found');
    });

    test('showTradeHistoryModal renders similar trade results table with Date Found and without History button on API response', async () => {
        const mockMatches = [{ symbol: 'AAPL', returnOnRisk: 14.2, maxLoss: 120, expiryDate: '2026-08-21', dte: 10, foundDate: '2026-08-14' }];
        API.post = jest.fn().mockResolvedValueOnce(mockMatches);
        const tradeStr = JSON.stringify({ symbol: 'AAPL', expiryDate: '2026-09-18' });

        showTradeHistoryModal('pcs-123', tradeStr);
        await new Promise(resolve => setTimeout(resolve, 20));

        const body = document.getElementById('history-modal-body');
        expect(body.innerHTML).toContain('AAPL');
        expect(body.innerHTML).toContain('Date Found');
        expect(body.innerHTML).toContain('2026-08-14');
        expect(body.innerHTML).not.toContain('btn-history-icon');
    });

    test('showTradeHistoryModal handles API error and overlay close click', async () => {
        API.post = jest.fn().mockRejectedValueOnce(new Error('Network failure'));
        const trade = { symbol: 'AAPL' };

        showTradeHistoryModal('pcs-123', trade);
        await new Promise(resolve => setTimeout(resolve, 20));

        expect(document.getElementById('history-modal-body').innerHTML).toContain('Failed to load trade history');

        const overlay = document.getElementById('history-modal-overlay');
        overlay.click();
        expect(document.getElementById('history-modal-overlay')).toBeNull();
    });

    test('term groups render collapsed by default and toggleAllTermGroups expands/collapses all', () => {
        document.body.innerHTML = `
            <div id="options-filter-bar"></div>
            <div class="term-actions-bar" id="term-actions-bar" style="display:none;">
                <button class="btn btn-sm btn-ghost" id="toggle-all-terms-btn" style="display:none;">
                    <span class="card-arrow" id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        const bar = document.getElementById('term-actions-bar');
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: { termType: 'Long' }, trades: [] }
        ];

        renderTermGroups(container, results);

        const btn = document.getElementById('toggle-all-terms-btn');
        const btnText = document.getElementById('text-toggle-all-terms');
        const btnArrow = document.getElementById('arrow-toggle-all-terms');
        const bodies = container.querySelectorAll('.term-group-body');

        expect(btn.style.display).toBe('inline-flex');
        expect(bar.style.display).toBe('flex');
        expect(btnText.textContent).toBe('Expand All');
        expect(btnArrow.classList.contains('open')).toBe(false);
        expect(bodies.length).toBe(2);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));

        // Single click toggle expands all
        toggleAllTermGroups(undefined, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(false));
        expect(btnText.textContent).toBe('Collapse All');
        expect(btnArrow.classList.contains('open')).toBe(true);

        // Single click toggle collapses all
        toggleAllTermGroups(undefined, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));
        expect(btnText.textContent).toBe('Expand All');
        expect(btnArrow.classList.contains('open')).toBe(false);

        // Explicit expand all
        toggleAllTermGroups(true, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(false));
        expect(btnText.textContent).toBe('Collapse All');

        // Explicit collapse all
        toggleAllTermGroups(false, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));
        expect(btnText.textContent).toBe('Expand All');
    });

    test('updateToggleAllTermsButtonState responds to manual individual group clicks', () => {
        document.body.innerHTML = `
            <div id="term-actions-bar" style="display:none;">
                <button id="toggle-all-terms-btn" style="display:none;">
                    <span id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: { termType: 'Long' }, trades: [] }
        ];

        renderTermGroups(container, results);

        const btnText = document.getElementById('text-toggle-all-terms');
        const headers = container.querySelectorAll('.term-group-header');

        // Click first header to expand 1 group (partial expansion)
        headers[0].click();
        expect(btnText.textContent).toBe('Expand All');

        // Click second header to expand all groups
        headers[1].click();
        expect(btnText.textContent).toBe('Collapse All');

        // Click second header again to collapse 1 group
        headers[1].click();
        expect(btnText.textContent).toBe('Expand All');
    });

    test('updateToggleAllTermsButtonState hides button when container is empty', () => {
        document.body.innerHTML = `
            <div id="term-actions-bar" style="display:flex;">
                <button id="toggle-all-terms-btn" style="display:inline-flex;">
                    <span id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        updateToggleAllTermsButtonState(container);
        expect(document.getElementById('toggle-all-terms-btn').style.display).toBe('none');
        expect(document.getElementById('term-actions-bar').style.display).toBe('none');
    });

    describe('computeTermDteRange & DTE header display', () => {
        test('computeTermDteRange returns empty string when no DTE filter exists', () => {
            expect(computeTermDteRange([])).toBe('');
            expect(computeTermDteRange([{ strategyName: 'S1' }])).toBe('');
            expect(computeTermDteRange([{ strategyName: 'S1', filterConfig: {} }])).toBe('');
        });

        test('computeTermDteRange formats unbounded range (e.g. Extra Long Term 300+)', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 300'] } },
                { filterConfig: JSON.stringify({ conditions: ['DTE >= 330'] }) }
            ];
            expect(computeTermDteRange(results)).toBe('300+');
        });

        test('computeTermDteRange formats bounded range across multiple strategies (e.g. Medium Term 40 - 185)', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 55', 'DTE <= 185'] } },
                { filterConfig: { conditions: ['DTE >= 40', 'DTE <= 65'] } }
            ];
            expect(computeTermDteRange(results)).toBe('40 - 185');
        });

        test('computeTermDteRange formats targetDTE correctly', () => {
            const results = [
                { filterConfig: { targetDTE: 30 } }
            ];
            expect(computeTermDteRange(results)).toBe('30');
        });

        test('computeTermDteRange formats mixed targetDTE and condition DTE bounds', () => {
            const results = [
                { filterConfig: { targetDTE: 30 } },
                { filterConfig: { conditions: ['DTE >= 25', 'DTE <= 50'] } }
            ];
            expect(computeTermDteRange(results)).toBe('25 - 50');
        });

        test('computeTermDteRange formats 0-DTE Daily correctly', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 0', 'DTE <= 1'] } }
            ];
            expect(computeTermDteRange(results)).toBe('0 - 1');
        });

        test('computeTermDteRange parses DTE bounds from unified conditions array', () => {
            expect(computeTermDteRange([
                { filterConfig: { conditions: ['DTE >= 25', 'DTE <= 50', 'MAX_LOSS <= 1000'] } }
            ])).toBe('25 - 50');
            expect(computeTermDteRange([
                { filterConfig: { conditions: ['DTE == 30'] } }
            ])).toBe('30');
        });

        test('renderTermGroups renders term DTE range in header', () => {
            const container = document.createElement('div');
            const results = [
                { strategyName: 'LEAP', filterConfig: { termType: 'Extra Long Term', conditions: ['DTE >= 300'] }, trades: [] },
                { strategyName: 'PCS', filterConfig: { termType: 'Medium Term', conditions: ['DTE >= 55', 'DTE <= 185'] }, trades: [] },
                { strategyName: 'IC', filterConfig: { termType: 'Medium Term', conditions: ['DTE >= 40', 'DTE <= 65'] }, trades: [] }
            ];

            renderTermGroups(container, results);

            const groups = container.querySelectorAll('.term-group');
            expect(groups.length).toBe(2);

            // Group 0: Extra Long Term
            const group0Label = groups[0].querySelector('.term-group-label').textContent;
            const group0Dte = groups[0].querySelector('.term-group-dte').textContent;
            expect(group0Label).toBe('Extra Long Term');
            expect(group0Dte).toBe('| 300+');

            // Group 1: Medium Term
            const group1Label = groups[1].querySelector('.term-group-label').textContent;
            const group1Dte = groups[1].querySelector('.term-group-dte').textContent;
            expect(group1Label).toBe('Medium Term');
            expect(group1Dte).toBe('| 40 - 185');
        });
    });

    describe('Configurable Strategy Columns & LONG_CALL_LEAP Cost Savings', () => {
        beforeEach(() => {
            window.strategyColumnsConfig = null;
            window.tableSortState = {};
            window.tradeDataMap = {};
            window.tradeStrategyTypeMap = {};
        });

        test('getTradeCostSavings returns numeric costSavingsPercent from trade', () => {
            expect(getTradeCostSavings({ costSavingsPercent: 18.5 })).toBe(18.5);
            expect(getTradeCostSavings({ costSavingsPercent: -22.3 })).toBe(-22.3);
            expect(getTradeCostSavings({ costSavingsPercent: 0 })).toBe(0);
        });

        test('getTradeCostSavings falls back to regex matching from tradeDetails', () => {
            const trade = { tradeDetails: 'Cost (Opt/Stock): $12.50 / $45.00 (27.8% cheaper)' };
            expect(getTradeCostSavings(trade)).toBe(27.8);
            expect(getTradeCostSavings({})).toBeNull();
        });

        test('getTradeColumns returns default columns without costSavings for standard strategies', () => {
            const defaultCols = getTradeColumns('PUT_CREDIT_SPREAD');
            const keys = defaultCols.map(c => c.key);
            expect(keys).toContain('ticker');
            expect(keys).toContain('company');
            expect(keys).toContain('breakeven');
            expect(keys).toContain('ror');
            expect(keys).not.toContain('costSavings');
        });

        test('getTradeColumns dynamically resolves strategy columns from loaded config', () => {
            window.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'company', 'price', 'costSavings']
            };
            const leapCols = getTradeColumns('LONG_CALL_LEAP');
            const keys = leapCols.map(c => c.key);
            expect(keys).toEqual(['ticker', 'company', 'price', 'costSavings']);
            expect(keys).not.toContain('ror');
        });

        test('getTradeColumns respects dynamic window.strategyColumnsConfig', () => {
            window.strategyColumnsConfig = {
                default: ['ticker', 'price'],
                CUSTOM_STRAT: ['ticker', 'breakeven', 'costSavings']
            };

            const customCols = getTradeColumns('CUSTOM_STRAT');
            expect(customCols.map(c => c.key)).toEqual(['ticker', 'breakeven', 'costSavings']);

            const fallbackCols = getTradeColumns('UNKNOWN_STRAT');
            expect(fallbackCols.map(c => c.key)).toEqual(['ticker', 'price']);
        });

        test('buildTradeTable renders columns dynamically based on loaded strategyColumnsConfig', () => {
            window.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'price', 'costSavings']
            };
            const leapTrades = [
                {
                    symbol: 'MSFT',
                    strategyType: 'LONG_CALL_LEAP',
                    costSavingsPercent: 35.5,
                    underlyingPrice: 420.0,
                    returnOnRisk: 0,
                    maxLoss: 5000,
                    dte: 400
                }
            ];

            const leapHtml = buildTradeTable(leapTrades, 'card-leap', 'LONG_CALL_LEAP', false, 'LONG_CALL_LEAP');
            expect(leapHtml).toContain('Savings %');
            expect(leapHtml).toContain('35.5%');
            expect(leapHtml).not.toContain('ROR%');

            const pcsTrades = [
                {
                    symbol: 'AAPL',
                    strategyType: 'PUT_CREDIT_SPREAD',
                    underlyingPrice: 150.0,
                    returnOnRisk: 15.0,
                    maxLoss: 100,
                    dte: 30
                }
            ];

            const pcsHtml = buildTradeTable(pcsTrades, 'card-pcs', 'PUT_CREDIT_SPREAD', false, 'PUT_CREDIT_SPREAD');
            expect(pcsHtml).not.toContain('Savings %');
        });

        test('handleTableSort sorts costSavings column properly', () => {
            window.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'costSavings']
            };
            const cardId = 'test-leap-sort';
            const trades = [
                { symbol: 'LOW', costSavingsPercent: 10.0 },
                { symbol: 'HIGH', costSavingsPercent: 45.0 },
                { symbol: 'MID', costSavingsPercent: 25.0 }
            ];
            window.tradeDataMap[cardId] = [...trades];
            window.tradeStrategyTypeMap[cardId] = 'LONG_CALL_LEAP';

            document.body.innerHTML = `<div id="content-${cardId}"></div>`;

            // Sort asc
            handleTableSort(cardId, 'costSavings');
            const sortedDataAsc = window.tradeDataMap[cardId];
            expect(window.tableSortState[cardId].direction).toBe('asc');

            // Sort desc
            handleTableSort(cardId, 'costSavings');
            expect(window.tableSortState[cardId].direction).toBe('desc');
            const content = document.getElementById(`content-${cardId}`).innerHTML;
            expect(content).toContain('Savings %');
        });
    });

    describe('Execute All Common Orchestrator', () => {
        beforeEach(() => {
            document.body.innerHTML = '';
            jest.restoreAllMocks();
            window.cancellationRequested = false;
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
            const toastSpy = jest.spyOn(window, 'showToast').mockImplementation(() => {});
            await executeAllCustomCards({
                containerId: 'test-container',
                isProgressActiveFn: () => true
            });
            expect(toastSpy).toHaveBeenCalledWith('An execution is already in progress', 'info');
        });

        test('executeAllCustomCards handles missing container or empty cards', async () => {
            const toastSpy = jest.spyOn(window, 'showToast').mockImplementation(() => {});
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

            global.API = {
                post: jest.fn().mockResolvedValue({ message: 'Batch started' })
            };
            global.startTimer = jest.fn();
            global.stopTimer = jest.fn();
            global.pollUntilComplete = jest.fn().mockResolvedValue();

            const buildRequestFn = jest.fn((card, btn) => ({ id: btn.dataset.resultId }));
            const reloadResultsFn = jest.fn().mockResolvedValue();
            const toastSpy = jest.spyOn(window, 'showToast').mockImplementation(() => {});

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
            expect(global.API.post).toHaveBeenCalledWith('/api/execute/custom/batch', [
                { id: 'strat-1' },
                { id: 'strat-2' }
            ]);
            expect(global.pollUntilComplete).toHaveBeenCalled();
            expect(global.stopTimer).toHaveBeenCalled();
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

            global.API = {
                post: jest.fn().mockRejectedValue(new Error('Server unavailable'))
            };

            const buildRequestFn = jest.fn(() => ({ id: 'strat-1' }));
            const reloadResultsFn = jest.fn();
            const toastSpy = jest.spyOn(window, 'showToast').mockImplementation(() => {});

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
            const toastSpy = jest.spyOn(window, 'showToast').mockImplementation(() => {});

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

    describe('Shared Results Filter Bar Component', () => {
        test('createFilterBarConfig builds standard IDs with and without date support', () => {
            const customCfg = createFilterBarConfig('custom-options', 'custom-results', true);
            expect(customCfg.barId).toBe('custom-options-filter-bar');
            expect(customCfg.dateGroupId).toBe('custom-options-filter-date-group');
            expect(customCfg.containerId).toBe('custom-results');
            expect(customCfg.supportsDate).toBe(true);

            const screenerCfg = createFilterBarConfig('screeners', 'screener-results-container', false);
            expect(screenerCfg.dateGroupId).toBeNull();
            expect(screenerCfg.dateInputId).toBeNull();
            expect(screenerCfg.supportsDate).toBe(false);
        });

        test('initResultsFilterBars mounts options, custom-options, and screeners filter bars without duplication', () => {
            document.body.innerHTML = `
                <div id="options-filter-bar" class="results-filter-bar" data-results-filter="options" style="display:none;"></div>
                <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options" style="display:none;"></div>
                <div id="screeners-filter-bar" class="results-filter-bar" data-results-filter="screeners" style="display:none;"></div>
            `;

            initResultsFilterBars();
            // Second call should be idempotent
            initResultsFilterBars();

            const customCol = document.getElementById('custom-options-filter-column');
            expect(customCol).not.toBeNull();
            expect(Array.from(customCol.options).map(o => o.value)).toEqual(['ticker', 'expiry']);
            expect(document.getElementById('custom-options-filter-date-group')).not.toBeNull();
            const customInput = document.getElementById('custom-options-filter-text');
            expect(customInput.getAttribute('autocorrect')).toBe('off');
            expect(customInput.getAttribute('spellcheck')).toBe('false');

            const screenerCol = document.getElementById('screeners-filter-column');
            expect(screenerCol).not.toBeNull();
            expect(Array.from(screenerCol.options).map(o => o.value)).toEqual(['ticker']);
            expect(document.getElementById('screeners-filter-date-group')).toBeNull();

            expect(renderResultsFilterBar('unknown-prefix')).toBeNull();
        });

        test('handleFilterInputKeydown ignores IME composition Enter and triggers filter on regular Enter', () => {
            document.body.innerHTML = `
                <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options"></div>
                <div id="custom-results"></div>
            `;
            initResultsFilterBars();
            const input = document.getElementById('custom-options-filter-text');
            input.value = 'AAPL';

            const summary = document.getElementById('custom-options-filter-summary');

            // IME composing Enter should be ignored
            handleFilterInputKeydown({ key: 'Enter', isComposing: true, preventDefault: jest.fn() }, 'custom-options');
            expect(summary.innerHTML).toBe('');

            // Safari keyCode 229 fallback should be ignored
            handleFilterInputKeydown({ key: 'Enter', isComposing: false, keyCode: 229, preventDefault: jest.fn() }, 'custom-options');
            expect(summary.innerHTML).toBe('');

            // Regular Enter triggers filter
            const preventDefault = jest.fn();
            handleFilterInputKeydown({ key: 'Enter', isComposing: false, keyCode: 13, preventDefault }, 'custom-options');
            expect(preventDefault).toHaveBeenCalled();
            expect(summary.innerHTML).toContain('No matches found');
        });

        test('applyDashboardFilter filters multi-expiry rows of the same ticker independently using row data-expiry', () => {
            document.body.innerHTML = `
                <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options"></div>
                <div id="custom-results"></div>
            `;
            initResultsFilterBars();

            const container = document.getElementById('custom-results');
            const card = buildResultCard({
                strategyId: '501',
                strategyName: 'AAPL Multi Expiry PCS',
                tradesFound: 2,
                trades: [
                    { symbol: 'AAPL', expiryDate: '2026-12-18', dte: 24, returnOnRisk: 12, maxLoss: 400, legs: [] },
                    { symbol: 'AAPL', expiryDate: '2027-02-19', dte: 87, returnOnRisk: 18, maxLoss: 400, legs: [] }
                ]
            }, 'Custom');
            container.appendChild(card);

            const colSelect = document.getElementById('custom-options-filter-column');
            colSelect.value = 'expiry';
            onFilterColumnChange('custom-options');

            document.getElementById('custom-options-filter-date-mode').value = 'before';
            document.getElementById('custom-options-filter-date').value = '2026-12-31';

            applyDashboardFilter('custom-options');

            const rows = card.querySelectorAll('tbody .trade-row');
            expect(rows.length).toBe(2);
            expect(rows[0].classList.contains('filter-match')).toBe(true);
            expect(rows[0].classList.contains('filter-hidden')).toBe(false);
            expect(rows[1].classList.contains('filter-match')).toBe(false);
            expect(rows[1].classList.contains('filter-hidden')).toBe(true);
            expect(document.getElementById('custom-options-filter-summary').textContent).toContain('1 match across 1 strategy.');
        });

        test('Dashboard: sorting any column retains ticker search results and Clear restores all rows', () => {
            document.body.innerHTML = `
                <div id="options-filter-bar" class="results-filter-bar" data-results-filter="options"></div>
                <div id="results-container"></div>
            `;
            initResultsFilterBars();

            const container = document.getElementById('results-container');
            const card = buildResultCard({
                strategyId: 'pcs-dash',
                strategyName: 'PCS Dashboard',
                tradesFound: 4,
                trades: [
                    { symbol: 'AAPL', expiryDate: '2026-12-18', dte: 30, returnOnRisk: 18, maxLoss: 500, legs: [] },
                    { symbol: 'MSFT', expiryDate: '2026-12-18', dte: 30, returnOnRisk: 25, maxLoss: 400, legs: [] },
                    { symbol: 'AAPL', expiryDate: '2027-01-15', dte: 58, returnOnRisk: 12, maxLoss: 300, legs: [] },
                    { symbol: 'NVDA', expiryDate: '2026-12-18', dte: 30, returnOnRisk: 30, maxLoss: 600, legs: [] }
                ]
            }, 'Standard');
            container.appendChild(card);

            document.getElementById('options-filter-text').value = 'AAPL';
            applyDashboardFilter('options');

            // Sort ascending by ROR%
            handleTableSort('pcs-dash', 'ror');
            let visibleRows = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'));
            let hiddenRows = Array.from(card.querySelectorAll('tbody .trade-row.filter-hidden'));
            expect(visibleRows.length).toBe(2);
            expect(hiddenRows.length).toBe(2);
            expect(visibleRows.every(r => r.dataset.symbol === 'AAPL' && r.classList.contains('filter-match'))).toBe(true);
            expect(visibleRows.map(r => r.dataset.expiry)).toEqual(['2027-01-15', '2026-12-18']);
            expect(card.querySelector('th[data-sort-key="ror"]').getAttribute('aria-sort')).toBe('ascending');

            // Sort descending by ROR%
            handleTableSort('pcs-dash', 'ror');
            visibleRows = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'));
            expect(visibleRows.length).toBe(2);
            expect(visibleRows.map(r => r.dataset.expiry)).toEqual(['2026-12-18', '2027-01-15']);
            expect(card.querySelector('th[data-sort-key="ror"]').getAttribute('aria-sort')).toBe('descending');

            // 3rd click resets sort order while still keeping filter active
            handleTableSort('pcs-dash', 'ror');
            visibleRows = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'));
            expect(visibleRows.length).toBe(2);
            expect(visibleRows.map(r => r.dataset.expiry)).toEqual(['2026-12-18', '2027-01-15']);
            expect(card.querySelector('th[data-sort-key="ror"]').getAttribute('aria-sort')).toBeNull();

            // Clear restores all 4 rows
            clearDashboardFilter('options');
            expect(card.querySelectorAll('tbody .trade-row.filter-hidden').length).toBe(0);
            expect(card.querySelectorAll('tbody .trade-row').length).toBe(4);
        });

        test('Execute Strategy: sorting any column retains expiry date search results across multi-expiry rows', () => {
            document.body.innerHTML = `
                <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options"></div>
                <div id="custom-results"></div>
            `;
            initResultsFilterBars();

            const container = document.getElementById('custom-results');
            const card = buildResultCard({
                strategyId: '601',
                strategyName: 'Custom Multi Expiry PCS',
                tradesFound: 3,
                trades: [
                    { symbol: 'MSFT', expiryDate: '2026-12-18', dte: 24, returnOnRisk: 14, maxLoss: 500, legs: [] },
                    { symbol: 'AAPL', expiryDate: '2027-02-19', dte: 87, returnOnRisk: 22, maxLoss: 450, legs: [] },
                    { symbol: 'AAPL', expiryDate: '2026-12-11', dte: 17, returnOnRisk: 10, maxLoss: 350, legs: [] }
                ]
            }, 'Custom');
            container.appendChild(card);

            const colSelect = document.getElementById('custom-options-filter-column');
            colSelect.value = 'expiry';
            onFilterColumnChange('custom-options');
            document.getElementById('custom-options-filter-date-mode').value = 'before';
            document.getElementById('custom-options-filter-date').value = '2026-12-31';
            applyDashboardFilter('custom-options');

            // Sort by ticker ascending -> AAPL (2026-12-11) before MSFT (2026-12-18); AAPL (2027-02-19) remains hidden
            handleTableSort('601', 'ticker');
            let visibleRows = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'));
            let hiddenRows = Array.from(card.querySelectorAll('tbody .trade-row.filter-hidden'));
            expect(visibleRows.length).toBe(2);
            expect(hiddenRows.length).toBe(1);
            expect(hiddenRows[0].dataset.expiry).toBe('2027-02-19');
            expect(visibleRows.map(r => `${r.dataset.symbol}:${r.dataset.expiry}`)).toEqual([
                'AAPL:2026-12-11',
                'MSFT:2026-12-18'
            ]);

            // Sort by maxLoss descending -> MSFT (500) before AAPL (350); 2027-02-19 still hidden
            handleTableSort('601', 'maxLoss');
            handleTableSort('601', 'maxLoss');
            visibleRows = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'));
            expect(visibleRows.map(r => r.dataset.symbol)).toEqual(['MSFT', 'AAPL']);
            expect(card.querySelectorAll('tbody .trade-row.filter-hidden').length).toBe(1);

            // Clear restores all 3 rows
            clearDashboardFilter('custom-options');
            expect(card.querySelectorAll('tbody .trade-row.filter-hidden').length).toBe(0);
            expect(card.querySelectorAll('tbody .trade-row').length).toBe(3);
        });

        test('Screeners & fallback re-render: sorting retains active search results', () => {
            document.body.innerHTML = `
                <div id="screeners-filter-bar" class="results-filter-bar" data-results-filter="screeners"></div>
                <div id="screener-results-container"></div>
            `;
            initResultsFilterBars();

            const container = document.getElementById('screener-results-container');
            const card = buildScreenerCard({
                screenerId: 'scr-1',
                screenerName: 'RSI Oversold',
                resultsFound: 3,
                results: [
                    { symbol: 'AAPL', currentPrice: 180, rsi: 28 },
                    { symbol: 'AMZN', currentPrice: 190, rsi: 24 },
                    { symbol: 'MSFT', currentPrice: 410, rsi: 29 }
                ]
            });
            container.appendChild(card);

            document.getElementById('screeners-filter-text').value = 'A';
            applyDashboardFilter('screeners');

            handleTableSort('scr-1', 'rsi');
            const visibleSymbols = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'))
                .map(r => r.querySelector('td strong').textContent);
            expect(visibleSymbols).toEqual(['AMZN', 'AAPL']);
            expect(card.querySelectorAll('tbody .trade-row.filter-hidden').length).toBe(1);

            // Simulate fallback path where rows have no data-row-index
            card.querySelectorAll('tbody .trade-row').forEach(r => delete r.dataset.rowIndex);
            handleTableSort('scr-1', 'rsi');
            const visibleSymbolsDesc = Array.from(card.querySelectorAll('tbody .trade-row:not(.filter-hidden)'))
                .map(r => r.querySelector('td strong').textContent);
            expect(visibleSymbolsDesc).toEqual(['AAPL', 'AMZN']);
            expect(card.querySelectorAll('tbody .trade-row.filter-hidden').length).toBe(1);
        });

        test('formatExpectedMoveDetail and row click Trade Details display Expected Move without duplication', () => {
            expect(formatExpectedMoveDetail(null)).toBe('');
            expect(formatExpectedMoveDetail({
                expectedMoveLowerPrice: 475,
                expectedMoveUpperPrice: 525,
                expectedMoveUpsideDollars: 25,
                expectedMoveDownsideDollars: 25,
                expectedMoveUpsidePct: 5,
                expectedMoveDownsidePct: 5,
                expectedMoveTier: 'Tier 1'
            })).toBe('EM (1σ, Tier 1): $475.00 – $525.00 (±$25.00 / ±5.00%)');

            expect(formatExpectedMoveDetail({
                expectedMoveLowerPrice: 410,
                expectedMoveUpperPrice: 610,
                expectedMoveUpsideDollars: 110,
                expectedMoveDownsideDollars: 90,
                expectedMoveUpsidePct: 22,
                expectedMoveDownsidePct: 18,
                expectedMoveTier: 'LEAPS',
                expectedMoveReason: 'LEAPS geometric lognormal model (DTE > 365)'
            })).toBe('EM (1σ, LEAPS): $410.00 – $610.00 (-$90.00 / +$110.00, -18.00% / +22.00%)\nEM tier selection notes: LEAPS geometric lognormal model (DTE > 365)');

            document.body.innerHTML = '<div id="results-container"></div>';
            API.get = jest.fn().mockResolvedValue({
                currentIV: 20.0,
                ivRank: 50.0,
                ivPercentile: 55.0,
                minIV: 12.0,
                maxIV: 35.0
            });
            global.API = API;
            initTradeRowClicks();

            const card = buildResultCard({
                strategyId: 'ic-em-1',
                strategyName: 'Iron Condor',
                tradesFound: 1,
                trades: [{
                    symbol: 'SPY',
                    underlyingPrice: 500,
                    expiryDate: '2026-12-26',
                    dte: 30,
                    netCredit: 200,
                    maxLoss: 300,
                    returnOnRisk: 66.7,
                    breakEvenPrice: 471,
                    breakEvenPercent: 5.8,
                    upperBreakEvenPrice: 529,
                    upperBreakEvenPercent: 5.8,
                    expectedMoveLowerPrice: 475,
                    expectedMoveUpperPrice: 525,
                    expectedMoveUpsideDollars: 25,
                    expectedMoveDownsideDollars: 25,
                    expectedMoveUpsidePct: 5,
                    expectedMoveDownsidePct: 5,
                    expectedMoveTier: 'Tier 1',
                    expectedMoveReason: 'Tier 1 5-strike blend (60/30/10)',
                    tradeDetails: 'SELL 473 PUT\nBE: $471.00 | Upper BE: $529.00',
                    legs: []
                }, {
                    symbol: 'QQQ',
                    underlyingPrice: 400,
                    expiryDate: '2026-12-26',
                    dte: 30,
                    netCredit: 150,
                    maxLoss: 350,
                    returnOnRisk: 42.9,
                    breakEvenPrice: 375,
                    breakEvenPercent: 6.25,
                    expectedMoveLowerPrice: 380,
                    expectedMoveUpperPrice: 420,
                    expectedMoveUpsideDollars: 20,
                    expectedMoveDownsideDollars: 20,
                    expectedMoveUpsidePct: 5,
                    expectedMoveDownsidePct: 5,
                    expectedMoveTier: 'Tier 2',
                    expectedMoveReason: 'Tier 1 skipped: earnings within 10 days; Fallback to Tier 2 (0.85x ATM straddle)',
                    tradeDetails: 'SELL 380 PUT\nEM (1σ, Tier 2): $380.00 – $420.00 (±$20.00 / ±5.00%)',
                    legs: []
                }]
            });
            document.getElementById('results-container').appendChild(card);

            const rows = card.querySelectorAll('tbody tr.trade-row');
            rows[0].click();

            let detailBody = card.querySelector('.trade-detail-body');
            expect(detailBody).not.toBeNull();
            expect(detailBody.textContent).toContain('EM (1σ, Tier 1): $475.00 – $525.00 (±$25.00 / ±5.00%)');
            expect(detailBody.textContent).toContain('EM tier selection notes: Tier 1 5-strike blend (60/30/10)');

            rows[1].click();
            detailBody = card.querySelector('.trade-detail-body');
            expect(detailBody.textContent).toContain('EM (1σ, Tier 2): $380.00 – $420.00 (±$20.00 / ±5.00%)');
            expect(detailBody.textContent).toContain('EM tier selection notes: Tier 1 skipped: earnings within 10 days; Fallback to Tier 2 (0.85x ATM straddle)');
            expect(detailBody.textContent.match(/EM \(1σ/g).length).toBe(1);
        });
    });
});


