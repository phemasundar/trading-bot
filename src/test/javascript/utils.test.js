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
});
