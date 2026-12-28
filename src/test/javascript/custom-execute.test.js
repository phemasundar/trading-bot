const {
    STRATEGY_TYPES,
    TRADE_VARIABLES,
    LEG_VARIABLES,
    MA_VARIABLES,
    VOLUME_VARIABLES,
    HV_VARIABLES,
    PRICE_DROP_VARIABLES,
    CONDITION_OPERATORS,
    STRATEGY_LEG_CONFIG,
    STRATEGY_SCALAR_FIELDS,
    parseConditionString,
    createConditionValElement,
    addConditionRow,
    getConditionsFromContainer,
    getTechnicalFiltersFromDOM,
    initExecutePage,
    checkCustomExecutionStatus,
    renderStrategyTemplates,
    loadTemplateParams,
    loadFiltersFromResult,
    fillTechFiltersForm,
    renderSpecificFilters,
    executeCustom,
    loadCustomResults,
    reexecuteCustomStrategy,
    reexecuteAllCustomStrategies,
    EARNINGS_PRESETS,
    onEarningsPresetChange,
    syncEarningsPresetFromInput,
    applyDashboardFilter,
    clearDashboardFilter,
    deleteCustomResult,
    API,
    appState,
    CardStore,
    escapeAttr
} = require('./helpers/test-barrel');
const executionStream = require('../../main/resources/static/js/core/execution-stream');
const modalsHelp = require('../../main/resources/static/js/components/modals-help');


Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();

