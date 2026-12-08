const executionStream = require('../../main/resources/static/js/core/execution-stream');
const {
    formatTechFilterValue,
    renderFilterGrid,
    renderTechFiltersGrid,
    renderFundamentalFiltersGrid,
    onFilterColumnChange,
    applyDashboardFilter,
    clearDashboardFilter,
    appState,
    CardStore,
    renderTermGroups,
    computeTermDteRange,
    loadOptionsStrategies,
    loadOptionsResults,
    executeSelected,
    loadCustomCardsList,
    reexecuteSingleCustomCard,
    renderTemplateAccordionList,
    executeAllCustomCards,
    API
} = require('../../main/resources/static/app');

describe('Filter Panel, Custom Cards & Dashboard Extra Coverage', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.appConfig = null;
    });

    test('formatTechFilterValue, renderFilterGrid, onFilterColumnChange, and applyDashboardFilter edge cases', () => {
        expect(formatTechFilterValue({ conditions: { min: 10, max: 30 } })).toBe('10 - 30');
        expect(formatTechFilterValue({ conditions: 'OVERSOLD', lookbackDays: 5 })).toContain('Lookback: 5d');
        expect(formatTechFilterValue({ condition: { type: 'CUSTOM_RANGE', min: 25, max: 55 } })).toBe('Custom Range (25 - 55)');
        expect(formatTechFilterValue({ condition: { condition: 'OVERSOLD', extra: { period: 14 } } })).toContain('Period: 14');
        expect(formatTechFilterValue({ condition: { custom: 'val' } })).toBe('custom: val');
        expect(formatTechFilterValue({ condition: 'CUSTOM_RANGE', min: 30, max: 70 })).toBe('Custom Range (30 - 70)');
        expect(formatTechFilterValue({ type: 'CUSTOM_RANGE', min: 20 })).toContain('Custom Range (20 - )');
        expect(formatTechFilterValue({ type: 'OVERSOLD', min: 10, max: 30 })).toContain('min: 10, max: 30');
        expect(formatTechFilterValue({ rules: ['A', 'B'] })).toBe('rules: A, B');
        expect(formatTechFilterValue({ config: { period: 14, stdDev: 2 } })).toContain('Period: 14');
        expect(formatTechFilterValue({ config: 'customCfg', period: 20 })).toContain('Config: customCfg');
        expect(formatTechFilterValue({ period: 50 })).toBe('Period: 50');
        expect(formatTechFilterValue({ foo: 'bar' })).toBe('foo: bar');

        const gridHtml = renderFilterGrid({
            technicalFilters: 'Preset-RSI',
            fundamentalFilters: { marketCap: '10B+' },
            screenerType: 'PRICE_DROP'
        });
        expect(gridHtml).toContain('Preset-RSI');

        document.body.innerHTML = `
            <select id="options-filter-column">
                <option value="">Select</option>
                <option value="ticker">Ticker</option>
                <option value="expiry">Expiry</option>
            </select>
            <input id="options-filter-text" value="">
            <div id="options-filter-date-group">
                <select id="options-filter-date-mode"><option value="before">Before</option></select>
                <input id="options-filter-date" value="">
            </div>
            <button id="options-filter-search-btn"></button>
            <button id="options-filter-clear-btn"></button>
            <div id="options-filter-summary"></div>
            <div id="results-container">
                <div class="term-group-body hidden" id="tg-short">
                    <span class="card-arrow" id="arrow-tg-short"></span>
                    <div class="card">
                        <div class="card-header" data-target="card-1"></div>
                        <div id="content-card-1"></div>
                        <span id="arrow-card-1"></span>
                        <table><tbody><tr class="trade-row" data-symbol="AAPL" data-expiry="2026-06-19"><td><strong>AAPL</strong></td></tr></tbody></table>
                    </div>
                </div>
            </div>
        `;
        CardStore.setTrades('card-1', [{ symbol: 'AAPL', expiryDate: '2026-06-19' }]);

        const col = document.getElementById('options-filter-column');
        col.value = '';
        onFilterColumnChange('options');
        applyDashboardFilter('options');
        expect(document.getElementById('options-filter-summary').textContent).toContain('Please select a column');

        col.value = 'expiry';
        onFilterColumnChange('options');
        expect(document.getElementById('options-filter-date-group').style.display).toBe('');

        col.value = 'ticker';
        onFilterColumnChange('options');
        applyDashboardFilter('options');
        expect(document.getElementById('options-filter-summary').textContent).toContain('Please enter a value');

        document.getElementById('options-filter-text').value = 'AAPL';
        applyDashboardFilter('options');
        expect(document.getElementById('tg-short').classList.contains('hidden')).toBe(false);

        document.getElementById('options-filter-text').value = 'ZZZ';
        applyDashboardFilter('options');
        expect(document.getElementById('options-filter-summary').textContent).toContain('No matches found');

        clearDashboardFilter('options');
        expect(document.getElementById('tg-short').classList.contains('hidden')).toBe(true);
    });

    test('computeTermDteRange, renderTermGroups, loadOptionsStrategies, loadOptionsResults, and executeSelected error branches', async () => {
        expect(computeTermDteRange([{ filterConfig: { conditions: ['DTE <= 45'] } }])).toBe('0 - 45');
        expect(computeTermDteRange([{ filterConfig: { conditions: ['DTE >= 30'] } }])).toBe('30+');
        expect(computeTermDteRange([])).toBe('');

        document.body.innerHTML = `
            <div id="strategy-checkboxes"></div>
            <span id="strategy-count-badge"></span>
            <div id="results-container"></div>
            <button id="execute-btn"></button>
            <div id="progress-container"></div>
        `;

        API.get = jest.fn().mockRejectedValueOnce(new Error('Strat fail'));
        await loadOptionsStrategies();
        expect(document.getElementById('strategy-checkboxes').textContent).toContain('Failed to load strategies');

        API.get = jest.fn().mockRejectedValueOnce(new Error('Results err'));
        await loadOptionsResults();
        expect(document.getElementById('results-container').textContent).toContain('Failed to load results');

        document.getElementById('strategy-checkboxes').innerHTML = '<input type="checkbox" value="0" checked>';
        API.post = jest.fn().mockRejectedValueOnce(new Error('Exec post err'));
        await executeSelected();
        expect(document.body.textContent).toContain('Exec post err');
    });

    test('custom-cards shared helpers cover open-state preservation, error states, and executeAll validation', async () => {
        document.body.innerHTML = `
            <div id="cc-container">
                <div id="content-c1" class="card-content open"></div>
                <div id="filters-c1" class="filter-details-body open"></div>
            </div>
            <button id="cc-exec-all"></button>
            <span id="cc-badge"></span>
            <div id="tpl-acc"></div>
        `;
        API.get = jest.fn().mockRejectedValueOnce(new Error('Load failed'));
        let onErrCalled = false;
        await loadCustomCardsList({
            containerId: 'cc-container',
            endpoint: '/api/custom',
            executeAllBtnId: 'cc-exec-all',
            countBadgeId: 'cc-badge',
            errorPrefix: 'Err',
            buildCardFn: () => document.createElement('div'),
            getIdFn: () => 'c1',
            hasItemsFn: () => true,
            onErrorFn: () => { onErrCalled = true; }
        });
        expect(onErrCalled).toBe(true);

        const btn = document.createElement('button');
        btn.innerHTML = 'Run';
        await reexecuteSingleCustomCard({
            btn,
            resultId: '1',
            isProgressActiveFn: () => true
        });
        await reexecuteSingleCustomCard({
            btn,
            resultId: '1',
            isProgressActiveFn: () => false,
            loadFiltersFn: () => { throw new Error('bad'); }
        });
        expect(btn.disabled).toBe(false);

        API.get = jest.fn().mockRejectedValueOnce(new Error('cfg err'));
        await renderTemplateAccordionList({
            containerId: 'tpl-acc',
            configKey: 'optionsStrategies',
            filterFn: () => true,
            buildHeaderContentFn: () => '',
            buildBodyContentFn: () => ''
        });

        await executeAllCustomCards({
            containerId: 'cc-container',
            executeAllBtnId: 'cc-exec-all',
            cardBtnSelector: '.run-btn',
            isProgressActiveFn: () => true
        });
        document.getElementById('cc-container').innerHTML = '<div class="card"><button class="run-btn"></button></div>';
        await executeAllCustomCards({
            containerId: 'cc-container',
            executeAllBtnId: 'cc-exec-all',
            cardBtnSelector: '.run-btn',
            buildRequestFn: () => null,
            isProgressActiveFn: () => false
        });

        // Poll via executionStream.pollUntilComplete inside executeAllCustomCards + card header toggle on renderConfig + renderTermGroups header click
        const pollUntilSpy = jest.spyOn(executionStream, 'pollUntilComplete').mockResolvedValueOnce(true);
        document.body.innerHTML = `
            <div id="cc-container"><div class="card"><button class="run-btn"></button></div></div>
            <button id="cc-exec-all"></button>
            <div id="config-out"></div>
            <div id="terms-out"></div>
        `;
        API.post = jest.fn().mockResolvedValueOnce({ message: 'OK' });
        let reloaded = false;
        await executeAllCustomCards({
            containerId: 'cc-container',
            executeAllBtnId: 'cc-exec-all',
            cardBtnSelector: '.run-btn',
            batchApiEndpoint: '/api/batch',
            buildRequestFn: () => ({ id: 1 }),
            reloadResultsFn: () => { reloaded = true; },
            isProgressActiveFn: () => false
        });
        expect(reloaded).toBe(true);
        expect(pollUntilSpy).toHaveBeenCalledTimes(1);

        const { renderConfig } = require('../../main/resources/static/app');
        const cfgOut = document.getElementById('config-out');
        renderConfig({ optionsStrategies: [{ alias: 'S1', strategyType: 'PUT_CREDIT_SPREAD', enabled: false }] }, cfgOut, {});
        const hdr = cfgOut.querySelector('.config-card-header');
        hdr.click();
        expect(hdr.nextElementSibling.classList.contains('open')).toBe(true);

        const termsOut = document.getElementById('terms-out');
        renderTermGroups(termsOut, [{ strategyId: 's1', strategyName: 'S1', filterConfig: { termType: 'Short Term' }, trades: [] }]);
        const tgHdr = termsOut.querySelector('.term-group-header');
        tgHdr.click();
        expect(tgHdr.nextElementSibling.classList.contains('hidden')).toBe(false);

        // checkExecutionStatus running + executeSelected success + renderTechnicalFiltersPanel
        const { checkExecutionStatus, renderTechnicalFiltersPanel } = require('../../main/resources/static/app');
        document.body.innerHTML = `
            <div data-tech-filters data-tech-title="Tech Filters" data-tech-subtitle="Sub" data-tech-content-id="tf-body"></div>
            <div id="strategy-checkboxes"><input type="checkbox" value="0" checked data-type="strategy"></div>
            <button id="execute-btn"></button>
            <div id="progress-container"></div>
            <div id="results-container"></div>
        `;
        renderTechnicalFiltersPanel(document);
        const rsiSel = document.getElementById('execute-rsiCondition');
        rsiSel.value = 'CUSTOM_RANGE';
        rsiSel.dispatchEvent(new Event('change', { bubbles: true }));
        expect(document.getElementById('rsi-custom-range-inputs').style.display).toBe('flex');

        const startPollingSpy = jest.spyOn(executionStream, 'startPolling').mockImplementation(cb => cb());
        API.get = jest.fn().mockResolvedValueOnce({ running: true, startTimeMs: Date.now() }).mockResolvedValue([]);
        await checkExecutionStatus();
        API.post = jest.fn().mockResolvedValueOnce({ message: 'Started' });
        await executeSelected();
        expect(startPollingSpy).toHaveBeenCalledTimes(2);
    });

    test('renderFilterGrid and renderTechFiltersGrid format grids', () => {
        const filterHtml = renderFilterGrid({ minDTE: 30, maxDTE: 45 });
        expect(filterHtml).toContain('Min D T E');
        expect(filterHtml).toContain('30');

        const techHtml = renderTechFiltersGrid({ RSI: { condition: 'OVERSOLD' } });
        expect(techHtml).toContain('RSI');
        expect(techHtml).toContain('Oversold (<30)');
    });

    test('renderFundamentalFiltersGrid formats fundamental grid', () => {
        const fundHtml = renderFundamentalFiltersGrid({ MARKET_CAP: 'market_cap_b > 100' });
        expect(fundHtml).toContain('MARKET_CAP');
        expect(fundHtml).toContain('market_cap_b > 100');
    });

    test('formatTechFilterValue formats various indicator filter shapes without [object Object]', () => {
        // null/empty/primitives
        expect(formatTechFilterValue(null)).toBeNull();
        expect(formatTechFilterValue(undefined)).toBeNull();
        expect(formatTechFilterValue('')).toBeNull();
        expect(formatTechFilterValue(true)).toBe('Yes');
        expect(formatTechFilterValue(false)).toBe('No');
        expect(formatTechFilterValue('OVERSOLD')).toBe('OVERSOLD');
        expect(formatTechFilterValue(42)).toBe('42');

        // array of strings
        expect(formatTechFilterValue(['SMA50 >= SMA200', 'EMA9 >= EMA21'])).toBe('SMA50 >= SMA200, EMA9 >= EMA21');

        // indicator with config and conditions
        const hv = formatTechFilterValue({
            config: { period: 20 },
            conditions: ['HV_RANK >= 25']
        });
        expect(hv).toBe('HV_RANK >= 25 (Period: 20)');
        expect(hv).not.toContain('[object Object]');

        // indicator with condition and default config
        const rsiCross = formatTechFilterValue({
            config: 'default',
            condition: 'BULLISH_CROSSOVER'
        });
        expect(rsiCross).toBe('Bullish Crossover (RSI ↑30)');
        expect(rsiCross).not.toContain('[object Object]');

        // indicator with CUSTOM_RANGE condition object
        const rsiRange = formatTechFilterValue({
            condition: {
                type: 'CUSTOM_RANGE',
                min: 30,
                max: 70
            }
        });
        expect(rsiRange).toBe('Custom Range (30 - 70)');
        expect(rsiRange).not.toContain('[object Object]');

        // indicator with conditions containing object
        const volObj = formatTechFilterValue({
            conditions: [{ type: 'MIN_VOLUME', min: 1000000 }]
        });
        expect(volObj).toBe('MIN_VOLUME (min: 1000000)');
        expect(volObj).not.toContain('[object Object]');

        // indicator with lookbackDays and conditions
        const priceDrop = formatTechFilterValue({
            lookbackDays: 5,
            conditions: ['PRICE_DROP <= -3']
        });
        expect(priceDrop).toBe('PRICE_DROP <= -3 (Lookback: 5d)');
        expect(priceDrop).not.toContain('[object Object]');

        // arbitrary object fallback
        const customObj = formatTechFilterValue({ foo: 'bar', count: 10 });
        expect(customObj).toBe('foo: bar, count: 10');
        expect(customObj).not.toContain('[object Object]');
    });

    test('renderFilterGrid properly renders technicalFilters block without [object Object]', () => {
        const filterConfig = {
            minDTE: 30,
            maxDTE: 45,
            maxLossLimit: 2000,
            minReturnOnRisk: 24,
            shortLeg: {
                maxDelta: 0.2,
                minOpenInterest: 500
            },
            technicalFilters: {
                HISTORICAL_VOLATILITY: {
                    config: { period: 20 },
                    conditions: ['HV_RANK >= 25']
                },
                RSI: {
                    config: 'default',
                    condition: 'BULLISH_CROSSOVER'
                },
                BOLLINGER_BAND: {
                    config: 'default',
                    condition: 'LOWER_BAND'
                },
                VOLUME: {
                    conditions: ['VOLUME >= 1000000']
                }
            },
            technicalFilterSummary: 'RSI: BULLISH_CROSSOVER | BB: LOWER_BAND | HV_RANK >= 25'
        };

        const html = renderFilterGrid(filterConfig);

        // Technical Filters section should exist
        expect(html).toContain('🔬 Technical Filters');
        expect(html).toContain('Historical Volatility');
        expect(html).toContain('HV_RANK >= 25 (Period: 20)');
        expect(html).toContain('RSI');
        expect(html).toContain('Bullish Crossover (RSI ↑30)');
        expect(html).toContain('Bollinger Band');
        expect(html).toContain('At/below lower band');
        expect(html).toContain('Volume Rules');
        expect(html).toContain('VOLUME >= 1000000');

        // Duplicate summary item in rootHtml should be omitted when detailed technicalFilters exists
        expect(html).not.toContain('<span class="config-item-label" style="color:var(--accent)">🔬 Tech Filters</span>');

        // CRITICAL: MUST NEVER contain [object Object]
        expect(html).not.toContain('[object Object]');
    });

    test('renderFilterGrid skips technicalFilterSummary without rendering fallback', () => {
        const filterConfig = {
            minDTE: 30,
            technicalFilterSummary: 'RSI: BULLISH_CROSSOVER | BB: LOWER_BAND'
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).not.toContain('Tech Filters');
        expect(html).not.toContain('RSI: BULLISH_CROSSOVER');
    });

    test('renderFilterGrid renders string preset for technicalFilters', () => {
        const filterConfig = {
            minDTE: 30,
            technicalFilters: 'oversold'
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).toContain('🔬 Tech Filters (Preset)');
        expect(html).toContain('oversold');
        expect(html).not.toContain('[object Object]');
    });

    test('renderFilterGrid skips earningsFilterExpressions and displays earningsFilters cleanly', () => {
        const filterConfig = {
            minDTE: 25,
            maxDTE: 70,
            earningsFilterExpressions: [
                {
                    operator: 'GREATER_THAN_OR_EQUAL',
                    rightScale: 1,
                    leftVariable: 'DAYS_TO_NEXT_EARNINGS',
                    rightVariable: 'DTE'
                }
            ],
            earningsFilters: {
                conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE']
            }
        };
        const html = renderFilterGrid(filterConfig);
        expect(html).not.toContain('Earnings Filter Expressions');
        expect(html).not.toContain('operator:');
        expect(html).toContain('📅 Earnings Filters');
        expect(html).toContain('DAYS_TO_NEXT_EARNINGS >= DTE');
    });
});
