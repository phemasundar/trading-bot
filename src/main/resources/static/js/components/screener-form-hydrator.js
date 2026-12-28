/**
 * @fileoverview Custom Technical Screener Form Hydrator & Template Loader (`execute-screener.html`).
 * Manages screener type presets, template accordion rendering, and form hydration from saved results.
 */

import { showToast, autoAdjustSelectWidth } from '../core/dom-actions.js';
import { appState, CardStore } from '../core/state.js';
import { renderFilterHelpBtn, renderDocInfoBtn } from './modals-help.js';
import { MA_VARIABLES, ATR_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES } from './filter-schemas.js';
import { renderTechFiltersGrid } from './filter-panel.js';
import { renderTemplateAccordionList } from './card-dialogs-templates.js';
import { addConditionRow } from './condition-builder.js';
import { fillTechFiltersForm } from './tech-filters-form.js';

/** Default RSI/Bollinger/Drop form presets keyed by screener type enum. */
const SCREENER_TYPE_META = {
    RSI_BB_BULLISH_CROSSOVER: { rsi: 'BULLISH_CROSSOVER', bollinger: 'LOWER_BAND', hasDrop: false },
    RSI_BB_BEARISH_CROSSOVER: { rsi: 'BEARISH_CROSSOVER', bollinger: 'UPPER_BAND', hasDrop: false },
    RSI_OVERSOLD:             { rsi: 'OVERSOLD',          bollinger: '',            hasDrop: false },
    BB_LOWER:                 { rsi: '',                  bollinger: 'LOWER_BAND',  hasDrop: false },
    BELOW_200_DAY_SMA:        { rsi: '',                  bollinger: '',            hasDrop: false },
    PRICE_DROP:               { rsi: '',                  bollinger: '',            hasDrop: true,  hasLookback: true  },
    HIGH_52W_DROP:            { rsi: '',                  bollinger: '',            hasDrop: true,  hasLookback: false },
    ATR:                      { rsi: '',                  bollinger: '',            hasDrop: false },
    VOLATILITY:               { rsi: '',                  bollinger: '',            hasDrop: false },
};

const _screenerTemplates = [];

/**
 * Updates form visibility and seeds default RSI/Bollinger/MA/Drop conditions when screener type changes.
 */
function onScreenerTypeChange() {
    const type = document.getElementById('screener-type').value;
    const meta = SCREENER_TYPE_META[type];

    const infoBtn = document.getElementById('screener-type-info-btn');
    if (infoBtn) {
        const sel = document.getElementById('screener-type');
        const label = type && sel.selectedOptions[0] ? sel.selectedOptions[0].text : 'Screener Type';
        infoBtn.title = (appState.filterDescriptions && appState.filterDescriptions[type])
            ? appState.filterDescriptions[type]
            : `${label} details`;
        autoAdjustSelectWidth(sel);
    }

    const dropGroup = document.getElementById('sc-priceDropRules-group');
    const lookbackGroup = document.getElementById('sc-lookbackDays-group');
    if (dropGroup) dropGroup.style.display = (meta && meta.hasDrop) ? '' : 'none';
    if (lookbackGroup) lookbackGroup.style.display = (meta && meta.hasLookback) ? '' : 'none';

    const maContainer = document.getElementById('ma-conditions');
    const atrContainer = document.getElementById('atr-conditions');
    const hvContainer = document.getElementById('hv-conditions');
    const dropContainer = document.getElementById('priceDrop-conditions');
    if (maContainer) maContainer.replaceChildren();
    if (atrContainer) atrContainer.replaceChildren();
    if (hvContainer) hvContainer.replaceChildren();
    if (dropContainer) dropContainer.replaceChildren();

    if (!meta) {
        renderScreenerTemplates('');
        return;
    }

    const rsiSel = document.getElementById('execute-rsiCondition');
    const bbSel = document.getElementById('execute-bollingerCondition') || document.querySelector('[data-tech-filter="BOLLINGER_BAND"][data-tech-field="condition"]');
    if (rsiSel && meta.rsi !== undefined) {
        rsiSel.value = meta.rsi;
        if (typeof rsiSel.onchange === 'function') rsiSel.onchange();
    }
    if (bbSel && meta.bollinger !== undefined) bbSel.value = meta.bollinger;

    if (type === 'BELOW_200_DAY_SMA') {
        if (maContainer) addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE < SMA200');
    } else if (type === 'PRICE_DROP') {
        if (dropContainer) addConditionRow('priceDrop-conditions', PRICE_DROP_VARIABLES, 'DROP_PCT >= 3.0');
        const lookbackInput = document.getElementById('sc-lookbackDays');
        if (lookbackInput) lookbackInput.value = '0';
    } else if (type === 'HIGH_52W_DROP') {
        if (dropContainer) addConditionRow('priceDrop-conditions', PRICE_DROP_VARIABLES, 'DROP_PCT >= 20.0');
    } else if (type === 'ATR') {
        if (atrContainer) addConditionRow('atr-conditions', ATR_VARIABLES, 'NATR >= 1.5');
    } else if (type === 'VOLATILITY') {
        if (hvContainer) addConditionRow('hv-conditions', HV_VARIABLES, 'IV_PERCENTILE >= HV_RANK * 1.5');
    }

    renderScreenerTemplates(type);
}

