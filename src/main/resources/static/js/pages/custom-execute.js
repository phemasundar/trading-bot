/**
 * @fileoverview Custom Options Strategy Execution Page (`execute.html`).
 * Manages custom strategy/leg filter inputs, template loading, single/batch re-execution, and custom cards.
 */

import { registerModuleExports, decodeAttr, escapeHtml } from '../core/formatters.js';
import { registerActions, showToast, autoAdjustSelectWidth } from '../core/dom-actions.js';
import { initAuth, fetchAndRenderMarketStatus, API } from '../core/auth-api.js';
import { startTimer, stopTimer, showErrorPanel, startPolling, pollUntilComplete } from '../core/execution-stream.js';
import { appState, uiHooks } from '../core/state.js';
import { renderFilterHelpBtn, loadFilterDescriptions } from '../components/modals-help.js';
import { STRATEGY_TYPES, TRADE_VARIABLES, LEG_VARIABLES, STRATEGY_LEG_CONFIG, STRATEGY_SCALAR_FIELDS, EARNINGS_PRESETS } from '../components/filter-schemas.js';
import { renderFilterGrid, renderTechFiltersGrid } from '../components/filter-panel.js';
import { loadStrategyColumnsConfig, fetchAndInjectTodayPerformance } from '../components/trade-table.js';
import '../components/trade-details-modal.js';
import { loadCustomCardsList, reexecuteSingleCustomCard, renderTemplateAccordionList, executeAllCustomCards } from '../components/custom-cards.js';
import { addConditionRow, getConditionsFromContainer, fillTechFiltersForm, getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel } from '../components/condition-builder.js';
import { buildResultCard } from '../components/strategy-cards.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

/**
 * Updates `#earnings-conditions-input` when the user chooses a predefined earnings preset.
 *
 * @param {HTMLSelectElement} selectEl - Earnings preset `<select>` element
 */
function onEarningsPresetChange(selectEl) {
    const val = selectEl ? selectEl.value : '';
    const condInput = document.getElementById('earnings-conditions-input');
    if (!condInput) return;
    const preset = EARNINGS_PRESETS.find(p => p.value === val);
    if (preset && preset.conditions !== null) {
        condInput.value = preset.conditions.join(', ');
    }
}

/**
 * Synchronizes `#earnings-preset-select` selection to match manual earnings condition input text.
 */
function syncEarningsPresetFromInput() {
    const condInput = document.getElementById('earnings-conditions-input');
    const selectEl = document.getElementById('earnings-preset-select');
    if (!condInput || !selectEl) return;
    const rawVal = condInput.value.trim();
    if (!rawVal) {
        selectEl.value = '';
        return;
    }
    const currentRules = rawVal.split(',').map(s => s.trim()).filter(Boolean);
    const matched = EARNINGS_PRESETS.find(p => {
        if (!p.conditions || p.conditions.length !== currentRules.length) return false;
        return p.conditions.every((c, i) => c === currentRules[i]);
    });
    selectEl.value = matched ? matched.value : 'CUSTOM';
}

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
        await loadStrategyColumnsConfig();
    }
    loadFilterDescriptions();
    syncEarningsPresetFromInput();

    select.addEventListener('change', () => {
        renderSpecificFilters(select.value);
        renderStrategyTemplates(select.value);
    });

    const urlParams = new URLSearchParams(window.location.search);
    const preselected = urlParams.get('strategy') || urlParams.get('type');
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
            startTimer(status.startTimeMs);
            const execAllBtn = document.getElementById('execute-all-custom-btn');
            if (execAllBtn) {
                execAllBtn.disabled = true;
                execAllBtn.innerHTML = '⏳ Executing...';
            }
            const btnSel = 'button[data-action="reexecute-custom-strategy"]';
            document.querySelectorAll(btnSel).forEach(b => b.disabled = true);
            getWinOrLocal('startPolling', startPolling)(() => {
                progress.className = 'progress-container';
                stopTimer();
                if (execAllBtn) {
                    execAllBtn.disabled = false;
                    execAllBtn.innerHTML = '▶ Execute All';
                }
                document.querySelectorAll(btnSel).forEach(b => b.disabled = false);
                loadCustomResults();
                showToast('Strategy execution completed!');
            });
        } else if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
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
function flattenFilterObject(ob, prefix = '') {
    const res = {};
    for (const [k, v] of Object.entries(ob || {})) {
        if (prefix === '' && k === 'conditions') continue;
        if (v !== null && typeof v === 'object' && !Array.isArray(v)) {
            Object.assign(res, flattenFilterObject(v, prefix + k + '.'));
        } else {
            res[prefix + k] = v;
        }
    }
    return res;
}

