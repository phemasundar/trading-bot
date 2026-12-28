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
    logout,
    addConditionRow,
    getConditionsFromContainer,
    CONDITION_OPERATORS,
    TRADE_VARIABLES,
    LEG_VARIABLES,
    MA_VARIABLES,
    VOLUME_VARIABLES,
    HV_VARIABLES,
    PRICE_DROP_VARIABLES,
    parseConditionString,
    createConditionValElement
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();
const modalsHelp = require('../../main/resources/static/js/components/modals-help');


describe('Technical Filters DOM Parser', () => {
    test('getTechnicalFiltersFromDOM should build technicalFilters object', () => {
        document.body.innerHTML = `
            <input data-tech-filter="RSI" data-tech-field="condition" value="OVERSOLD">
            <input data-tech-filter="RSI" data-tech-field="period" value="14">
            <div id="ma-conditions"></div>
        `;

        addConditionRow('ma-conditions', MA_VARIABLES, 'SMA20 > SMA50');
        const tf = getTechnicalFiltersFromDOM();

        expect(tf.RSI.condition).toBe('OVERSOLD');
        expect(tf.RSI.config.period).toBe(14);
        expect(tf.SIMPLE_MOVING_AVERAGE.conditions).toEqual(['SMA20 > SMA50']);
    });

    test('getTechnicalFiltersFromDOM should throw error for CUSTOM_RANGE RSI missing bounds', () => {
        document.body.innerHTML = `
            <input data-tech-filter="RSI" data-tech-field="condition" value="CUSTOM_RANGE">
            <input data-tech-filter="RSI" data-tech-field="min" value="20">
        `;

        expect(() => getTechnicalFiltersFromDOM()).toThrow('Min RSI and Max RSI are mandatory');
    });
});

describe('Filter Help Tooltip Balloon', () => {
    test('showFilterHelp should create tooltip element on target element click', () => {
        document.body.innerHTML = '<button id="btn-info"></button>';
        const btn = document.getElementById('btn-info');
        const event = {
            stopPropagation: jest.fn(),
            preventDefault: jest.fn(),
            currentTarget: btn
        };

        showFilterHelp(event, 'minDelta', 'Min Delta');

        const tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip).not.toBeNull();
        expect(tooltip.innerHTML).toContain('Min Delta');
    });

    test('showTechFilterHelp handles RSI, Bollinger Band, and generic filters', () => {
        document.body.innerHTML = `
            <button id="btn-rsi"></button>
            <select data-tech-filter="RSI" data-tech-field="condition">
                <option value="OVERSOLD">Oversold (&lt;30)</option>
            </select>
            <button id="btn-bb"></button>
            <select data-tech-filter="BOLLINGER_BAND" data-tech-field="condition">
                <option value="LOWER_BAND">At/below lower band</option>
            </select>
        `;
        const btnRsi = document.getElementById('btn-rsi');
        const eventRsi = { stopPropagation: jest.fn(), preventDefault: jest.fn(), currentTarget: btnRsi };
        showTechFilterHelp(eventRsi, 'RSI');
        let tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip).not.toBeNull();
        expect(tooltip.dataset.key).toBe('RSI.OVERSOLD');

        const btnBb = document.getElementById('btn-bb');
        const eventBb = { stopPropagation: jest.fn(), preventDefault: jest.fn(), currentTarget: btnBb };
        showTechFilterHelp(eventBb, 'BOLLINGER_BAND');
        tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip).not.toBeNull();
        expect(tooltip.dataset.key).toBe('BOLLINGER_BAND.LOWER_BAND');

        showTechFilterHelp(eventBb, 'volumeRules');
        tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip.dataset.key).toBe('volumeRules');
    });

    test('showScreenerTypeHelp handles selected screener type and default', () => {
        document.body.innerHTML = `
            <button id="btn-sc"></button>
            <select id="screener-type">
                <option value="">Select a screener...</option>
                <option value="RSI_BB_BULLISH_CROSSOVER" selected>RSI BB Bullish Crossover</option>
            </select>
        `;
        const btnSc = document.getElementById('btn-sc');
        const eventSc = { stopPropagation: jest.fn(), preventDefault: jest.fn(), currentTarget: btnSc };
        showScreenerTypeHelp(eventSc);
        let tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip).not.toBeNull();
        expect(tooltip.dataset.key).toBe('RSI_BB_BULLISH_CROSSOVER');

        document.getElementById('screener-type').selectedIndex = 0;
        document.getElementById('screener-type').value = '';
        showScreenerTypeHelp(eventSc);
        tooltip = document.querySelector('.tooltip-balloon');
        expect(tooltip.dataset.key).toBe('screenerType');
    });
});

