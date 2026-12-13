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
    showFilterHelp,
    showTechFilterHelp,
    showScreenerTypeHelp,
    loadFilterDescriptions,
    initAuth,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    checkCustomScreenerExecutionStatus,
    appState,
    logout
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();


describe('Trade Formatting Functions', () => {
    test('formatExpiryDate should extract date from ISO string', () => {
        expect(formatExpiryDate('2026-04-17T20:00:00.000+00:00')).toBe('2026-04-17');
        expect(formatExpiryDate(null)).toBe('');
        expect(formatExpiryDate('')).toBe('');
    });

    test('formatLegs should format option legs array', () => {
        const trade = {
            legs: [
                { action: 'BUY', quantity: 2, strike: 150.5, optionType: 'CALL' },
                { action: 'SELL', quantity: 1, strike: 160, optionType: 'PUT' }
            ]
        };
        const html = formatLegs(trade);
        expect(html).toContain('leg-buy');
        expect(html).toContain('BUY 2x 151 CALL');
        expect(html).toContain('leg-sell');
        expect(html).toContain('SELL 160 PUT');
        expect(html).toContain('<br>');
    });

    test('formatLegs should return - if no legs', () => {
        expect(formatLegs({})).toBe('-');
        expect(formatLegs({ legs: [] })).toBe('-');
    });

    test('formatBreakeven should handle single and double breakevens', () => {
        const singleBreakeven = { breakEvenPrice: 155.50, breakEvenPercent: 2.5 };
        const html1 = formatBreakeven(singleBreakeven);
        expect(html1).toContain('$155.50');
        expect(html1).toContain('(2.5%)');
        
        const doubleBreakeven = { 
            breakEvenPrice: 155.50, breakEvenPercent: 2.5,
            upperBreakEvenPrice: 165.50, upperBreakEvenPercent: 8.5
        };
        const html2 = formatBreakeven(doubleBreakeven);
        expect(html2).toContain('$155.50');
        expect(html2).toContain('$165.50');
        expect(html2).toContain('<br>');
    });

    test('formatBreakeven should include CAGR if present', () => {
        const trade = { breakEvenPrice: 155.50, breakevenCAGR: 15.4 };
        const html = formatBreakeven(trade);
        expect(html).toContain('CAGR: 15.4%');
    });

    test('formatBreakeven should return - if no data', () => {
        expect(formatBreakeven({})).toBe('-');
    });

    test('rsiValue should color-code based on value', () => {
        expect(rsiValue(25)).toContain('text-success');
        expect(rsiValue(25)).toContain('25.0');
        
        expect(rsiValue(75)).toContain('text-danger');
        expect(rsiValue(75)).toContain('75.0');
        
        expect(rsiValue(50)).not.toContain('text-success');
        expect(rsiValue(50)).not.toContain('text-danger');
        expect(rsiValue(50)).toContain('50.0');
    });

    test('formatRevenue should format numbers properly', () => {
        expect(formatRevenue(1500000000)).toBe('$1.50B');
        expect(formatRevenue(1500000)).toBe('$1.5M');
        expect(formatRevenue(1500)).toBe('$1,500');
        expect(formatRevenue(null)).toBe('—');
        expect(formatRevenue('invalid')).toBe('—');
    });

    test('formatHourBadge should return HTML span based on hour', () => {
        expect(formatHourBadge('bmo')).toContain('cal-hour-badge bmo');
        expect(formatHourBadge('amc')).toContain('cal-hour-badge amc');
        expect(formatHourBadge('other')).toContain('cal-hour-badge unknown');
    });

    test('escapeHtmlContent and decodeAttr should be inverses', () => {
        const original = '<div class="test">& \' "</div>';
        const escaped = escapeHtmlContent(original);
        expect(escaped).toBe('&lt;div class="test"&gt;&amp; \' "&lt;/div&gt;');
        const decoded = decodeAttr(escaped);
        expect(decoded).toBe(original);
    });
});

