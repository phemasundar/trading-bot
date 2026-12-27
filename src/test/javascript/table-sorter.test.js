const {
    TABLE_SORT_COLLATOR,
    SCREENER_SORT_EXTRACTORS,
    createSortableHeaderFn,
    computeTradeRorCagr,
    getTradeCostSavings,
    compareTableRows,
    reorderExistingTableRows,
    handleTableSort,
    appState
} = require('./helpers/test-barrel');

describe('Table Sorter & Metric Extractors', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        appState.tableSortState = {};
        appState.tradeDataMap = {};
    });

    test('createSortableHeaderFn emits aria-sort and active arrow state', () => {
        const thDefault = createSortableHeaderFn('c1', { column: null, direction: null });
        expect(thDefault('ticker', 'Ticker')).not.toContain('aria-sort');

        const thAsc = createSortableHeaderFn('c1', { column: 'ticker', direction: 'asc' });
        expect(thAsc('ticker', 'Ticker')).toContain('aria-sort="ascending"');
        expect(thAsc('ticker', 'Ticker')).toContain('↑');

        const thDesc = createSortableHeaderFn('c1', { column: 'ticker', direction: 'desc' });
        expect(thDesc('ticker', 'Ticker')).toContain('aria-sort="descending"');
        expect(thDesc('ticker', 'Ticker')).toContain('↓');

        expect(createSortableHeaderFn(null, null)('ticker', 'Ticker')).toBe('<th scope="col">Ticker</th>');
    });

    test('computeTradeRorCagr and getTradeCostSavings read backend-calculated numeric fields', () => {
        expect(computeTradeRorCagr({ returnOnRiskCAGR: 18.5 })).toBeCloseTo(18.5);
        expect(computeTradeRorCagr({ returnOnRisk: 10, dte: 365, maxLoss: 100 })).toBeNull();
        expect(computeTradeRorCagr({})).toBeNull();

        expect(getTradeCostSavings({ costSavingsPercent: 12.3 })).toBe(12.3);
        expect(getTradeCostSavings({})).toBeNull();
    });

    test('compareTableRows sorts ticker, breakeven, dynamic ma_*, and screener keys', () => {
        expect(TABLE_SORT_COLLATOR.compare('AAPL', 'MSFT')).toBeLessThan(0);
        expect(compareTableRows({ symbol: 'AAPL' }, { symbol: 'MSFT' }, 'ticker', 1)).toBeLessThan(0);
        expect(compareTableRows({ breakevenCAGR: 10 }, { breakevenCAGR: 20 }, 'breakeven', 1)).toBeLessThan(0);
        expect(compareTableRows({ maValues: { 50: 100 } }, { maValues: { 50: 120 } }, 'ma_50', -1)).toBeGreaterThan(0);
        expect(compareTableRows({ rsi: 30 }, { rsi: 60 }, 'rsi', 1)).toBeLessThan(0);
        expect(compareTableRows({}, {}, 'unknownKey', 1)).toBe(0);
        expect(SCREENER_SORT_EXTRACTORS.volume({ volume: 500 })).toBe(500);
        expect(SCREENER_SORT_EXTRACTORS.price({ currentPrice: 400 })).toBe(400);
    });

    test('reorderExistingTableRows moves rows in place and updates header arrows', () => {
        const container = document.createElement('div');
        container.innerHTML = `
            <table class="data-table">
                <thead><tr>
                    <th class="sort-header" data-sort-key="ticker" data-sort-label="Ticker">Ticker</th>
                </tr></thead>
                <tbody>
                    <tr class="trade-row selected" data-row-index="0"><td>MSFT</td></tr>
                    <tr class="trade-detail-panel"><td>details</td></tr>
                    <tr class="trade-row" data-row-index="1"><td>AAPL</td></tr>
                </tbody>
            </table>`;

        const reordered = reorderExistingTableRows(
            container,
            [{ idx: 1 }, { idx: 0 }],
            { column: 'ticker', direction: 'asc' }
        );
        expect(reordered).toBe(true);
        const rows = container.querySelectorAll('tbody tr.trade-row');
        expect(rows[0].textContent).toBe('AAPL');
        expect(rows[1].textContent).toBe('MSFT');
        expect(container.querySelector('.trade-detail-panel')).toBeNull();
        expect(container.querySelector('th').getAttribute('aria-sort')).toBe('ascending');
    });

    test('handleTableSort toggles state and sorts all strategy and screener keys', () => {
        const cardId = 'sortTestCard';
        const data = [
            {
                symbol: 'MSFT', dte: 30, maxLoss: 500, returnOnRisk: 10,
                annualizedNetExtrinsicValueToCapitalPercentage: 12,
                breakevenCAGR: 15, breakEvenPercent: 2, returnOnRiskCAGR: 20,
                marketCapB: 2500, _todayPct: 1.5, currentPrice: 400,
                rsi: 65, maValues: { 200: 380, 50: 395 },
                referencePrice: 410, dropPercent: 5
            },
            {
                symbol: 'AAPL', dte: 45, maxLoss: 300, returnOnRisk: 15,
                annualizedNetExtrinsicValueToCapitalPercentage: 18,
                breakevenCAGR: 22, breakEvenPercent: 4, returnOnRiskCAGR: 30,
                marketCapB: 3000, _todayPct: 2.8, currentPrice: 220,
                rsi: 45, maValues: { 200: 200, 50: 215 },
                referencePrice: 230, dropPercent: 12
            }
        ];
        data._type = 'trades';
        appState.tradeDataMap[cardId] = data;
        document.body.innerHTML = `<div id="content-${cardId}"></div>`;

        handleTableSort(cardId, 'ticker');
        expect(appState.tableSortState[cardId].direction).toBe('asc');
        handleTableSort(cardId, 'ticker');
        expect(appState.tableSortState[cardId].direction).toBe('desc');

        const keys = ['expiry', 'extrinsic', 'breakeven', 'ror', 'marketCapB', 'todayPct', 'price', 'rsi', 'ma_200', 'ma_50', 'refPrice', 'dropPct'];
        keys.forEach(key => expect(() => handleTableSort(cardId, key)).not.toThrow());
    });
});
