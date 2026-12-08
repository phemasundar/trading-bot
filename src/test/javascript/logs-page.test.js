const executionStream = require('../../main/resources/static/js/core/execution-stream');
const {
    handleLogSort,
    initLogsPage,
    startLogPolling,
    stopLogPolling,
    applyLogStatusUpdate,
    loadLogs,
    clearLogs,
    isStockLevelEntry,
    aggregateStockScreening,
    renderStockScreeningSection,
    renderStrategyGroupContent,
    renderLogGroups,
    renderLogSymbolGroups,
    renderLogSymbolContent,
    renderLogFilterRow,
    toggleLogGroup,
    focusSymbol,
    fetchAndRenderMarketStatus,
    appState,
    API
} = require('../../main/resources/static/app');

describe('Logs Page Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.logSortColumn = null;
        appState.logSortAsc = true;
    });

    test('handleLogSort toggles sort column and direction', () => {
        document.body.innerHTML = '<div id="logsContainer"></div>';
        const dummyEvent = { stopPropagation: jest.fn() };
        handleLogSort('filterStage', dummyEvent);
        expect(appState.logSortColumn).toBe('filterStage');
        expect(appState.logSortAsc).toBe(true);

        handleLogSort('filterStage', dummyEvent);
        expect(appState.logSortAsc).toBe(false);

        handleLogSort('filterStage', dummyEvent);
        expect(appState.logSortColumn).toBeNull();
    });

    test('loadLogs populates log groups or displays empty state', async () => {
        document.body.innerHTML = '<div id="logsContainer"></div><div id="logsEmpty"></div>';
        const logs = [
            { strategyName: 'Short PCS', symbol: 'AAPL', expiry: '2026-04-17', filterStage: 'Delta Filter', tradesIn: 10, tradesOut: 2 }
        ];

        API.get = jest.fn().mockResolvedValueOnce(logs);
        await loadLogs();
        const container = document.getElementById('logsContainer');
        expect(container.innerHTML).toContain('Short PCS');
        expect(container.innerHTML).toContain('AAPL');

        API.get = jest.fn().mockResolvedValueOnce([]);
        await loadLogs();
        expect(document.getElementById('logsEmpty').style.display).toBe('flex');
    });

    test('clearLogs posts clear command and reloads logs', async () => {
        document.body.innerHTML = '<div id="logsContainer"></div><div id="logsEmpty"></div>';
        API.post = jest.fn().mockResolvedValueOnce({ success: true });
        API.get = jest.fn().mockResolvedValueOnce([]);
        await clearLogs();
        expect(API.post).toHaveBeenCalledWith('/api/filter-logs/clear');
    });

    test('toggleLogGroup toggles open class on body and arrow', () => {
        document.body.innerHTML = `
            <div id="arrow-test-group"></div>
            <div id="test-group"></div>
        `;
        toggleLogGroup('test-group');
        expect(document.getElementById('test-group').classList.contains('open')).toBe(true);
        expect(document.getElementById('arrow-test-group').classList.contains('open')).toBe(true);

        toggleLogGroup('test-group');
        expect(document.getElementById('test-group').classList.contains('open')).toBe(false);
    });

    test('renderLogSymbolContent with per-expiry and symbol-level entries', () => {
        const otherEntries = [
            { filterStage: 'Historical Volatility', tradesIn: 100, tradesOut: 80 }
        ];
        const byExpiry = {
            '2026-04-17': [
                { filterStage: 'Generated Candidates', tradesIn: 50, tradesOut: 50 },
                { filterStage: 'Delta Filter', tradesIn: 50, tradesOut: 10 }
            ]
        };
        const html = renderLogSymbolContent(otherEntries, byExpiry, 'pcs', 'aapl', new Set());
        expect(html).toContain('Expiry: 2026-04-17');
        expect(html).toContain('Other (symbol-level)');
        expect(html).not.toContain('log-reduction');
        expect(html).not.toContain('% filtered');
    });

    test('renderLogSymbolGroups correctly sums trades across expiries and excludes filtered percentage', () => {
        const entries = [
            { strategyName: 'Bullish ZEBRA', symbol: 'AAPL', expiry: '2026-11-06', filterStage: 'Generated Candidates', tradesIn: 1830, tradesOut: 1830 },
            { strategyName: 'Bullish ZEBRA', symbol: 'AAPL', expiry: '2026-11-06', filterStage: 'Delta Filter', tradesIn: 1830, tradesOut: 3 },
            { strategyName: 'Bullish ZEBRA', symbol: 'AAPL', expiry: '2026-11-13', filterStage: 'Generated Candidates', tradesIn: 1830, tradesOut: 1830 },
            { strategyName: 'Bullish ZEBRA', symbol: 'AAPL', expiry: '2026-11-13', filterStage: 'Delta Filter', tradesIn: 1830, tradesOut: 0 },
            { strategyName: 'Bullish ZEBRA', symbol: 'AAPL', expiry: null, filterStage: 'Earnings Filter', tradesIn: 1, tradesOut: 1 }
        ];

        const html = renderLogSymbolGroups(entries, 'Bullish ZEBRA', new Set(), new Set());
        expect(html).toContain('3 trades remaining');
        expect(html).not.toContain('0 trades remaining');
        expect(html).not.toContain('log-reduction');
        expect(html).not.toContain('% filtered');
    });

    test('renderLogFilterRow renders details under filter stage when provided', () => {
        const rowWithDetails = renderLogFilterRow({
            filterStage: 'IV Percentile Filter',
            details: 'IV Percentile: 75.0% [bounds: 25.0 - 75.0]',
            tradesIn: 1,
            tradesOut: 1
        });
        expect(rowWithDetails).toContain('IV Percentile Filter');
        expect(rowWithDetails).toContain('log-entry-details');
        expect(rowWithDetails).toContain('IV Percentile: 75.0% [bounds: 25.0 - 75.0]');

        const rowWithoutDetails = renderLogFilterRow({
            filterStage: 'Delta Filter',
            tradesIn: 10,
            tradesOut: 5
        });
        expect(rowWithoutDetails).toContain('Delta Filter');
        expect(rowWithoutDetails).not.toContain('log-entry-details');
    });

    test('isStockLevelEntry accurately identifies stock vs option filter entries', () => {
        expect(isStockLevelEntry({ filterStage: 'Technical: HV_RANK >= 25', expiry: null })).toBe(true);
        expect(isStockLevelEntry({ filterStage: 'Fundamental: PE_RATIO < 20', expiry: null })).toBe(true);
        expect(isStockLevelEntry({ filterStage: 'Technical Data Error', expiry: null })).toBe(true);
        expect(isStockLevelEntry({ filterStage: 'IV_RANK >= 30', expiry: null })).toBe(true);
        expect(isStockLevelEntry({ filterStage: 'Quote Data Missing', expiry: null })).toBe(true);

        // Option levels or entries with expiry must return false
        expect(isStockLevelEntry({ filterStage: 'Technical: HV_RANK >= 25', expiry: '2026-04-17' })).toBe(false);
        expect(isStockLevelEntry({ filterStage: 'Delta Filter', expiry: null })).toBe(false);
        expect(isStockLevelEntry({ filterStage: 'Generated Candidates', expiry: '2026-04-17' })).toBe(false);
        expect(isStockLevelEntry({ filterStage: 'targetDTE = 30', expiry: null })).toBe(false);
    });

    test('aggregateStockScreening correctly calculates funnel metrics, qualified and eliminated symbols', () => {
        const stockEntries = [
            { symbol: 'NVDA', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 5.4 (target: 25.0)', tradesIn: 1, tradesOut: 0 },
            { symbol: 'AAPL', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 23.1 (target: 25.0)', tradesIn: 1, tradesOut: 0 },
            { symbol: 'AMD', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 35.0 (target: 25.0)', tradesIn: 1, tradesOut: 1 },
            { symbol: 'AMD', filterStage: 'Technical: RSI <= 70', details: 'RSI: 55.0 (target: <= 70)', tradesIn: 1, tradesOut: 1 },
            { symbol: 'MSFT', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 28.0 (target: 25.0)', tradesIn: 1, tradesOut: 1 },
            { symbol: 'MSFT', filterStage: 'Technical: RSI <= 70', details: 'RSI: 75.0 (target: <= 70)', tradesIn: 1, tradesOut: 0 }
        ];

        const result = aggregateStockScreening(stockEntries);
        expect(result.totalEvaluated).toBe(4);
        expect(result.qualifiedSymbols).toEqual(['AMD']);
        expect(result.eliminatedList).toHaveLength(3);

        const nvdaElim = result.eliminatedList.find(e => e.symbol === 'NVDA');
        expect(nvdaElim.details).toBe('HV_RANK: 5.4 (target: 25.0)');

        const msftElim = result.eliminatedList.find(e => e.symbol === 'MSFT');
        expect(msftElim.stage).toBe('Technical: RSI <= 70');

        // Check stage aggregations
        expect(result.stages).toHaveLength(2);
        expect(result.stages[0].filterStage).toBe('Technical: HV_RANK >= 25');
        expect(result.stages[0].tradesIn).toBe(4);
        expect(result.stages[0].tradesOut).toBe(2);

        expect(result.stages[1].filterStage).toBe('Technical: RSI <= 70');
        expect(result.stages[1].tradesIn).toBe(2);
        expect(result.stages[1].tradesOut).toBe(1);
    });

    test('renderLogGroups renders stock screening funnel and isolates options to qualified symbols', () => {
        const container = document.createElement('div');
        const entries = [
            // NVDA fails technical filter
            { strategyName: 'PCS - Short Term', symbol: 'NVDA', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 5.4 (target: 25.0)', tradesIn: 1, tradesOut: 0, expiry: null },
            // AMD passes technical filter and has option logs
            { strategyName: 'PCS - Short Term', symbol: 'AMD', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 40.0 (target: 25.0)', tradesIn: 1, tradesOut: 1, expiry: null },
            { strategyName: 'PCS - Short Term', symbol: 'AMD', filterStage: 'Generated Candidates', expiry: '2026-04-17', tradesIn: 20, tradesOut: 20 },
            { strategyName: 'PCS - Short Term', symbol: 'AMD', filterStage: 'Delta Filter', expiry: '2026-04-17', tradesIn: 20, tradesOut: 4 }
        ];

        renderLogGroups(entries, container);
        const html = container.innerHTML;

        // Stock screening funnel
        expect(html).toContain('Stock Screening Funnel');
        expect(html).toContain('Technical: HV_RANK &gt;= 25');
        expect(html).toContain('1 qualified');
        expect(html).toContain('✓ AMD');

        // Eliminated stock breakdown contains NVDA
        expect(html).toContain('Eliminated Stocks (1)');
        expect(html).toContain('NVDA');
        expect(html).toContain('HV_RANK: 5.4 (target: 25.0)');

        // Options analysis only renders for AMD, not NVDA
        expect(html).toContain('Options Analysis (1 Qualified Symbol)');
        expect(html).toContain('sym-PCS-Short-Term-AMD');
        expect(html).not.toContain('sym-PCS-Short-Term-NVDA');
    });

    test('renderLogGroups shows friendly message when no stocks pass screening', () => {
        const container = document.createElement('div');
        const entries = [
            { strategyName: 'PCS - Short Term', symbol: 'NVDA', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 5.4 (target: 25.0)', tradesIn: 1, tradesOut: 0, expiry: null },
            { strategyName: 'PCS - Short Term', symbol: 'AAPL', filterStage: 'Technical: HV_RANK >= 25', details: 'HV_RANK: 23.1 (target: 25.0)', tradesIn: 1, tradesOut: 0, expiry: null }
        ];

        renderLogGroups(entries, container);
        const html = container.innerHTML;

        expect(html).toContain('Stock Screening Funnel');
        expect(html).toContain('0 qualified');
        expect(html).toContain('No stocks qualified for options analysis');
        expect(html).not.toContain('sym-PCS---Short-Term-NVDA');
        expect(html).not.toContain('sym-PCS---Short-Term-AAPL');
    });

    test('focusSymbol opens symbol accordion and scrolls smoothly', () => {
        document.body.innerHTML = `
            <div class="log-symbol-block">
                <div class="card-arrow" id="arrow-sym-test-strat-aapl"></div>
                <div class="log-symbol-body" id="sym-test-strat-aapl"></div>
            </div>
        `;
        const bodyEl = document.getElementById('sym-test-strat-aapl');
        bodyEl.closest('.log-symbol-block').scrollIntoView = jest.fn();

        focusSymbol('test-strat', 'aapl');
        expect(bodyEl.classList.contains('open')).toBe(true);
        expect(document.getElementById('arrow-sym-test-strat-aapl').classList.contains('open')).toBe(true);
        expect(bodyEl.closest('.log-symbol-block').scrollIntoView).toHaveBeenCalledWith({ behavior: 'smooth', block: 'center' });
    });

    test('initLogsPage, applyLogStatusUpdate, SSE streaming, polling fallback, and error states', async () => {
        jest.useFakeTimers();
        document.body.innerHTML = `
            <div class="main-content"></div>
            <div id="executionBadge" class="hidden"><span id="badgeLabel"></span></div>
            <div id="logsContainer"></div>
            <div id="logsEmpty"></div>
        `;
        API.get = jest.fn()
            .mockResolvedValueOnce([{ strategyName: 'PCS', symbol: 'AAPL', filterStage: 'Technical: RSI <= 30', tradesIn: 1, tradesOut: 1, expiry: null }])
            .mockResolvedValueOnce({ running: true, currentTask: 'Scanning AAPL', alerts: [{ severity: 'ERROR', source: 'API', message: 'Boom' }] })
            .mockResolvedValueOnce([{ strategyName: 'PCS', symbol: 'AAPL', filterStage: 'Technical: RSI <= 30', tradesIn: 1, tradesOut: 1, expiry: null }]);

        const savedFetch = global.fetch;
        const savedReadableStream = global.ReadableStream;
        const savedTextDecoder = global.TextDecoder;
        const closeMock = jest.fn();

        global.ReadableStream = function () {};
        global.TextDecoder = function () {};
        global.fetch = jest.fn();
        const streamSpy = jest.spyOn(executionStream, 'openEventStream').mockImplementation(({ onStatus, onLogs, onFallback }) => {
            onStatus({ running: true, currentTask: 'Live SSE Task', alerts: [{ severity: 'WARN', source: 'Bot', message: 'Warn' }] });
            onLogs();
            onStatus({ running: false });
            onFallback();
            return { close: closeMock };
        });

        await initLogsPage();
        expect(document.getElementById('executionBadge').classList.contains('hidden')).toBe(true);
        expect(streamSpy).toHaveBeenCalled();

        await jest.advanceTimersByTimeAsync(3100);
        expect(API.get).toHaveBeenCalledWith('/api/status');
        stopLogPolling();
        expect(closeMock).toHaveBeenCalled();

        global.fetch = savedFetch;
        global.ReadableStream = savedReadableStream;
        global.TextDecoder = savedTextDecoder;
        jest.useRealTimers();
    });

    test('loadLogs and clearLogs handle API errors and sortLogEntries sorts all columns', async () => {
        document.body.innerHTML = '<div id="logsContainer"></div><div id="logsEmpty"></div>';
        API.get = jest.fn().mockRejectedValueOnce(new Error('Network down'));
        await loadLogs();
        expect(document.getElementById('logsContainer').innerHTML).toContain('Failed to load logs');

        API.post = jest.fn().mockRejectedValueOnce(new Error('Clear err'));
        await clearLogs();
        expect(document.body.textContent).toContain('Failed to clear logs');

        const entries = [
            { strategyName: 'PCS', symbol: 'AAPL', filterStage: 'B', tradesIn: 10, tradesOut: 2, expiry: '2026-06-19' },
            { strategyName: 'PCS', symbol: 'AAPL', filterStage: 'A', tradesIn: 20, tradesOut: 15, expiry: '2026-06-19' }
        ];
        API.get = jest.fn().mockResolvedValueOnce(entries);
        await loadLogs();
        for (const col of ['filterStage', 'tradesIn', 'tradesOut', 'filtered', 'passRate']) {
            appState.logSortColumn = col;
            appState.logSortAsc = true;
            renderLogGroups(entries, document.getElementById('logsContainer'));
            appState.logSortAsc = false;
            renderLogGroups(entries, document.getElementById('logsContainer'));
        }
        handleLogSort('filterStage');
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

});

describe('Log Symbol Content Sub-blocks', () => {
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

describe('Log Sorting & Polling', () => {
    test('handleLogSort should toggle sort state and update window properties', () => {
        const mockEvent = { stopPropagation: jest.fn() };
        handleLogSort('filterStage', mockEvent);

        expect(appState.logSortColumn).toBe('filterStage');
        expect(appState.logSortAsc).toBe(true);

        handleLogSort('filterStage', mockEvent);
        expect(appState.logSortAsc).toBe(false);

        handleLogSort('filterStage', mockEvent);
        expect(appState.logSortColumn).toBeNull();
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
