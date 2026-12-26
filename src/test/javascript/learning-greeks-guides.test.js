const {
    renderGreekCard,
    filterGreeks,
    setGreekOrderFilter,
    handleGreekSearch,
    clearGreekSearch,
    initOptionGreeksPage,
    initGreekDetailPage,
    initVolatilityPage,
    initExpectedMovePage,
    ensureMermaidLoaded,
    appState,
    API
} = require('./helpers/test-barrel');

describe('Learning Center — Option Greeks & Guides', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.learningGreeks = [];
        delete global.marked;
        delete global.mermaid;
    });

    test('renderGreekCard formats First-Order and Second-Order cards', () => {
        const html = renderGreekCard({
            id: 'delta', name: 'Delta', symbol: 'Δ', order: 'First-Order',
            derivative: '∂V / ∂S', summary: 'Directional sensitivity metric',
            exposure: 'Long Calls: +Δ | Long Puts: -Δ', impact: 'Directional sensitivity'
        });
        expect(html).toContain('greek-symbol-avatar');
        expect(html).toContain('badge-info');
        expect(html).toContain('href="/greek-detail.html?greek=delta"');

        const second = renderGreekCard({ id: 'vanna', name: 'Vanna', order: 'Second-Order', derivative: '∂²V / (∂S ∂σ)' });
        expect(second).toContain('badge-purple');
        expect(second).toContain('V');
    });

    test('filterGreeks filters by order and search query', () => {
        const greeks = [
            { id: 'delta', name: 'Delta', symbol: 'Δ', order: 'First-Order', derivative: '∂V / ∂S', summary: 'Directional', impact: 'Hedge ratio' },
            { id: 'gamma', name: 'Gamma', symbol: 'Γ', order: 'Second-Order', derivative: '∂²V / ∂S²', summary: 'Convexity', impact: 'Pin risk' },
            { id: 'vanna', name: 'Vanna', symbol: '∂Δ/∂σ', order: 'Second-Order', derivative: '∂²V / (∂S ∂σ)', summary: 'Cross-derivative', impact: 'MM hedging' }
        ];
        expect(filterGreeks(greeks, '').length).toBe(3);
        expect(filterGreeks(greeks, '', 'First-Order')[0].id).toBe('delta');
        expect(filterGreeks(greeks, '', 'Second-Order').length).toBe(2);
        expect(filterGreeks(greeks, 'convexity')[0].id).toBe('gamma');
        expect(filterGreeks(greeks, 'Δ').length).toBe(2);
        expect(filterGreeks(null, 'test')).toEqual([]);
    });

    test('handleGreekSearch, setGreekOrderFilter, and clearGreekSearch update DOM', () => {
        document.body.innerHTML = `
            <div id="greek-filter-chips">
                <button class="strategy-chip active" data-order="ALL">All Greeks</button>
                <button class="strategy-chip" data-order="First-Order">First-Order</button>
                <button class="strategy-chip" data-order="Second-Order">Second-Order</button>
            </div>
            <input id="greek-search-input" value="gamma">
            <button id="clear-greek-search" style="display:none;"></button>
            <span id="greek-count-badge"></span>
            <div id="greeks-grid"></div>`;
        appState.learningGreeks = [
            { id: 'delta', name: 'Delta', order: 'First-Order', summary: 'Directional' },
            { id: 'gamma', name: 'Gamma', order: 'Second-Order', summary: 'Acceleration' },
            { id: 'vanna', name: 'Vanna', order: 'Second-Order', summary: 'Cross' }
        ];

        handleGreekSearch('gamma');
        expect(document.getElementById('greek-count-badge').textContent).toBe('1 Greek');

        document.getElementById('greek-search-input').value = '';
        const chips = document.querySelectorAll('#greek-filter-chips .strategy-chip');
        expect(setGreekOrderFilter('Second-Order', chips[2]).length).toBe(2);
        expect(chips[2].classList.contains('active')).toBe(true);

        clearGreekSearch();
        expect(document.getElementById('greek-count-badge').textContent).toBe('3 Greeks');
    });

    test('initOptionGreeksPage loads catalog and handles errors', async () => {
        document.body.innerHTML = '<input id="greek-search-input"><span id="greek-count-badge"></span><div id="greeks-grid"></div>';
        API.get = jest.fn().mockResolvedValueOnce([{ id: 'delta', name: 'Delta', order: 'First-Order', symbol: 'Δ' }]);
        await initOptionGreeksPage();
        expect(API.get).toHaveBeenCalledWith('/api/learning/greeks');
        expect(document.getElementById('greek-count-badge').textContent).toBe('1 Greek');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Network error'));
        await initOptionGreeksPage();
        expect(document.getElementById('greek-count-badge').textContent).toBe('0 Greeks');
    });

    test('initGreekDetailPage fetches canonical /descriptions/greeks/ path and handles 404 without fallback', async () => {
        window.history.pushState({}, '', '/greek-detail.html?greek=gamma.md');
        document.body.innerHTML = '<select id="greek-select-switcher"></select><div id="greek-markdown-content"></div>';
        API.get = jest.fn().mockResolvedValue([
            { id: 'delta', name: 'Delta', symbol: 'Δ' },
            { id: 'gamma', name: 'Gamma', symbol: 'Γ' }
        ]);
        global.marked = { parse: jest.fn(text => `<div>PARSED: ${text}</div>`) };
        global.fetch = jest.fn().mockResolvedValue({ ok: true, text: () => Promise.resolve('# Gamma (Γ) — Option Greek Guide\n\nGamma details...') });

        await initGreekDetailPage();
        expect(global.fetch).toHaveBeenCalledTimes(1);
        expect(global.fetch).toHaveBeenCalledWith('/descriptions/greeks/gamma.md');
        expect(document.getElementById('greek-markdown-content').innerHTML).toContain('PARSED: # Gamma');
        expect(document.getElementById('greek-select-switcher').children[1].selected).toBe(true);

        window.history.pushState({}, '', '/greek-detail.html?greek=unknown');
        global.fetch = jest.fn().mockResolvedValueOnce({ ok: false, status: 404 });
        await initGreekDetailPage();
        expect(global.fetch).toHaveBeenCalledTimes(1);
        expect(document.getElementById('greek-markdown-content').innerHTML).toContain('Greek Guide Not Found');
    });

    test('initVolatilityPage renders markdown, handles error, and skips missing container', async () => {
        await expect(initVolatilityPage()).resolves.not.toThrow();

        document.body.innerHTML = '<div id="volatility-markdown-content"></div>';
        global.marked = { parse: jest.fn(text => `<div class="katex-rendered">${text}</div>`) };
        global.fetch = jest.fn().mockResolvedValueOnce({ ok: true, text: () => Promise.resolve('# Volatility (IV & HV)\nFormula') });
        await initVolatilityPage();
        expect(document.title).toBe('Volatility (IV & HV) — Learning Center');
        expect(document.getElementById('volatility-markdown-content').innerHTML).toContain('katex-rendered');

        global.fetch = jest.fn().mockResolvedValueOnce({ ok: false, status: 404 });
        await initVolatilityPage();
        expect(document.getElementById('volatility-markdown-content').innerHTML).toContain('Volatility Guide Not Found');
    });

    test('initExpectedMovePage renders markdown & Mermaid diagrams and handles errors', async () => {
        await expect(initExpectedMovePage()).resolves.not.toThrow();

        document.documentElement.setAttribute('data-theme', 'dark');
        document.body.innerHTML = '<div id="expected-move-markdown-content"></div>';
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            text: () => Promise.resolve('# Implied Volatility (IV) & Expected Move Engine\n```mermaid\nflowchart TD\nA-->B\n```')
        });
        global.marked = {
            parse: jest.fn(() => '<h1>Implied Volatility (IV) &amp; Expected Move Engine</h1><pre><code class="language-mermaid">flowchart TD\nA-->B</code></pre>')
        };
        global.mermaid = { initialize: jest.fn(), run: jest.fn().mockResolvedValue() };

        await initExpectedMovePage();
        expect(document.title).toBe('Implied Volatility (IV) & Expected Move Engine — Learning Center');
        expect(document.querySelector('.mermaid').textContent).toContain('flowchart TD');
        expect(global.mermaid.initialize).toHaveBeenCalledWith({ startOnLoad: false, theme: 'dark' });

        global.fetch = jest.fn().mockResolvedValueOnce({ ok: false, status: 404 });
        await initExpectedMovePage();
        expect(document.getElementById('expected-move-markdown-content').innerHTML).toContain('Expected Move Guide Not Found');
    });

    test('ensureMermaidLoaded short-circuits in Jest and injects SRI script when forced', async () => {
        await expect(ensureMermaidLoaded()).resolves.toBeUndefined();
        const appendSpy = jest.spyOn(document.head, 'appendChild').mockImplementation((el) => {
            if (el.tagName === 'SCRIPT' && typeof el.onload === 'function') {
                el.onload();
            }
            return el;
        });
        await ensureMermaidLoaded(true);
        expect(appendSpy).toHaveBeenCalledTimes(1);
        expect(appendSpy.mock.calls[0][0].integrity).toContain('sha384-');
        appendSpy.mockRestore();
    });
});