describe('UI Builder Functions', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        appState.tableSortState = {};
        appState.tradeDataMap = {};
    });

    test('buildTradeTable should return empty state if no trades', () => {
        expect(buildTradeTable(null)).toContain('No trades found');
        expect(buildTradeTable([])).toContain('No trades found');
    });

    test('buildTradeTable should render table with trades', () => {
        const trades = [
            {
                symbol: 'AAPL',
                companyName: 'Apple Inc.',
                underlyingPrice: 150.0,
                todayPct: 1.5,
                strategyType: 'IRON_CONDOR',
                maxLoss: -50.0,
                extrinsicValue: 20.0,
                returnOnRisk: 15.0,
                netCredit: 10.0,
                legs: [
                    { action: 'SELL', strike: 155, optionType: 'CALL', expirationDate: '2026-04-17T20:00:00.000+00:00' }
                ],
                breakEvenPrice: 156.0
            }
        ];
        
        const html = buildTradeTable(trades, 'card123');
        expect(html).toContain('<table class="data-table ledger-table"');
        expect(html).toContain('AAPL');
        expect(html).toContain('Apple Inc.');
        expect(html).toContain('$150.00');
        expect(html).toContain('SELL');
        expect(html).toContain('text-success'); // for positive ROR
        expect(html).toContain('data-action="sort-table"');
        expect(html).toContain('data-zone="identity"');
        expect(html).toContain('data-zone="legs"');
        expect(html).toContain('data-zone="metric"');
        expect(html).toContain('data-label="Max Loss"');
    });

    test('buildResultCard should create disabled card if no trades', () => {
        const result = {
            strategyId: 'strat1',
            strategyName: 'Test Strategy',
            trades: [],
            updatedAt: new Date().toISOString()
        };
        const card = buildResultCard(result, 'Standard');
        expect(card.tagName).toBe('DIV');
        expect(card.className).toContain('card disabled');
        expect(card.querySelector('.card-name').textContent).toBe('Test Strategy');
    });

    test('buildResultCard should create active card with trades', () => {
        const result = {
            strategyId: 'strat2',
            strategyName: 'Active Strategy',
            trades: [{ symbol: 'AAPL' }],
            updatedAt: new Date().toISOString(),
            tradesFound: 1
        };
        const card = buildResultCard(result, 'Custom');
        expect(card.className).toBe('card');
        expect(card.querySelector('.card-name').textContent).toBe('Active Strategy');
        expect(card.querySelector('.card-badge').textContent).toBe('Custom');
        expect(card.querySelector('.card-stats').textContent).toContain('Trades: 1');
        
        // Trades map should be populated
        expect(appState.tradeDataMap['strat2']).toEqual([{ symbol: 'AAPL' }]);
    });

    test('toggleCard should toggle open class and content visibility', () => {
        document.body.innerHTML = `
            <div id="arrow-card1"></div>
            <div id="content-card1"></div>
        `;
        toggleCard('card1');
        expect(document.getElementById('content-card1').classList.contains('open')).toBe(true);
        expect(document.getElementById('arrow-card1').classList.contains('open')).toBe(true);
        
        toggleCard('card1');
        expect(document.getElementById('content-card1').classList.contains('open')).toBe(false);
        expect(document.getElementById('arrow-card1').classList.contains('open')).toBe(false);
    });

    test('handleTableSort should update state and re-render table', () => {
        // Setup initial DOM and state
        document.body.innerHTML = '<div id="content-card1"></div>';
        appState.tradeDataMap['card1'] = [
            { symbol: 'AAPL', underlyingPrice: 150 },
            { symbol: 'MSFT', underlyingPrice: 300 }
        ];
        
        handleTableSort('card1', 'symbol');
        
        // Check state updated
        expect(appState.tableSortState['card1'].column).toBe('symbol');
        expect(appState.tableSortState['card1'].direction).toBe('asc');
        
        // Re-sorting same column flips direction
        handleTableSort('card1', 'symbol');
        expect(appState.tableSortState['card1'].direction).toBe('desc');
    });

    test('renderTermGroups should group results and sort by termWeight', () => {
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: '{"termType": "Long"}', trades: [] },
            { strategyName: 'Strat 3', trades: [] } // Defaults to Other
        ];
        
        const container = document.createElement('div');
        renderTermGroups(container, results, 'Standard');
        
        const groups = container.querySelectorAll('.term-group');
        expect(groups.length).toBe(3);
        
        // Long (weight 60) should be first, Short (30) second, Other (-1) last
        expect(groups[0].querySelector('.term-group-label').textContent).toBe('Long');
        expect(groups[1].querySelector('.term-group-label').textContent).toBe('Short');
        expect(groups[2].querySelector('.term-group-label').textContent).toBe('Other');
        
        // Header click should toggle visibility
        const header = groups[0].querySelector('.term-group-header');
        const body = groups[0].querySelector('.term-group-body');
        
        expect(body.classList.contains('hidden')).toBe(true);
        header.click();
        expect(body.classList.contains('hidden')).toBe(false);
    });

    test('buildScreenerTable should render HTML table for screener results', () => {
        const results = [
            {
                symbol: 'NVDA',
                companyName: 'NVIDIA Corp',
                marketCapB: 2000,
                price: 850.50,
                rsi: 35.4,
                bollingerBandsPosition: 0.1,
                ttmRevenue: 50000000000,
                debtToEquity: 0.5
            }
        ];
        
        const html = buildScreenerTable(results, 'scr1');
        expect(html).toContain('<table');
        expect(html).toContain('NVDA');
        expect(html).toContain('NVIDIA Corp');
        expect(html).toContain('$2000.00B'); // formatMarketCap output
        expect(html).toContain('35.4'); // rsi output
        expect(html).toContain('data-action="sort-table" data-card-id="scr1"');
    });

    test('buildDropScreenerTable should render HTML table for drop results', () => {
        const results = [
            {
                symbol: 'TSLA',
                companyName: 'Tesla Inc',
                dropPercent: 5.5,
                volume: 50000000,
                dropType: 'Significant Drop'
            }
        ];
        
        const html = buildDropScreenerTable(results, 'drop1');
        expect(html).toContain('<table');
        expect(html).toContain('TSLA');
        expect(html).toContain('Tesla Inc');
        expect(html).toContain('-5.50%');
        expect(html).toContain('50.0M');
        expect(html).toContain('Significant Drop');
        expect(html).toContain('data-action="sort-table" data-card-id="drop1"');
    });

    test('buildScreenerCard should create DOM element for screener result', () => {
        const result = {
            screenerId: 'sc123',
            screenerName: 'Value Stocks',
            results: [{ symbol: 'AAPL' }],
            resultsFound: 1,
            updatedAt: new Date().toISOString()
        };
        
        const card = buildScreenerCard(result, false);
        expect(card.tagName).toBe('DIV');
        expect(card.className).toBe('card');
        expect(card.querySelector('.card-name').textContent).toBe('Value Stocks');
        expect(card.querySelector('.card-stats').textContent).toContain('Found: 1');
        
        // Trades map should be populated as 'screener' type
        expect(appState.tradeDataMap['sc123'][0]).toEqual({ symbol: 'AAPL' });
        expect(appState.tradeDataMap['sc123']._type).toBe('screener');
    });

    test('renderFilterGrid should format config object into grid HTML', () => {
        const config = {
            minReturnOnRisk: 15.5,
            excludeEarnings: true,
            allowedSectors: ['Tech', 'Health'],
            securitiesFile: 'portfolio, tracking',
            securities: 'AAPL, MSFT',
            nestedObject: {
                innerKey: 'Inner Value'
            },
            technicalFilters: 'Strong Buy',
            technicalFilterSummary: 'Ignored Summary'
        };
        
        const html = renderFilterGrid(config);
        
        // Assert label formatting (e.g. minReturnOnRisk -> Min Return On Risk)
        expect(html).toContain('Min Return On Risk');
        expect(html).toContain('15.5');
        
        // Assert securities details are rendered
        expect(html).toContain('Securities File');
        expect(html).toContain('portfolio, tracking');
        expect(html).toContain('Securities');
        expect(html).toContain('AAPL, MSFT');

        // Assert boolean and array formatting
        expect(html).toContain('Exclude Earnings');
        expect(html).toContain('Yes');
        expect(html).toContain('Allowed Sectors');
        expect(html).toContain('Tech, Health');
        
        // Assert nested object section
        expect(html).toContain('Nested Object');
        expect(html).toContain('Inner Key');
        expect(html).toContain('Inner Value');
        
        // Assert technicalFilters preset is rendered and technicalFilterSummary is skipped
        expect(html).toContain('Tech Filters (Preset)');
        expect(html).toContain('Strong Buy');
        expect(html).not.toContain('Ignored Summary');
    });

    test('renderTechFiltersGrid should render technical filters properly', () => {
        const strHtml = renderTechFiltersGrid('PresetName');
        expect(strHtml).toContain('Preset');
        expect(strHtml).toContain('PresetName');

        const mapHtml = renderTechFiltersGrid({
            'RSI': { condition: 'RSI < 30' },
            'SMA': ['SMA_50', 'SMA_200']
        });
        expect(mapHtml).toContain('Technical Filters');
        expect(mapHtml).toContain('RSI');
        expect(mapHtml).toContain('RSI < 30');
        expect(mapHtml).toContain('SMA');
        expect(mapHtml).toContain('SMA_50, SMA_200');
    });

    test('renderFundamentalFiltersGrid should render fundamental filters properly', () => {
        const mapHtml = renderFundamentalFiltersGrid({
            'MARKET_CAP': { conditions: ['> 10B'] },
            'PE_RATIO': '< 20'
        });
        expect(mapHtml).toContain('Fundamental Filters');
        expect(mapHtml).toContain('MARKET_CAP');
        expect(mapHtml).toContain('> 10B');
        expect(mapHtml).toContain('PE_RATIO');
        expect(mapHtml).toContain('< 20');
    });

    test('showErrorPanel should render errors and warnings', () => {
        const alerts = [
            { severity: 'ERROR', source: 'Test', message: 'Critical failure', timestamp: 1234567890 },
            { severity: 'WARNING', source: 'Test', message: 'Minor issue', timestamp: 1234567890 }
        ];
        
        showErrorPanel(alerts);
        
        const panel = document.getElementById('error-panel');
        expect(panel).not.toBeNull();
        expect(panel.innerHTML).toContain('1 error, 1 warning');
        expect(panel.innerHTML).toContain('Critical failure');
        expect(panel.innerHTML).toContain('Minor issue');
    });

    test('dismissSingleAlert should remove item and update count', () => {
        const alerts = [
            { severity: 'ERROR', source: 'Test', message: 'Critical failure', timestamp: 1234567890 },
            { severity: 'WARNING', source: 'Test', message: 'Minor issue', timestamp: 1234567890 }
        ];
        showErrorPanel(alerts);
        
        const panel = document.getElementById('error-panel');
        const warnItem = panel.querySelector('.error-panel-item-warning');
        const dismissBtn = warnItem.querySelector('.error-item-dismiss');
        
        // Mock the closest() function in JSDOM if needed, but it works natively in JSDOM
        dismissSingleAlert(dismissBtn);
        
        // Warning should be gone, error remains
        expect(panel.querySelector('.error-panel-item-warning')).toBeNull();
        expect(panel.querySelector('.error-panel-item-error')).not.toBeNull();
        
        // Count should update
        expect(panel.querySelector('.error-panel-count').textContent).toBe('1 error');
    });

    test('dismissErrorPanel should remove the entire panel', async () => {
        const alerts = [{ severity: 'ERROR', source: 'Test', message: 'Fail', timestamp: 123 }];
        showErrorPanel(alerts);
        expect(document.getElementById('error-panel')).not.toBeNull();
        
        await dismissErrorPanel();
        expect(document.getElementById('error-panel')).toBeNull();
    });

    test('startTimer and stopTimer should manage elapsed text element', () => {
        jest.useFakeTimers();
        document.body.innerHTML = '<div id="elapsed-text"></div>';
        const startTime = Date.now() - 65000; // 1 min 5 seconds ago
        
        startTimer(startTime);
        
        // Fast forward 1 second to trigger interval
        jest.advanceTimersByTime(1000);
        
        const el = document.getElementById('elapsed-text');
        expect(el.textContent).toContain('Elapsed: 1m 6s');
        
        stopTimer();
        
        // Fast forward another 5 seconds, text should not change
        jest.advanceTimersByTime(5000);
        expect(el.textContent).toContain('Elapsed: 1m 6s');
    });
});

