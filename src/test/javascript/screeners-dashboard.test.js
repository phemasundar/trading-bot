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


describe('Execute Screener Configuration', () => {
    test('renderScreenerTemplates should render matching technical screeners from config', async () => {
        document.body.innerHTML = '<div id="screener-templates"></div>';

        window.appConfig = {
            technicalScreeners: [
                { alias: 'My Drop Screener', screenerType: 'PRICE_DROP', enabled: true }
            ]
        };

        await renderScreenerTemplates('PRICE_DROP');

        const container = document.getElementById('screener-templates');
        expect(container.innerHTML).toContain('My Drop Screener');
        expect(container.innerHTML).toContain('pill-enabled');
    });

    test('loadScreenerTemplateParams should set inputs from screener JSON', () => {
        document.body.innerHTML = `
            <input id="screener-alias-input">
            <input id="screener-securities-input">
            <input id="screener-securities-file-input">
            <input id="execute-rsiCondition" data-tech-filter="RSI" data-tech-field="condition">
        `;

        const screener = {
            alias: 'RSI Oversold',
            securities: 'AAPL',
            technicalFilters: {
                RSI: { condition: 'OVERSOLD' }
            }
        };

        loadScreenerTemplateParams(escapeAttr(JSON.stringify(screener)));

        expect(document.getElementById('screener-alias-input').value).toContain('RSI Oversold (Custom)');
        expect(document.getElementById('screener-securities-input').value).toBe('AAPL');
        expect(document.getElementById('execute-rsiCondition').value).toBe('OVERSOLD');
    });

    test('executeCustomScreener should post payload to /api/execute/screener/custom', async () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="PRICE_DROP" selected>Price Drop</option></select>
            <input id="screener-alias-input" value="Custom Drop Test">
            <input id="screener-securities-input" value="TSLA">
            <input id="screener-securities-file-input" value="">
            <div id="screener-custom-progress"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Screener started' });

        await executeCustomScreener();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom-screener', expect.objectContaining({
            screenerType: 'PRICE_DROP',
            securities: 'TSLA',
            alias: 'Custom Drop Test'
        }));
    });
});

describe('Screener Templates & Parameters Loading', () => {
    test('onScreenerTypeChange should update DOM inputs and render screener templates', () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="RSI_OVERSOLD" selected>RSI Oversold</option></select>
            <div id="sc-priceDropRules-group"></div>
            <div id="sc-lookbackDays-group"></div>
            <select id="sc-rsiCondition"></select>
            <select id="sc-bollingerCondition"></select>
            <div id="screener-templates"></div>
        `;

        window.appConfig = {
            technicalScreeners: [
                { screenerType: 'RSI_OVERSOLD', alias: 'RSI Dip Picker', enabled: true }
            ]
        };

        onScreenerTypeChange();

        const templates = document.getElementById('screener-templates');
        expect(templates.innerHTML).toContain('RSI Dip Picker');
    });

    test('loadScreenerTemplateParams should populate form inputs from JSON screener', () => {
        document.body.innerHTML = `
            <input id="screener-alias-input" />
            <input id="screener-securities-input" />
            <input id="screener-securities-file-input" />
            <select id="sc-rsiCondition"></select>
        `;

        const screener = {
            alias: 'RSI Oversold Template',
            securities: 'AAPL, SPY',
            technicalFilters: {
                RSI: { condition: 'RSI_UNDER_30' }
            }
        };

        const jsonStr = escapeAttr(JSON.stringify(screener));
        loadScreenerTemplateParams(jsonStr);

        expect(document.getElementById('screener-alias-input').value).toContain('RSI Oversold Template');
        expect(document.getElementById('screener-securities-input').value).toBe('AAPL, SPY');
    });
});

describe('Screener Filters & Execution', () => {
    test('loadScreenerFiltersFromResult should populate screener form inputs from JSON params', () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="RSI_OVERSOLD">RSI Oversold</option></select>
            <input id="screener-alias-input" />
            <input id="screener-securities-file-input" />
            <input id="screener-securities-input" />
            <div id="screener-tech-filters-container"></div>
            <div class="main-content"><div class="card"></div></div>
        `;

        const params = {
            screenerType: 'RSI_OVERSOLD',
            alias: 'Saved Screener Alias',
            securities: 'AAPL, NVDA'
        };

        const jsonStr = escapeAttr(JSON.stringify(params));
        const mockEvent = { stopPropagation: jest.fn() };

        loadScreenerFiltersFromResult(jsonStr, mockEvent);

        expect(document.getElementById('screener-alias-input').value).toBe('Saved Screener Alias');
        expect(document.getElementById('screener-securities-input').value).toBe('AAPL, NVDA');
    });

    test('executeCustomScreener should post payload to /api/execute/custom-screener', async () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="RSI_OVERSOLD" selected>RSI Oversold</option></select>
            <input id="screener-alias-input" value="Custom Run" />
            <input id="screener-securities-file-input" value="" />
            <input id="screener-securities-input" value="AAPL, TSLA" />
            <div id="screener-tech-filters-container"></div>
            <div id="custom-screener-progress"></div>
        `;

        jest.spyOn(API, 'post').mockResolvedValueOnce({ message: 'Screener submitted' });

        await executeCustomScreener();

        expect(API.post).toHaveBeenCalledWith('/api/execute/custom-screener', expect.objectContaining({
            screenerType: 'RSI_OVERSOLD',
            alias: 'Custom Run',
            securities: 'AAPL, TSLA'
        }));
    });
});

describe('Custom Screener Results & Status', () => {
    test('loadCustomScreenerResults should fetch custom screener results and render cards', async () => {
        document.body.innerHTML = '<div id="screener-custom-results"></div>';

        const mockResults = [
            { id: 1, screenerType: 'RSI_OVERSOLD', matches: [{ symbol: 'AAPL', currentPrice: 220 }] }
        ];

        jest.spyOn(API, 'get').mockResolvedValueOnce(mockResults);

        await loadCustomScreenerResults();

        const container = document.getElementById('screener-custom-results');
        expect(container.children.length).toBe(1);
    });

    test('checkCustomScreenerExecutionStatus should handle running status', async () => {
        document.body.innerHTML = '<div id="screener-custom-progress" style="display:none"></div>';

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            running: true,
            currentTask: 'RSI Screener',
            startTimeMs: Date.now()
        });

        await checkCustomScreenerExecutionStatus();

        const progress = document.getElementById('screener-custom-progress');
        expect(progress.style.display).toBe('block');
    });
});
