const {
    formatMarketCap,
    formatLargeNumber,
    formatDuration,
    timeAgo,
    formatCompanyName,
    escapeAttr,
    showToast,
    renderGreeksPills,
    formatLegs,
    formatBreakeven,
    formatExpiryDate,
    escapeHtmlContent,
    escapeHtml,
    decodeAttr,
    formatRevenue,
    formatHourBadge,
    rsiValue,
    showErrorPanel,
    dismissErrorPanel,
    dismissSingleAlert,
    startTimer,
    stopTimer,
    showFilterHelp,
    loadFilterDescriptions,
    showInfo,
    autoAdjustSelectWidth,
    ensureMarkdownAssetsLoaded,
    pollUntilComplete,
    parseSseFrames,
    openEventStream,
    initMarkedMath,
    renderMarkdown
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();

describe('App Utility Functions', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
    });

    test('formatMarketCap should format billions correctly', () => {
        expect(formatMarketCap(1.5)).toBe('$1.50B');
        expect(formatMarketCap(0.5)).toBe('$0.50B');
        expect(formatMarketCap(null)).toBe('-');
        expect(formatMarketCap(undefined)).toBe('-');
        expect(formatMarketCap('invalid')).toBe('-');
    });

    test('formatLargeNumber should format values correctly', () => {
        expect(formatLargeNumber(1500000000)).toContain('1500');
        expect(formatLargeNumber(1500000)).toBe('1.5M');
        expect(formatLargeNumber(1500)).toBe('1.5K');
        expect(formatLargeNumber(500)).toBe('500');
        expect(formatLargeNumber(null)).toBe('-');
    });

    test('formatDuration should format ms into human-readable duration', () => {
        expect(formatDuration(45000)).toContain('45');
        expect(formatDuration(125000)).toContain('2');
        expect(formatDuration(3665000)).toContain('61');
        expect(formatDuration(null)).toBeNull();
    });

    test('timeAgo should return relative time strings', () => {
        const now = Date.now();
        expect(timeAgo(now - 30000)).toBe('Just now');
        expect(timeAgo(now - 300000)).toBe('5m ago');
        expect(timeAgo(now - 7200000)).toBe('2h ago');
        expect(timeAgo(now - 172800000)).toBe('2d ago');
        expect(timeAgo(null)).toBe('Unknown');
    });

    test('formatCompanyName should truncate long names', () => {
        expect(formatCompanyName('Apple Inc.')).toBe('Apple Inc.');
        expect(formatCompanyName('A Very Long Corporation Name That Exceeds Thirty Characters')).toContain('...');
        expect(formatCompanyName(null)).toBe('-');
    });

    test('escapeAttr and decodeAttr should escape and decode attribute values', () => {
        const input = '{"key":"value & text"}';
        const escaped = escapeAttr(input);
        expect(escaped).not.toContain('"');
        expect(decodeAttr(escaped)).toBe(input);
        expect(escapeAttr(null)).toBe('');
        expect(decodeAttr(null)).toBe('');
    });

    test('escapeHtmlContent and escapeHtml should escape sensitive HTML characters', () => {
        expect(escapeHtmlContent('<script>alert("xss")</script>')).toContain('&lt;script&gt;');
        expect(escapeHtmlContent(null)).toBe('');
        expect(escapeHtml('<span>Test & Demo</span>')).toBe('&lt;span&gt;Test &amp; Demo&lt;/span&gt;');
        expect(escapeHtml(null)).toBe('');
    });

    test('showToast should create toast notifications and auto-remove', () => {
        jest.useFakeTimers();
        showToast('Success message', 'success');
        let toast = document.querySelector('.toast');
        expect(toast).not.toBeNull();
        expect(toast.textContent).toContain('Success message');

        showToast('Error message', 'error');
        const toasts = document.querySelectorAll('.toast');
        expect(toasts.length).toBe(2);

        jest.advanceTimersByTime(3500);
        expect(document.querySelector('.toast-success')).toBeNull();
        jest.useRealTimers();
    });

    test('renderGreeksPills should render Delta, Gamma, Theta, Vega pills', () => {
        const html = renderGreeksPills({ delta: 'positive', gamma: 'negative', theta: 'neutral', vega: 'positive' });
        expect(html).toContain('greek-positive');
        expect(html).toContain('greek-negative');

        const emptyHtml = renderGreeksPills(null);
        expect(emptyHtml).toBe('');
    });

    test('formatLegs should format options leg arrays', () => {
        const trade = {
            legs: [
                { action: 'BUY', strike: 150 },
                { action: 'SELL', strike: 160 }
            ]
        };
        const html = formatLegs(trade);
        expect(html).toContain('BUY 150');
        expect(html).toContain('SELL 160');
        expect(formatLegs(null)).toBe('-');
    });

    test('formatBreakeven should format single and dual breakevens', () => {
        expect(formatBreakeven({ breakEvenPrice: 148.0 })).toBe('$148.00');
        expect(formatBreakeven({})).toBe('-');
    });

    test('formatExpiryDate should convert date strings to readable format', () => {
        expect(formatExpiryDate('2026-04-17')).toContain('2026');
        expect(formatExpiryDate(null)).toBe('');
    });

    test('formatRevenue and formatHourBadge should format earnings data', () => {
        expect(formatRevenue(1500000000)).toBe('$1.50B');
        expect(formatRevenue(null)).toBe('—');
        expect(formatHourBadge('bmo')).toContain('BMO');
        expect(formatHourBadge('amc')).toContain('AMC');
        expect(formatHourBadge(null)).toContain('—');
    });

    test('rsiValue should return numeric or N/A string', () => {
        expect(rsiValue(45.5)).toContain('45.5');
        expect(rsiValue(null)).toBe('N/A');
    });

    test('showErrorPanel and dismiss helper functions', () => {
        document.body.innerHTML = '<div class="main-content"></div>';
        showErrorPanel([{ severity: 'ERROR', message: 'Test alert 1' }, { severity: 'WARN', message: 'Test alert 2' }]);
        const panel = document.querySelector('.error-alert-panel');
        if (panel) {
            expect(panel.textContent).toContain('Test alert 1');
            const closeBtn = panel.querySelector('.error-alert-item button');
            if (closeBtn) dismissSingleAlert(closeBtn);
            dismissErrorPanel();
        }
    });

    test('startTimer and stopTimer', () => {
        jest.useFakeTimers();
        document.body.innerHTML = '<div class="timer-display"></div>';
        startTimer(Date.now() - 5000);
        jest.advanceTimersByTime(1000);
        stopTimer();
        jest.useRealTimers();
    });

    test('showFilterHelp balloon placement and document click cleanup', async () => {
        const dummyBtn = document.createElement('button');
        dummyBtn.getBoundingClientRect = () => ({ left: 0, top: 0, width: 0, height: 0, bottom: 0 });
        showFilterHelp({ currentTarget: dummyBtn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, '__reset__', '');
        document.querySelectorAll('.tooltip-balloon').forEach(el => el.remove());

        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ minDelta: 'MIN DELTA' })
        });
        await loadFilterDescriptions();

        document.body.innerHTML = '<button id="help-btn">Help</button>';
        const btn = document.getElementById('help-btn');
        btn.getBoundingClientRect = () => ({ left: 100, top: 200, width: 20, height: 20, bottom: 220 });

        showFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'minDelta', 'Min Delta');
        const balloon = document.querySelector('.tooltip-balloon');
        expect(balloon).not.toBeNull();
        expect(balloon.innerHTML).toContain('MIN DELTA');

        showFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'minDelta', 'Min Delta');
        expect(document.querySelector('.tooltip-balloon')).toBeNull();
    });

    test('showInfo modal marked fallback and close handlers', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            text: () => Promise.resolve('# Strategy Title\nDescription text')
        });

        const showPromise = showInfo(null, 'test.md', 'Test Strategy');
        expect(document.querySelector('.info-modal-overlay')).not.toBeNull();

        await showPromise;
        expect(document.querySelector('.markdown-body').innerHTML).toContain('Strategy Title');

        document.querySelector('.modal-close').click();
        expect(document.querySelector('.info-modal-overlay')).toBeNull();
    });

    test('autoAdjustSelectWidth resizes select element based on option text length', () => {
        const select = document.createElement('select');
        const opt1 = document.createElement('option');
        opt1.value = 'short';
        opt1.text = 'Short';
        const opt2 = document.createElement('option');
        opt2.value = 'long';
        opt2.text = 'A Very Long Strategy Name Option Description';
        select.appendChild(opt1);
        select.appendChild(opt2);

        // When field-sizing is not supported (default in jestdom)
        autoAdjustSelectWidth(select);
        expect(select.style.width).toBe('130px');

        select.selectedIndex = 1;
        autoAdjustSelectWidth(select);
        expect(parseInt(select.style.width, 10)).toBeGreaterThan(200);

        // Null and non-element safety
        expect(() => autoAdjustSelectWidth(null)).not.toThrow();
        expect(() => autoAdjustSelectWidth({})).not.toThrow();
    });

    test('pollUntilComplete polls until status.running is false and resolves', async () => {
        jest.useFakeTimers();
        const savedGlobalApi = global.API;
        const savedWindowApi = window.API;
        global.API = {
            get: jest.fn().mockResolvedValue({ running: false, alerts: [] })
        };
        window.API = global.API;

        const pollPromise = pollUntilComplete(20);

        await jest.advanceTimersByTimeAsync(20);
        await jest.advanceTimersByTimeAsync(3000);
        await pollPromise;
        expect(global.API.get).toHaveBeenCalledWith('/api/status');

        global.API = savedGlobalApi;
        window.API = savedWindowApi;
        jest.useRealTimers();
    });

    test('renderMarkdown handles empty input and fallback escaping', () => {
        expect(renderMarkdown('')).toBe('');
        expect(renderMarkdown(null)).toBe('');
        expect(renderMarkdown(undefined)).toBe('');

        const savedMarked = global.marked;
        delete global.marked;
        const fallback = renderMarkdown('# Title & Test');
        expect(fallback).toContain('<pre style="white-space: pre-wrap; font-family: var(--font-sans);">');
        expect(fallback).toContain('# Title &amp; Test');
        global.marked = savedMarked;
    });

    test('renderMarkdown and initMarkedMath configure KaTeX extension on marked', () => {
        const mockUse = jest.fn();
        global.marked = {
            parse: jest.fn(text => `<p>${text}</p>`),
            use: mockUse
        };

        const mockExt = jest.fn(() => ({ id: 'mock-katex' }));
        global.markedKatex = mockExt;

        initMarkedMath();
        expect(mockUse).toHaveBeenCalled();
        expect(mockExt).toHaveBeenCalledWith(expect.objectContaining({
            throwOnError: false,
            nonStandard: true,
            strict: false
        }));

        // Calling again should not re-register because of __katexConfigured
        initMarkedMath();
        expect(mockUse).toHaveBeenCalledTimes(1);

        const rendered = renderMarkdown('$$x^2$$');
        expect(global.marked.parse).toHaveBeenCalledWith('$$x^2$$');
        expect(rendered).toBe('<p>$$x^2$$</p>');

        delete global.marked;
        delete global.markedKatex;
    });

    test('parseSseFrames parses complete frames and retains trailing partial buffer', () => {
        const received = [];
        const remainder = parseSseFrames(
            ': heartbeat\n\nevent: status\ndata: {"running":true}\n\nevent: logs\ndata: plain-text\n\nevent: status\ndata: {"incomplete":',
            (evt, payload) => received.push({ evt, payload })
        );
        expect(received).toEqual([
            { evt: 'status', payload: { running: true } },
            { evt: 'logs', payload: 'plain-text' }
        ]);
        expect(remainder).toBe('event: status\ndata: {"incomplete":');
    });

    test('openEventStream streams UTF-8 chunks with bearer token and falls back on non-ok', async () => {
        const { TextEncoder: NodeTextEncoder, TextDecoder: NodeTextDecoder } = require('util');
        global.TextDecoder = NodeTextDecoder;

        const enc = new NodeTextEncoder();
        const chunks = [
            enc.encode('event: status\ndata: {"running":true,"task":"'),
            enc.encode('🚀"}\n\nevent: logs\ndata: {"totalEntries":3}\n\n')
        ];
        let idx = 0;
        const originalFetch = global.fetch;
        API._accessToken = 'jwt-token';
        if (window.API) window.API._accessToken = 'jwt-token';

        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            body: {
                getReader: () => ({
                    read: async () => idx < chunks.length
                        ? { value: chunks[idx++], done: false }
                        : { value: undefined, done: true }
                })
            }
        });

        const statuses = [];
        const logs = [];
        let fellBack = false;

        const stream = openEventStream({
            onStatus: (d) => statuses.push(d),
            onLogs: (d) => logs.push(d),
            onFallback: () => { fellBack = true; }
        });

        await new Promise((r) => setTimeout(r, 20));
        expect(global.fetch).toHaveBeenCalledWith('/api/events/stream', expect.objectContaining({
            headers: expect.objectContaining({
                Accept: 'text/event-stream',
                Authorization: 'Bearer jwt-token'
            })
        }));
        expect(statuses).toEqual([{ running: true, task: '🚀' }]);
        expect(logs).toEqual([{ totalEntries: 3 }]);
        expect(fellBack).toBe(true);
        stream.close();

        // Non-ok response triggers fallback immediately
        let errorFallback = false;
        global.fetch = jest.fn().mockResolvedValueOnce({ ok: false, status: 500 });
        openEventStream({ onFallback: () => { errorFallback = true; } });
        await new Promise((r) => setTimeout(r, 10));
        expect(errorFallback).toBe(true);

        API._accessToken = null;
        global.fetch = originalFetch;
    });

    test('createModalOverlay, closeModalOverlay, and showInfo fallback & error paths', async () => {
        const { createModalOverlay, closeModalOverlay } = require('../../main/resources/static/app');
        const overlay = createModalOverlay({ id: 'test-dlg', contentHtml: '<p>Modal</p>' });
        expect(document.getElementById('test-dlg')).not.toBeNull();
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
        expect(document.getElementById('test-dlg')).toBeNull();

        const overlay2 = createModalOverlay({ id: 'test-dlg-2', contentHtml: '<button id="inner-cls">X</button>' });
        overlay2.dispatchEvent(new MouseEvent('click', { bubbles: true }));
        expect(document.getElementById('test-dlg-2')).toBeNull();

        const overlay3 = createModalOverlay({ id: 'test-dlg-3', contentHtml: '<p>Three</p>' });
        closeModalOverlay('test-dlg-3');
        expect(document.getElementById('test-dlg-3')).toBeNull();

        global.fetch = jest.fn()
            .mockResolvedValueOnce({ ok: false })
            .mockResolvedValueOnce({ ok: false });
        await showInfo(null, 'strategies/missing.md', 'Missing Strategy');
        expect(document.querySelector('.info-modal-overlay .empty-state')).not.toBeNull();
        document.querySelector('.info-modal-overlay')?.remove();
    });

    test('showTechFilterHelp, showScreenerTypeHelp, tooltip close, and autoAdjustSelectWidth branches', () => {
        jest.useFakeTimers();
        const { showTechFilterHelp, showScreenerTypeHelp } = require('../../main/resources/static/app');
        document.body.innerHTML = `
            <select data-tech-filter="RSI" data-tech-field="condition">
                <option value="OVERSOLD" selected>Oversold</option>
            </select>
            <select data-tech-filter="BOLLINGER_BAND" data-tech-field="condition">
                <option value="LOWER_BAND" selected>Lower Band</option>
            </select>
            <select id="screener-type"><option value="">None</option><option value="PRICE_DROP" selected>Price Drop</option></select>
            <div class="form-group"><select id="fg-sel"><option>Opt</option></select></div>
        `;
        const btn = document.createElement('button');
        btn.getBoundingClientRect = () => ({ left: 1000, top: 20, width: 20, height: 20, bottom: 40 });
        document.body.appendChild(btn);

        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'RSI');
        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'BOLLINGER_BAND');
        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'customField');
        showScreenerTypeHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() });

        btn.setAttribute('data-filter-help', 'minDelta');
        btn.setAttribute('data-help-label', 'Min Delta');
        btn.click();
        btn.setAttribute('data-tech-filter-help', 'RSI');
        btn.click();

        jest.advanceTimersByTime(50);
        document.dispatchEvent(new MouseEvent('click', { bubbles: true }));
        jest.advanceTimersByTime(200);

        const fgSel = document.getElementById('fg-sel');
        autoAdjustSelectWidth(fgSel);
        expect(fgSel.style.width).toBe('');

        const savedWidth = window.innerWidth;
        window.innerWidth = 500;
        autoAdjustSelectWidth(document.getElementById('screener-type'));
        window.innerWidth = savedWidth;
        jest.useRealTimers();
    });

    test('state store, delegated event dispatcher, and page-bootstrap routes work cleanly', async () => {
        const {
            appState, CardStore, resetAppState, registerActions, bootstrapCurrentPage, PAGE_BOOTSTRAPPERS
        } = require('../../main/resources/static/app');

        resetAppState();
        CardStore.setTrades('c1', [{ symbol: 'AAPL' }], 'options');
        CardStore.setStrategyId('c1', 's1');
        CardStore.setStrategyType('c1', 'PUT_CREDIT_SPREAD');
        expect(CardStore.getTrades('c1').length).toBe(1);
        expect(CardStore.getStrategyId('c1')).toBe('s1');
        expect(CardStore.getStrategyType('c1')).toBe('PUT_CREDIT_SPREAD');
        CardStore.toggleSort('c1', 'ticker');
        expect(CardStore.getSortState('c1').direction).toBe('asc');
        CardStore.toggleSort('c1', 'ticker');
        expect(CardStore.getSortState('c1').direction).toBe('desc');
        CardStore.toggleSort('c1', 'ticker');
        expect(CardStore.getSortState('c1').direction).toBeNull();
        expect(appState.userRole).toBe('ADMIN');

        document.body.innerHTML = `
            <aside class="sidebar"></aside>
            <div id="sec-body"></div>
            <div data-action="toggle-card-accordion"><span class="card-arrow"></span></div><div></div>
            <button id="act-btn" data-action="custom-test-act" data-stop-propagation="true"></button>
            <select id="chg-sel" data-change-action="custom-test-chg"><option value="A">A</option></select>
            <input id="inp-el" data-input-action="custom-test-inp" value="x" />
            <input id="kd-el" data-keydown-action="custom-test-kd" />
            <div class="toast"><button id="toast-btn" data-action="dismiss-toast">✕</button></div>
        `;
        const spyAct = jest.fn();
        const spyChg = jest.fn();
        const spyInp = jest.fn();
        const spyKd = jest.fn();
        registerActions({
            'custom-test-act': spyAct,
            'custom-test-chg': spyChg,
            'custom-test-inp': spyInp,
            'custom-test-kd': spyKd
        });
        document.getElementById('act-btn').click();
        document.getElementById('chg-sel').dispatchEvent(new Event('change', { bubbles: true }));
        document.getElementById('inp-el').dispatchEvent(new Event('input', { bubbles: true }));
        document.getElementById('kd-el').dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
        document.getElementById('toast-btn').click();

        expect(spyAct).toHaveBeenCalledTimes(1);
        expect(spyChg).toHaveBeenCalledTimes(1);
        expect(spyInp).toHaveBeenCalledTimes(1);
        expect(spyKd).toHaveBeenCalledTimes(1);
        expect(document.querySelector('.toast')).toBeNull();

        expect(await bootstrapCurrentPage('nonexistent-page')).toBe(false);
        expect(Object.keys(PAGE_BOOTSTRAPPERS).length).toBeGreaterThanOrEqual(15);

        // Verify all registered delegated DOM actions and page bootstrappers execute cleanly
        const { API, stopPolling, stopTimer } = require('../../main/resources/static/app');
        const origGet = API.get;
        const origPost = API.post;
        const origDelete = API.delete;
        API.get = jest.fn().mockResolvedValue([]);
        API.post = jest.fn().mockResolvedValue({ message: 'OK' });
        API.delete = jest.fn().mockResolvedValue({});
        const origFetch = global.fetch;
        global.fetch = jest.fn().mockResolvedValue({ ok: true, json: async () => ({}), text: async () => '' });

        document.body.innerHTML = `
            <aside class="sidebar"><div class="sidebar-brand"></div></aside>
            <div id="strategy-checkboxes"></div><div id="screener-checkboxes"></div>
            <div id="results-container"><div id="term-group-short" class="term-group-body hidden"></div></div>
            <button id="toggle-all-terms-btn" data-action="toggle-all-terms"></button>
            <div id="screener-results-container"></div>
            <div id="strategy-section"></div><div id="screener-section"></div>
            <div id="custom-results"></div><div id="screener-custom-results"></div>
            <div id="custom-progress"></div><div id="screener-custom-progress"></div>
            <div id="rsi-custom-range-inputs"></div>
            <div id="trade-conditions"></div><div id="ma-conditions"></div>
            <select id="strategy-type"><option value="PUT_CREDIT_SPREAD">PCS</option></select>
            <select id="screener-type"><option value="PRICE_DROP">PD</option></select>
            <select id="earnings-preset-select" data-change-action="earnings-preset-change"><option value="">None</option></select>
            <input id="earnings-conditions-input" data-input-action="sync-earnings-preset" />
            <input id="global-search-input" data-input-action="securities-global-search" />
            <input id="strategy-search-input" data-input-action="handle-strategy-search" />
            <input id="greek-search-input" data-input-action="handle-greek-search" />
            <div id="error-panel"><div class="error-panel-item"><button id="da-1" data-action="dismiss-single-alert"></button></div><button id="da-all" data-action="dismiss-error-panel"></button></div>
            <div class="modal-overlay" open><button id="cls-m" data-action="close-modal"></button></div>
            <div class="card"><button id="del-s" data-action="confirm-delete-custom-result" data-result-id="1"></button><button id="del-sc" data-action="confirm-delete-custom-screener" data-result-id="2"></button></div>
            <div id="cal-detail-panel"></div><div id="logsContainer"></div>
            <div id="securities-groups-container"></div><span id="toggle-all-text">Expand All</span>
            <div id="strategies-grid"></div><div id="greeks-grid"></div>
        `;
        const clickActions = [
            ['toggle-sidebar', {}], ['toggle-card', { target: 'x' }], ['toggle-section', { sectionId: 'strategy-section' }],
            ['select-all-strategies', { selected: 'true' }], ['select-all-screeners', { selected: 'true' }],
            ['close-modal', {}], ['show-screener-type-help', {}], ['cancel-execution', {}],
            ['dismiss-single-alert', {}], ['dismiss-error-panel', {}], ['sign-in-google', {}], ['sign-in-apple', {}],
            ['apply-dashboard-filter', { prefix: 'options' }], ['clear-dashboard-filter', { prefix: 'options' }],
            ['sort-table', { cardId: 'c1', sortKey: 'ticker' }], ['show-trade-history', { strategyId: 's1', trade: '{"symbol":"AAPL","legs":[]}' }],
            ['add-tech-condition', { containerId: 'ma-conditions', varsKey: 'MA_VARIABLES' }],
            ['execute-selected', {}], ['toggle-all-terms', {}], ['execute-screeners-selected', {}],
            ['focus-log-symbol', { stratSlug: 's', symSlug: 'AAPL' }], ['toggle-log-group', { groupId: 'g1' }],
            ['handle-log-sort', { col: 'filterStage' }], ['load-logs', {}], ['clear-logs', {}],
            ['cal-prev', {}], ['cal-next', {}], ['cal-today', {}], ['close-cal-detail', {}],
            ['reload-securities-groups', {}], ['toggle-security-group', { groupId: 'top100' }],
            ['toggle-all-security-blocks', {}], ['clear-securities-search', {}],
            ['add-leg-condition', { containerId: 'trade-conditions' }], ['add-trade-condition', {}],
            ['execute-custom', {}], ['reexecute-all-custom', {}],
            ['load-filters-from-result', {}], ['reexecute-custom-strategy', { resultId: '' }],
            ['execute-custom-screener', {}], ['reexecute-all-custom-screeners', {}],
            ['load-screener-filters-from-result', {}], ['reexecute-custom-screener', { resultId: '' }],
            ['set-bias-filter', { bias: 'ALL' }], ['clearStrategySearch', {}],
            ['set-greek-order-filter', { order: 'ALL' }], ['clearGreekSearch', {}],
            ['refresh-all-earnings', {}]
        ];
        for (const [act, ds] of clickActions) {
            const b = document.createElement('button');
            b.dataset.action = act;
            b.getBoundingClientRect = () => ({ left: 10, top: 10, bottom: 20, width: 20, height: 20 });
            Object.entries(ds).forEach(([k, v]) => { b.dataset[k] = v; });
            document.body.appendChild(b);
            b.click();
        }
        document.getElementById('earnings-preset-select').dispatchEvent(new Event('change', { bubbles: true }));
        document.getElementById('earnings-conditions-input').dispatchEvent(new Event('input', { bubbles: true }));
        document.getElementById('global-search-input').dispatchEvent(new Event('input', { bubbles: true }));
        document.getElementById('strategy-search-input').dispatchEvent(new Event('input', { bubbles: true }));
        document.getElementById('greek-search-input').dispatchEvent(new Event('input', { bubbles: true }));
        const chgSc = document.createElement('select');
        chgSc.dataset.changeAction = 'screener-type-change';
        document.body.appendChild(chgSc);
        chgSc.dispatchEvent(new Event('change', { bubbles: true }));
        const inpSec = document.createElement('input');
        inpSec.dataset.inputAction = 'filter-security-group';
        inpSec.dataset.groupId = 'top100';
        document.body.appendChild(inpSec);
        inpSec.dispatchEvent(new Event('input', { bubbles: true }));
        const kdF = document.createElement('input');
        kdF.dataset.keydownAction = 'filter-input-keydown';
        kdF.dataset.prefix = 'options';
        document.body.appendChild(kdF);
        kdF.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));

        document.querySelectorAll('.modal-overlay').forEach(el => el.remove());

        for (const pageKey of Object.keys(PAGE_BOOTSTRAPPERS)) {
            await expect(bootstrapCurrentPage(pageKey)).resolves.toBe(true);
        }

        stopPolling();
        stopTimer();
        API.get = origGet;
        API.post = origPost;
        API.delete = origDelete;
        global.fetch = origFetch;
    });

    test('ensureMarkdownAssetsLoaded short-circuits in Jest and injects CDN assets when forced', async () => {
        await expect(ensureMarkdownAssetsLoaded()).resolves.toBeUndefined();

        global.marked = { parse: jest.fn() };
        await expect(ensureMarkdownAssetsLoaded(true)).resolves.toBeUndefined();
        delete global.marked;

        const appendSpy = jest.spyOn(document.head, 'appendChild').mockImplementation((el) => {
            if (el.tagName === 'SCRIPT' && typeof el.onload === 'function') {
                el.onload();
            }
            return el;
        });

        await ensureMarkdownAssetsLoaded(true);
        expect(appendSpy).toHaveBeenCalledTimes(4);
        appendSpy.mockRestore();
    });
});
