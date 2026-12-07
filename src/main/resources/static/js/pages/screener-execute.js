/**
 * @fileoverview Custom Technical Screener Execution Page (`execute-screener.html`).
 * Manages screener type presets, template loading, custom condition serialization, and batch runs.
 */

import { registerModuleExports, decodeAttr, escapeHtml } from '../core/formatters.js';
import { registerActions, showToast, autoAdjustSelectWidth } from '../core/dom-actions.js';
import { initAuth, API } from '../core/auth-api.js';
import { startTimer, stopTimer, showErrorPanel, startPolling, pollUntilComplete } from '../core/execution-stream.js';
import { appState } from '../core/state.js';
import { renderFilterHelpBtn, renderDocInfoBtn, loadFilterDescriptions } from '../components/modals-help.js';
import { MA_VARIABLES, PRICE_DROP_VARIABLES } from '../components/filter-schemas.js';
import { renderTechFiltersGrid } from '../components/filter-panel.js';
import { loadCustomCardsList, reexecuteSingleCustomCard, renderTemplateAccordionList, executeAllCustomCards } from '../components/custom-cards.js';
import { addConditionRow, fillTechFiltersForm, getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel } from '../components/condition-builder.js';
import { buildScreenerCard } from '../components/screener-table.js';
import '../components/trade-details-modal.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

/** Default RSI/Bollinger/Drop form presets keyed by screener type enum. */
const SCREENER_TYPE_META = {
    RSI_BB_BULLISH_CROSSOVER: { rsi: 'BULLISH_CROSSOVER', bollinger: 'LOWER_BAND', hasDrop: false },
    RSI_BB_BEARISH_CROSSOVER: { rsi: 'BEARISH_CROSSOVER', bollinger: 'UPPER_BAND', hasDrop: false },
    RSI_OVERSOLD:             { rsi: 'OVERSOLD',          bollinger: '',            hasDrop: false },
    BB_LOWER:                 { rsi: '',                  bollinger: 'LOWER_BAND',  hasDrop: false },
    BELOW_200_DAY_SMA:        { rsi: '',                  bollinger: '',            hasDrop: false },
    PRICE_DROP:               { rsi: '',                  bollinger: '',            hasDrop: true,  hasLookback: true  },
    HIGH_52W_DROP:            { rsi: '',                  bollinger: '',            hasDrop: true,  hasLookback: false },
    VOLATILITY:               { rsi: '',                  bollinger: '',            hasDrop: false },
};


// ── Custom Screener Execution Page (execute-screener.html) ──

/**
 * Initializes `execute-screener.html`: mounts technical filters, loads custom cards, and syncs live status.
 *
 * @returns {Promise<void>}
 */
async function initExecuteScreenerPage() {
    if (typeof renderTechnicalFiltersPanel === 'function') renderTechnicalFiltersPanel();
    const authed = await initAuth();
    if (!authed) return;
    if (typeof loadFilterDescriptions === 'function') {
        await loadFilterDescriptions();
    }
    await loadCustomScreenerResults();
    await checkCustomScreenerExecutionStatus();
    
    const select = document.getElementById('screener-type');
    if (select && select.value) {
        onScreenerTypeChange();
    }

    document.querySelectorAll('.condition-row .form-select').forEach(sel => {
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(sel);
        sel.addEventListener('change', () => {
            if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(sel);
        });
    });

    window.addEventListener('resize', () => {
        document.querySelectorAll('.condition-row .form-select').forEach(sel => {
            if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(sel);
        });
    });
}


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
        infoBtn.title = (typeof FILTER_DESCRIPTIONS !== 'undefined' && FILTER_DESCRIPTIONS[type])
            ? FILTER_DESCRIPTIONS[type]
            : `${label} details`;
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(sel);
    }

    const dropGroup = document.getElementById('sc-priceDropRules-group');
    const lookbackGroup = document.getElementById('sc-lookbackDays-group');
    if (dropGroup) dropGroup.style.display = (meta && meta.hasDrop) ? '' : 'none';
    if (lookbackGroup) lookbackGroup.style.display = (meta && meta.hasLookback) ? '' : 'none';

    // Clear condition containers when switching screener types
    const maContainer = document.getElementById('ma-conditions');
    const dropContainer = document.getElementById('priceDrop-conditions');
    if (maContainer) maContainer.replaceChildren();
    if (dropContainer) dropContainer.replaceChildren();

    if (!meta) {
        renderScreenerTemplates('');
        return;
    }

    const rsiSel = document.getElementById('execute-rsiCondition');
    const bbSel  = document.getElementById('execute-bollingerCondition') || document.querySelector('[data-tech-filter="BOLLINGER_BAND"][data-tech-field="condition"]');
    if (rsiSel && meta.rsi !== undefined) {
        rsiSel.value = meta.rsi;
        if (typeof rsiSel.onchange === 'function') rsiSel.onchange();
    }
    if (bbSel  && meta.bollinger !== undefined) bbSel.value = meta.bollinger;

    // Pre-seed default conditions based on selected screener type
    if (type === 'BELOW_200_DAY_SMA') {
        if (maContainer) addConditionRow('ma-conditions', MA_VARIABLES, 'PRICE < SMA200');
    } else if (type === 'PRICE_DROP') {
        if (dropContainer) addConditionRow('priceDrop-conditions', PRICE_DROP_VARIABLES, 'DROP_PCT >= 3.0');
        const lookbackInput = document.getElementById('sc-lookbackDays');
        if (lookbackInput) lookbackInput.value = '0';
    } else if (type === 'HIGH_52W_DROP') {
        if (dropContainer) addConditionRow('priceDrop-conditions', PRICE_DROP_VARIABLES, 'DROP_PCT >= 20.0');
    }

    renderScreenerTemplates(type);
}

