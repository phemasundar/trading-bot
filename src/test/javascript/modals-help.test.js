const {
    showFilterHelp,
    loadFilterDescriptions,
    showInfo,
    showTechFilterHelp,
    showScreenerTypeHelp,
    createModalOverlay,
    closeModalOverlay,
    autoAdjustSelectWidth,
    ensureMarkdownAssetsLoaded,
    ensureMermaidLoaded,
    initMarkedMath,
    renderMarkdown
} = require('./helpers/test-barrel');

describe('Modals, Tooltips & On-Demand Asset Loaders', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        delete global.marked;
        delete global.markedKatex;
        delete global.mermaid;
    });

    test('showFilterHelp balloon placement and toggle cleanup', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ minDelta: 'MIN DELTA' })
        });
        await loadFilterDescriptions();

        document.body.innerHTML = '<button id="help-btn">Help</button>';
        const btn = document.getElementById('help-btn');
        btn.getBoundingClientRect = () => ({ left: 100, top: 200, width: 20, height: 20, bottom: 220 });

        showFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'minDelta', 'Min Delta');
        expect(document.querySelector('.tooltip-balloon').innerHTML).toContain('MIN DELTA');

        showFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'minDelta', 'Min Delta');
        expect(document.querySelector('.tooltip-balloon')).toBeNull();
    });

    test('showInfo fetches single canonical /descriptions/ path and handles close + error', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            text: () => Promise.resolve('# Strategy Title\nDescription text')
        });

        await showInfo(null, 'strategies/test.md', 'Test Strategy');
        expect(global.fetch).toHaveBeenCalledTimes(1);
        expect(global.fetch).toHaveBeenCalledWith('/descriptions/strategies/test.md');
        expect(document.querySelector('.markdown-body').innerHTML).toContain('Strategy Title');
        document.querySelector('.modal-close').click();
        expect(document.querySelector('.info-modal-overlay')).toBeNull();

        global.fetch = jest.fn().mockResolvedValueOnce({ ok: false });
        await showInfo(null, 'strategies/missing.md', 'Missing Strategy');
        expect(global.fetch).toHaveBeenCalledTimes(1);
        expect(document.querySelector('.info-modal-overlay .empty-state')).not.toBeNull();
        document.querySelector('.info-modal-overlay')?.remove();
    });

    test('createModalOverlay and closeModalOverlay support Escape, backdrop click, and ID close', () => {
        createModalOverlay({ id: 'test-dlg', contentHtml: '<p>Modal</p>' });
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
        expect(document.getElementById('test-dlg')).toBeNull();

        const overlay2 = createModalOverlay({ id: 'test-dlg-2', contentHtml: '<button>X</button>' });
        overlay2.dispatchEvent(new MouseEvent('click', { bubbles: true }));
        expect(document.getElementById('test-dlg-2')).toBeNull();

        createModalOverlay({ id: 'test-dlg-3', contentHtml: '<p>Three</p>' });
        closeModalOverlay('test-dlg-3');
        expect(document.getElementById('test-dlg-3')).toBeNull();
    });

    test('renderMarkdown and initMarkedMath configure KaTeX and fallback safely', () => {
        expect(renderMarkdown('')).toBe('');
        expect(renderMarkdown(null)).toBe('');
        expect(renderMarkdown('# Title & Test')).toContain('# Title &amp; Test');

        const mockUse = jest.fn();
        global.marked = { parse: jest.fn(text => `<p>${text}</p>`), use: mockUse };
        const mockExt = jest.fn(() => ({ id: 'mock-katex' }));
        global.markedKatex = mockExt;

        initMarkedMath();
        initMarkedMath();
        expect(mockUse).toHaveBeenCalledTimes(1);
        expect(renderMarkdown('$$x^2$$')).toBe('<p>$$x^2$$</p>');
    });

    test('showTechFilterHelp, showScreenerTypeHelp, and delegated help button clicks', () => {
        jest.useFakeTimers();
        document.body.innerHTML = `
            <select data-tech-filter="RSI" data-tech-field="condition"><option value="OVERSOLD" selected>Oversold</option></select>
            <select data-tech-filter="BOLLINGER_BAND" data-tech-field="condition"><option value="LOWER_BAND" selected>Lower Band</option></select>
            <select id="screener-type"><option value="">None</option><option value="PRICE_DROP" selected>Price Drop</option></select>
            <div class="form-group"><select id="fg-sel"><option>Opt</option></select></div>`;
        const btn = document.createElement('button');
        btn.getBoundingClientRect = () => ({ left: 1000, top: 20, width: 20, height: 20, bottom: 40 });
        document.body.appendChild(btn);

        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'RSI');
        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'BOLLINGER_BAND');
        showTechFilterHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() }, 'customField');
        showScreenerTypeHelp({ currentTarget: btn, stopPropagation: jest.fn(), preventDefault: jest.fn() });

        btn.setAttribute('data-filter-help', 'minDelta');
        btn.click();
        btn.setAttribute('data-tech-filter-help', 'RSI');
        btn.click();
        jest.advanceTimersByTime(250);

        autoAdjustSelectWidth(document.getElementById('fg-sel'));
        expect(document.getElementById('fg-sel').style.width).toBe('');
        jest.useRealTimers();
    });

    test('ensureMarkdownAssetsLoaded and ensureMermaidLoaded short-circuit in Jest and inject SRI tags when forced', async () => {
        await expect(ensureMarkdownAssetsLoaded()).resolves.toBeUndefined();
        await expect(ensureMermaidLoaded()).resolves.toBeUndefined();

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
        await ensureMermaidLoaded(true);
        expect(appendSpy).toHaveBeenCalledTimes(5);
        appendSpy.mockRestore();
    });
});
