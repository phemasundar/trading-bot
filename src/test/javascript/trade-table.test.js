const {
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
    fetchAndRenderMarketStatus,
    renderOptionDataTable,
    initTradeRowClicks,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    appState
} = require('./helpers/test-barrel');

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
        const html1 = formatBreakeven({ breakEvenPrice: 155.50, breakEvenPercent: 2.5 });
        expect(html1).toContain('$155.50');
        expect(html1).toContain('(2.5%)');

        const html2 = formatBreakeven({
            breakEvenPrice: 155.50, breakEvenPercent: 2.5,
            upperBreakEvenPrice: 165.50, upperBreakEvenPercent: 8.5
        });
        expect(html2).toContain('$155.50');
        expect(html2).toContain('$165.50');
        expect(html2).toContain('<br>');
    });

    test('formatBreakeven should include CAGR if present and return - when empty', () => {
        expect(formatBreakeven({ breakEvenPrice: 155.50, breakevenCAGR: 15.4 })).toContain('CAGR: 15.4%');
        expect(formatBreakeven({})).toBe('-');
    });

    test('rsiValue should color-code based on value', () => {
        expect(rsiValue(25)).toContain('text-success');
        expect(rsiValue(75)).toContain('text-danger');
        expect(rsiValue(50)).not.toContain('text-success');
        expect(rsiValue(50)).not.toContain('text-danger');
    });

    test('formatRevenue and formatHourBadge format values properly', () => {
        expect(formatRevenue(1500000000)).toBe('$1.50B');
        expect(formatRevenue(1500000)).toBe('$1.5M');
        expect(formatRevenue(1500)).toBe('$1,500');
        expect(formatRevenue(null)).toBe('—');
        expect(formatRevenue('invalid')).toBe('—');
        expect(formatHourBadge('bmo')).toContain('cal-hour-badge bmo');
        expect(formatHourBadge('amc')).toContain('cal-hour-badge amc');
        expect(formatHourBadge('other')).toContain('cal-hour-badge unknown');
    });

    test('escapeHtmlContent and decodeAttr should be inverses', () => {
        const original = '<div class="test">& \' "</div>';
        const escaped = escapeHtmlContent(original);
        expect(escaped).toBe('&lt;div class="test"&gt;&amp; \' "&lt;/div&gt;');
        expect(decodeAttr(escaped)).toBe(original);
    });
});