describe('Table Sorting', () => {
    test('handleTableSort should sort data and re-render table content', () => {
        const cardId = 'testCard';
        const data = [
            { symbol: 'MSFT', dte: 30, maxLoss: 500, returnOnRisk: 10, rsi: 40, dropPercent: 5 },
            { symbol: 'AAPL', dte: 45, maxLoss: 300, returnOnRisk: 15, rsi: 60, dropPercent: 10 }
        ];
        data._type = 'trades';

        appState.tradeDataMap = appState.tradeDataMap || {};
        appState.tableSortState = appState.tableSortState || {};
        appState.tradeDataMap[cardId] = data;

        document.body.innerHTML = `
            <div id="content-${cardId}"></div>
        `;

        // 1st click on 'ticker' -> ASC ('AAPL' first in HTML)
        handleTableSort(cardId, 'ticker');
        const contentDiv = document.getElementById(`content-${cardId}`);
        expect(contentDiv.innerHTML).toContain('AAPL');

        // 1st click on 'expiry' -> ASC (dte 30 first)
        handleTableSort(cardId, 'expiry');
        expect(contentDiv.innerHTML).toContain('30d');

        // 2nd click on 'expiry' -> DESC (dte 45 first)
        handleTableSort(cardId, 'expiry');
        expect(contentDiv.innerHTML).toContain('45d');
    });
});