const _screenerTemplates = [];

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
 * @param {Object|string} screenerOrJson - Screener template config or encoded JSON string
 */
function loadScreenerTemplateParams(screenerOrJson) {
    try {
        const screener = typeof screenerOrJson === 'string' ? JSON.parse(decodeAttr(screenerOrJson)) : screenerOrJson;

        const aliasEl = document.getElementById('screener-alias-input');
        if (aliasEl) aliasEl.value = (screener.alias || '') + ' (Custom)';

        const secInput = document.getElementById('screener-securities-input');
        if (secInput) secInput.value = screener.securities || '';

        const secFileInput = document.getElementById('screener-securities-file-input');
        if (secFileInput) secFileInput.value = screener.securitiesFile || '';

        const techFilters = screener.technicalFilters || {};
        fillTechFiltersForm(techFilters);

        showToast('Template filters loaded!');
    } catch (e) {
        console.error('Error loading screener template:', e);
        showToast('Error loading template', 'error');
    }
}

/**
 * Populates Custom Screener form fields from a saved result card's `requestParams`.
 *
 * @param {HTMLElement|Object|string} paramOrBtn - Card button or stored params object/string
 * @param {boolean|Event} [eventOrReexecute=false] - True when preparing in-place re-execution
 */
function loadScreenerFiltersFromResult(paramOrBtn, eventOrReexecute = false) {
    let params;
    let isReexecute = false;
    let screenerName = '';

    if (paramOrBtn && (paramOrBtn.dataset || paramOrBtn.nodeType)) {
        const btn = paramOrBtn;
        isReexecute = eventOrReexecute === true;
        const rawParams = decodeAttr(btn.dataset.requestParams || btn.dataset.filterConfig || '');
        screenerName = decodeAttr(btn.dataset.screenerName || btn.dataset.strategyName || '');
        try {
            params = typeof rawParams === 'string' ? JSON.parse(rawParams) : rawParams;
        } catch (e) {
            params = null;
        }
    } else if (typeof paramOrBtn === 'string') {
        if (eventOrReexecute && eventOrReexecute.stopPropagation) eventOrReexecute.stopPropagation();
        isReexecute = false;
        try {
            params = JSON.parse(decodeAttr(paramOrBtn));
        } catch (e) {
            params = null;
        }
    } else if (paramOrBtn && typeof paramOrBtn === 'object') {
        if (eventOrReexecute && eventOrReexecute.stopPropagation) eventOrReexecute.stopPropagation();
        isReexecute = eventOrReexecute === true;
        params = paramOrBtn;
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
            if (isReexecute) {
                aliasEl.value = rawName ? rawName.replace(/\s*\(Reload\)$/, '') : '';
            } else {
                aliasEl.value = rawName || '';
            }
        }

        const secFileEl = document.getElementById('screener-securities-file-input');
        if (secFileEl && params.securitiesFile !== undefined) secFileEl.value = params.securitiesFile || '';

        const secEl = document.getElementById('screener-securities-input');
        if (secEl && params.securities !== undefined) secEl.value = params.securities || '';

        fillTechFiltersForm(params.technicalFilters);

        if (!isReexecute) {
            const firstCard = document.querySelector('.main-content .card');
            if (firstCard) firstCard.scrollIntoView({ behavior: 'smooth', block: 'start' });
            showToast('Filters loaded from previous execution. Verify inputs before running.');
        }
    } catch (e) {
        console.error('loadScreenerFiltersFromResult error:', e);
        showToast('Failed to load filters', 'error');
    }
}