describe('UI Builder Functions', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        appState.tableSortState = {};
        appState.tradeDataMap = {};
    });

    test('buildTradeTable should return empty state if no trades', () => {
        expect(buildTradeTable()).toContain('No trades found');
        expect(buildTradeTable({ trades: [] })).toContain('No trades found');
    });

    test('buildTradeTable renders ledger rows without duplicate JSON attributes', () => {
        const trades = [{
            symbol: 'AAPL',
            companyName: 'Apple Inc.',
            underlyingPrice: 150.0,
            todayPct: 1.5,
            strategyType: 'IRON_CONDOR',
            maxLoss: -50.0,
            extrinsicValue: 20.0,
            returnOnRisk: 15.0,
            netCredit: 10.0,
            legs: [{ action: 'SELL', strike: 155, optionType: 'CALL', expirationDate: '2026-04-17T20:00:00.000+00:00' }],
            breakEvenPrice: 156.0
        }];

        const html = buildTradeTable({ trades, cardId: 'card123' });
        expect(html).toContain('<table class="data-table ledger-table"');
        expect(html).toContain('AAPL');
        expect(html).toContain('data-card-id="card123"');
        expect(html).toContain('data-row-index="0"');
        expect(html).not.toContain('data-legs-option-data');
        expect(html).not.toContain('data-trade=');
        expect(html).toContain('data-zone="identity"');
        expect(html).toContain('data-zone="legs"');
        expect(html).toContain('data-zone="metric"');
    });

    test('buildResultCard creates disabled and active cards', () => {
        const disabled = buildResultCard({ strategyId: 'strat1', strategyName: 'Test Strategy', trades: [], updatedAt: new Date().toISOString() }, 'Standard');
        expect(disabled.className).toContain('card disabled');

        const active = buildResultCard({ strategyId: 'strat2', strategyName: 'Active Strategy', trades: [{ symbol: 'AAPL' }], updatedAt: new Date().toISOString(), tradesFound: 1 }, 'Custom');
        expect(active.className).toBe('card');
        expect(active.querySelector('.card-stats').textContent).toContain('Trades: 1');
        expect(appState.tradeDataMap['strat2']).toEqual([{ symbol: 'AAPL' }]);
    });

    test('toggleCard toggles open class and content visibility', () => {
        document.body.innerHTML = '<div id="arrow-card1"></div><div id="content-card1"></div>';
        toggleCard('card1');
        expect(document.getElementById('content-card1').classList.contains('open')).toBe(true);
        toggleCard('card1');
        expect(document.getElementById('content-card1').classList.contains('open')).toBe(false);
    });

    test('renderTermGroups groups object filterConfig results and sorts by termWeight', () => {
        const results = [
            { strategyName: 'Strat 1', filterConfig: { termType: 'Short' }, trades: [] },
            { strategyName: 'Strat 2', filterConfig: { termType: 'Long' }, trades: [] },
            { strategyName: 'Strat 3', trades: [] }
        ];
        const container = document.createElement('div');
        renderTermGroups(container, results, 'Standard');
        const groups = container.querySelectorAll('.term-group');
        expect(groups.length).toBe(3);
        expect(groups[0].querySelector('.term-group-label').textContent).toBe('Long');
        expect(groups[1].querySelector('.term-group-label').textContent).toBe('Short');
        expect(groups[2].querySelector('.term-group-label').textContent).toBe('Other');

        const header = groups[0].querySelector('.term-group-header');
        const body = groups[0].querySelector('.term-group-body');
        expect(body.classList.contains('hidden')).toBe(true);
        header.click();
        expect(body.classList.contains('hidden')).toBe(false);
    });

    test('buildScreenerTable, buildDropScreenerTable, and buildScreenerCard render properly', () => {
        const html = buildScreenerTable([{ symbol: 'NVDA', companyName: 'NVIDIA Corp', marketCapB: 2000, price: 850.5, rsi: 35.4, bollingerBandsPosition: 0.1, ttmRevenue: 50000000000, debtToEquity: 0.5 }], 'scr1');
        expect(html).toContain('NVDA');
        expect(html).toContain('$2000.00B');

        const dropHtml = buildDropScreenerTable([{ symbol: 'TSLA', companyName: 'Tesla Inc', dropPercent: 5.5, volume: 50000000, dropType: 'Significant Drop' }], 'drop1');
        expect(dropHtml).toContain('-5.50%');
        expect(dropHtml).toContain('50.0M');

        const card = buildScreenerCard({ screenerId: 'sc123', screenerName: 'Value Stocks', results: [{ symbol: 'AAPL' }], resultsFound: 1, updatedAt: new Date().toISOString() }, false);
        expect(card.querySelector('.card-stats').textContent).toContain('Found: 1');
        expect(appState.tradeDataMap['sc123']._type).toBe('screener');
    });

    test('renderFilterGrid, renderTechFiltersGrid, and renderFundamentalFiltersGrid format configs', () => {
        const html = renderFilterGrid({
            minReturnOnRisk: 15.5,
            excludeEarnings: true,
            allowedSectors: ['Tech', 'Health'],
            securitiesFile: 'portfolio, tracking',
            securities: 'AAPL, MSFT',
            nestedObject: { innerKey: 'Inner Value' },
            technicalFilters: 'Strong Buy',
            technicalFilterSummary: 'Ignored Summary'
        });
        expect(html).toContain('Min Return On Risk');
        expect(html).toContain('Tech Filters (Preset)');
        expect(html).not.toContain('Ignored Summary');

        expect(renderTechFiltersGrid('PresetName')).toContain('PresetName');
        expect(renderTechFiltersGrid({ RSI: { condition: 'RSI < 30' }, SMA: ['SMA_50', 'SMA_200'] })).toContain('SMA_50, SMA_200');
        expect(renderFundamentalFiltersGrid({ MARKET_CAP: { conditions: ['> 10B'] }, PE_RATIO: '< 20' })).toContain('> 10B');
    });

    test('error panel and timer helpers manage DOM state', async () => {
        showErrorPanel([
            { severity: 'ERROR', source: 'Test', message: 'Critical failure', timestamp: 1234567890 },
            { severity: 'WARNING', source: 'Test', message: 'Minor issue', timestamp: 1234567890 }
        ]);
        const panel = document.getElementById('error-panel');
        expect(panel.innerHTML).toContain('1 error, 1 warning');
        dismissSingleAlert(panel.querySelector('.error-panel-item-warning .error-item-dismiss'));
        expect(panel.querySelector('.error-panel-count').textContent).toBe('1 error');
        await dismissErrorPanel();
        expect(document.getElementById('error-panel')).toBeNull();

        jest.useFakeTimers();
        document.body.innerHTML = '<div id="elapsed-text"></div>';
        startTimer(Date.now() - 65000);
        jest.advanceTimersByTime(1000);
        expect(document.getElementById('elapsed-text').textContent).toContain('Elapsed: 1m 6s');
        stopTimer();
        jest.useRealTimers();
    });
});