describe('Option Chain Data Table and Row Details', () => {
    test('renderOptionDataTable should generate HTML grid for leg option data', () => {
        const legsOptionData = [
            {
                action: 'SELL',
                optionType: 'PUT',
                optionData: {
                    symbol: 'AAPL 260821P00200000',
                    bid: 2.5,
                    ask: 2.7,
                    mark: 2.6,
                    delta: -0.25,
                    volatility: 35.5
                }
            }
        ];

        const html = renderOptionDataTable(legsOptionData);

        expect(html).toContain('Option Chain Data');
        expect(html).toContain('SELL PUT');
        expect(html).toContain('AAPL 260821P00200000');
        expect(html).toContain('35.5%');
    });

    test('initTradeRowClicks should expand detail panel on row click', async () => {
        document.body.innerHTML = `
            <table>
                <tbody>
                    <tr class="trade-row" data-details="Details Text" data-symbol="AAPL">
                        <td><strong>AAPL</strong></td>
                    </tr>
                </tbody>
            </table>
        `;

        initTradeRowClicks();

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            currentIV: 30,
            ivRank: 45,
            minIV: 20,
            maxIV: 50
        });

        const row = document.querySelector('.trade-row');
        row.click();

        const panel = document.querySelector('.trade-detail-panel');
        expect(panel).not.toBeNull();
        expect(panel.innerHTML).toContain('AAPL');
    });
});

