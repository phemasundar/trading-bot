/**
 * @fileoverview Custom Options Strategy Execution Page (`execute.html`).
 * Manages custom strategy/leg filter inputs, template loading, single/batch re-execution, and custom cards.
 */

import { registerActions, showToast, autoAdjustSelectWidth } from '../core/dom-actions.js';
import { initAuth, fetchAndRenderMarketStatus, API } from '../core/auth-api.js';
import * as executionStream from '../core/execution-stream.js';
import { appState, uiHooks } from '../core/state.js';
import { loadFilterDescriptions } from '../components/modals-help.js';
import { STRATEGY_TYPES, TRADE_VARIABLES, LEG_VARIABLES, STRATEGY_LEG_CONFIG } from '../components/filter-schemas.js';
import * as tradeTable from '../components/trade-table.js';
import '../components/trade-details-modal.js';
import { loadCustomCardsList, reexecuteSingleCustomCard, executeAllCustomCards } from '../components/custom-cards.js';
import { addConditionRow, getConditionsFromContainer } from '../components/condition-builder.js';
import { getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel } from '../components/tech-filters-form.js';
import {
    onEarningsPresetChange, syncEarningsPresetFromInput, renderStrategyTemplates,
    loadFiltersFromResult, renderSpecificFilters
} from '../components/strategy-form-hydrator.js';
import { buildResultCard } from '../components/strategy-cards.js';

/**
 * Initializes `execute.html`: mounts technical filters, populates strategy dropdowns, and loads saved cards.
 *
 * @returns {Promise<void>}
 */
async function initExecutePage() {
    if (typeof renderTechnicalFiltersPanel === 'function') renderTechnicalFiltersPanel();
    const authed = await initAuth();
    if (!authed) return;
    const select = document.getElementById('strategy-type');
    if (!select) return;

    STRATEGY_TYPES.forEach(s => {
        const opt = document.createElement('option');
        opt.value = s.value;
        opt.textContent = s.label;
        opt.dataset.group = s.group;
        select.appendChild(opt);
    });

    if (typeof loadStrategyColumnsConfig === 'function') {
        await tradeTable.loadStrategyColumnsConfig();
    }
    loadFilterDescriptions();
    syncEarningsPresetFromInput();

    select.addEventListener('change', () => {
        renderSpecificFilters(select.value);
        renderStrategyTemplates(select.value);
    });

    const urlParams = new URLSearchParams(window.location.search);
    const preselected = urlParams.get('strategy');
    if (preselected) {
        const found = STRATEGY_TYPES.find(s =>
            s.value.toLowerCase() === preselected.toLowerCase() ||
            s.value.replace(/_/g, '').toLowerCase() === preselected.replace(/_/g, '').replace('.md', '').toLowerCase()
        );
        if (found) {
            select.value = found.value;
            renderSpecificFilters(select.value);
            renderStrategyTemplates(select.value);
        }
    }

    loadCustomResults();
    checkCustomExecutionStatus();
    fetchAndRenderMarketStatus();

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
 * Checks `/api/status` on page load and attaches live progress polling if a custom job is running.
 *
 * @returns {Promise<void>}
 */
async function checkCustomExecutionStatus() {
    try {
        const progress = document.getElementById('custom-progress');
        if (!progress) return;

        const status = await API.get('/api/status');
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || "";
            progress.className = 'progress-container active';
            executionStream.startTimer(status.startTimeMs);
            const execAllBtn = document.getElementById('execute-all-custom-btn');
            if (execAllBtn) {
                execAllBtn.disabled = true;
                execAllBtn.innerHTML = '⏳ Executing...';
            }
            const btnSel = 'button[data-action="reexecute-custom-strategy"]';
            document.querySelectorAll(btnSel).forEach(b => b.disabled = true);
            executionStream.startPolling(() => {
                progress.className = 'progress-container';
                executionStream.stopTimer();
                if (execAllBtn) {
                    execAllBtn.disabled = false;
                    execAllBtn.innerHTML = '▶ Execute All';
                }
                document.querySelectorAll(btnSel).forEach(b => b.disabled = false);
                loadCustomResults();
                showToast('Strategy execution completed!');
            });
        } else if (status.alerts && status.alerts.length > 0) {
            executionStream.showErrorPanel(status.alerts);
        }
    } catch (e) { /* ignore */ }
}

