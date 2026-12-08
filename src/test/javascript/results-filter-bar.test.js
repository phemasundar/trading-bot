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
    loadOptionsResults,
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
    appState,
    CardStore,
    API
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();


describe('Results Filter Bar Tests', () => {

    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.tradeDataMap = {};
        appState.activeDashboardFilters = {};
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
});