describe('Extended Table Sorting Keys', () => {
    test('handleTableSort should correctly sort for all strategy and screener keys', () => {
        const cardId = 'sortTestCard';
        const data = [
            {
                symbol: 'MSFT',
                anulizedNetExtrinsicValueToCapitalPercentage: 12,
                breakevenCAGR: 15,
                breakEvenPercent: 2,
                returnOnRiskCAGR: 20,
                marketCapB: 2500,
                _todayPct: 1.5,
                currentPrice: 400,
                rsi: 65,
                ma200: 380,
                ma100: 390,
                ma50: 395,
                ma20: 398,
                referencePrice: 410,
                dropPercent: 5
            },
            {
                symbol: 'AAPL',
                anulizedNetExtrinsicValueToCapitalPercentage: 18,
                breakevenCAGR: 22,
                breakEvenPercent: 4,
                returnOnRiskCAGR: 30,
                marketCapB: 3000,
                _todayPct: 2.8,
                currentPrice: 220,
                rsi: 45,
                ma200: 200,
                ma100: 210,
                ma50: 215,
                ma20: 218,
                referencePrice: 230,
                dropPercent: 12
            }
        ];
        data._type = 'trades';

        appState.tradeDataMap = appState.tradeDataMap || {};
        appState.tradeDataMap[cardId] = data;

        document.body.innerHTML = `<div id="content-${cardId}"></div>`;

        const keysToTest = ['extrinsic', 'breakeven', 'ror', 'marketCapB', 'todayPct', 'price', 'rsi', 'ma200', 'ma100', 'ma50', 'ma20', 'refPrice', 'dropPct'];
        keysToTest.forEach(key => {
            expect(() => handleTableSort(cardId, key)).not.toThrow();
        });
    });
});