describe('Technical Filters Form Filling', () => {
    test('fillTechFiltersForm should fill inputs from technical filters config map', () => {
        document.body.innerHTML = `
            <input data-tech-filter="RSI" data-tech-field="condition" />
            <div id="volume-conditions"></div>
        `;

        const techFilters = {
            RSI: { condition: 'RSI_UNDER_30' },
            DOLLAR_VOLUME: { conditions: ['DOLLAR_VOLUME >= 50000000'] }
        };

        fillTechFiltersForm(techFilters);

        expect(document.querySelector('[data-tech-filter="RSI"][data-tech-field="condition"]').value).toBe('RSI_UNDER_30');
        expect(getConditionsFromContainer('volume-conditions')).toEqual(['DOLLAR_VOLUME >= 50000000']);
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
        const helpSpy = jest.spyOn(modalsHelp, 'showFilterHelp').mockImplementation(() => {});
        infoBtn1.click();
        expect(helpSpy).toHaveBeenCalledWith(expect.anything(), 'MAX_LOSS', 'MAX_LOSS ($)');
        helpSpy.mockRestore();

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

        const row = addConditionRow('trade-conditions', TRADE_VARIABLES, 'LOWER_BREAKEVEN_PRICE <= LOWER_EXPECTED_MOVE_PRICE');
        expect(row).not.toBeNull();

        const varSel = row.querySelector('.condition-var-select');
        const opSel = row.querySelector('.condition-op-select');
        let valElem = row.querySelector('.condition-val-input');

        expect(varSel.value).toBe('LOWER_BREAKEVEN_PRICE');
        expect(opSel.value).toBe('<=');
        expect(valElem.tagName).toBe('INPUT');
        expect(valElem.value).toBe('LOWER_EXPECTED_MOVE_PRICE');

        let conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['LOWER_BREAKEVEN_PRICE <= LOWER_EXPECTED_MOVE_PRICE']);

        // Switch to a variable with predefinedValues in MA_VARIABLES
        const bbRow = addConditionRow('trade-conditions', [{ value: 'MODE', label: 'Mode', operators: ['=='], allowCustom: false, predefinedValues: ['A', 'B'] }], 'MODE == A');
        expect(bbRow.querySelector('.condition-val-input').tagName).toBe('SELECT');
        bbRow.remove();

        // Switch variable to numeric DTE
        varSel.value = 'DTE';
        varSel.dispatchEvent(new Event('change'));

        valElem = row.querySelector('.condition-val-input');
        expect(valElem.tagName).toBe('INPUT');
        valElem.value = '35';

        conds = getConditionsFromContainer('trade-conditions');
        expect(conds).toEqual(['DTE >= 35']);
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

        const volVar = VOLUME_VARIABLES.find(v => v.value === 'DOLLAR_VOLUME');
        expect(volVar).toBeDefined();
        expect(volVar.predefinedValues.map(p => p.value)).toContain('50000000');
        expect(VOLUME_VARIABLES.find(v => v.value === 'VOLUME')).toBeUndefined();

        const hvVar = HV_VARIABLES.find(v => v.value === 'HV_RANK');
        expect(hvVar).toBeDefined();
        expect(hvVar.predefinedValues.map(p => p.value)).toContain('25');

        const dropVar = PRICE_DROP_VARIABLES.find(v => v.value === 'DROP_PCT');
        expect(dropVar).toBeDefined();
        expect(dropVar.predefinedValues.map(p => p.value)).toContain('3.0');
    });

    test('parseConditionString rejects LHS-less unary strings and requires explicit LHS variable', () => {
        const full = parseConditionString('HV_RANK >= 25');
        expect(full).toEqual({ variable: 'HV_RANK', operator: '>=', value: '25' });

        expect(parseConditionString('>= 25')).toBeNull();
        expect(parseConditionString('>= 3.0')).toBeNull();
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

});