describe('Custom Options Execute Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.appConfig = null;
    });


    test('initExecutePage populates strategy select and checks execution status', async () => {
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
        document.body.innerHTML = `
            <select id="strategy-type"></select>
            <div id="custom-results"></div>
            <div id="specific-filters"></div>
            <div id="strategy-templates"></div>
        `;
        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/results/custom') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: true, currentTask: 'Custom PCS', startTimeMs: Date.now() });
            if (url === '/api/market-status') return Promise.resolve({ equityStatus: 'OPEN', optionsStatus: 'OPEN' });
            return Promise.resolve([]);
        });

        await initExecutePage();
        expect(API.get).toHaveBeenCalledWith('/api/config/columns');
        const select = document.getElementById('strategy-type');
        expect(select.options.length).toBeGreaterThan(0);

        select.value = 'PUT_CREDIT_SPREAD';
        select.dispatchEvent(new Event('change'));
        window.dispatchEvent(new Event('resize'));
    });

    test('initExecutePage preselects strategy if query parameter is present in URL', async () => {
        global.fetch = jest.fn().mockResolvedValue({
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
        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/results/custom') return Promise.resolve([]);
            if (url === '/api/status') return Promise.resolve({ running: false });
            if (url === '/api/market-status') return Promise.resolve({ equityStatus: 'OPEN', optionsStatus: 'OPEN' });
            return Promise.resolve([]);
        });

        window.history.pushState({}, '', '/execute.html?strategy=IRON_CONDOR');
        document.body.innerHTML = `
            <select id="strategy-type"></select>
            <div id="custom-results"></div>
            <div id="specific-filters"></div>
            <div id="strategy-templates"></div>
        `;

        await initExecutePage();
        expect(API.get).toHaveBeenCalledWith('/api/config/columns');
        const select = document.getElementById('strategy-type');
        expect(select.value).toBe('IRON_CONDOR');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Put Short Leg Conditions');
    });


    test('executeCustom validates strategy type and submits nested filters', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="My PCS">
            <input data-filter="shortLeg.minDelta" value="0.15" type="number">
            <input data-filter="relaxationPriority" value="BREAKEVEN_CAGR, OPTION_PRICE_PCT">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Submitted' });
        await executeCustom();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'PUT_CREDIT_SPREAD',
            alias: 'My PCS',
            filter: expect.objectContaining({
                shortLeg: { minDelta: 0.15 },
                relaxationPriority: ['BREAKEVEN_CAGR', 'OPTION_PRICE_PCT']
            })
        }));
    });

    test('executeCustom surfaces technical filter validation error toast instead of generic message', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input data-tech-filter="RSI" data-tech-field="condition" value="CUSTOM_RANGE">
            <input data-tech-filter="RSI" data-tech-field="min" value="40">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn();
        const ok = await executeCustom();
        expect(ok).toBe(false);
        expect(API.post).not.toHaveBeenCalled();
        expect(document.querySelector('.toast-error').textContent).toContain('Min RSI and Max RSI are mandatory');
    });

    test('loadCustomResults error and populated paths', async () => {
        document.body.innerHTML = '<div id="custom-results"></div>';
        API.get = jest.fn().mockResolvedValueOnce([
            { strategyId: 'custom-1', strategyName: 'Custom PCS', trades: [{ symbol: 'AAPL' }] }
        ]);
        await loadCustomResults();
        expect(document.getElementById('custom-results').innerHTML).toContain('Custom PCS');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Failed custom'));
        await loadCustomResults();
        expect(document.getElementById('custom-results').innerHTML).toContain('Failed to load');
    });


    test('executeCustom includes earningsFilters.conditions as list', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="SHORT_STRANGLE" selected>Short Strangle</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="My Strangle">
            <input data-filter="earningsFilters.conditions" value="DAYS_TO_NEXT_EARNINGS >= DTE, EARNINGS_NEAREST_TO_DTE <= DTE - 10">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Submitted' });
        await executeCustom();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            filter: expect.objectContaining({
                earningsFilters: {
                    conditions: [
                        'DAYS_TO_NEXT_EARNINGS >= DTE',
                        'EARNINGS_NEAREST_TO_DTE <= DTE - 10'
                    ]
                }
            })
        }));
    });

    test('executeCustom includes customResultId when passed', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="Existing Run">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        await executeCustom(42);
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            customResultId: 42,
            strategyType: 'PUT_CREDIT_SPREAD'
        }));
    });

    test('executeCustom serializes includeOnly and excludeIf as arrays and permits includeOnly alone', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="Filtered Universe">
            <input data-filter="includeOnly" value="AAPL, MSFT">
            <input data-filter="excludeIf" value="TSLA, NVDA">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        const started = await executeCustom();
        expect(started).toBe(true);
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            filter: expect.objectContaining({
                includeOnly: ['AAPL', 'MSFT'],
                excludeIf: ['TSLA', 'NVDA']
            })
        }));
    });


    test('reexecuteCustomStrategy loads filters and submits executeCustom with strategyId', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="alias-input">
            <input id="securities-file-input">
            <input id="securities-input">
            <div id="specific-filters"></div>
            <div id="custom-progress"></div>
        `;
        const filterObj = {
            strategyType: 'PUT_CREDIT_SPREAD',
            securities: 'NVDA'
        };
        CardStore.setFilterConfig('99', filterObj);
        CardStore.setCardName('99', 'NVDA PCS');
        const executeBtn = document.createElement('button');
        executeBtn.dataset.cardId = '99';
        executeBtn.dataset.resultId = '99';
        executeBtn.innerHTML = 'Execute';

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });

        await reexecuteCustomStrategy(executeBtn, '99');

        expect(document.getElementById('strategy-type').value).toBe('PUT_CREDIT_SPREAD');
        expect(document.getElementById('securities-input').value).toBe('NVDA');
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            customResultId: 99,
            strategyType: 'PUT_CREDIT_SPREAD'
        }));
    });

    test('reexecuteCustomStrategy prevents duplicate run if progress is already active', async () => {
        document.body.innerHTML = `
            <div id="custom-progress" class="progress-container active"></div>
        `;
        const btn = document.createElement('button');
        btn.innerHTML = '▶ Execute';
        API.post = jest.fn();

        await reexecuteCustomStrategy(btn, '99');
        expect(API.post).not.toHaveBeenCalled();
    });

    test('reexecuteCustomStrategy restores button if execution fails', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="">Select</option></select>
            <div id="custom-progress"></div>
        `;
        const btn = document.createElement('button');
        btn.dataset.filterConfig = escapeAttr(JSON.stringify({ strategyType: '' }));
        btn.innerHTML = '▶ Execute';

        await reexecuteCustomStrategy(btn, '99');
        expect(btn.disabled).toBe(false);
        expect(btn.innerHTML).toBe('▶ Execute');
    });

    test('loadCustomResults preserves open card state and auto-opens updated card with trades', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"></select>
            <div id="custom-results">
                <div class="card">
                    <div class="card-content open" id="content-100"></div>
                </div>
            </div>
        `;

        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/results/custom') {
                return Promise.resolve([
                    {
                        strategyId: '100',
                        strategyName: 'PCS 1',
                        filterConfig: { minDTE: 30 },
                        trades: [{ symbol: 'AAPL', returnOnRisk: 10, maxProfit: 50, legs: [] }]
                    },
                    {
                        strategyId: '200',
                        strategyName: 'PCS 2',
                        filterConfig: { minDTE: 30 },
                        trades: [{ symbol: 'MSFT', returnOnRisk: 12, maxProfit: 60, legs: [] }]
                    }
                ]);
            }
            return Promise.resolve({});
        });

        await loadCustomResults('200');

        const card100Content = document.getElementById('content-100');
        const card200Content = document.getElementById('content-200');
        expect(card100Content.classList.contains('open')).toBe(true);
        expect(card200Content.classList.contains('open')).toBe(true);
    });


    test('executeCustom collects trade and leg condition containers into payload', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="Condition PCS Run">
            <input data-filter="targetDTE" value="45" type="number">
            <div id="trade-conditions"></div>
            <div id="shortLeg-conditions"></div>
            <div id="longLeg-conditions"></div>
            <div id="custom-progress"></div>
        `;

        addConditionRow('trade-conditions', TRADE_VARIABLES, 'DTE >= 30');
        addConditionRow('trade-conditions', TRADE_VARIABLES, 'MAX_LOSS <= 1000');
        addConditionRow('shortLeg-conditions', LEG_VARIABLES, 'DELTA <= 0.20');

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'PUT_CREDIT_SPREAD',
            alias: 'Condition PCS Run',
            filter: expect.objectContaining({
                targetDTE: 45,
                conditions: ['DTE >= 30', 'MAX_LOSS <= 1000'],
                shortLeg: {
                    conditions: ['DELTA <= 0.20']
                }
            })
        }));
    });


    test('executeCustom packages technical conditions into POST payload', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="Tech Filter Run">
            <div id="custom-progress"></div>
            <div id="ma-conditions"></div>
            <div id="volume-conditions"></div>
        `;

        addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE >= SMA50');
        addConditionRow('volume-conditions', VOLUME_VARIABLES, 'DOLLAR_VOLUME >= 50000000');

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'PUT_CREDIT_SPREAD',
            technicalFilters: expect.objectContaining({
                SIMPLE_MOVING_AVERAGE: { conditions: ['PRICE >= SMA50'] },
                DOLLAR_VOLUME: { conditions: ['DOLLAR_VOLUME >= 50000000'] }
            })
        }));
    });

    test('loadCustomResults updates execute-all button and count badge correctly', async () => {
        document.body.innerHTML = `
            <div id="custom-results"></div>
            <button id="execute-all-custom-btn" style="display:none;"></button>
            <span id="custom-results-count-badge" style="display:none;"></span>
        `;

        API.get = jest.fn().mockResolvedValueOnce([
            { id: 'custom-1', strategyName: 'Strategy 1', strategyType: 'PUT_CREDIT_SPREAD', filterConfig: {}, results: [] },
            { id: 'custom-2', strategyName: 'Strategy 2', strategyType: 'IRON_CONDOR', filterConfig: {}, results: [] }
        ]);

        await loadCustomResults();

        const btn = document.getElementById('execute-all-custom-btn');
        const badge = document.getElementById('custom-results-count-badge');
        expect(btn.style.display).toBe('inline-flex');
        expect(badge.style.display).toBe('inline-block');
        expect(badge.textContent).toBe('2');

        // Test empty results
        API.get = jest.fn().mockResolvedValueOnce([]);
        await loadCustomResults();
        expect(btn.style.display).toBe('none');
        expect(badge.style.display).toBe('none');
    });

    test('executeCustom with isBatch=true calls pollUntilComplete and returns true', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="SPY">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="Batch PCS">
            <div id="custom-progress"></div>
        `;

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });
        jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValueOnce({ running: false });

        const started = await executeCustom('123', true);
        expect(started).toBe(true);
        expect(executionStream.pollUntilComplete).toHaveBeenCalled();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            customResultId: 123
        }));
    });

    test('reexecuteAllCustomStrategies delegates to executeAllCustomCards', async () => {
        CardStore.setFilterConfig('101', { technicalFilters: {} });
        CardStore.setCardName('101', 'PUT_CREDIT_SPREAD');
        document.body.innerHTML = `
            <button id="execute-all-custom-btn">▶ Execute All</button>
            <div id="custom-results">
                <div class="card">
                    <button class="btn btn-sm btn-ghost"
                        data-action="reexecute-custom-strategy"
                        data-card-id="101"
                        data-result-id="101">▶ Execute</button>
                </div>
            </div>
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="alias-input" value="Custom Strat">
            <div id="custom-progress"></div>
        `;

        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/status') return Promise.resolve({ running: false });
            if (url === '/api/results/custom') return Promise.resolve([]);
            return Promise.resolve({});
        });
        API.post = jest.fn().mockResolvedValue({ message: 'Execution started' });
        jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValue({ running: false });

        await reexecuteAllCustomStrategies();

        const execAllBtn = document.getElementById('execute-all-custom-btn');
        expect(execAllBtn.disabled).toBe(false);
        expect(execAllBtn.innerHTML).toBe('▶ Execute All');
    });

    test('loadCustomResults mounts and toggles shared filter bar and supports filtering & clearing custom executions', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"></select>
            <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options" style="display:none;"></div>
            <div id="custom-results"></div>
        `;

        API.get = jest.fn().mockImplementation(url => {
            if (url === '/api/results/custom') {
                return Promise.resolve([
                    {
                        strategyId: '301',
                        strategyName: 'PCS Run 1',
                        tradesFound: 1,
                        trades: [{ symbol: 'NVDA', expiryDate: '2026-12-18', dte: 24, returnOnRisk: 14, maxLoss: 500, legs: [] }]
                    },
                    {
                        strategyId: '302',
                        strategyName: 'PCS Run 2',
                        tradesFound: 1,
                        trades: [{ symbol: 'MSFT', expiryDate: '2027-01-15', dte: 52, returnOnRisk: 11, maxLoss: 500, legs: [] }]
                    }
                ]);
            }
            return Promise.resolve([]);
        });

        await loadCustomResults();

        const bar = document.getElementById('custom-options-filter-bar');
        expect(bar.style.display).toBe('');
        const textInput = document.getElementById('custom-options-filter-text');
        expect(textInput).not.toBeNull();

        textInput.value = 'NVDA';
        applyDashboardFilter('custom-options');

        expect(document.getElementById('content-301').classList.contains('open')).toBe(true);
        expect(document.getElementById('content-302').classList.contains('open')).toBe(false);
        expect(document.getElementById('custom-options-filter-summary').textContent).toContain('1 match across 1 strategy.');

        clearDashboardFilter('custom-options');
        expect(textInput.value).toBe('');
        expect(document.getElementById('content-301').classList.contains('open')).toBe(false);

        // Empty custom results hides the filter bar
        API.get = jest.fn().mockResolvedValueOnce([]);
        await loadCustomResults();
        expect(bar.style.display).toBe('none');
    });

    test('deleteCustomResult hides custom-options filter bar when last card is deleted', async () => {
        document.body.innerHTML = `
            <div id="custom-options-filter-bar" class="results-filter-bar" data-results-filter="custom-options" style="display:block;"></div>
            <div id="custom-results">
                <div class="card" id="only-card"></div>
            </div>
        `;
        API.delete = jest.fn().mockResolvedValueOnce({ success: true });

        await deleteCustomResult('301', document.getElementById('only-card'));
        expect(document.getElementById('custom-options-filter-bar').style.display).toBe('none');
    });


    test('executeCustom and checkCustomExecutionStatus cover validation, batch mode, alerts, and error handling', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="">Select</option><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="securities-file-input" value="">
            <input id="securities-input" value="">
            <input id="alias-input" value="My PCS">
            <div id="custom-progress" class="progress-container"></div>
            <button id="execute-all-custom-btn">▶ Execute All</button>
            <div id="custom-results">
                <div class="card"><button data-action="reexecute-custom-strategy" data-result-id="1">▶ Execute</button></div>
            </div>
            <div id="elapsed-text"></div>
        `;

        expect(await executeCustom()).toBe(false);

        document.getElementById('strategy-type').value = 'PUT_CREDIT_SPREAD';
        expect(await executeCustom()).toBe(false);

        document.getElementById('securities-input').value = 'AAPL';
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValueOnce({ running: false });
        expect(await executeCustom(null, true)).toBe(true);

        API.post = jest.fn().mockRejectedValueOnce(new Error('Batch err'));
        await expect(executeCustom(null, true)).rejects.toThrow('Batch err');

        API.post = jest.fn().mockRejectedValueOnce(new Error('Single err'));
        expect(await executeCustom(null, false)).toBe(false);

        jest.spyOn(executionStream, 'startPolling').mockImplementation(cb => cb());
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started single' });
        API.get = jest.fn().mockResolvedValue([]);
        expect(await executeCustom(null, false)).toBe(true);
        expect(document.getElementById('custom-progress').className).toBe('progress-container');

        API.get = jest.fn()
            .mockResolvedValueOnce({ running: true, currentTask: 'Batch Run', startTimeMs: Date.now() - 2000 })
            .mockResolvedValueOnce([]);
        jest.spyOn(executionStream, 'startPolling').mockImplementation(cb => cb());
        await checkCustomExecutionStatus();
        expect(executionStream.startPolling).toHaveBeenCalled();

        API.get = jest.fn().mockResolvedValueOnce({ running: false, alerts: [{ severity: 'ERROR', source: 'Bot', message: 'Warn' }] });
        await checkCustomExecutionStatus();
    });
});