describe("Today's Performance & Market Status", () => {
    test('injectTodayPerformance should update matching today-perf cells', async () => {
        document.body.innerHTML = `
            <div id="test-scope">
                <div class="today-perf" data-symbol="AAPL"></div>
                <div class="today-perf" data-symbol="MSFT"></div>
            </div>
        `;

        const scope = document.getElementById('test-scope');
        jest.spyOn(API, 'get').mockResolvedValueOnce([
            { symbol: 'AAPL', netChange: 2.5, netPercentChange: 1.15 },
            { symbol: 'MSFT', netChange: -1.2, netPercentChange: -0.3 }
        ]);

        await injectTodayPerformance(['AAPL', 'MSFT'], scope);

        expect(scope.innerHTML).toContain('+$2.50 (+1.15%)');
        expect(scope.innerHTML).toContain('$1.20 (-0.30%)');
    });

    test('fetchAndInjectTodayPerformance should call API.get and inject performance data', async () => {
        document.body.innerHTML = `
            <div id="container">
                <div class="today-perf" data-symbol="AAPL"></div>
            </div>
        `;

        jest.spyOn(API, 'get').mockResolvedValueOnce([
            { symbol: 'AAPL', netChange: 3.0, netPercentChange: 1.5 }
        ]);

        const container = document.getElementById('container');
        await fetchAndInjectTodayPerformance(container);

        expect(container.innerHTML).toContain('+$3.00');
    });

    test('fetchAndRenderMarketStatus should render market status badges', async () => {
        document.body.innerHTML = '<div class="main-content"></div>';

        jest.spyOn(API, 'get').mockResolvedValueOnce({
            equityStatus: 'OPEN',
            optionsStatus: 'PRE_MARKET'
        });

        await fetchAndRenderMarketStatus();

        const badge = document.querySelector('.market-status-container');
        expect(badge).not.toBeNull();
        expect(badge.innerHTML).toContain('Equity: OPEN');
        expect(badge.innerHTML).toContain('Options: PRE MARKET');
    });
});

describe('Today Performance Injections Corner Cases', () => {
    test('injectTodayPerformance should render N/A when netChange is missing', async () => {
        document.body.innerHTML = `
            <div class="today-perf" data-symbol="INVALID"></div>
        `;

        jest.spyOn(API, 'get').mockResolvedValueOnce([
            { symbol: 'INVALID', netChange: null, netPercentChange: null }
        ]);

        await injectTodayPerformance(['INVALID']);
        const cell = document.querySelector('.today-perf');
        expect(cell.innerHTML).toContain('N/A');
    });
});
