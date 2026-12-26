/**
 * @fileoverview Custom Technical Screener Execution Page (`execute-screener.html`).
 * Coordinates screener execution submission, custom result cards, batch runs, and live status polling.
 */

import { registerActions, showToast, initConditionSelectAutoResize } from '../core/dom-actions.js';
import { initAuth, API } from '../core/auth-api.js';
import * as executionStream from '../core/execution-stream.js';
import { appState } from '../core/state.js';
import { loadFilterDescriptions } from '../components/modals-help.js';
import { loadCustomCardsList, reexecuteSingleCustomCard, executeAllCustomCards } from '../components/custom-cards.js';
import { getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel } from '../components/tech-filters-form.js';
import { buildScreenerCard } from '../components/screener-table.js';
import {
    onScreenerTypeChange,
    loadScreenerFiltersFromResult
} from '../components/screener-form-hydrator.js';
import '../components/trade-details-modal.js';

/**
 * Initializes `execute-screener.html`: mounts technical filters, loads custom cards, and syncs live status.
 *
 * @returns {Promise<void>}
 */
async function initExecuteScreenerPage() {
    renderTechnicalFiltersPanel();
    const authed = await initAuth();
    if (!authed) return;
    await loadFilterDescriptions();
    await loadCustomScreenerResults();
    await checkCustomScreenerExecutionStatus();

    const select = document.getElementById('screener-type');
    if (select && select.value) {
        onScreenerTypeChange();
    }

    initConditionSelectAutoResize();
}

/** Re-executes a saved custom screener card in place using its stored parameters. */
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

/** Collects screener form values into a `/api/execute/custom-screener` request payload. */
function getCustomScreenerPayload(customResultId = null) {
    const type = document.getElementById('screener-type')?.value;
    if (!type) return null;

    const alias = document.getElementById('screener-alias-input')?.value.trim() || null;
    const securitiesFile = document.getElementById('screener-securities-file-input')?.value.trim() || null;
    const securities = document.getElementById('screener-securities-input')?.value.trim() || null;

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

/** Submits a custom technical screener run and initiates progress tracking. */
async function executeCustomScreener(customResultId = null, isBatch = false) {
    const type = document.getElementById('screener-type')?.value;
    if (!type) { showToast('Select a screener type', 'error'); return false; }

    const securitiesFile = document.getElementById('screener-securities-file-input')?.value.trim() || null;
    const securities = document.getElementById('screener-securities-input')?.value.trim() || null;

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
        executionStream.startTimer(Date.now());
        if (isBatch) {
            await executionStream.pollUntilComplete();
            return true;
        }
        executionStream.startPolling(() => {
            setCustomScreenerBusy(false);
            executionStream.stopTimer();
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

/** Loads saved custom screener cards into `#screener-custom-results`. */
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

/** Launches sequential batch execution of all saved custom screener cards via `/api/execute/custom-screener/batch`. */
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

/** Checks `/api/status` on page load and attaches polling when a custom screener run is active. */
async function checkCustomScreenerExecutionStatus() {
    const execAllBtn = document.getElementById('execute-all-screener-btn');
    const btnSel = 'button[data-action="reexecute-custom-screener"]';

    return executionStream.syncActiveExecutionStatus({
        onRunning: () => {
            setCustomScreenerBusy(true);
            if (execAllBtn) {
                execAllBtn.disabled = true;
                execAllBtn.innerHTML = '⏳ Executing...';
            }
            document.querySelectorAll(btnSel).forEach(b => b.disabled = true);
        },
        onComplete: () => {
            setCustomScreenerBusy(false);
            if (execAllBtn) {
                execAllBtn.disabled = false;
                execAllBtn.innerHTML = '▶ Execute All';
            }
            document.querySelectorAll(btnSel).forEach(b => b.disabled = false);
            loadCustomScreenerResults();
        },
        completeToast: 'Screener execution completed!'
    });
}

/** Toggles the visibility of `#screener-custom-progress`. */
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

export {
    initExecuteScreenerPage,
    reexecuteCustomScreener,
    reexecuteAllCustomScreeners,
    getCustomScreenerPayload,
    executeCustomScreener,
    loadCustomScreenerResults,
    checkCustomScreenerExecutionStatus,
    setCustomScreenerBusy
};
