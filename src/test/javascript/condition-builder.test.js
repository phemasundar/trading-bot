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
            VOLUME: { conditions: ['VOLUME >= 1000000'] }
        };

        fillTechFiltersForm(techFilters);

        expect(document.querySelector('[data-tech-filter="RSI"][data-tech-field="condition"]').value).toBe('RSI_UNDER_30');
        expect(getConditionsFromContainer('volume-conditions')).toEqual(['VOLUME >= 1000000']);
    });
});