/**
 * Renders configured predefined technical screener templates matching `screenerType`.
 *
 * @param {string} screenerType - Screener enum name
 * @returns {Promise<void>}
 */
async function renderScreenerTemplates(screenerType) {
    _screenerTemplates.length = 0;
    const result = await renderTemplateAccordionList({
        containerId: 'screener-templates',
        configKey: 'technicalScreeners',
        filterFn: s => s.screenerType === screenerType,
        buildHeaderContentFn: (screener, enabledPill) => {
            const idx = _screenerTemplates.push(screener) - 1;
            const loadBtn = `<button type="button" class="btn btn-primary" style="padding: 2px 8px; font-size: 0.75rem; margin-left: auto;" data-template-idx="${idx}">Load Filters</button>`;
            const infoBtn = renderDocInfoBtn(screener.descriptionFile, screener.alias || screener.screenerType);
            return `
                <span class="card-arrow">▶</span>
                <strong>${screener.alias || screener.screenerType}</strong>
                ${infoBtn}
                <span class="card-badge">${screener.screenerType} ${renderFilterHelpBtn('screenerType', 'Screener Type', 'font-size: 0.7rem; padding: 0; color: inherit')}</span>
                <span class="card-badge">${screener.securitiesFile || 'Custom'}</span>
                ${enabledPill}
                ${loadBtn}`;
        },
        buildBodyContentFn: (screener) => `
            ${renderTechFiltersGrid(screener.technicalFilters)}
            ${screener.securities ? `<div class="mt-sm"><span class="config-item-label">Securities (Inline)</span> <span class="config-item-value">${screener.securities}</span></div>` : ''}`
    });
    const container = document.getElementById('screener-templates');
    if (container && !container.dataset.templateDelegated) {
        container.dataset.templateDelegated = '1';
        container.addEventListener('click', (e) => {
            const btn = e.target && e.target.closest ? e.target.closest('[data-template-idx]') : null;
            if (!btn) return;
            e.stopPropagation();
            const tpl = _screenerTemplates[Number(btn.dataset.templateIdx)];
            if (tpl) loadScreenerTemplateParams(tpl);
        });
    }
    return result;
}

/**
 * Loads a predefined screener template's parameters into the Custom Screener form.
 *
 * @param {Object} screener - Screener template config object
 */
function loadScreenerTemplateParams(screener) {
    try {
        if (!screener || typeof screener !== 'object') {
            throw new Error('Invalid screener template');
        }

        const aliasEl = document.getElementById('screener-alias-input');
        if (aliasEl) aliasEl.value = (screener.alias || '') + ' (Custom)';

        const secInput = document.getElementById('screener-securities-input');
        if (secInput) secInput.value = screener.securities || '';

        const secFileInput = document.getElementById('screener-securities-file-input');
        if (secFileInput) secFileInput.value = screener.securitiesFile || '';

        fillTechFiltersForm(screener.technicalFilters || {});
        showToast('Template filters loaded!');
    } catch (e) {
        console.error('Error loading screener template:', e);
        showToast('Error loading template', 'error');
    }
}

/**
 * Populates Custom Screener form fields from a saved result card button (via `CardStore`) or `filterConfig` object.
 *
 * @param {HTMLElement|Object} btnOrParams - Card button carrying `dataset.cardId`/`dataset.resultId` or parsed params object
 * @param {boolean} [isReexecute=false] - True when preparing in-place re-execution
 */
function loadScreenerFiltersFromResult(btnOrParams, isReexecute = false) {
    let params = null;
    let screenerName = '';
    const reexecute = isReexecute === true;

    if (btnOrParams && (btnOrParams.dataset || btnOrParams.nodeType)) {
        const cardId = btnOrParams.dataset.cardId || String(btnOrParams.dataset.resultId || '');
        params = CardStore.getFilterConfig(cardId);
        screenerName = CardStore.getCardName(cardId);
    } else if (btnOrParams && typeof btnOrParams === 'object') {
        params = btnOrParams;
    }

    try {
        if (!params) throw new Error('No screener parameters found');

        const typeEl = document.getElementById('screener-type');
        if (typeEl && params.screenerType) {
            typeEl.value = params.screenerType;
            onScreenerTypeChange();
        }

        const aliasEl = document.getElementById('screener-alias-input');
        if (aliasEl) {
            const rawName = params.alias !== undefined ? params.alias : (screenerName || '');
            aliasEl.value = rawName || '';
        }

        const secFileEl = document.getElementById('screener-securities-file-input');
        if (secFileEl && params.securitiesFile !== undefined) secFileEl.value = params.securitiesFile || '';

        const secEl = document.getElementById('screener-securities-input');
        if (secEl && params.securities !== undefined) secEl.value = params.securities || '';

        fillTechFiltersForm(params.technicalFilters);

        if (!reexecute) {
            const firstCard = document.querySelector('.main-content .card');
            if (firstCard) firstCard.scrollIntoView({ behavior: 'smooth', block: 'start' });
            showToast('Filters loaded from previous execution. Verify inputs before running.');
        }
    } catch (e) {
        console.error('loadScreenerFiltersFromResult error:', e);
        showToast('Failed to load filters', 'error');
    }
}

export {
    SCREENER_TYPE_META,
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult
};