/**
 * Recursively flattens a nested filter object into dot-notation keys excluding root `conditions`.
 *
 * @param {Object} ob - Nested filter object
 * @param {string} [prefix=''] - Current key path prefix
 * @returns {Object} flat dot-keyed map
 */
/**
 * Triggers single-card in-place re-execution for a saved custom strategy card.
 *
 * @param {HTMLElement} btn - Card Execute button
 * @param {string|number} strategyId - Existing custom result ID
 * @returns {Promise<void>}
 */
async function reexecuteCustomStrategy(btn, strategyId) {
    return reexecuteSingleCustomCard({
        btn,
        resultId: strategyId,
        isProgressActiveFn: () => {
            const progress = document.getElementById('custom-progress');
            return progress && progress.classList.contains('active');
        },
        loadFiltersFn: loadFiltersFromResult,
        executeFn: executeCustom,
        logLabel: 'custom strategy'
    });
}

/**
 * Collects all form inputs and condition builders into a `/api/execute/custom` payload.
 *
 * @param {string|number|null} [customResultId=null] - Existing record ID when patching in place
 * @returns {Object|null} request payload or null when required fields are missing/invalid
 */
function getCustomStrategyPayload(customResultId = null) {
    const typeEl = document.getElementById('strategy-type');
    const securitiesEl = document.getElementById('securities-input');
    const securitiesFileEl = document.getElementById('securities-file-input');
    const aliasEl = document.getElementById('alias-input');

    if (!typeEl || !typeEl.value) { return null; }

    const hasFile = securitiesFileEl && securitiesFileEl.value.trim();
    const hasTickers = securitiesEl && securitiesEl.value.trim();
    if (!hasFile && !hasTickers) {
        return null;
    }

    const filter = {};

    // 1. Collect scalar inputs with data-filter
    document.querySelectorAll('[data-filter]').forEach(input => {
        const key = input.dataset.filter;
        let value = null;

        if (input.type === 'checkbox') {
            value = input.checked;
        } else if (input.value.trim()) {
            if (key === 'relaxationPriority' || key === 'sortPriority' || key === 'earningsFilters.conditions') {
                value = input.value.split(',').map(s => s.trim()).filter(Boolean);
            } else if (input.type === 'number') {
                value = parseFloat(input.value);
            } else {
                value = input.value.trim();
            }
        }

        if (value !== null) {
            if (key.includes('.')) {
                const parts = key.split('.');
                let current = filter;
                for (let i = 0; i < parts.length - 1; i++) {
                    if (!current[parts[i]]) current[parts[i]] = {};
                    current = current[parts[i]];
                }
                current[parts[parts.length - 1]] = value;
            } else {
                filter[key] = value;
            }
        }
    });

    // 2. Collect trade-level conditions
    const tradeConditions = getConditionsFromContainer('trade-conditions');
    if (tradeConditions.length > 0) {
        filter.conditions = tradeConditions;
    }

    // 3. Collect leg-level conditions
    const stratType = typeEl.value;
    const typeObj = STRATEGY_TYPES.find(s => s.value === stratType);
    const legs = (typeObj && STRATEGY_LEG_CONFIG[typeObj.group]) || [];
    legs.forEach(leg => {
        const legConditions = getConditionsFromContainer(`${leg.prefix}-conditions`);
        if (legConditions.length > 0) {
            if (!filter[leg.prefix]) filter[leg.prefix] = {};
            filter[leg.prefix].conditions = legConditions;
        }
    });

    let technicalFilters;
    try {
        technicalFilters = getTechnicalFiltersFromDOM();
    } catch (e) {
        return null;
    }

    const body = {
        strategyType: typeEl.value,
        securitiesFile: securitiesFileEl ? securitiesFileEl.value.trim() : '',
        securities: securitiesEl ? securitiesEl.value.trim() : '',
        alias: aliasEl ? aliasEl.value : '',
        maxTradesToSend: 30,
        filter,
        technicalFilters
    };

    if (customResultId) {
        body.customResultId = Number(customResultId);
    }

    return body;
}

/**
 * Submits a custom options strategy execution request and begins monitoring progress.
 *
 * @param {string|number|null} [customResultId=null] - Record ID for in-place PATCH updates
 * @param {boolean} [isBatch=false] - When true, awaits completion via `pollUntilComplete`
 * @returns {Promise<boolean>} true if execution started successfully
 */
