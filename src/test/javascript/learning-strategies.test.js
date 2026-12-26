const {
    renderStrategyCard,
    filterStrategies,
    setBiasFilter,
    handleStrategySearch,
    clearStrategySearch,
    initOptionStrategiesPage,
    initStrategyDetailPage,
    appState,
    API
} = require('./helpers/test-barrel');

describe('Learning Center — Option Strategies', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.learningStrategies = [];
        appState.userRole = 'ADMIN';
        delete global.marked;
    });

    test('renderStrategyCard creates valid card HTML with link, greeks, and bias badge', () => {
        const strat = {
            id: 'iron_condor',
            name: 'Iron Condor',
            filename: 'iron_condor.md',
            bias: 'Neutral',
            category: 'Options Strategy',
            summary: 'A neutral, defined-risk strategy',
            greeks: { Delta: 'Neutral', Gamma: 'Negative', Theta: 'Positive', Vega: 'Negative' }
        };
        const html = renderStrategyCard(strat);
        expect(html).toContain('Iron Condor');
        expect(html).toContain('badge-info');
        expect(html).toContain('Δ');
        expect(html).toContain('href="/strategy-detail.html?strategy=iron_condor.md"');
        expect(renderStrategyCard({ id: 'pcs', name: 'PCS', bias: 'Bullish', summary: '' })).toContain('badge-success');
        expect(renderStrategyCard({ id: 'ccs', name: 'CCS', bias: 'Bearish', summary: '' })).toContain('badge-danger');
    });

    test('filterStrategies filters by name, bias, and greeks', () => {
        const list = [
            { id: 'iron_condor', name: 'Iron Condor', bias: 'Neutral', summary: 'Range bound', greeks: { Delta: 'Neutral' } },
            { id: 'put_credit_spread', name: 'Put Credit Spread', bias: 'Bullish', summary: 'Bullish spread', greeks: { Delta: 'Positive' } },
            { id: 'call_credit_spread', name: 'Call Credit Spread', bias: 'Bearish', summary: 'Bearish spread', greeks: { Delta: 'Negative' } }
        ];
        expect(filterStrategies(list, '').length).toBe(3);
        expect(filterStrategies(list, 'iron')[0].id).toBe('iron_condor');
        expect(filterStrategies(list, 'bullish')[0].id).toBe('put_credit_spread');
        expect(filterStrategies(list, 'bearish')[0].id).toBe('call_credit_spread');
        expect(filterStrategies(list, 'nonexistent').length).toBe(0);
    });

    test('handleStrategySearch, setBiasFilter, and clearStrategySearch update grid and chips', () => {
        document.body.innerHTML = `
            <div class="strategy-filter-chips">
                <button class="strategy-chip active" data-bias="ALL">All</button>
                <button class="strategy-chip" data-bias="Bullish">Bullish</button>
                <button class="strategy-chip" data-bias="Neutral">Neutral</button>
            </div>
            <input id="strategy-search-input" value="condor">
            <button id="clear-strategy-search" style="display:none;"></button>
            <span id="strategy-count-badge"></span>
            <div id="strategies-grid"></div>`;
        appState.learningStrategies = [
            { id: 'bullish_zebra', name: 'Bullish ZEBRA', bias: 'Bullish' },
            { id: 'iron_condor', name: 'Iron Condor', filename: 'iron_condor.md', bias: 'Neutral' }
        ];

        handleStrategySearch('condor');
        expect(document.getElementById('strategy-count-badge').textContent).toBe('1 Strategy');
        expect(document.getElementById('clear-strategy-search').style.display).toBe('inline-block');

        document.getElementById('strategy-search-input').value = 'xyz';
        handleStrategySearch('xyz');
        expect(document.getElementById('strategies-grid').innerHTML).toContain('No strategies found');

        document.getElementById('strategy-search-input').value = '';
        const chips = document.querySelectorAll('.strategy-chip');
        expect(setBiasFilter('Bullish', chips[1])[0].id).toBe('bullish_zebra');
        expect(chips[1].classList.contains('active')).toBe(true);

        clearStrategySearch();
        expect(document.getElementById('strategy-count-badge').textContent).toBe('2 Strategies');
        expect(chips[0].classList.contains('active')).toBe(true);
    });

    test('initOptionStrategiesPage fetches strategies and handles API errors', async () => {
        document.body.innerHTML = '<input id="strategy-search-input"><span id="strategy-count-badge"></span><div id="strategies-grid"></div>';
        API.get = jest.fn().mockResolvedValueOnce([{ id: 'iron_condor', name: 'Iron Condor', filename: 'iron_condor.md', bias: 'Neutral', greeks: {} }]);
        await initOptionStrategiesPage();
        expect(API.get).toHaveBeenCalledWith('/api/learning/strategies');
        expect(document.getElementById('strategy-count-badge').textContent).toBe('1 Strategy');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Network error'));
        await initOptionStrategiesPage();
        expect(document.getElementById('strategy-count-badge').textContent).toBe('0 Strategies');
    });

    test('initStrategyDetailPage wires Execute CTA, hides for READONLY, and renders markdown', async () => {
        window.history.pushState({}, '', '/strategy-detail.html?strategy=iron_condor.md');
        document.body.innerHTML = `
            <h1 id="strategy-detail-title"></h1>
            <select id="strategy-select-switcher"></select>
            <a id="execute-strategy-btn" href="/execute.html" style="display:inline-flex;"></a>
            <div id="strategy-markdown-content"></div>`;
        API.get = jest.fn().mockResolvedValue([
            { id: 'iron_condor', name: 'Iron Condor', filename: 'iron_condor.md' },
            { id: 'short_put', name: 'Cash-Secured Put', filename: 'short_put.md' }
        ]);
        global.marked = { parse: jest.fn(text => `<div>PARSED: ${text}</div>`) };
        global.fetch = jest.fn().mockResolvedValue({ ok: true, text: () => Promise.resolve('# Iron Condor\n\nContent here...') });

        await initStrategyDetailPage();
        expect(global.fetch).toHaveBeenCalledWith('/descriptions/strategies/iron_condor.md');
        expect(document.getElementById('execute-strategy-btn').href).toContain('/execute.html?strategy=IRON_CONDOR');
        expect(document.getElementById('strategy-markdown-content').innerHTML).toContain('PARSED: # Iron Condor');
        expect(document.getElementById('strategy-select-switcher').children.length).toBe(2);

        appState.userRole = 'READONLY';
        await initStrategyDetailPage();
        expect(document.getElementById('execute-strategy-btn').style.display).toBe('none');
    });

    test('initStrategyDetailPage shows error state on fetch failure', async () => {
        window.history.pushState({}, '', '/strategy-detail.html?strategy=invalid_file.md');
        document.body.innerHTML = '<h1 id="strategy-detail-title"></h1><select id="strategy-select-switcher"></select><div id="strategy-markdown-content"></div>';
        API.get = jest.fn().mockResolvedValue([]);
        global.fetch = jest.fn().mockResolvedValue({ ok: false, status: 404 });

        await initStrategyDetailPage();
        expect(document.getElementById('strategy-markdown-content').innerHTML).toContain('Strategy Guide Not Found');
    });
});
