const {
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult,
    appState,
    CardStore,
    API
} = require('./helpers/test-barrel');

Element.prototype.scrollIntoView = jest.fn();

describe('Screener Form Hydrator & Templates', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        appState.appConfig = null;
        appState.filterDescriptions = {};
    });

    test('onScreenerTypeChange toggles drop/lookback fields and updates info button title', () => {
        document.body.innerHTML = `
            <button id="screener-type-info-btn"></button>
            <select id="screener-type"><option value="PRICE_DROP" selected>Price Drop</option></select>
            <div id="sc-priceDropRules-group" style="display:none"></div>
            <div id="sc-lookbackDays-group" style="display:none"></div>
            <div id="screener-templates"></div>`;
        appState.filterDescriptions = { PRICE_DROP: 'Drop filter desc' };
        onScreenerTypeChange();
        expect(document.getElementById('screener-type-info-btn').title).toBe('Drop filter desc');
        expect(document.getElementById('sc-priceDropRules-group').style.display).toBe('');
        expect(document.getElementById('sc-lookbackDays-group').style.display).toBe('');
    });

    test('onScreenerTypeChange seeds default conditions across screener types', () => {
        document.body.innerHTML = `
            <select id="screener-type">
                <option value="BELOW_200_DAY_SMA">Below 200 SMA</option>
                <option value="HIGH_52W_DROP">52W High Drop</option>
                <option value="RSI_BB_BULLISH_CROSSOVER">RSI BB</option>
                <option value="">None</option>
            </select>
            <button id="screener-type-info-btn"></button>
            <div id="sc-priceDropRules-group"></div>
            <div id="sc-lookbackDays-group"></div>
            <div id="ma-conditions"></div>
            <div id="priceDrop-conditions"></div>
            <select id="execute-rsiCondition"><option value="BULLISH_CROSSOVER">Bullish</option><option value=""></option></select>
            <select id="execute-bollingerCondition"><option value="LOWER_BAND">Lower</option><option value=""></option></select>
            <div id="screener-templates"></div>`;
        API.get = jest.fn().mockResolvedValue({ technicalScreeners: [] });

        const sel = document.getElementById('screener-type');
        sel.value = 'BELOW_200_DAY_SMA';
        onScreenerTypeChange();
        expect(document.getElementById('ma-conditions').children.length).toBeGreaterThan(0);

        sel.value = 'HIGH_52W_DROP';
        onScreenerTypeChange();
        expect(document.getElementById('priceDrop-conditions').children.length).toBeGreaterThan(0);

        sel.value = 'RSI_BB_BULLISH_CROSSOVER';
        onScreenerTypeChange();
        expect(document.getElementById('execute-rsiCondition').value).toBe('BULLISH_CROSSOVER');

        sel.value = '';
        onScreenerTypeChange();
    });

    test('renderScreenerTemplates and loadScreenerTemplateParams populate form via object and delegation', async () => {
        document.body.innerHTML = `
            <div id="screener-templates"></div>
            <input id="screener-alias-input">
            <input id="screener-securities-input">
            <input id="screener-securities-file-input">`;
        appState.appConfig = {
            technicalScreeners: [{
                screenerType: 'RSI_BB_BULLISH_CROSSOVER',
                alias: 'RSI Bull',
                enabled: true,
                securitiesFile: 'tech.txt',
                technicalFilters: {
                    RSI: { condition: 'OVERSOLD' },
                    DOLLAR_VOLUME: { conditions: ['DOLLAR_VOLUME >= 50000000'] }
                }
            }]
        };

        await renderScreenerTemplates('RSI_BB_BULLISH_CROSSOVER');
        expect(document.getElementById('screener-templates').innerHTML).toContain('RSI Bull');

        document.querySelector('[data-template-idx="0"]').click();
        expect(document.getElementById('screener-alias-input').value).toContain('RSI Bull (Custom)');

        loadScreenerTemplateParams(appState.appConfig.technicalScreeners[0]);
        expect(document.getElementById('screener-securities-file-input').value).toBe('tech.txt');

        loadScreenerTemplateParams(null);
        expect(document.querySelector('.toast-error')).not.toBeNull();
    });

    test('onScreenerTypeChange seeds ATR and VOLATILITY rows and hydrates VOLATILITY period input', () => {
        document.body.innerHTML = `
            <select id="screener-type">
                <option value="ATR">ATR</option>
                <option value="VOLATILITY">VOLATILITY</option>
            </select>
            <button id="screener-type-info-btn"></button>
            <div id="atr-conditions"></div>
            <div id="hv-conditions"></div>
            <input data-tech-filter="HISTORICAL_VOLATILITY" data-tech-field="period" value="">
            <input data-tech-filter="AVERAGE_TRUE_RANGE" data-tech-field="period" value="">
            <div id="screener-templates"></div>`;
        API.get = jest.fn().mockResolvedValue({ technicalScreeners: [] });

        const sel = document.getElementById('screener-type');
        sel.value = 'ATR';
        onScreenerTypeChange();
        expect(document.getElementById('atr-conditions').children.length).toBe(1);

        sel.value = 'VOLATILITY';
        onScreenerTypeChange();
        expect(document.getElementById('hv-conditions').children.length).toBe(1);

        loadScreenerFiltersFromResult({
            screenerType: 'VOLATILITY',
            alias: 'High IV over HV',
            securities: 'AAPL',
            technicalFilters: {
                VOLATILITY: { config: { period: 20 }, conditions: ['IV_PERCENTILE >= HV_RANK * 1.5'] }
            }
        }, true);
        expect(document.querySelector('[data-tech-filter="HISTORICAL_VOLATILITY"][data-tech-field="period"]').value).toBe('20');
        expect(document.getElementById('hv-conditions').children.length).toBe(1);
    });

    test('loadScreenerFiltersFromResult populates inputs from object and button dataset', () => {
        document.body.innerHTML = `
            <select id="screener-type"><option value="PRICE_DROP">Price Drop</option></select>
            <input id="screener-alias-input">
            <input id="screener-securities-file-input">
            <input id="screener-securities-input">
            <div class="main-content"><div class="card"></div></div>`;

        loadScreenerFiltersFromResult({
            screenerType: 'PRICE_DROP',
            alias: 'Drop Test',
            securitiesFile: 'sp500.txt',
            securities: 'AAPL, MSFT'
        }, false);
        expect(document.getElementById('screener-alias-input').value).toBe('Drop Test');

        CardStore.setFilterConfig('scr-201', {
            screenerType: 'PRICE_DROP',
            alias: 'Drop Re-run',
            securitiesFile: 'sp500.txt',
            securities: 'GOOGL'
        });
        CardStore.setCardName('scr-201', 'Drop Re-run');
        const btn = document.createElement('button');
        btn.dataset.cardId = 'scr-201';
        btn.dataset.resultId = '201';
        loadScreenerFiltersFromResult(btn, true);
        expect(document.getElementById('screener-alias-input').value).toBe('Drop Re-run');
        expect(document.getElementById('screener-securities-input').value).toBe('GOOGL');

        loadScreenerFiltersFromResult(null);
        expect(document.querySelector('.toast-error')).not.toBeNull();
    });
});
