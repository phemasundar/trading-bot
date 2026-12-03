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
    escapeAttr
} = require('../../main/resources/static/app');


Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();

describe('Custom Options Execute Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        window.appConfig = null;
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
        const select = document.getElementById('strategy-type');
        expect(select.value).toBe('IRON_CONDOR');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Put Short Leg Conditions');
    });

    test('renderSpecificFilters renders for all strategy groups', () => {
        document.body.innerHTML = '<div id="specific-filters"></div>';
        renderSpecificFilters('PUT_CREDIT_SPREAD');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Short Leg Conditions');

        renderSpecificFilters('IRON_CONDOR');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Put Short Leg Conditions');

        renderSpecificFilters('LONG_CALL_LEAP');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Long Call Conditions');

        renderSpecificFilters('BULLISH_BROKEN_WING_BUTTERFLY');
        expect(document.getElementById('specific-filters').innerHTML).toContain('Price/Debit Ratio');
    });

    test('renderStrategyTemplates and loadTemplateParams', async () => {
        document.body.innerHTML = `
            <div id="strategy-templates"></div>
            <input id="alias-input">
            <input id="securities-input">
            <input id="securities-file-input">
            <input data-filter="minDTE">
            <input data-filter="maxDTE">
            <div id="specific-filters"></div>
        `;
        window.appConfig = {
            optionsStrategies: [{
                strategyType: 'PUT_CREDIT_SPREAD',
                alias: 'PCS Template',
                enabled: true,
                securitiesFile: 'pcs.txt',
                filter: { minDTE: 30, maxDTE: 45, shortLeg: { minDelta: 0.15 } }
            }]
        };

        await renderStrategyTemplates('PUT_CREDIT_SPREAD');
        expect(document.getElementById('strategy-templates').innerHTML).toContain('PCS Template');

        const strategyData = JSON.stringify(window.appConfig.optionsStrategies[0]);
        loadTemplateParams(escapeAttr(strategyData));
        expect(document.getElementById('alias-input').value).toContain('PCS Template (Custom)');
        expect(document.querySelector('[data-filter="minDTE"]').value).toBe('30');
    });

    test('renderStrategyTemplates and loadTemplateParams with termType displays detailed name and populates alias', async () => {
        document.body.innerHTML = `
            <div id="strategy-templates"></div>
            <input id="alias-input">
        `;
        window.appConfig = {
            optionsStrategies: [
                {
                    strategyType: 'SHORT_PUT',
                    alias: 'Short Put',
                    termType: 'Short Term',
                    enabled: true,
                    securitiesFile: 'portfolio'
                },
                {
                    strategyType: 'SHORT_PUT',
                    alias: 'Short Put',
                    termType: 'Medium Term',
                    enabled: true,
                    securitiesFile: 'tracking'
                }
            ]
        };

        await renderStrategyTemplates('SHORT_PUT');
        const containerHtml = document.getElementById('strategy-templates').innerHTML;
        expect(containerHtml).toContain('Short Put - Short Term');
        expect(containerHtml).toContain('Short Put - Medium Term');

        const strategyData = JSON.stringify(window.appConfig.optionsStrategies[0]);
        loadTemplateParams(escapeAttr(strategyData));
        expect(document.getElementById('alias-input').value).toBe('Short Put - Short Term (Custom)');
    });

    test('loadFiltersFromResult populates inputs from button dataset', () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="alias-input">
            <input id="securities-file-input">
            <input id="securities-input">
            <input data-filter="minDTE">
            <input data-filter="maxDTE">
            <div id="specific-filters"></div>
        `;

        const filterObj = {
            strategyType: 'PUT_CREDIT_SPREAD',
            minDTE: 20,
            maxDTE: 40,
            securitiesFile: 'tech.txt',
            securities: 'AAPL'
        };

        const dummyBtn = document.createElement('button');
        dummyBtn.dataset.filterConfig = escapeAttr(JSON.stringify(filterObj));
        dummyBtn.dataset.strategyName = 'Put Credit Spread';

        loadFiltersFromResult(dummyBtn);
        expect(document.getElementById('alias-input').value).toContain('Put Credit Spread (Reload)');
        expect(document.querySelector('[data-filter="minDTE"]').value).toBe('20');
    });

    test('fillTechFiltersForm populates technical filter inputs', () => {
        document.body.innerHTML = `
            <select data-tech-filter="RSI" data-tech-field="condition">
                <option value="OVERSOLD">Oversold</option>
            </select>
            <div id="ma-conditions"></div>
        `;

        fillTechFiltersForm({
            RSI: { condition: 'OVERSOLD' },
            SIMPLE_MOVING_AVERAGE: { conditions: ['SMA20 > SMA50'] }
        });

        expect(document.querySelector('[data-tech-filter="RSI"]').value).toBe('OVERSOLD');
        expect(getConditionsFromContainer('ma-conditions')).toEqual(['SMA20 > SMA50']);
    });

    test('executeCustom validates strategy type and submits nested filters', async () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD" selected>PCS</option></select>
            <input id="securities-input" value="AAPL">
            <input id="securities-file-input" value="">
            <input id="alias-input" value="My PCS">
            <input data-filter="shortLeg.minDelta" value="0.15" type="number">
            <input data-filter="relaxationPriority" value="maxCAGRForBreakEven, maxOptionPricePercent">
            <div id="custom-progress"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Submitted' });
        await executeCustom();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'PUT_CREDIT_SPREAD',
            alias: 'My PCS',
            filter: expect.objectContaining({
                shortLeg: { minDelta: 0.15 },
                relaxationPriority: ['maxCAGRForBreakEven', 'maxOptionPricePercent']
            })
        }));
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

    test('onEarningsPresetChange updates conditions input', () => {
        document.body.innerHTML = `
            <select id="earnings-preset-select">
                <option value="DAYS_TO_NEXT_EARNINGS >= DTE">No Earnings</option>
            </select>
            <input id="earnings-conditions-input" value="" />
        `;
        const select = document.getElementById('earnings-preset-select');
        onEarningsPresetChange(select);
        expect(document.getElementById('earnings-conditions-input').value).toBe('DAYS_TO_NEXT_EARNINGS >= DTE');
    });

    test('syncEarningsPresetFromInput sets matching preset or CUSTOM', () => {
        document.body.innerHTML = `
            <select id="earnings-preset-select">
                <option value="">None</option>
                <option value="DAYS_TO_NEXT_EARNINGS >= DTE">No Earnings</option>
                <option value="CUSTOM">Custom</option>
            </select>
            <input id="earnings-conditions-input" value="DAYS_TO_NEXT_EARNINGS >= DTE" />
        `;
        syncEarningsPresetFromInput();
        expect(document.getElementById('earnings-preset-select').value).toBe('DAYS_TO_NEXT_EARNINGS >= DTE');

        document.getElementById('earnings-conditions-input').value = 'DAYS_TO_NEXT_EARNINGS >= 50';
        syncEarningsPresetFromInput();
        expect(document.getElementById('earnings-preset-select').value).toBe('CUSTOM');

        document.getElementById('earnings-conditions-input').value = '';
        syncEarningsPresetFromInput();
        expect(document.getElementById('earnings-preset-select').value).toBe('');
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

    test('loadFiltersFromResult with isReexecute=true does not append (Reload)', () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="alias-input">
            <input id="securities-file-input">
            <input id="securities-input">
            <div id="specific-filters"></div>
        `;
        const filterObj = {
            strategyType: 'PUT_CREDIT_SPREAD',
            securities: 'MSFT'
        };
        const dummyBtn = document.createElement('button');
        dummyBtn.dataset.filterConfig = escapeAttr(JSON.stringify(filterObj));
        dummyBtn.dataset.strategyName = 'Put Credit Spread';

        loadFiltersFromResult(dummyBtn, true);
        expect(document.getElementById('alias-input').value).toBe('Put Credit Spread');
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
        const executeBtn = document.createElement('button');
        executeBtn.dataset.filterConfig = escapeAttr(JSON.stringify(filterObj));
        executeBtn.dataset.strategyName = 'NVDA PCS';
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

    test('parseConditionString parses valid rules and handles invalid inputs', () => {
        expect(parseConditionString('DTE >= 25')).toEqual({ variable: 'DTE', operator: '>=', value: '25' });
        expect(parseConditionString('MAX_LOSS <= 1000')).toEqual({ variable: 'MAX_LOSS', operator: '<=', value: '1000' });
        expect(parseConditionString('EARNINGS_NEAREST_TO_DTE <= DTE - 10')).toEqual({
            variable: 'EARNINGS_NEAREST_TO_DTE',
            operator: '<=',
            value: 'DTE - 10'
        });
        expect(parseConditionString('INVALID')).toBeNull();
        expect(parseConditionString('')).toBeNull();
        expect(parseConditionString(null)).toBeNull();
    });

    test('addConditionRow and getConditionsFromContainer manage dynamic rows', () => {
        document.body.innerHTML = '<div id="trade-conditions"></div>';
        
        // Non-existent container returns null / empty
        expect(addConditionRow('non-existent', TRADE_VARIABLES)).toBeNull();
        expect(getConditionsFromContainer('non-existent')).toEqual([]);

        // Add row with prefill string
        const row1 = addConditionRow('trade-conditions', TRADE_VARIABLES, 'DTE >= 30');
        expect(row1).not.toBeNull();
        expect(row1.querySelector('.condition-var-select').value).toBe('DTE');
        expect(row1.querySelector('.condition-op-select').value).toBe('>=');
        expect(row1.querySelector('.condition-val-input').value).toBe('30');

        // Condition info button
        const infoBtn1 = row1.querySelector('.condition-info-btn');
        expect(infoBtn1).not.toBeNull();
        expect(infoBtn1.dataset.key).toBe('DTE');
        expect(infoBtn1.dataset.label).toBe('DTE');

        // Changing variable updates info button key and label
        const varSel1 = row1.querySelector('.condition-var-select');
        varSel1.value = 'MAX_LOSS';
        varSel1.dispatchEvent(new Event('change'));
        expect(infoBtn1.dataset.key).toBe('MAX_LOSS');
        expect(infoBtn1.dataset.label).toBe('MAX_LOSS ($)');

        // Clicking info button invokes showFilterHelp
        const origShowFilterHelp = window.showFilterHelp;
        window.showFilterHelp = jest.fn();
        infoBtn1.click();
        expect(window.showFilterHelp).toHaveBeenCalledWith(expect.anything(), 'MAX_LOSS', 'MAX_LOSS ($)');
        window.showFilterHelp = origShowFilterHelp;

        // Add row with custom variable
        const row2 = addConditionRow('trade-conditions', TRADE_VARIABLES, 'CUSTOM_VAR <= 50');
        expect(row2.querySelector('.condition-var-select').value).toBe('CUSTOM_VAR');

        // Add empty row
        const row3 = addConditionRow('trade-conditions', TRADE_VARIABLES);
        expect(row3.querySelector('.condition-var-select').value).toBe(TRADE_VARIABLES[0].value);
        expect(row3.querySelector('.condition-op-select').value).toBe(CONDITION_OPERATORS[0]);
        expect(row3.querySelector('.condition-val-input').value).toBe('');

        // getConditionsFromContainer ignores row with empty value
        let conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['MAX_LOSS >= 30', 'CUSTOM_VAR <= 50']);

        // Remove button removes row
        const removeBtn = row2.querySelector('.condition-remove-btn');
        removeBtn.click();
        conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['MAX_LOSS >= 30']);
    });

    test('createConditionValElement creates text input or select based on predefinedValues', () => {
        // Without predefinedValues: returns text input
        const numVar = { value: 'DTE', label: 'DTE' };
        const inputElem = createConditionValElement(numVar, '45');
        expect(inputElem.tagName).toBe('INPUT');
        expect(inputElem.type).toBe('text');
        expect(inputElem.value).toBe('45');
        expect(inputElem.classList.contains('condition-val-input')).toBe(true);

        // With predefinedValues: returns select element
        const bbVar = {
            value: 'BOLLINGER_BAND',
            label: 'Bollinger Band',
            predefinedValues: [
                { value: 'LOWER_BAND', label: 'Lower Band' },
                { value: 'UPPER_BAND', label: 'Upper Band' }
            ]
        };
        const selectElem = createConditionValElement(bbVar, 'LOWER_BAND');
        expect(selectElem.tagName).toBe('SELECT');
        expect(selectElem.classList.contains('condition-val-input')).toBe(true);
        expect(selectElem.value).toBe('LOWER_BAND');
        expect(selectElem.options.length).toBe(2);

        // With custom value not in predefinedValues: appends and selects custom option
        const customSelect = createConditionValElement(bbVar, 'CUSTOM_LEVEL');
        expect(customSelect.value).toBe('CUSTOM_LEVEL');
        expect(customSelect.options.length).toBe(3);

        // Supports simple string array for predefinedValues
        const strArrayVar = { value: 'MODE', label: 'Mode', predefinedValues: ['FAST', 'SLOW'] };
        const strSelect = createConditionValElement(strArrayVar, 'SLOW');
        expect(strSelect.tagName).toBe('SELECT');
        expect(strSelect.value).toBe('SLOW');
    });

    test('addConditionRow dynamically switches right-hand element when variable changes', () => {
        document.body.innerHTML = '<div id="trade-conditions"></div>';

        // Add row prefilled with BOLLINGER_BAND == LOWER_BAND
        const row = addConditionRow('trade-conditions', TRADE_VARIABLES, 'BOLLINGER_BAND == LOWER_BAND');
        expect(row).not.toBeNull();

        const varSel = row.querySelector('.condition-var-select');
        const opSel = row.querySelector('.condition-op-select');
        let valElem = row.querySelector('.condition-val-input');

        expect(varSel.value).toBe('BOLLINGER_BAND');
        expect(opSel.value).toBe('==');
        expect(valElem.tagName).toBe('SELECT');
        expect(valElem.value).toBe('LOWER_BAND');

        let conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['BOLLINGER_BAND == LOWER_BAND']);

        // Switch from BOLLINGER_BAND to a numeric variable (DTE)
        varSel.value = 'DTE';
        varSel.dispatchEvent(new Event('change'));

        valElem = row.querySelector('.condition-val-input');
        expect(valElem.tagName).toBe('INPUT');
        valElem.value = '35';

        conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['DTE >= 35']);

        // Switch back to BOLLINGER_BAND
        varSel.value = 'BOLLINGER_BAND';
        varSel.dispatchEvent(new Event('change'));

        valElem = row.querySelector('.condition-val-input');
        expect(valElem.tagName).toBe('SELECT');
        valElem.value = 'UPPER_BAND';

        conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['BOLLINGER_BAND == UPPER_BAND']);
    });

    test('loadTemplateParams with conditions populates condition rows', () => {
        document.body.innerHTML = `
            <input id="alias-input">
            <input id="securities-input">
            <input id="securities-file-input">
            <input data-filter="targetDTE">
            <input id="earnings-conditions-input" data-filter="earningsFilters.conditions">
            <select id="earnings-preset-select"><option value=""></option></select>
            <div id="trade-conditions"></div>
            <div id="specific-filters"></div>
            <div id="shortLeg-conditions"></div>
            <div id="longLeg-conditions"></div>
        `;

        const template = {
            strategyType: 'PUT_CREDIT_SPREAD',
            alias: 'PCS Conditions Template',
            securities: 'AAPL, MSFT',
            securitiesFile: 'portfolio',
            filter: {
                targetDTE: 45,
                conditions: ['DTE >= 25', 'MAX_LOSS <= 1000', 'RETURN_ON_RISK >= 12'],
                shortLeg: {
                    conditions: ['DELTA <= 0.2', 'OPEN_INTEREST >= 500']
                },
                earningsFilters: {
                    conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE']
                }
            }
        };

        loadTemplateParams(escapeAttr(JSON.stringify(template)));

        expect(document.getElementById('alias-input').value).toBe('PCS Conditions Template (Custom)');
        expect(document.getElementById('securities-input').value).toBe('AAPL, MSFT');
        expect(document.querySelector('[data-filter="targetDTE"]').value).toBe('45');
        expect(document.getElementById('earnings-conditions-input').value).toBe('DAYS_TO_NEXT_EARNINGS >= DTE');

        const tradeConds = getConditionsFromContainer('trade-conditions');
        expect(tradeConds).toEqual(['DTE >= 25', 'MAX_LOSS <= 1000', 'RETURN_ON_RISK >= 12']);

        const legConds = getConditionsFromContainer('shortLeg-conditions');
        expect(legConds).toEqual(['DELTA <= 0.2', 'OPEN_INTEREST >= 500']);
    });

    test('loadFiltersFromResult populates condition rows directly and supports legacy fallback', () => {
        document.body.innerHTML = `
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <input id="alias-input">
            <input id="securities-file-input">
            <input id="securities-input">
            <input data-filter="targetDTE">
            <input id="earnings-conditions-input" data-filter="earningsFilters.conditions">
            <select id="earnings-preset-select"><option value=""></option></select>
            <div id="trade-conditions"></div>
            <div id="specific-filters"></div>
            <div id="shortLeg-conditions"></div>
            <div id="longLeg-conditions"></div>
        `;

        // Case A: Result with conditions array
        const modernResult = {
            strategyType: 'PUT_CREDIT_SPREAD',
            targetDTE: 30,
            conditions: ['DTE >= 20', 'MAX_LOSS <= 800'],
            shortLeg: {
                conditions: ['DELTA <= 0.15']
            }
        };

        const btnA = document.createElement('button');
        btnA.dataset.filterConfig = escapeAttr(JSON.stringify(modernResult));
        btnA.dataset.strategyName = 'PCS Modern Run';

        loadFiltersFromResult(btnA);
        expect(getConditionsFromContainer('trade-conditions')).toEqual(['DTE >= 20', 'MAX_LOSS <= 800']);
        expect(getConditionsFromContainer('shortLeg-conditions')).toEqual(['DELTA <= 0.15']);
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

    test('technical variable registries exist and contain expected definitions', () => {
        expect(MA_VARIABLES.length).toBeGreaterThan(0);
        expect(VOLUME_VARIABLES.length).toBeGreaterThan(0);
        expect(HV_VARIABLES.length).toBeGreaterThan(0);
        expect(PRICE_DROP_VARIABLES.length).toBeGreaterThan(0);

        const priceVar = MA_VARIABLES.find(v => v.value === 'PRICE');
        expect(priceVar).toBeDefined();
        expect(priceVar.predefinedValues.map(p => p.value)).toContain('SMA50');
        expect(priceVar.predefinedValues.map(p => p.value)).toContain('BB_LOWER');

        const volVar = VOLUME_VARIABLES.find(v => v.value === 'VOLUME');
        expect(volVar).toBeDefined();
        expect(volVar.predefinedValues.map(p => p.value)).toContain('1000000');

        const hvVar = HV_VARIABLES.find(v => v.value === 'HV_RANK');
        expect(hvVar).toBeDefined();
        expect(hvVar.predefinedValues.map(p => p.value)).toContain('25');

        const dropVar = PRICE_DROP_VARIABLES.find(v => v.value === 'DROP_PCT');
        expect(dropVar).toBeDefined();
        expect(dropVar.predefinedValues.map(p => p.value)).toContain('3.0');
    });

    test('parseConditionString supports unary comparisons with default variable', () => {
        const full = parseConditionString('HV_RANK >= 25', 'HV_RANK');
        expect(full).toEqual({ variable: 'HV_RANK', operator: '>=', value: '25' });

        const unary = parseConditionString('>= 25', 'HV_RANK');
        expect(unary).toEqual({ variable: 'HV_RANK', operator: '>=', value: '25' });

        const unaryDrop = parseConditionString('>= 3.0', 'DROP_PCT');
        expect(unaryDrop).toEqual({ variable: 'DROP_PCT', operator: '>=', value: '3.0' });
    });

    test('createConditionValElement toggles companion custom input when __CUSTOM__ is chosen without window.prompt', () => {
        const customInput = document.createElement('input');
        customInput.className = 'form-input condition-custom-input';
        customInput.style.display = 'none';

        const varDef = {
            value: 'PRICE',
            allowCustom: true,
            predefinedValues: [
                { value: 'SMA50', label: 'SMA50' }
            ]
        };
        const elem = createConditionValElement(varDef, 'SMA50', customInput);
        expect(elem.tagName).toBe('SELECT');
        expect(customInput.style.display).toBe('none');

        // Selecting __CUSTOM__ reveals the companion input without window.prompt
        window.prompt = jest.fn();
        elem.value = '__CUSTOM__';
        elem.dispatchEvent(new Event('change'));
        expect(window.prompt).not.toHaveBeenCalled();
        expect(customInput.style.display).toBe('');

        // Selecting predefined value hides the companion input
        elem.value = 'SMA50';
        elem.dispatchEvent(new Event('change'));
        expect(customInput.style.display).toBe('none');
    });

    test('addConditionRow and getConditionsFromContainer manage inline custom text inputs', () => {
        document.body.innerHTML = '<div id="ma-conditions"></div>';
        const row = addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE >= SMA50');
        expect(row).not.toBeNull();

        const valSelect = row.querySelector('.condition-val-input');
        const customInp = row.querySelector('.condition-custom-input');
        expect(valSelect.value).toBe('SMA50');
        expect(customInp.style.display).toBe('none');
        expect(getConditionsFromContainer('ma-conditions')).toEqual(['PRICE >= SMA50']);

        // Switch to Custom
        valSelect.value = '__CUSTOM__';
        valSelect.dispatchEvent(new Event('change'));
        expect(customInp.style.display).toBe('');
        customInp.value = '150.5';

        expect(getConditionsFromContainer('ma-conditions')).toEqual(['PRICE >= 150.5']);

        // Switching back to predefined hides custom input and serializes predefined value
        valSelect.value = 'SMA200';
        valSelect.dispatchEvent(new Event('change'));
        expect(customInp.style.display).toBe('none');
        expect(getConditionsFromContainer('ma-conditions')).toEqual(['PRICE >= SMA200']);

        // Prefill custom condition row
        const customRow = addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE >= SMA50 * 95%');
        const customValSelect = customRow.querySelector('.condition-val-input');
        const customCustomInp = customRow.querySelector('.condition-custom-input');
        expect(customValSelect.value).toBe('__CUSTOM__');
        expect(customCustomInp.value).toBe('SMA50 * 95%');
        expect(customCustomInp.style.display).toBe('');
    });

    test('fillTechFiltersForm populates technical condition containers', () => {
        document.body.innerHTML = `
            <div id="ma-conditions"></div>
            <div id="volume-conditions"></div>
            <div id="hv-conditions"></div>
            <div id="priceDrop-conditions"></div>
            <select data-tech-filter="RSI" data-tech-field="condition">
                <option value="OVERSOLD">Oversold</option>
            </select>
            <select data-tech-filter="BOLLINGER_BAND" data-tech-field="condition">
                <option value="LOWER_BAND">Lower Band</option>
            </select>
            <input data-tech-filter="HISTORICAL_VOLATILITY" data-tech-field="period">
            <input data-tech-filter="PRICE_DROP" data-tech-field="lookbackDays">
        `;

        fillTechFiltersForm({
            RSI: { condition: 'OVERSOLD' },
            BOLLINGER_BAND: { condition: 'LOWER_BAND' },
            SIMPLE_MOVING_AVERAGE: { conditions: ['PRICE >= SMA50', 'SMA50 >= SMA200'] },
            VOLUME: { conditions: ['VOLUME >= 1000000', 'VOLUME_SMA20 >= VOLUME_SMA50 * 90%'] },
            HISTORICAL_VOLATILITY: { config: { period: 20 }, conditions: ['HV_RANK >= 25'] },
            PRICE_DROP: { config: { lookbackDays: 0 }, conditions: ['DROP_PCT >= 3.0'] }
        });

        expect(getConditionsFromContainer('ma-conditions')).toEqual(['PRICE >= SMA50', 'SMA50 >= SMA200']);
        expect(getConditionsFromContainer('volume-conditions')).toEqual(['VOLUME >= 1000000', 'VOLUME_SMA20 >= VOLUME_SMA50 * 90%']);
        expect(getConditionsFromContainer('hv-conditions')).toEqual(['HV_RANK >= 25']);
        expect(getConditionsFromContainer('priceDrop-conditions')).toEqual(['DROP_PCT >= 3.0']);
        expect(document.querySelector('[data-tech-filter="HISTORICAL_VOLATILITY"][data-tech-field="period"]').value).toBe('20');
        expect(document.querySelector('[data-tech-filter="PRICE_DROP"][data-tech-field="lookbackDays"]').value).toBe('0');
    });

    test('getTechnicalFiltersFromDOM extracts conditions from condition containers', () => {
        document.body.innerHTML = `
            <select data-tech-filter="RSI" data-tech-field="condition">
                <option value="BULLISH_CROSSOVER" selected>Bullish Crossover</option>
            </select>
            <select data-tech-filter="BOLLINGER_BAND" data-tech-field="condition">
                <option value="LOWER_BAND" selected>Lower Band</option>
            </select>
            <input data-tech-filter="HISTORICAL_VOLATILITY" data-tech-field="period" value="20">
            <input data-tech-filter="PRICE_DROP" data-tech-field="lookbackDays" value="5">
            <div id="ma-conditions"></div>
            <div id="volume-conditions"></div>
            <div id="hv-conditions"></div>
            <div id="priceDrop-conditions"></div>
        `;

        addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE >= SMA50');
        addConditionRow('volume-conditions', VOLUME_VARIABLES, 'VOLUME >= 1000000');
        addConditionRow('hv-conditions', HV_VARIABLES, 'HV_RANK >= 25');
        addConditionRow('priceDrop-conditions', PRICE_DROP_VARIABLES, 'DROP_PCT >= 3.0');

        const tf = getTechnicalFiltersFromDOM();
        expect(tf.RSI.condition).toBe('BULLISH_CROSSOVER');
        expect(tf.BOLLINGER_BAND.condition).toBe('LOWER_BAND');
        expect(tf.SIMPLE_MOVING_AVERAGE.conditions).toEqual(['PRICE >= SMA50']);
        expect(tf.VOLUME.conditions).toEqual(['VOLUME >= 1000000']);
        expect(tf.HISTORICAL_VOLATILITY.config.period).toBe(20);
        expect(tf.HISTORICAL_VOLATILITY.conditions).toEqual(['HV_RANK >= 25']);
        expect(tf.PRICE_DROP.config.lookbackDays).toBe(5);
        expect(tf.PRICE_DROP.conditions).toEqual(['DROP_PCT >= 3.0']);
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
        addConditionRow('volume-conditions', VOLUME_VARIABLES, 'VOLUME >= 1000000');

        API.post = jest.fn().mockResolvedValueOnce({ message: 'Execution started' });

        await executeCustom();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            strategyType: 'PUT_CREDIT_SPREAD',
            technicalFilters: expect.objectContaining({
                SIMPLE_MOVING_AVERAGE: { conditions: ['PRICE >= SMA50'] },
                VOLUME: { conditions: ['VOLUME >= 1000000'] }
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
            { id: 'custom-1', strategyName: 'Strategy 1', strategyType: 'PUT_CREDIT_SPREAD', requestParams: {}, results: [] },
            { id: 'custom-2', strategyName: 'Strategy 2', strategyType: 'IRON_CONDOR', requestParams: {}, results: [] }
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
        window.pollUntilComplete = jest.fn().mockResolvedValueOnce({ running: false });

        const started = await executeCustom('123', true);
        expect(started).toBe(true);
        expect(window.pollUntilComplete).toHaveBeenCalled();
        expect(API.post).toHaveBeenCalledWith('/api/execute/custom', expect.objectContaining({
            customResultId: 123
        }));
    });

    test('reexecuteAllCustomStrategies delegates to executeAllCustomCards', async () => {
        document.body.innerHTML = `
            <button id="execute-all-custom-btn">▶ Execute All</button>
            <div id="custom-results">
                <div class="card">
                    <button class="btn btn-sm btn-ghost" 
                        data-filter-config="{&quot;technicalFilters&quot;:{}}" 
                        data-strategy-name="PUT_CREDIT_SPREAD" 
                        onclick="reexecuteCustomStrategy(this, '101')">▶ Execute</button>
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
        window.pollUntilComplete = jest.fn().mockResolvedValue({ running: false });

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

    test('TRADE_VARIABLES includes Expected Move and directional breakeven variables and round-trips conditions', () => {
        const values = TRADE_VARIABLES.map(v => v.value);
        expect(values).toEqual(expect.arrayContaining([
            'LOWER_BREAKEVEN_PRICE',
            'UPPER_BREAKEVEN_PRICE',
            'LOWER_EXPECTED_MOVE_PRICE',
            'UPPER_EXPECTED_MOVE_PRICE',
            'DOWNSIDE_EXPECTED_MOVE_DOLLARS',
            'UPSIDE_EXPECTED_MOVE_DOLLARS',
            'DOWNSIDE_EXPECTED_MOVE_PCT',
            'UPSIDE_EXPECTED_MOVE_PCT'
        ]));

        document.body.innerHTML = '<div id="trade-conditions"></div>';
        addConditionRow('trade-conditions', TRADE_VARIABLES, 'LOWER_BREAKEVEN_PRICE <= LOWER_EXPECTED_MOVE_PRICE');
        addConditionRow('trade-conditions', TRADE_VARIABLES, 'UPPER_BREAKEVEN_PRICE >= UPPER_EXPECTED_MOVE_PRICE');

        expect(getConditionsFromContainer('trade-conditions')).toEqual([
            'LOWER_BREAKEVEN_PRICE <= LOWER_EXPECTED_MOVE_PRICE',
            'UPPER_BREAKEVEN_PRICE >= UPPER_EXPECTED_MOVE_PRICE'
        ]);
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
                <div class="card"><button onclick="reexecuteCustomStrategy(this, '1')">▶ Execute</button></div>
            </div>
            <div id="elapsed-text"></div>
        `;

        expect(await executeCustom()).toBe(false);

        document.getElementById('strategy-type').value = 'PUT_CREDIT_SPREAD';
        expect(await executeCustom()).toBe(false);

        document.getElementById('securities-input').value = 'AAPL';
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        window.pollUntilComplete = jest.fn().mockResolvedValueOnce({ running: false });
        expect(await executeCustom(null, true)).toBe(true);

        API.post = jest.fn().mockRejectedValueOnce(new Error('Batch err'));
        await expect(executeCustom(null, true)).rejects.toThrow('Batch err');

        API.post = jest.fn().mockRejectedValueOnce(new Error('Single err'));
        expect(await executeCustom(null, false)).toBe(false);

        const savedSPC = window.startPolling;
        window.startPolling = jest.fn(cb => cb());
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started single' });
        API.get = jest.fn().mockResolvedValue([]);
        expect(await executeCustom(null, false)).toBe(true);
        expect(document.getElementById('custom-progress').className).toBe('progress-container');
        window.startPolling = savedSPC;

        API.get = jest.fn()
            .mockResolvedValueOnce({ running: true, currentTask: 'Batch Run', startTimeMs: Date.now() - 2000 })
            .mockResolvedValueOnce([]);
        const savedStartPolling = window.startPolling;
        window.startPolling = jest.fn(cb => cb());
        await checkCustomExecutionStatus();
        expect(window.startPolling).toHaveBeenCalled();

        API.get = jest.fn().mockResolvedValueOnce({ running: false, alerts: [{ severity: 'ERROR', source: 'Bot', message: 'Warn' }] });
        await checkCustomExecutionStatus();
        window.startPolling = savedStartPolling;
    });
});