describe('Option Chain Data Table and Live Quote Performance', () => {
    test('renderOptionDataTable formats compacted legs without dead @JsonIgnore rows', () => {
        const html = renderOptionDataTable([{
            action: 'SELL',
            optionType: 'PUT',
            strike: 200,
            optionData: {
                symbol: 'AAPL 260821P00200000',
                bid: 2.5,
                ask: 2.7,
                mark: 2.6,
                delta: -0.25,
                volatility: 35.5
            }
        }], { expiryDate: '2026-08-21', dte: 30 });

        expect(html).toContain('Option Chain Data');
        expect(html).toContain('SELL PUT');
        expect(html).toContain('2026-08-21');
        expect(html).toContain('$200.00');
        expect(html).not.toContain('Bid×Ask Size');
        expect(html).not.toContain('52W High');
        expect(html).not.toContain('Theoretical Value');
    });

    test('initTradeRowClicks expands detail panel using CardStore data', async () => {
        appState.tradeDataMap['card-click'] = [{
            symbol: 'AAPL',
            expiryDate: '2026-08-21',
            dte: 30,
            legs: [{ action: 'SELL', optionType: 'PUT', strike: 200, optionData: { symbol: 'AAPLP', bid: 1, ask: 1.2, mark: 1.1 } }]
        }];
        document.body.innerHTML = `<table><tbody>
            <tr class="trade-row" data-card-id="card-click" data-row-index="0" data-details="Details Text" data-symbol="AAPL">
                <td><strong>AAPL</strong></td>
            </tr>
        </tbody></table>`;
        initTradeRowClicks();
        jest.spyOn(API, 'get').mockResolvedValueOnce({ currentIV: 30, ivRank: 45, minIV: 20, maxIV: 50 });
        document.querySelector('.trade-row').click();
        const panel = document.querySelector('.trade-detail-panel');
        expect(panel).not.toBeNull();
        expect(panel.innerHTML).toContain('AAPLP');
    });

    test('injectTodayPerformance, fetchAndInjectTodayPerformance, and fetchAndRenderMarketStatus', async () => {
        document.body.innerHTML = `
            <div id="test-scope">
                <div class="today-perf" data-symbol="AAPL"></div>
                <div class="today-perf" data-symbol="MSFT"></div>
                <div class="today-perf" data-symbol="INVALID"></div>
            </div>
            <div class="main-content"></div>`;
        jest.spyOn(API, 'get')
            .mockResolvedValueOnce([
                { symbol: 'AAPL', netChange: 2.5, netPercentChange: 1.15 },
                { symbol: 'MSFT', netChange: -1.2, netPercentChange: -0.3 },
                { symbol: 'INVALID', netChange: null, netPercentChange: null }
            ])
            .mockResolvedValueOnce({ equityStatus: 'OPEN', optionsStatus: 'PRE_MARKET' });

        await fetchAndInjectTodayPerformance(document.getElementById('test-scope'));
        expect(document.getElementById('test-scope').innerHTML).toContain('+$2.50 (+1.15%)');
        expect(document.getElementById('test-scope').innerHTML).toContain('N/A');

        await fetchAndRenderMarketStatus();
        expect(document.querySelector('.market-status-container').innerHTML).toContain('Equity: OPEN');
    });

    test('buildTradeTable renders annualizedNetExtrinsicValueToCapitalPercentage', () => {
        const html = buildTradeTable({ trades: [{ symbol: 'AAPL', netExtrinsicValue: 2.5, annualizedNetExtrinsicValueToCapitalPercentage: 14.6, legs: [] }] });
        expect(html).toContain('$2.50');
        expect(html).toContain('(14.6%)');
    });
});