/** Clears all scalar `[data-filter]` inputs on the form. */
function resetScalarFilterInputs() {
    document.querySelectorAll('[data-filter]').forEach(inp => {
        if (inp.type === 'checkbox') {
            inp.checked = false;
        } else {
            inp.value = '';
        }
    });
}

/**
 * Populates `[data-filter]` scalar inputs from a flattened key/value map.
 *
 * @param {Object} flatFilters - Flattened key/value map
 */
function populateScalarFilterInputs(flatFilters) {
    for (const [k, v] of Object.entries(flatFilters)) {
        const el = document.querySelector(`[data-filter="${k}"]`);
        if (el) {
            if (el.type === 'checkbox') {
                el.checked = !!v;
            } else if (Array.isArray(v)) {
                el.value = v.join(', ');
            } else if (v !== null && v !== undefined) {
                el.value = v;
            }
        }
    }
}

const _strategyTemplates = [];

/**
 * Renders configured predefined strategy templates matching `strategyType` inside `#strategy-templates`.
 *
 * @param {string} strategyType - Selected strategy enum name
 * @returns {Promise<void>}
 */
async function renderStrategyTemplates(strategyType) {
    _strategyTemplates.length = 0;
    const result = await renderTemplateAccordionList({
        containerId: 'strategy-templates',
        configKey: 'optionsStrategies',
        filterFn: s => s.strategyType === strategyType,
        buildHeaderContentFn: (strategy, enabledPill) => {
            const idx = _strategyTemplates.push(strategy) - 1;
            const loadBtn = `<button type="button" class="btn btn-primary" style="padding: 2px 8px; font-size: 0.75rem; margin-left: auto;" data-template-idx="${idx}">Load Filters</button>`;
            const baseName = strategy.alias || strategy.name || (STRATEGY_TYPES.find(t => t.value === strategy.strategyType)?.label || strategy.strategyType);
            const detailedName = (strategy.termType && !baseName.toLowerCase().includes(strategy.termType.toLowerCase()))
                ? `${baseName} - ${strategy.termType}`
                : baseName;
            return `
                <span class="card-arrow">▶</span>
                <strong>${detailedName}</strong>
                <span class="card-badge">${strategy.securitiesFile || 'Custom'}</span>
                ${enabledPill}
                ${loadBtn}`;
        },
        buildBodyContentFn: (strategy) => `
            ${renderFilterGrid(strategy.filter || {})}
            ${renderTechFiltersGrid(strategy.technicalFilters)}
            ${strategy.securities ? `<div class="mt-sm"><span class="config-item-label">Securities (Inline)</span> <span class="config-item-value">${strategy.securities}</span></div>` : ''}`
    });
    const container = document.getElementById('strategy-templates');
    if (container && !container.dataset.templateDelegated) {
        container.dataset.templateDelegated = '1';
        container.addEventListener('click', (e) => {
            const btn = e.target && e.target.closest ? e.target.closest('[data-template-idx]') : null;
            if (!btn) return;
            e.stopPropagation();
            const tpl = _strategyTemplates[Number(btn.dataset.templateIdx)];
            if (tpl) loadTemplateParams(tpl);
        });
    }
    return result;
}

/**
 * Loads a predefined strategy template's parameters into the Custom Execute form.
 *
 * @param {Object|string} strategyOrJson - Template config object or encoded JSON string
 */