async function executeCustom(customResultId = null, isBatch = false) {
    const typeEl = document.getElementById('strategy-type');
    const securitiesEl = document.getElementById('securities-input');
    const securitiesFileEl = document.getElementById('securities-file-input');

    if (!typeEl || !typeEl.value) { showToast('Select a strategy type', 'error'); return false; }

    const hasFile = securitiesFileEl && securitiesFileEl.value.trim();
    const hasTickers = securitiesEl && securitiesEl.value.trim();
    if (!hasFile && !hasTickers) {
        showToast('Provide a securities file, inline tickers, or both', 'error');
        return false;
    }

    const body = getCustomStrategyPayload(customResultId);
    if (!body) {
        showToast('Failed to build strategy parameters', 'error');
        return false;
    }

    try {
        const progress = document.getElementById('custom-progress');
        if (progress) progress.className = 'progress-container active';

        const res = await API.post('/api/execute/custom', body);
        showToast(res.message);
        executionStream.startTimer(Date.now());
        if (isBatch) {
            await executionStream.pollUntilComplete();
            return true;
        }
        executionStream.startPolling(() => {
            if (progress) progress.className = 'progress-container';
            executionStream.stopTimer();
            loadCustomResults(customResultId);
            showToast('Custom execution completed!');
        });
        return true;
    } catch (e) {
        const progress = document.getElementById('custom-progress');
        if (progress) progress.className = 'progress-container';
        showToast(e.message, 'error');
        if (isBatch) throw e;
        return false;
    }
}

/**
 * Loads and renders saved custom strategy execution cards into `#custom-results`.
 *
 * @param {string|number|null} [updatedResultId=null] - Recently updated ID to auto-expand
 * @returns {Promise<void>}
 */
async function loadCustomResults(updatedResultId = null) {
    return loadCustomCardsList({
        containerId: 'custom-results',
        endpoint: '/api/results/custom',
        executeAllBtnId: 'execute-all-custom-btn',
        countBadgeId: 'custom-results-count-badge',
        emptyMessage: 'No custom executions yet',
        errorPrefix: 'Failed to load',
        updatedResultId,
        filterPrefix: 'custom-options',
        buildCardFn: r => buildResultCard(r, 'Custom'),
        getIdFn: r => r.strategyId || r.screenerId || '',
        hasItemsFn: r => r.trades && r.trades.length > 0,
        onLoadedFn: container => tradeTable.fetchAndInjectTodayPerformance(container),
        onErrorFn: () => {
            const checkFn = uiHooks.checkExecutionStatus || checkCustomExecutionStatus;
            if (checkFn) checkFn();
        }
    });
}

/**
 * Collects all saved custom strategy cards and launches sequential batch execution via `/api/execute/custom/batch`.
 *
 * @returns {Promise<void>}
 */
function reexecuteAllCustomStrategies() {
    return executeAllCustomCards({
        containerId: 'custom-results',
        executeAllBtnId: 'execute-all-custom-btn',
        cardBtnSelector: 'button[data-action="reexecute-custom-strategy"]',
        batchApiEndpoint: '/api/execute/custom/batch',
        buildRequestFn: (card, execBtn) => {
            loadFiltersFromResult(execBtn, true);
            const customResultId = (execBtn.dataset && execBtn.dataset.resultId) || null;
            return getCustomStrategyPayload(customResultId);
        },
        reloadResultsFn: () => loadCustomResults(),
        entityNamePlural: 'custom strategies',
        isProgressActiveFn: () => {
            const p = document.getElementById('custom-progress');
            return p && p.classList.contains('active');
        }
    });
}

registerActions({
    'add-leg-condition': (el) => addConditionRow(el.dataset.containerId, LEG_VARIABLES),
    'add-trade-condition': () => addConditionRow('trade-conditions', TRADE_VARIABLES),
    'earnings-preset-change': (el) => onEarningsPresetChange(el),
    'sync-earnings-preset': () => syncEarningsPresetFromInput(),
    'execute-custom': () => executeCustom(),
    'reexecute-all-custom': () => reexecuteAllCustomStrategies(),
    'load-filters-from-result': (el) => loadFiltersFromResult(el),
    'reexecute-custom-strategy': (el) => reexecuteCustomStrategy(el, el.dataset.resultId)
});

export {
    initExecutePage, checkCustomExecutionStatus,
    reexecuteCustomStrategy, reexecuteAllCustomStrategies,
    getCustomStrategyPayload, executeCustom, loadCustomResults
};