/**
 * Re-executes a saved custom screener card in place using its stored parameters.
 *
 * @param {HTMLElement} btn - Execute card button
 * @param {string|number} screenerId - Custom screener result ID
 * @returns {Promise<void>}
 */
async function reexecuteCustomScreener(btn, screenerId) {
    return reexecuteSingleCustomCard({
        btn,
        resultId: screenerId,
        isProgressActiveFn: () => {
            const progress = document.getElementById('screener-custom-progress');
            return progress && (progress.classList.contains('active') || progress.style.display === 'block');
        },
        loadFiltersFn: loadScreenerFiltersFromResult,
        executeFn: executeCustomScreener,
        logLabel: 'custom screener'
    });
}

/**
 * Collects screener form values into a `/api/execute/custom-screener` request payload.
 *
 * @param {string|number|null} [customResultId=null] - Existing ID for in-place PATCH updates
 * @returns {Object|null} request payload or null when invalid
 */
function getCustomScreenerPayload(customResultId = null) {
    const type = document.getElementById('screener-type')?.value;
    if (!type) return null;

    const alias            = document.getElementById('screener-alias-input')?.value.trim() || null;
    const securitiesFile   = document.getElementById('screener-securities-file-input')?.value.trim() || null;
    const securities       = document.getElementById('screener-securities-input')?.value.trim() || null;

    if (!securitiesFile && !securities) return null;

    let technicalFilters;
    try {
        const container = document.getElementById('screener-tech-filters-container');
        technicalFilters = getTechnicalFiltersFromDOM(container || document);
    } catch (e) {
        return null;
    }

    const payload = {
        screenerType: type,
        alias,
        securitiesFile,
        securities,
        technicalFilters
    };

    if (customResultId) {
        payload.customResultId = Number(customResultId);
    }

    Object.keys(payload).forEach(k => {
        if (payload[k] === null || payload[k] === false || payload[k] === '') delete payload[k];
    });

    return payload;
}

/**
 * Submits a custom technical screener run and initiates progress tracking.
 *
 * @param {string|number|null} [customResultId=null] - Existing ID for in-place PATCH updates
 * @param {boolean} [isBatch=false] - True when invoked sequentially inside batch mode
 * @returns {Promise<boolean>} true if started successfully
 */
async function executeCustomScreener(customResultId = null, isBatch = false) {
    const type = document.getElementById('screener-type')?.value;
    if (!type) { showToast('Select a screener type', 'error'); return false; }

    const securitiesFile = document.getElementById('screener-securities-file-input')?.value.trim() || null;
    const securities     = document.getElementById('screener-securities-input')?.value.trim() || null;

    if (!securitiesFile && !securities) {
        showToast('Provide a securities file or tickers', 'error');
        return false;
    }

    const payload = getCustomScreenerPayload(customResultId);
    if (!payload) {
        showToast('Failed to build screener parameters', 'error');
        return false;
    }

    try {
        setCustomScreenerBusy(true);
        const res = await API.post('/api/execute/custom-screener', payload);
        showToast(res.message);
        startTimer(Date.now());
        if (isBatch) {
            await getWinOrLocal('pollUntilComplete', pollUntilComplete)();
            return true;
        }
        getWinOrLocal('startPolling', startPolling)(() => {
            setCustomScreenerBusy(false);
            stopTimer();
            loadCustomScreenerResults(customResultId);
            showToast('Screener execution completed!');
        });
        return true;
    } catch (e) {
        setCustomScreenerBusy(false);
        showToast(e.message, 'error');
        if (isBatch) throw e;
        return false;
    }
}


/**
 * Loads saved custom screener cards into `#screener-custom-results`.
 *
 * @param {string|number|null} [updatedResultId=null] - Recently updated ID to auto-expand
 * @returns {Promise<void>}
 */
