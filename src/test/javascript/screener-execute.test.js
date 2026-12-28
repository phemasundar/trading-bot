const executionStream = require('../../main/resources/static/js/core/execution-stream');
const {
    initScreenerDashboard,
    loadScreenerStrategies,
    loadScreenerResults,
    checkScreenerExecutionStatus,
    executeScreenersSelected,
    initExecuteScreenerPage,
    reexecuteCustomScreener,
    reexecuteAllCustomScreeners,
    executeCustomScreener,
    getTechnicalFiltersFromDOM,
    getCustomScreenerPayload,
    addConditionRow,
    MA_VARIABLES,
    confirmDeleteCustomScreenerResult,
    loadCustomScreenerResults,
    checkCustomScreenerExecutionStatus,
    appState,
    CardStore,
    API
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();

describe('Technical Screener Execution & Dashboard Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.appConfig = null;
        global.fetch = jest.fn().mockResolvedValue({
            ok: true,
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });
    });

    test('initScreenerDashboard, loadScreenerStrategies, and loadScreenerResults', async () => {
        window.supabase = {
            createClient: () => ({
                auth: {
                    getSession: () => Promise.resolve({ data: { session: { access_token: 'tok' } } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };
        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/screeners') return Promise.resolve([{ index: 0, name: 'Screener 1', descriptionFile: 'desc.md' }]);
            if (url === '/api/results/screeners') return Promise.resolve([{ screenerId: 's1', screenerName: 'Screener 1', results: [{ symbol: 'AAPL' }] }]);
            if (url === '/api/status') return Promise.resolve({ running: false, alerts: [] });
            if (url === '/api/market-status') return Promise.resolve({ equityStatus: 'OPEN', optionsStatus: 'OPEN' });
            return Promise.resolve([]);
        });

        document.body.innerHTML = `
            <div class="sidebar"><div class="sidebar-brand">Brand</div></div>
            <div class="main-content"></div>
            <div id="screener-checkboxes"></div>
            <div id="screener-results-container"></div>
            <span id="screener-count-badge"></span>`;
        await initScreenerDashboard();
        expect(document.getElementById('screener-checkboxes').innerHTML).toContain('Screener 1');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Network error'));
        await loadScreenerStrategies();
        expect(document.getElementById('screener-checkboxes').innerHTML).toContain('Failed to load screeners');

        API.get = jest.fn().mockResolvedValueOnce([]);
        await loadScreenerResults();
        expect(document.getElementById('screener-results-container').innerHTML).toContain('No technical screener results yet');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Results fail'));
        await loadScreenerResults();
        expect(document.getElementById('screener-results-container').innerHTML).toContain('No technical screener results yet');
    });

    test('executeScreenersSelected validates selection and dispatches API', async () => {
        document.body.innerHTML = '<div id="screener-checkboxes"></div>';
        await executeScreenersSelected();
        expect(document.querySelector('.toast-error')).not.toBeNull();

        document.body.innerHTML = `
            <div id="screener-checkboxes"><input type="checkbox" value="0" checked data-type="screener"></div>
            <button id="execute-btn">Execute</button>
            <div id="progress-container"></div>
            <div id="screener-results-container"></div>`;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' }).mockRejectedValueOnce(new Error('Batch fail'));
        API.get = jest.fn().mockResolvedValueOnce([]);
        await executeScreenersSelected();
        expect(API.post).toHaveBeenCalledWith('/api/execute', { strategyIndices: [], screenerIndices: [0] });
        await executeScreenersSelected();
        expect(document.body.textContent).toContain('Batch fail');
    });

    test('getTechnicalFiltersFromDOM parses rules and validates RSI custom range', () => {
        document.body.innerHTML = `
            <input data-tech-filter="RSI" data-tech-field="condition" value="CUSTOM_RANGE">
            <input data-tech-filter="RSI" data-tech-field="min" value="30">`;
        expect(() => getTechnicalFiltersFromDOM()).toThrow('Min RSI and Max RSI are mandatory');

        document.body.innerHTML = '<div id="ma-conditions"></div><div id="volume-conditions"></div><div id="atr-conditions"></div><input data-tech-filter="HISTORICAL_VOLATILITY" data-tech-field="period" value="20">';
        addConditionRow('ma-conditions', MA_VARIABLES, 'SMA20 > SMA50');
        addConditionRow('volume-conditions', [], 'DOLLAR_VOLUME >= 50000000');
        addConditionRow('atr-conditions', [], 'NATR >= 1.5');
        const res = getTechnicalFiltersFromDOM();
        expect(res.SIMPLE_MOVING_AVERAGE.conditions).toEqual(['SMA20 > SMA50']);
        expect(res.DOLLAR_VOLUME.conditions).toEqual(['DOLLAR_VOLUME >= 50000000']);
        expect(res.VOLUME).toBeUndefined();
        expect(res.AVERAGE_TRUE_RANGE.conditions).toEqual(['NATR >= 1.5']);
        expect(res.HISTORICAL_VOLATILITY.config.period).toBe(20);
    });

    test('confirmDeleteCustomScreenerResult deletes card on confirmation', async () => {
        document.body.innerHTML = '<div><div class="card">Screener Card</div></div>';
        API.delete = jest.fn().mockResolvedValueOnce({ success: true });
        confirmDeleteCustomScreenerResult('scr-123', document.querySelector('.card'));
        document.getElementById('confirm-delete-btn').click();
        await new Promise(resolve => setTimeout(resolve, 10));
        expect(API.delete).toHaveBeenCalledWith('/api/results/custom/screeners/scr-123');
    });

    test('initExecuteScreenerPage initializes authed and loads results', async () => {
        window.supabase = {
            createClient: () => ({
                auth: {
                    getSession: () => Promise.resolve({ data: { session: { access_token: 'tok' } } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };
        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/results/custom/screeners') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: false });
            return Promise.resolve([]);
        });
        document.body.innerHTML = `
            <select id="screener-type"><option value="RSI_OVERSOLD" selected>RSI Oversold</option></select>
            <div id="screener-custom-results"></div>
            <div id="screener-templates"></div>`;
        await initExecuteScreenerPage();
        expect(API.get).toHaveBeenCalledWith('/api/results/custom/screeners');
    });

    test('reexecuteCustomScreener runs in place, guards active progress, and restores on failure', async () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="PRICE_DROP">Price Drop</option></select>
            <input id="screener-alias-input" value="">
            <input id="screener-securities-file-input" value="">
            <input id="screener-securities-input" value="">
            <div id="screener-custom-progress" style="display: none;"></div>
            <div id="screener-custom-results"></div>`;
        CardStore.setFilterConfig('123', { screenerType: 'PRICE_DROP', alias: 'Drop Test', securities: 'AAPL, MSFT', technicalFilters: {} });
        CardStore.setCardName('123', 'Drop Test');
        const btn = document.createElement('button');
        btn.innerHTML = '▶ Execute';
        btn.dataset.cardId = '123';
        btn.dataset.resultId = '123';

        API.post = jest.fn().mockResolvedValue({ message: 'Execution started' });
        API.get = jest.fn().mockResolvedValue([]);
        await reexecuteCustomScreener(btn, '123');
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom-screener', expect.objectContaining({ customResultId: 123, securities: 'AAPL, MSFT' }));

        document.getElementById('screener-custom-progress').style.display = 'block';
        API.post = jest.fn();
        await reexecuteCustomScreener(btn, '123');
        expect(API.post).not.toHaveBeenCalled();

        document.body.innerHTML = '<select id="screener-type"><option value="">Select</option></select><div id="screener-custom-progress" style="display: none;"></div>';
        CardStore.setFilterConfig('fail-123', { screenerType: '' });
        const failBtn = document.createElement('button');
        failBtn.dataset.cardId = 'fail-123';
        failBtn.dataset.resultId = '123';
        failBtn.innerHTML = '▶ Execute';
        await reexecuteCustomScreener(failBtn, '123');
        expect(failBtn.disabled).toBe(false);
    });

    test('loadCustomScreenerResults preserves open cards and toggles Execute All button', async () => {
        document.body.innerHTML = `
            <select id="screener-type"></select>
            <div id="screener-custom-results"><div class="card"><div class="card-content open" id="content-100"></div></div></div>
            <button id="execute-all-screener-btn" style="display:none;"></button>
            <span id="screener-custom-results-count-badge" style="display:none;"></span>`;
        API.get = jest.fn().mockResolvedValueOnce([
            { screenerId: '100', screenerName: 'S1', filterConfig: { screenerType: 'PRICE_DROP' }, results: [{ symbol: 'AAPL' }] },
            { screenerId: '200', screenerName: 'S2', filterConfig: { screenerType: 'PRICE_DROP' }, results: [{ symbol: 'MSFT' }] }
        ]);
        await loadCustomScreenerResults('200');
        expect(document.getElementById('content-100').classList.contains('open')).toBe(true);
        expect(document.getElementById('content-200').classList.contains('open')).toBe(true);
        expect(document.getElementById('execute-all-screener-btn').style.display).toBe('inline-flex');
        expect(document.getElementById('screener-custom-results-count-badge').textContent).toBe('2');

        API.get = jest.fn().mockResolvedValueOnce([]);
        await loadCustomScreenerResults();
        expect(document.getElementById('execute-all-screener-btn').style.display).toBe('none');
    });

    test('reexecuteAllCustomScreeners and getCustomScreenerPayload handle batch execution', async () => {
        CardStore.setFilterConfig('201', { screenerType: 'PRICE_DROP', alias: 'Drop 1', securities: 'AAPL' });
        CardStore.setCardName('201', 'Drop 1');
        document.body.innerHTML = `
            <button id="execute-all-screener-btn">▶ Execute All</button>
            <div id="screener-custom-results"><div class="card">
                <button data-card-id="201" data-action="reexecute-custom-screener" data-result-id="201">▶ Execute</button>
            </div></div>
            <select id="screener-type"><option value="PRICE_DROP">Price Drop</option></select>
            <input id="screener-securities-input" value="AAPL">
            <input id="screener-securities-file-input" value="">
            <input id="screener-alias-input" value="Drop 1">
            <div id="screener-custom-progress"></div>`;
        API.get = jest.fn().mockResolvedValue([]);
        API.post = jest.fn().mockResolvedValue({ message: 'Execution started' });
        jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValue({ running: false });
        await reexecuteAllCustomScreeners();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom-screener/batch', expect.any(Array));

        expect(getCustomScreenerPayload(42)).toEqual(expect.objectContaining({ screenerType: 'PRICE_DROP', securities: 'AAPL', customResultId: 42 }));
        document.getElementById('screener-securities-input').value = '';
        expect(getCustomScreenerPayload()).toBeNull();
    });

    test('executeCustomScreener and status polling cover success, batch, and error paths', async () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="">None</option><option value="PRICE_DROP">Drop</option></select>
            <input id="screener-securities-file-input" value="">
            <input id="screener-securities-input" value="">
            <input id="screener-alias-input" value="Test">
            <div id="screener-custom-progress"></div>
            <button id="execute-all-screener-btn">▶ Execute All</button>
            <div id="screener-custom-results"><div class="card"><button data-action="reexecute-custom-screener" data-result-id="201">▶ Execute</button></div></div>
            <div id="elapsed-text"></div>`;
        expect(await executeCustomScreener()).toBe(false);
        document.getElementById('screener-type').value = 'PRICE_DROP';
        expect(await executeCustomScreener()).toBe(false);

        document.getElementById('screener-securities-input').value = 'AAPL';
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValueOnce({ running: false });
        expect(await executeCustomScreener('123', true)).toBe(true);

        API.post = jest.fn().mockRejectedValueOnce(new Error('Exec failed'));
        await expect(executeCustomScreener(null, true)).rejects.toThrow('Exec failed');

        API.post = jest.fn().mockRejectedValueOnce(new Error('Exec failed 2'));
        expect(await executeCustomScreener(null, false)).toBe(false);

        const startPollingSpy = jest.spyOn(executionStream, 'startPolling').mockImplementation(cb => cb());
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Single started' });
        API.get = jest.fn().mockResolvedValue([]);
        expect(await executeCustomScreener(null, false)).toBe(true);

        API.get = jest.fn().mockResolvedValueOnce({ running: true, alerts: [{ severity: 'ERROR', source: 'Bot', message: 'Alert' }], startTimeMs: Date.now() }).mockResolvedValueOnce([]);
        await checkCustomScreenerExecutionStatus();
        await checkScreenerExecutionStatus();
        expect(startPollingSpy).toHaveBeenCalled();
    });
});
