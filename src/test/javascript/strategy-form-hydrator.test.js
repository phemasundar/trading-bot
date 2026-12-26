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

describe('Strategy Form Hydrator & Condition Builder Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.appConfig = null;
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
        appState.appConfig = {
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

        const strategyData = JSON.stringify(appState.appConfig.optionsStrategies[0]);
        loadTemplateParams(escapeAttr(strategyData));
        expect(document.getElementById('alias-input').value).toContain('PCS Template (Custom)');
        expect(document.querySelector('[data-filter="minDTE"]').value).toBe('30');
    });

    test('renderStrategyTemplates and loadTemplateParams with termType displays detailed name and populates alias', async () => {
        document.body.innerHTML = `
            <div id="strategy-templates"></div>
            <input id="alias-input">
        `;
        appState.appConfig = {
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

        const strategyData = JSON.stringify(appState.appConfig.optionsStrategies[0]);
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

        CardStore.setFilterConfig('pcs-1', filterObj);
        CardStore.setCardName('pcs-1', 'Put Credit Spread');
        const dummyBtn = document.createElement('button');
        dummyBtn.dataset.cardId = 'pcs-1';

        loadFiltersFromResult(dummyBtn);
        expect(document.getElementById('alias-input').value).toBe('Put Credit Spread');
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
        CardStore.setFilterConfig('card-pcs-test', filterObj);
        CardStore.setCardName('card-pcs-test', 'Put Credit Spread');
        const dummyBtn = document.createElement('button');
        dummyBtn.dataset.cardId = 'card-pcs-test';
        dummyBtn.dataset.resultId = 'pcs-test';

        loadFiltersFromResult(dummyBtn, true);
        expect(document.getElementById('alias-input').value).toBe('Put Credit Spread');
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

        CardStore.setFilterConfig('pcs-modern', modernResult);
        CardStore.setCardName('pcs-modern', 'PCS Modern Run');
        const btnA = document.createElement('button');
        btnA.dataset.cardId = 'pcs-modern';

        loadFiltersFromResult(btnA);
        expect(getConditionsFromContainer('trade-conditions')).toEqual(['DTE >= 20', 'MAX_LOSS <= 800']);
        expect(getConditionsFromContainer('shortLeg-conditions')).toEqual(['DELTA <= 0.15']);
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



});
