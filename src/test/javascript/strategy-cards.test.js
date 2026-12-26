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
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();
window.scrollTo = jest.fn();


describe('Strategy Cards, Columns & Term Groups Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.tableSortState = {};
        appState.tradeDataMap = {};
        appState.activeDashboardFilters = {};
    });

    test('buildResultCard should render strategy card header, badge, and trade table', () => {
        const mockResult = {
            strategyId: 'pcs-1',
            strategyName: 'Short PCS',
            filterConfig: { minDTE: 30, maxDTE: 45, technicalFilters: 'OVERSOLD' },
            trades: [
                {
                    symbol: 'AAPL',
                    returnOnRisk: 15.5,
                    maxProfit: 75,
                    expirationDate: '2026-04-17',
                    optionType: 'PUT',
                    underlyingPrice: 150.0,
                    legs: [{ optionType: 'PUT', strikePrice: 145, delta: 0.20 }]
                }
            ]
        };

        const cardElement = buildResultCard(mockResult, 'Custom');
        expect(cardElement.innerHTML).toContain('Short PCS');
        expect(cardElement.innerHTML).toContain('Custom');
        expect(cardElement.innerHTML).toContain('AAPL');
        expect(cardElement.innerHTML).toContain('Min D T E');
        expect(cardElement.innerHTML).toContain('OVERSOLD');
    });

    test('buildResultCard on execute page should render Load, Execute, and Delete buttons for custom result', () => {
        document.body.innerHTML = '<select id="strategy-type"></select>';
        const mockResult = {
            strategyId: '123',
            strategyName: 'Custom PCS',
            filterConfig: { minDTE: 30 },
            trades: []
        };

        const card = buildResultCard(mockResult, 'Custom');
        expect(card.innerHTML).toContain('>⬆ Load</button>');
        expect(card.innerHTML).not.toContain('>Load Filters</button>');
        expect(card.innerHTML).not.toContain('>⬆ Load Filters</button>');
        expect(card.innerHTML).toContain('>▶ Execute</button>');
        expect(card.innerHTML).toContain('data-action="reexecute-custom-strategy"');
        expect(card.innerHTML).toContain('data-result-id="123"');
        expect(card.innerHTML).toContain('🗑 Delete');
    });

    test('buildScreenerCard on execute screener page should render Load, Execute, and Delete buttons identically to strategy cards', () => {
        document.body.innerHTML = '<select id="screener-type"></select>';
        const mockResult = {
            screenerId: '456',
            screenerName: 'Custom RSI Screener',
            filterConfig: { screenerType: 'RSI_OVERSOLD' },
            results: []
        };

        const card = buildScreenerCard(mockResult, true);
        expect(card.innerHTML).toContain('>⬆ Load</button>');
        expect(card.innerHTML).toContain('data-action="load-screener-filters-from-result"');
        expect(card.innerHTML).not.toContain('>⬆ Load Filters</button>');
        expect(card.innerHTML).toContain('>▶ Execute</button>');
        expect(card.innerHTML).toContain('data-action="reexecute-custom-screener"');
        expect(card.innerHTML).toContain('🗑 Delete');
        expect(card.innerHTML).toContain('data-action="confirm-delete-custom-screener"');
        expect(card.innerHTML).toContain('data-result-id="456"');
    });

    test('renderCardActionButtons should handle margin assignment and attribute escaping', () => {
        const res = renderCardActionButtons({
            hasLoad: true,
            loadAction: 'do-load',
            hasExecute: true,
            executeAction: 'do-exec',
            hasDelete: true,
            deleteAction: 'do-del',
            dataAttrs: { 'data-test': 'val"1' }
        });
        expect(res.loadBtn).toContain('style="margin-left: auto;"');
        expect(res.loadBtn).toContain('data-test="val&quot;1"');
        expect(res.executeBtn).toContain('style="margin-left: 4px;"');
        expect(res.deleteBtn).toContain('style="margin-left: 4px;"');
    });

    test('buildScreenerCard should render technical screener card with table', () => {
        const mockScreenerResult = {
            screenerId: 'rsi-bb-1',
            screenerName: 'RSI Bullish Crossover',
            results: [
                { symbol: 'AAPL', currentPrice: 150.0, rsi: 28.5, marketCapB: 2500 }
            ]
        };

        const card = buildScreenerCard(mockScreenerResult);
        expect(card.innerHTML).toContain('RSI Bullish Crossover');
        expect(card.innerHTML).toContain('AAPL');
    });

    test('buildScreenerCard should render Filter Details section and support toggle when filterConfig present', () => {
        const mockScreenerResult = {
            screenerId: 'rsi-bb-1',
            screenerName: 'RSI Bullish Crossover',
            filterConfig: {
                screenerType: 'RSI_BB_BULLISH_CROSSOVER',
                technicalFilters: {
                    RSI: { condition: 'BULLISH_CROSSOVER' },
                    BOLLINGER_BAND: { condition: 'LOWER_BAND' }
                }
            },
            results: [
                { symbol: 'AAPL', currentPrice: 150.0, rsi: 28.5, marketCapB: 2500 }
            ]
        };

        const card = buildScreenerCard(mockScreenerResult);
        expect(card.innerHTML).toContain('Filter Details');
        expect(card.innerHTML).toContain('RSI BB Bullish Crossover');
        expect(card.innerHTML).toContain('Bullish Crossover (RSI ↑30)');

        const toggleBtn = card.querySelector('.filter-details-toggle');
        const bodyEl = card.querySelector('.filter-details-body');
        expect(toggleBtn).not.toBeNull();
        expect(bodyEl).not.toBeNull();
        expect(bodyEl.classList.contains('open')).toBe(false);

        toggleBtn.click();
        expect(bodyEl.classList.contains('open')).toBe(true);
        toggleBtn.click();
        expect(bodyEl.classList.contains('open')).toBe(false);
    });

    test('buildDropScreenerTable should render multi-day price drop table', () => {
        const dropResults = [
            { symbol: 'TSLA', dropType: 'PERCENT_DROP', currentPrice: 200.0, dropPercent: 12.5, referencePrice: 228.5 }
        ];

        const html = buildDropScreenerTable(dropResults, 'drop-card');
        expect(html).toContain('TSLA');
        expect(html).toContain('12.50%');
    });

    test('handleTableSort should re-sort trade data map and re-render table', () => {
        document.body.innerHTML = `
            <div id="content-test-card">
                <div class="table-container"></div>
            </div>
        `;

        appState.tradeDataMap['test-card'] = [
            { symbol: 'MSFT', returnOnRisk: 0.10 },
            { symbol: 'AAPL', returnOnRisk: 0.25 }
        ];

        handleTableSort('test-card', 'symbol');
        const content = document.querySelector('#content-test-card');
        expect(content.innerHTML).toContain('AAPL');
        expect(content.innerHTML).toContain('MSFT');
    });


    test('term groups render collapsed by default and toggleAllTermGroups expands/collapses all', () => {
        document.body.innerHTML = `
            <div id="options-filter-bar"></div>
            <div class="term-actions-bar" id="term-actions-bar" style="display:none;">
                <button class="btn btn-sm btn-ghost" id="toggle-all-terms-btn" style="display:none;">
                    <span class="card-arrow" id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        const bar = document.getElementById('term-actions-bar');
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: { termType: 'Long' }, trades: [] }
        ];

        renderTermGroups(container, results);

        const btn = document.getElementById('toggle-all-terms-btn');
        const btnText = document.getElementById('text-toggle-all-terms');
        const btnArrow = document.getElementById('arrow-toggle-all-terms');
        const bodies = container.querySelectorAll('.term-group-body');

        expect(btn.style.display).toBe('inline-flex');
        expect(bar.style.display).toBe('flex');
        expect(btnText.textContent).toBe('Expand All');
        expect(btnArrow.classList.contains('open')).toBe(false);
        expect(bodies.length).toBe(2);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));

        // Single click toggle expands all
        toggleAllTermGroups(undefined, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(false));
        expect(btnText.textContent).toBe('Collapse All');
        expect(btnArrow.classList.contains('open')).toBe(true);

        // Single click toggle collapses all
        toggleAllTermGroups(undefined, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));
        expect(btnText.textContent).toBe('Expand All');
        expect(btnArrow.classList.contains('open')).toBe(false);

        // Explicit expand all
        toggleAllTermGroups(true, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(false));
        expect(btnText.textContent).toBe('Collapse All');

        // Explicit collapse all
        toggleAllTermGroups(false, container);
        bodies.forEach(b => expect(b.classList.contains('hidden')).toBe(true));
        expect(btnText.textContent).toBe('Expand All');
    });

    test('updateToggleAllTermsButtonState responds to manual individual group clicks', () => {
        document.body.innerHTML = `
            <div id="term-actions-bar" style="display:none;">
                <button id="toggle-all-terms-btn" style="display:none;">
                    <span id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: { termType: 'Long' }, trades: [] }
        ];

        renderTermGroups(container, results);

        const btnText = document.getElementById('text-toggle-all-terms');
        const headers = container.querySelectorAll('.term-group-header');

        // Click first header to expand 1 group (partial expansion)
        headers[0].click();
        expect(btnText.textContent).toBe('Expand All');

        // Click second header to expand all groups
        headers[1].click();
        expect(btnText.textContent).toBe('Collapse All');

        // Click second header again to collapse 1 group
        headers[1].click();
        expect(btnText.textContent).toBe('Expand All');
    });

    test('updateToggleAllTermsButtonState hides button when container is empty', () => {
        document.body.innerHTML = `
            <div id="term-actions-bar" style="display:flex;">
                <button id="toggle-all-terms-btn" style="display:inline-flex;">
                    <span id="arrow-toggle-all-terms">▶</span>
                    <span id="text-toggle-all-terms">Expand All</span>
                </button>
            </div>
            <div id="results-container"></div>
        `;
        const container = document.getElementById('results-container');
        updateToggleAllTermsButtonState(container);
        expect(document.getElementById('toggle-all-terms-btn').style.display).toBe('none');
        expect(document.getElementById('term-actions-bar').style.display).toBe('none');
    });


    describe('computeTermDteRange & DTE header display', () => {
        test('computeTermDteRange returns empty string when no DTE filter exists', () => {
            expect(computeTermDteRange([])).toBe('');
            expect(computeTermDteRange([{ strategyName: 'S1' }])).toBe('');
            expect(computeTermDteRange([{ strategyName: 'S1', filterConfig: {} }])).toBe('');
        });

        test('computeTermDteRange formats unbounded range (e.g. Extra Long Term 300+)', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 300'] } },
                { filterConfig: JSON.stringify({ conditions: ['DTE >= 330'] }) }
            ];
            expect(computeTermDteRange(results)).toBe('300+');
        });

        test('computeTermDteRange formats bounded range across multiple strategies (e.g. Medium Term 40 - 185)', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 55', 'DTE <= 185'] } },
                { filterConfig: { conditions: ['DTE >= 40', 'DTE <= 65'] } }
            ];
            expect(computeTermDteRange(results)).toBe('40 - 185');
        });

        test('computeTermDteRange formats targetDTE correctly', () => {
            const results = [
                { filterConfig: { targetDTE: 30 } }
            ];
            expect(computeTermDteRange(results)).toBe('30');
        });

        test('computeTermDteRange formats mixed targetDTE and condition DTE bounds', () => {
            const results = [
                { filterConfig: { targetDTE: 30 } },
                { filterConfig: { conditions: ['DTE >= 25', 'DTE <= 50'] } }
            ];
            expect(computeTermDteRange(results)).toBe('25 - 50');
        });

        test('computeTermDteRange formats 0-DTE Daily correctly', () => {
            const results = [
                { filterConfig: { conditions: ['DTE >= 0', 'DTE <= 1'] } }
            ];
            expect(computeTermDteRange(results)).toBe('0 - 1');
        });

        test('computeTermDteRange parses DTE bounds from unified conditions array', () => {
            expect(computeTermDteRange([
                { filterConfig: { conditions: ['DTE >= 25', 'DTE <= 50', 'MAX_LOSS <= 1000'] } }
            ])).toBe('25 - 50');
            expect(computeTermDteRange([
                { filterConfig: { conditions: ['DTE == 30'] } }
            ])).toBe('30');
        });

        test('renderTermGroups renders term DTE range in header', () => {
            const container = document.createElement('div');
            const results = [
                { strategyName: 'LEAP', filterConfig: { termType: 'Extra Long Term', conditions: ['DTE >= 300'] }, trades: [] },
                { strategyName: 'PCS', filterConfig: { termType: 'Medium Term', conditions: ['DTE >= 55', 'DTE <= 185'] }, trades: [] },
                { strategyName: 'IC', filterConfig: { termType: 'Medium Term', conditions: ['DTE >= 40', 'DTE <= 65'] }, trades: [] }
            ];

            renderTermGroups(container, results);

            const groups = container.querySelectorAll('.term-group');
            expect(groups.length).toBe(2);

            // Group 0: Extra Long Term
            const group0Label = groups[0].querySelector('.term-group-label').textContent;
            const group0Dte = groups[0].querySelector('.term-group-dte').textContent;
            expect(group0Label).toBe('Extra Long Term');
            expect(group0Dte).toBe('| 300+');

            // Group 1: Medium Term
            const group1Label = groups[1].querySelector('.term-group-label').textContent;
            const group1Dte = groups[1].querySelector('.term-group-dte').textContent;
            expect(group1Label).toBe('Medium Term');
            expect(group1Dte).toBe('| 40 - 185');
        });
    });


    describe('Configurable Strategy Columns & LONG_CALL_LEAP Cost Savings', () => {
        beforeEach(() => {
            appState.strategyColumnsConfig = null;
            appState.tableSortState = {};
            appState.tradeDataMap = {};
            appState.tradeStrategyTypeMap = {};
        });

        test('getTradeCostSavings returns numeric costSavingsPercent from trade', () => {
            expect(getTradeCostSavings({ costSavingsPercent: 18.5 })).toBe(18.5);
            expect(getTradeCostSavings({ costSavingsPercent: -22.3 })).toBe(-22.3);
            expect(getTradeCostSavings({ costSavingsPercent: 0 })).toBe(0);
            expect(getTradeCostSavings({})).toBeNull();
        });

        test('getTradeColumns returns default columns without costSavings for standard strategies', () => {
            const defaultCols = getTradeColumns('PUT_CREDIT_SPREAD');
            const keys = defaultCols.map(c => c.key);
            expect(keys).toContain('ticker');
            expect(keys).toContain('company');
            expect(keys).toContain('breakeven');
            expect(keys).toContain('ror');
            expect(keys).not.toContain('costSavings');
        });

        test('getTradeColumns dynamically resolves strategy columns from loaded config', () => {
            appState.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'company', 'price', 'costSavings']
            };
            const leapCols = getTradeColumns('LONG_CALL_LEAP');
            const keys = leapCols.map(c => c.key);
            expect(keys).toEqual(['ticker', 'company', 'price', 'costSavings']);
            expect(keys).not.toContain('ror');
        });

        test('getTradeColumns respects dynamic appState.strategyColumnsConfig', () => {
            appState.strategyColumnsConfig = {
                default: ['ticker', 'price'],
                CUSTOM_STRAT: ['ticker', 'breakeven', 'costSavings']
            };

            const customCols = getTradeColumns('CUSTOM_STRAT');
            expect(customCols.map(c => c.key)).toEqual(['ticker', 'breakeven', 'costSavings']);

            const fallbackCols = getTradeColumns('UNKNOWN_STRAT');
            expect(fallbackCols.map(c => c.key)).toEqual(['ticker', 'price']);
        });

        test('buildTradeTable renders columns dynamically based on loaded strategyColumnsConfig', () => {
            appState.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'price', 'costSavings']
            };
            const leapTrades = [
                {
                    symbol: 'MSFT',
                    strategyType: 'LONG_CALL_LEAP',
                    costSavingsPercent: 35.5,
                    underlyingPrice: 420.0,
                    returnOnRisk: 0,
                    maxLoss: 5000,
                    dte: 400
                }
            ];

            const leapHtml = buildTradeTable({ trades: leapTrades, cardId: 'card-leap', strategyId: 'LONG_CALL_LEAP', isHistoryModal: false, strategyType: 'LONG_CALL_LEAP' });
            expect(leapHtml).toContain('Savings %');
            expect(leapHtml).toContain('35.5%');
            expect(leapHtml).not.toContain('ROR%');

            const pcsTrades = [
                {
                    symbol: 'AAPL',
                    strategyType: 'PUT_CREDIT_SPREAD',
                    underlyingPrice: 150.0,
                    returnOnRisk: 15.0,
                    maxLoss: 100,
                    dte: 30
                }
            ];

            const pcsHtml = buildTradeTable({ trades: pcsTrades, cardId: 'card-pcs', strategyId: 'PUT_CREDIT_SPREAD', isHistoryModal: false, strategyType: 'PUT_CREDIT_SPREAD' });
            expect(pcsHtml).not.toContain('Savings %');
        });

        test('handleTableSort sorts costSavings column properly', () => {
            appState.strategyColumnsConfig = {
                LONG_CALL_LEAP: ['ticker', 'costSavings']
            };
            const cardId = 'test-leap-sort';
            const trades = [
                { symbol: 'LOW', costSavingsPercent: 10.0 },
                { symbol: 'HIGH', costSavingsPercent: 45.0 },
                { symbol: 'MID', costSavingsPercent: 25.0 }
            ];
            appState.tradeDataMap[cardId] = [...trades];
            appState.tradeStrategyTypeMap[cardId] = 'LONG_CALL_LEAP';

            document.body.innerHTML = `<div id="content-${cardId}"></div>`;

            // Sort asc
            handleTableSort(cardId, 'costSavings');
            const sortedDataAsc = appState.tradeDataMap[cardId];
            expect(appState.tableSortState[cardId].direction).toBe('asc');

            // Sort desc
            handleTableSort(cardId, 'costSavings');
            expect(appState.tableSortState[cardId].direction).toBe('desc');
            const content = document.getElementById(`content-${cardId}`).innerHTML;
            expect(content).toContain('Savings %');
        });
    });

});
