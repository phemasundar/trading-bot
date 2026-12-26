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
    startTimer,
    stopTimer,
    autoAdjustSelectWidth,
    pollUntilComplete,
    parseSseFrames,
    openEventStream,
    appState,
    CardStore,
    resetAppState,
    registerActions,
    bootstrapCurrentPage,
    PAGE_BOOTSTRAPPERS,
    stopPolling,
    API
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();

describe('App Utility Functions', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
    });

    test('number, duration, time, and company formatting helpers', () => {
        expect(formatMarketCap(1.5)).toBe('$1.50B');
        expect(formatMarketCap(null)).toBe('-');
        expect(formatLargeNumber(1500000)).toBe('1.5M');
        expect(formatLargeNumber(1500)).toBe('1.5K');
        expect(formatLargeNumber(null)).toBe('-');
        expect(formatDuration(45000)).toContain('45');
        expect(formatDuration(null)).toBeNull();
        const now = Date.now();
        expect(timeAgo(now - 30000)).toBe('Just now');
        expect(timeAgo(now - 300000)).toBe('5m ago');
        expect(timeAgo(now - 7200000)).toBe('2h ago');
        expect(timeAgo(now - 172800000)).toBe('2d ago');
        expect(timeAgo(null)).toBe('Unknown');
        expect(formatCompanyName('A Very Long Corporation Name That Exceeds Thirty Characters')).toContain('...');
        expect(formatCompanyName(null)).toBe('-');
    });

    test('HTML/attribute escaping helpers and toast notifications', () => {
        const input = '{"key":"value & text"}';
        expect(decodeAttr(escapeAttr(input))).toBe(input);
        expect(escapeAttr(null)).toBe('');
        expect(escapeHtmlContent('<script>alert("xss")</script>')).toContain('&lt;script&gt;');
        expect(escapeHtml('<span>Test & Demo</span>')).toBe('&lt;span&gt;Test &amp; Demo&lt;/span&gt;');

        jest.useFakeTimers();
        showToast('Success message', 'success');
        showToast('Error message', 'error');
        expect(document.querySelectorAll('.toast').length).toBe(2);
        jest.advanceTimersByTime(3500);
        expect(document.querySelector('.toast-success')).toBeNull();
        jest.useRealTimers();
    });

    test('renderGreeksPills, formatLegs, formatBreakeven, formatExpiryDate, formatRevenue, rsiValue', () => {
        expect(renderGreeksPills({ delta: 'positive', gamma: 'negative', theta: 'neutral', vega: 'positive' })).toContain('greek-positive');
        expect(renderGreeksPills(null)).toBe('');
        expect(formatLegs({ legs: [{ action: 'BUY', strike: 150 }, { action: 'SELL', strike: 160 }] })).toContain('BUY 150');
        expect(formatLegs(null)).toBe('-');
        expect(formatBreakeven({ breakEvenPrice: 148.0 })).toBe('$148.00');
        expect(formatExpiryDate('2026-04-17')).toContain('2026');
        expect(formatRevenue(1500000000)).toBe('$1.50B');
        expect(formatHourBadge('bmo')).toContain('BMO');
        expect(rsiValue(45.5)).toContain('45.5');
        expect(rsiValue(null)).toBe('N/A');
    });

    test('showErrorPanel, dismiss helpers, startTimer, stopTimer, and autoAdjustSelectWidth', () => {
        document.body.innerHTML = '<div class="main-content"></div><div class="timer-display"></div>';
        showErrorPanel([{ severity: 'ERROR', message: 'Test alert 1' }, { severity: 'WARN', message: 'Test alert 2' }]);
        dismissErrorPanel();

        jest.useFakeTimers();
        startTimer(Date.now() - 5000);
        jest.advanceTimersByTime(1000);
        stopTimer();
        jest.useRealTimers();

        const select = document.createElement('select');
        select.innerHTML = '<option value="short">Short</option><option value="long">A Very Long Strategy Name Option Description</option>';
        autoAdjustSelectWidth(select);
        expect(select.style.width).toBe('130px');
        select.selectedIndex = 1;
        autoAdjustSelectWidth(select);
        expect(parseInt(select.style.width, 10)).toBeGreaterThan(200);
        expect(() => autoAdjustSelectWidth(null)).not.toThrow();
    });

    test('pollUntilComplete, parseSseFrames, and openEventStream', async () => {
        jest.useFakeTimers();
        jest.spyOn(API, 'get').mockResolvedValue({ running: false, alerts: [] });
        const pollPromise = pollUntilComplete(20);
        await jest.advanceTimersByTimeAsync(3020);
        await pollPromise;
        expect(API.get).toHaveBeenCalledWith('/api/status');
        jest.useRealTimers();

        const received = [];
        const rem = parseSseFrames(': hb\n\nevent: status\ndata: {"running":true}\n\nevent: status\ndata: {"partial":', (e, d) => received.push({ e, d }));
        expect(received).toEqual([{ e: 'status', d: { running: true } }]);
        expect(rem).toBe('event: status\ndata: {"partial":');

        const { TextEncoder: NodeTextEncoder, TextDecoder: NodeTextDecoder } = require('util');
        global.TextDecoder = NodeTextDecoder;
        const enc = new NodeTextEncoder();
        const chunks = [enc.encode('event: status\ndata: {"running":true,"task":"'), enc.encode('🚀"}\n\n')];
        let idx = 0;
        const origFetch = global.fetch;
        API._accessToken = 'jwt-token';
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            body: { getReader: () => ({ read: async () => idx < chunks.length ? { value: chunks[idx++], done: false } : { value: undefined, done: true } }) }
        });
        const statuses = [];
        let fellBack = false;
        const stream = openEventStream({ onStatus: d => statuses.push(d), onFallback: () => { fellBack = true; } });
        await new Promise(r => setTimeout(r, 20));
        expect(statuses).toEqual([{ running: true, task: '🚀' }]);
        expect(fellBack).toBe(true);
        stream.close();
        API._accessToken = null;
        global.fetch = origFetch;
    });

    test('state store, delegated DOM actions, and page-bootstrap routes', async () => {
        resetAppState();
        CardStore.setTrades('c1', [{ symbol: 'AAPL', legs: [] }], 'options');
        CardStore.setStrategyId('c1', 's1');
        CardStore.setStrategyType('c1', 'PUT_CREDIT_SPREAD');
        expect(CardStore.getTrades('c1').length).toBe(1);
        expect(CardStore.toggleSort('c1', 'ticker').direction).toBe('asc');
        expect(CardStore.toggleSort('c1', 'ticker').direction).toBe('desc');
        expect(CardStore.toggleSort('c1', 'ticker').direction).toBeNull();
        expect(appState.userRole).toBe('ADMIN');

        document.body.innerHTML = `
            <button id="act-btn" data-action="custom-test-act" data-stop-propagation="true"></button>
            <select id="chg-sel" data-change-action="custom-test-chg"><option value="A">A</option></select>
            <input id="inp-el" data-input-action="custom-test-inp" value="x" />
            <input id="kd-el" data-keydown-action="custom-test-kd" />
            <div class="toast"><button id="toast-btn" data-action="dismiss-toast">✕</button></div>`;
        const spy = jest.fn();
        registerActions({ 'custom-test-act': spy, 'custom-test-chg': spy, 'custom-test-inp': spy, 'custom-test-kd': spy });
        document.getElementById('act-btn').click();
        document.getElementById('chg-sel').dispatchEvent(new Event('change', { bubbles: true }));
        document.getElementById('inp-el').dispatchEvent(new Event('input', { bubbles: true }));
        document.getElementById('kd-el').dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
        document.getElementById('toast-btn').click();
        expect(spy).toHaveBeenCalledTimes(4);
        expect(await bootstrapCurrentPage('nonexistent-page')).toBe(false);

        const origGet = API.get, origPost = API.post, origDelete = API.delete, origFetch = global.fetch;
        API.get = jest.fn().mockResolvedValue([]);
        API.post = jest.fn().mockResolvedValue({ message: 'OK' });
        API.delete = jest.fn().mockResolvedValue({});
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
            <table><tbody><tr class="trade-row" data-card-id="c1" data-row-index="0"><td><button id="hist-act" data-action="show-trade-history" data-strategy-id="s1"></button></td></tr></tbody></table>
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
            ['sort-table', { cardId: 'c1', sortKey: 'ticker' }],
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
        document.getElementById('hist-act').click();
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
        API.get = origGet; API.post = origPost; API.delete = origDelete; global.fetch = origFetch;
    });
});