function loadTemplateParams(strategyOrJson) {
    try {
        const strategy = typeof strategyOrJson === 'string' ? JSON.parse(decodeAttr(strategyOrJson)) : strategyOrJson;

        const baseName = strategy.alias || strategy.name || (STRATEGY_TYPES.find(t => t.value === strategy.strategyType)?.label || strategy.strategyType || '');
        const detailedName = (strategy.termType && !baseName.toLowerCase().includes(strategy.termType.toLowerCase()))
            ? `${baseName} - ${strategy.termType}`
            : baseName;

        const aliasEl = document.getElementById('alias-input');
        if (aliasEl) aliasEl.value = detailedName ? (detailedName + ' (Custom)') : '';

        const secInput = document.getElementById('securities-input');
        if (secInput) {
            secInput.value = strategy.securities || '';
        }

        const secFileInput = document.getElementById('securities-file-input');
        if (secFileInput) {
            secFileInput.value = strategy.securitiesFile || '';
        }

        resetScalarFilterInputs();

        // Reset and populate trade conditions
        const tradeCondContainer = document.getElementById('trade-conditions');
        if (tradeCondContainer) tradeCondContainer.replaceChildren();

        const filter = strategy.filter || {};

        if (Array.isArray(filter.conditions)) {
            filter.conditions.forEach(cond => {
                addConditionRow('trade-conditions', TRADE_VARIABLES, cond);
            });
        }

        // Reset and populate leg conditions
        const stratType = strategy.strategyType;
        const typeObj = STRATEGY_TYPES.find(s => s.value === stratType);
        const legs = (typeObj && STRATEGY_LEG_CONFIG[typeObj.group]) || [];
        legs.forEach(leg => {
            const legContainer = document.getElementById(`${leg.prefix}-conditions`);
            if (legContainer) {
                legContainer.replaceChildren();
                const legObj = filter[leg.prefix];
                if (legObj && Array.isArray(legObj.conditions)) {
                    legObj.conditions.forEach(cond => {
                        addConditionRow(`${leg.prefix}-conditions`, LEG_VARIABLES, cond);
                    });
                }
            }
        });

        populateScalarFilterInputs(flattenFilterObject(filter));
        syncEarningsPresetFromInput();

        fillTechFiltersForm(strategy.technicalFilters);

        showToast('Template load complete. Verify inputs before execution.');
        window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (e) {
        console.error('Error loading template:', e);
        showToast('Failed to load template', 'error');
    }
}

/**
 * Populates the Custom Execute form from a saved result card's `filterConfig` dataset attribute.
 *
 * @param {HTMLElement} btn - Card Load/Execute action button
 * @param {boolean} [isReexecute=false] - True when preparing in-place re-execution
 */
function loadFiltersFromResult(btn, isReexecute = false) {
    try {
        const filterConfigStr = decodeAttr(btn.dataset.filterConfig);
        const strategyName = decodeAttr(btn.dataset.strategyName || '');
        const filterConfig = JSON.parse(filterConfigStr);

        const typeSelect = document.getElementById('strategy-type');
        let selectedStratType = null;
        if (typeSelect) {
            let matched = false;
            for (const st of STRATEGY_TYPES) {
                if (strategyName.toUpperCase().includes(st.value) ||
                    strategyName.toLowerCase().includes(st.label.toLowerCase())) {
                    typeSelect.value = st.value;
                    selectedStratType = st.value;
                    renderSpecificFilters(st.value);
                    renderStrategyTemplates(st.value);
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                if (filterConfig.strategyType) {
                    typeSelect.value = filterConfig.strategyType;
                    selectedStratType = filterConfig.strategyType;
                    renderSpecificFilters(filterConfig.strategyType);
                    renderStrategyTemplates(filterConfig.strategyType);
                }
            }
        }

        const aliasEl = document.getElementById('alias-input');
        if (aliasEl) {
            if (isReexecute) {
                aliasEl.value = strategyName ? strategyName.replace(/\s*\(Reload\)$/, '') : '';
            } else {
                aliasEl.value = strategyName ? (strategyName.endsWith('(Reload)') ? strategyName : strategyName + ' (Reload)') : '';
            }
        }

        resetScalarFilterInputs();

        // Reset trade conditions
        const tradeCondContainer = document.getElementById('trade-conditions');
        if (tradeCondContainer) tradeCondContainer.replaceChildren();

        // Populate trade conditions
        if (Array.isArray(filterConfig.conditions)) {
            filterConfig.conditions.forEach(cond => {
                addConditionRow('trade-conditions', TRADE_VARIABLES, cond);
            });
        }

        // Reset and populate leg conditions
        const stratType = selectedStratType || filterConfig.strategyType;
        const typeObj = STRATEGY_TYPES.find(s => s.value === stratType);
        const legs = (typeObj && STRATEGY_LEG_CONFIG[typeObj.group]) || [];
        legs.forEach(leg => {
            const legContainer = document.getElementById(`${leg.prefix}-conditions`);
            if (legContainer) {
                legContainer.replaceChildren();
                const legObj = filterConfig[leg.prefix];
                if (legObj && Array.isArray(legObj.conditions)) {
                    legObj.conditions.forEach(cond => {
                        addConditionRow(`${leg.prefix}-conditions`, LEG_VARIABLES, cond);
                    });
                }
            }
        });

        const flatFilters = flattenFilterObject(filterConfig);

        if (flatFilters.securitiesFile !== undefined) {
            const secFileEl = document.getElementById('securities-file-input');
            if (secFileEl) secFileEl.value = flatFilters.securitiesFile || '';
        }
        if (flatFilters.securities !== undefined) {
            const secEl = document.getElementById('securities-input');
            if (secEl) {
                secEl.value = Array.isArray(flatFilters.securities) ? flatFilters.securities.join(', ') : flatFilters.securities || '';
            }
        }

        populateScalarFilterInputs(flatFilters);
        syncEarningsPresetFromInput();

        fillTechFiltersForm(filterConfig.technicalFilters);

        if (!isReexecute) {
            showToast('Filters loaded from previous execution. Verify inputs before running.');
            window.scrollTo({ top: 0, behavior: 'smooth' });
        }
    } catch (e) {
        console.error('Error loading filters from result:', e);
        showToast('Failed to load filters', 'error');
    }
}
/**
 * Renders strategy-specific scalar options and option-leg condition sections into `#specific-filters`.
 *
 * @param {string} strategyValue - Strategy enum name
 */
function renderSpecificFilters(strategyValue) {
    const container = document.getElementById('specific-filters');
    if (!container) return;

    const type = STRATEGY_TYPES.find(s => s.value === strategyValue);
    if (!type) { container.replaceChildren(); return; }

    const legs = STRATEGY_LEG_CONFIG[type.group] || [];
    const scalarFields = STRATEGY_SCALAR_FIELDS[type.group] || [];

    if (legs.length === 0 && scalarFields.length === 0) {
        container.replaceChildren();
        return;
    }

    let html = '<h4 style="font-size:0.8rem; color:var(--text-secondary); margin: 16px 0 8px; grid-column: 1 / -1">' +
        `${type.label} Specific Leg Filters & Options</h4>`;

    // Render scalar fields if any (e.g. marginInterestRate, priceVsMaxDebitRatio)
    for (const f of scalarFields) {
        const infoBtn = renderFilterHelpBtn(f.key, f.label);
        if (f.type === 'text') {
            html += `<div class="form-group">
                <label class="form-label">${f.label} ${infoBtn}</label>
                <input type="text" class="form-input" data-filter="${f.key}"
                       placeholder="${f.placeholder}">
            </div>`;
        } else {
            html += `<div class="form-group">
                <label class="form-label">${f.label} ${infoBtn}</label>
                <input type="number" class="form-input" data-filter="${f.key}"
                       placeholder="${f.placeholder}" step="${f.step || '1'}">
            </div>`;
        }
    }

    // Render leg condition sections
    for (const leg of legs) {
        html += `<div class="condition-section">
            <div class="condition-section-header">
                <label class="condition-section-title">${escapeHtml(leg.title)} Conditions ${renderFilterHelpBtn('legConditions', `${leg.title} Conditions`)}</label>
                <button type="button" class="btn btn-ghost btn-sm condition-add-btn" data-action="add-leg-condition" data-container-id="${leg.prefix}-conditions">+ Add Condition</button>
            </div>
            <div id="${leg.prefix}-conditions" class="conditions-list"></div>
        </div>`;
    }

    container.innerHTML = html;
}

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
        startTimer(Date.now());
        if (isBatch) {
            await getWinOrLocal('pollUntilComplete', pollUntilComplete)();
            return true;
        }
        getWinOrLocal('startPolling', startPolling)(() => {
            if (progress) progress.className = 'progress-container';
            stopTimer();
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
        onLoadedFn: container => getWinOrLocal('fetchAndInjectTodayPerformance', fetchAndInjectTodayPerformance)(container),
        onErrorFn: () => {
            const checkFn = (typeof window !== 'undefined' && typeof window.checkExecutionStatus === 'function')
                ? window.checkExecutionStatus
                : (uiHooks.checkExecutionStatus || checkCustomExecutionStatus);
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

const CUSTOM_EXECUTE_EXPORTS = {
    initExecutePage, checkCustomExecutionStatus, renderStrategyTemplates, loadTemplateParams,
    loadFiltersFromResult, reexecuteCustomStrategy, reexecuteAllCustomStrategies, renderSpecificFilters,
    getCustomStrategyPayload, executeCustom, loadCustomResults,
    onEarningsPresetChange, syncEarningsPresetFromInput
};

registerModuleExports(CUSTOM_EXECUTE_EXPORTS);

export {
    initExecutePage, checkCustomExecutionStatus, renderStrategyTemplates, loadTemplateParams,
    loadFiltersFromResult, reexecuteCustomStrategy, reexecuteAllCustomStrategies, renderSpecificFilters,
    getCustomStrategyPayload, executeCustom, loadCustomResults,
    onEarningsPresetChange, syncEarningsPresetFromInput
};