async function loadCustomScreenerResults(updatedResultId = null) {
    return loadCustomCardsList({
        containerId: 'screener-custom-results',
        endpoint: '/api/results/custom/screeners',
        executeAllBtnId: 'execute-all-screener-btn',
        countBadgeId: 'screener-custom-results-count-badge',
        emptyMessage: 'No screener results yet. Run a custom screener above.',
        errorPrefix: 'Failed to load results',
        updatedResultId,
        buildCardFn: r => buildScreenerCard(r, true),
        getIdFn: r => r.screenerId || '',
        hasItemsFn: r => r.results && r.results.length > 0
    });
}

/**
 * Launches sequential batch execution of all saved custom screener cards via `/api/execute/custom-screener/batch`.
 *
 * @returns {Promise<void>}
 */
function reexecuteAllCustomScreeners() {
    return executeAllCustomCards({
        containerId: 'screener-custom-results',
        executeAllBtnId: 'execute-all-screener-btn',
        cardBtnSelector: 'button[data-action="reexecute-custom-screener"]',
        batchApiEndpoint: '/api/execute/custom-screener/batch',
        buildRequestFn: (card, execBtn) => {
            loadScreenerFiltersFromResult(execBtn, true);
            const customResultId = (execBtn.dataset && execBtn.dataset.resultId) || null;
            return getCustomScreenerPayload(customResultId);
        },
        reloadResultsFn: () => loadCustomScreenerResults(),
        entityNameSingular: 'custom screener',
        entityNamePlural: 'custom screeners',
        isProgressActiveFn: () => {
            const p = document.getElementById('screener-custom-progress');
            return p && (p.style.display === 'block' || p.classList.contains('active'));
        }
    });
}

/**
 * Checks `/api/status` on page load and attaches polling when a custom screener run is active.
 *
 * @returns {Promise<void>}
 */
async function checkCustomScreenerExecutionStatus() {
    try {
        const status = await API.get('/api/status');
        if (status.alerts && status.alerts.length > 0) showErrorPanel(status.alerts);
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || '';
            setCustomScreenerBusy(true);
            const execAllBtn = document.getElementById('execute-all-screener-btn');
            if (execAllBtn) {
                execAllBtn.disabled = true;
                execAllBtn.innerHTML = '⏳ Executing...';
            }
            const btnSel = 'button[data-action="reexecute-custom-screener"]';
            document.querySelectorAll(btnSel).forEach(b => b.disabled = true);
            startTimer(status.startTimeMs);
            getWinOrLocal('startPolling', startPolling)(() => {
                setCustomScreenerBusy(false);
                stopTimer();
                if (execAllBtn) {
                    execAllBtn.disabled = false;
                    execAllBtn.innerHTML = '▶ Execute All';
                }
                document.querySelectorAll(btnSel).forEach(b => b.disabled = false);
                loadCustomScreenerResults();
                showToast('Screener execution completed!');
            });
        }
    } catch (e) { /* ignore */ }
}

/**
 * Toggles the visibility of `#screener-custom-progress`.
 *
 * @param {boolean} busy - True to display active progress indicator
 */
function setCustomScreenerBusy(busy) {
    const progress = document.getElementById('screener-custom-progress');
    if (progress) progress.style.display = busy ? 'block' : 'none';
}

registerActions({
    'screener-type-change': () => onScreenerTypeChange(),
    'execute-custom-screener': () => executeCustomScreener(),
    'reexecute-all-custom-screeners': () => reexecuteAllCustomScreeners(),
    'load-screener-filters-from-result': (el) => loadScreenerFiltersFromResult(el),
    'reexecute-custom-screener': (el) => reexecuteCustomScreener(el, el.dataset.resultId)
});

const SCREENER_EXECUTE_EXPORTS = {
    SCREENER_TYPE_META,
    initExecuteScreenerPage,
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult,
    reexecuteCustomScreener,
    reexecuteAllCustomScreeners,
    getCustomScreenerPayload,
    executeCustomScreener,
    loadCustomScreenerResults,
    checkCustomScreenerExecutionStatus,
    setCustomScreenerBusy
};

registerModuleExports(SCREENER_EXECUTE_EXPORTS);

export {
    SCREENER_TYPE_META,
    initExecuteScreenerPage,
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult,
    reexecuteCustomScreener,
    reexecuteAllCustomScreeners,
    getCustomScreenerPayload,
    executeCustomScreener,
    loadCustomScreenerResults,
    checkCustomScreenerExecutionStatus,
    setCustomScreenerBusy
};
