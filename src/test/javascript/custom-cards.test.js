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
    confirmDeleteCustomScreenerResult,
    deleteCustomResult,
    deleteCustomScreenerResult,
    renderTemplateAccordionList,
    appState,
    CardStore,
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
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();


describe('Delete Result Modals and Actions', () => {
    test('deleteCustomResult should call API.delete and remove card element', async () => {
        const card = document.createElement('div');
        jest.spyOn(API, 'delete').mockResolvedValueOnce({});

        await deleteCustomResult('res-123', card);

        expect(API.delete).toHaveBeenCalledWith('/api/results/custom/res-123');
    });

    test('confirmDeleteCustomResult should insert confirmation overlay', () => {
        document.body.innerHTML = '';
        confirmDeleteCustomResult('res-123', document.createElement('div'));

        const overlay = document.querySelector('.delete-confirm-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.innerHTML).toContain('Delete Execution Result?');
    });

    test('deleteCustomScreenerResult should call API.delete for screener result', async () => {
        const card = document.createElement('div');
        jest.spyOn(API, 'delete').mockResolvedValueOnce({});

        await deleteCustomScreenerResult('scr-456', card);

        expect(API.delete).toHaveBeenCalledWith('/api/results/custom/screeners/scr-456');
    });

    test('confirmDeleteCustomScreenerResult should insert screener delete overlay', () => {
        document.body.innerHTML = '';
        confirmDeleteCustomScreenerResult('scr-456', document.createElement('div'));

        const overlay = document.querySelector('.modal-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.innerHTML).toContain('Delete Screener Result');
    });
});

describe('Custom Result Deletion Modals', () => {
    test('confirmDeleteCustomScreenerResult should show modal', () => {
        document.body.innerHTML = `
            <div class="card">
                <div class="card-header" data-target="sc-123">Header</div>
            </div>
        `;

        const mockEvent = { stopPropagation: jest.fn() };
        confirmDeleteCustomScreenerResult('sc-123', document.querySelector('.card'));

        const overlay = document.querySelector('.modal-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.textContent).toContain('Delete Screener Result');
    });

    test('deleteCustomScreenerResult should call API.delete', async () => {
        const card = document.createElement('div');
        jest.spyOn(API, 'delete').mockResolvedValueOnce({ success: true });

        await deleteCustomScreenerResult('sc-123', card);

        expect(API.delete).toHaveBeenCalledWith('/api/results/custom/screeners/sc-123');
    });
});

describe('Result Card Filter Details Toggle', () => {
    test('clicking .filter-details-toggle should toggle open class on body and arrow', () => {
        global.CSS = { escape: s => s.replace(/\./g, '\\.') };

        const result = {
            strategyId: '101',
            strategyName: 'Bull Put Spread',
            trades: [{ symbol: 'AAPL' }],
            filterConfig: { minDelta: 0.15 }
        };

        const card = buildResultCard(result, 'Standard');
        document.body.appendChild(card);

        const toggle = card.querySelector('.filter-details-toggle');
        expect(toggle).not.toBeNull();

        toggle.dispatchEvent(new MouseEvent('click', { bubbles: true }));

        const body = card.querySelector('.filter-details-body');
        expect(body).not.toBeNull();
        expect(body.classList.contains('open')).toBe(true);
    });

    test('buildResultCard with no trades and descriptionFile should set disabled style and disable info button', () => {
        const result = {
            strategyId: '102',
            strategyName: 'Iron Condor',
            descriptionFile: 'iron-condor.md',
            trades: []
        };

        const card = buildResultCard(result, 'Standard');
        expect(card.className).toContain('disabled');

        const infoBtn = card.querySelector('.info-btn');
        expect(infoBtn).not.toBeNull();
        expect(infoBtn.style.opacity).toBe('0.5');

        const mockEvent = { stopPropagation: jest.fn(), preventDefault: jest.fn() };
        infoBtn.onclick(mockEvent);
        expect(mockEvent.stopPropagation).toHaveBeenCalled();
    });

    test('renderTermGroups should sort groups by termWeight including Daily and Custom terms', () => {
        const container = document.createElement('div');
        const results = [
            { filterConfig: { termType: 'Daily' }, strategyName: 'Daily Strategy', trades: [] },
            { filterConfig: { termType: 'Custom Alpha' }, strategyName: 'Alpha Strategy', trades: [] },
            { filterConfig: { termType: 'Custom Beta' }, strategyName: 'Beta Strategy', trades: [] },
            { filterConfig: {}, strategyName: 'Other Strategy', trades: [] }
        ];

        renderTermGroups(container, results);
        expect(container.children.length).toBe(4);
    });

    test('deleteCustomResult should handle API failure gracefully', async () => {
        jest.spyOn(API, 'delete').mockRejectedValueOnce(new Error('Server Error'));
        await deleteCustomResult('res-123', null);
        const toast = document.querySelector('.toast-error');
        expect(toast).not.toBeNull();
        expect(toast.textContent).toContain('Failed to delete: Server Error');
    });

    test('deleteCustomScreenerResult should handle API failure gracefully', async () => {
        document.body.innerHTML = '';
        jest.spyOn(API, 'delete').mockRejectedValueOnce(new Error('Network Fail'));
        await deleteCustomScreenerResult('sc-999', null);
        const toast = document.querySelector('.toast-error');
        expect(toast).not.toBeNull();
        expect(toast.textContent).toContain('Failed to delete: Network Fail');
    });

    test('confirmDeleteCustomResult should render deletion overlay with confirm button', () => {
        document.body.innerHTML = '';
        const card = document.createElement('div');

        confirmDeleteCustomResult('res-777', card);
        const overlay = document.querySelector('.modal-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.querySelector('#confirm-delete-btn')).not.toBeNull();
    });

    test('confirmDeleteCustomScreenerResult should render deletion overlay with confirm button', () => {
        document.body.innerHTML = '';
        const card = document.createElement('div');

        const mockEvent = { stopPropagation: jest.fn() };
        confirmDeleteCustomScreenerResult('sc-777', card);
        const overlay = document.querySelector('.modal-overlay');
        expect(overlay).not.toBeNull();
        expect(overlay.querySelector('#confirm-delete-btn')).not.toBeNull();
    });

    test('buildScreenerTable should render SMA columns for maValues and call buildDropScreenerTable for dropType', () => {
        const resultsWithMA = [
            { ticker: 'MSFT', currentPrice: 400.5, maValues: { 20: 395.0, 50: 380.0 } }
        ];

        const htmlMA = buildScreenerTable(resultsWithMA, 'sc-table-1');
        expect(htmlMA).toContain('SMA 50');
        expect(htmlMA).toContain('SMA 20');

        const resultsDrop = [
            { ticker: 'TSLA', dropType: 'PERCENT_DROP', currentPrice: 200.0 }
        ];

        const htmlDrop = buildScreenerTable(resultsDrop, 'sc-table-2');
        expect(htmlDrop).not.toBeNull();
    });

    test('buildScreenerTable renders ATR/NATR and HV/IV columns for ATR and VOLATILITY screeners', () => {
        CardStore.setFilterConfig('scr-atr', { screenerType: 'ATR' });
        const atrHtml = buildScreenerTable([{
            symbol: 'NVDA', companyName: 'NVIDIA', currentPrice: 100.0, atr: 2.5, volume: 1000000
        }], 'scr-atr');
        expect(atrHtml).toContain('data-col="atr"');
        expect(atrHtml).toContain('$2.50');
        expect(atrHtml).toContain('2.50%');

        CardStore.setFilterConfig('scr-vol', { screenerType: 'VOLATILITY' });
        const volHtml = buildScreenerTable([{
            symbol: 'TSLA', companyName: 'Tesla', currentPrice: 200.0,
            historicalVolatility: 48.2, historicalVolatilityRank: 72.5,
            ivPercentile: 81.0, ivRank: 68.0, currentIV: 55.0
        }], 'scr-vol');
        expect(volHtml).toContain('data-col="hv"');
        expect(volHtml).toContain('48.2%');
        expect(volHtml).toContain('72.5');
        expect(volHtml).toContain('81.0% / 68.0%');
    });

    test('buildScreenerTable should render Bollinger Bands, MA comparisons, and volume ratio in detail attributes', () => {
        const screenerResults = [
            {
                ticker: 'NVDA',
                symbol: 'NVDA',
                currentPrice: 120.0,
                bollingerLower: 115.0,
                bollingerUpper: 130.0,
                priceTouchingLowerBand: true,
                maValues: { 20: 125.0, 50: 110.0 },
                volumeRatio: 2.5
            },
            {
                ticker: 'AMD',
                symbol: 'AMD',
                currentPrice: 150.0,
                bollingerLower: 140.0,
                bollingerUpper: 148.0,
                priceTouchingUpperBand: true,
                maValues: { 20: 145.0 }
            },
            {
                ticker: 'INTC',
                symbol: 'INTC',
                currentPrice: 30.0,
                bollingerLower: 28.0,
                bollingerUpper: 35.0,
                maValues: { 20: 32.0 }
            }
        ];

        const html = buildScreenerTable(screenerResults, 'sc-table-std');
        expect(html).toContain('Touching Lower');
        expect(html).toContain('Touching Upper');
        expect(html).toContain('Within bands');
        expect(html).toContain('Below SMA20');
        expect(html).toContain('Above SMA50');
    });

    test('handleTableSort should support 3rd click reset and sorting by volume, maxLoss, ror', () => {
        document.body.innerHTML = `
            <div id="content-table-sort-test">
                <table class="data-table"><tbody></tbody></table>
            </div>
        `;

        CardStore.setTrades('table-sort-test', [
            { symbol: 'AAPL', volume: 100, maxLoss: 500, returnOnRisk: 10, dte: 30 },
            { symbol: 'MSFT', volume: 500, maxLoss: 200, returnOnRisk: 25, dte: 45 }
        ]);

        // 1st click: asc
        handleTableSort('table-sort-test', 'volume');
        expect(appState.tableSortState['table-sort-test'].direction).toBe('asc');

        // 2nd click: desc
        handleTableSort('table-sort-test', 'volume');
        expect(appState.tableSortState['table-sort-test'].direction).toBe('desc');

        // 3rd click: reset
        handleTableSort('table-sort-test', 'volume');
        expect(appState.tableSortState['table-sort-test'].direction).toBeNull();

        // Sort by maxLoss
        handleTableSort('table-sort-test', 'maxLoss');

        // Sort by ror with dynamic calculation
        appState.tradeDataMap['table-sort-test'][0].returnOnRiskCAGR = null;
        handleTableSort('table-sort-test', 'ror');
    });

    test('handleTableSort should support screener and drop screener table types', () => {
        document.body.innerHTML = `
            <div id="content-screener-sort-test">
                <table class="data-table"><tbody></tbody></table>
            </div>
            <div id="content-drop-sort-test">
                <table class="data-table"><tbody></tbody></table>
            </div>
        `;

        CardStore.setTrades('screener-sort-test', [
            { ticker: 'AAPL', currentPrice: 150.0 },
            { ticker: 'MSFT', currentPrice: 300.0 }
        ], 'screener');
        CardStore.setTrades('drop-sort-test', [
            { ticker: 'TSLA', dropType: 'PERCENT_DROP', currentPrice: 200.0 }
        ], 'drop');

        handleTableSort('screener-sort-test', 'ticker');
        handleTableSort('drop-sort-test', 'ticker');
        expect(document.querySelector('#content-screener-sort-test table')).not.toBeNull();
        expect(document.querySelector('#content-drop-sort-test table')).not.toBeNull();
    });

    test('renderTemplateAccordionList fetches /api/config via authApi.API when appState.appConfig is null', async () => {
        document.body.innerHTML = '<div id="template-list"></div>';
        appState.appConfig = null;
        const mockConfig = {
            optionsStrategies: [
                { strategyType: 'PUT_CREDIT_SPREAD', alias: 'Weekly PCS', enabled: true }
            ]
        };
        const getSpy = jest.spyOn(API, 'get').mockResolvedValueOnce(mockConfig);

        await renderTemplateAccordionList({
            containerId: 'template-list',
            configKey: 'optionsStrategies',
            filterFn: item => item.strategyType === 'PUT_CREDIT_SPREAD',
            buildHeaderContentFn: (item, pill) => `<strong>${item.alias}</strong> ${pill}`,
            buildBodyContentFn: () => '<p>Details</p>'
        });

        expect(getSpy).toHaveBeenCalledWith('/api/config');
        expect(appState.appConfig).toEqual(mockConfig);
        expect(document.querySelectorAll('#template-list .config-card')).toHaveLength(1);
        expect(document.getElementById('template-list').innerHTML).toContain('Weekly PCS');
    });
});
