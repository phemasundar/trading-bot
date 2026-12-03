/**
 * Trading Bot — Options Dashboard Core
 * Dashboard initialization, strategy list, term-grouped results, execution & cancellation.
 */

import { registerModuleExports, registerActions, escapeAttr, renderDocInfoBtn, showToast, timeAgo, formatDuration, renderGreeksPills, toggleCard, setDashboardBusy, loadFilterDescriptions, updateToggleAllTermsButtonState } from './utils.js';
import { initAuth, fetchAndRenderMarketStatus, cancelExecution, API, startTimer, showErrorPanel, startPolling } from './auth-api.js';
import { renderFilterDetailsSection, attachFilterDetailsToggle, showDashboardFilterBar, hideDashboardFilterBar, resetDashboardFilter } from './filter-panel.js';
import { CardStore, loadStrategyColumnsConfig, buildTradeTable, fetchAndInjectTodayPerformance } from './trade-table.js';
import { renderCardActionButtons, confirmDeleteCustomResult } from './custom-cards.js';
import { buildScreenerCard } from './screeners-dashboard.js';
import { appState, uiHooks } from './state.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

// ── Card Builder ──

function buildResultCard(result, badgeText = 'Standard') {
    const card = document.createElement('div');
    const hasTrades = result.trades && result.trades.length > 0;
    card.className = hasTrades ? 'card' : 'card disabled';

    const cardId = String(result.strategyId || result.screenerId || 'card-' + Math.random()).replace(/\s+/g, '-');
    const actualStrategyId = result.strategyId || result.strategyName || '';
    CardStore.setStrategyId(cardId, actualStrategyId);

    let strategyType = result.strategyType;
    if (!strategyType && result.filterConfig) {
        try {
            const cfg = typeof result.filterConfig === 'string' ? JSON.parse(result.filterConfig) : result.filterConfig;
            if (cfg && cfg.strategyType) strategyType = cfg.strategyType;
        } catch (e) {}
    }
    if (!strategyType && result.trades && result.trades.length > 0 && result.trades[0].strategyType) {
        strategyType = result.trades[0].strategyType;
    }
    CardStore.setStrategyType(cardId, strategyType);

    const arrow = `<span class="card-arrow" id="arrow-${cardId}">▶</span>`;
    const filterId = `filters-${cardId}`;

    const isExecutePage = !!document.getElementById('strategy-type');

    const hasLoadBtn = isExecutePage && !!result.filterConfig;
    const hasExecuteBtn = isExecutePage && badgeText === 'Custom' && !!result.filterConfig && !!result.strategyId && !isNaN(result.strategyId);
    const hasDeleteBtn = isExecutePage && badgeText === 'Custom' && !!result.strategyId && !isNaN(result.strategyId);

    const actionButtons = renderCardActionButtons({
        hasLoad: hasLoadBtn,
        loadAction: 'load-filters-from-result',
        hasExecute: hasExecuteBtn,
        executeAction: 'reexecute-custom-strategy',
        hasDelete: hasDeleteBtn,
        deleteAction: 'confirm-delete-custom-result',
        dataAttrs: {
            'data-result-id': result.strategyId,
            'data-filter-config': typeof result.filterConfig === 'string' ? result.filterConfig : JSON.stringify(result.filterConfig),
            'data-strategy-name': result.strategyName || ''
        }
    });
    const loadFiltersBtn = actionButtons.loadBtn;
    const executeBtn = actionButtons.executeBtn;
    const deleteBtn = actionButtons.deleteBtn;

    const filterDetailsHtml = renderFilterDetailsSection(result.filterConfig, filterId);

    let displayName = result.strategyName || 'Unknown';
    if (result.filterConfig) {
        try {
            const cfg = typeof result.filterConfig === 'string' ? JSON.parse(result.filterConfig) : result.filterConfig;
            if (cfg && cfg.termType) displayName += ` - ${cfg.termType}`;
        } catch (e) { /* ignore parse errors */ }
    }

    card.innerHTML = `
        <div class="card-header" data-target="${cardId}">
            <div class="flex items-center gap-sm flex-wrap" style="width: 100%;">
                ${arrow}
                <span class="card-name">${displayName}</span>
                ${renderDocInfoBtn(result.descriptionFile, displayName)}
                <span class="card-badge">${badgeText}</span>
                ${(() => { try { const cfg = typeof result.filterConfig === 'string' ? JSON.parse(result.filterConfig) : result.filterConfig; return renderGreeksPills(cfg && cfg.greeks); } catch(e) { return ''; } })()}
                ${loadFiltersBtn}
                ${executeBtn}
                ${deleteBtn}
            </div>
            <span class="card-stats">Last run: ${timeAgo(result.updatedAt)} · Trades: ${result.tradesFound || 0}${(() => { const d = formatDuration(result.executionTimeMs); return d ? ` · ⏱ ${d}` : ''; })()}</span>
        </div>

        ${filterDetailsHtml}
        <div class="card-content" id="content-${cardId}">
            ${buildTradeTable({ trades: result.trades || [], cardId, strategyId: actualStrategyId, isHistoryModal: false, strategyType })}
        </div>`;

    CardStore.setTrades(cardId, result.trades || []);

    if (hasTrades) {
        card.querySelector('.card-header').addEventListener('click', () => toggleCard(cardId));
    } else {
        card.querySelector('.card-header').style.cursor = 'default';
        if(card.querySelector('.info-btn')) {
             card.querySelector('.info-btn').style.opacity = '0.5';
             card.querySelector('.info-btn').style.cursor = 'default';
             card.querySelector('.info-btn').onclick = (e) => { e.stopPropagation(); e.preventDefault(); };
        }
    }

    attachFilterDetailsToggle(card);

    return card;
}

function toggleAllTermGroups(forceExpand, container) {
    const targetContainer = container || document.getElementById('results-container') || document;
    const termBodies = targetContainer.querySelectorAll('.term-group-body');
    if (termBodies.length === 0) return;

    let shouldExpand;
    if (typeof forceExpand === 'boolean') {
        shouldExpand = forceExpand;
    } else {
        const allExpanded = Array.from(termBodies).every(body => !body.classList.contains('hidden'));
        shouldExpand = !allExpanded;
    }

    termBodies.forEach(body => {
        body.classList.toggle('hidden', !shouldExpand);
        const arrowEl = document.getElementById(`arrow-${body.id}`) || (body.parentElement ? body.parentElement.querySelector('.card-arrow') : null);
        if (arrowEl) {
            arrowEl.classList.toggle('open', shouldExpand);
        }
    });

    updateToggleAllTermsButtonState(targetContainer);
}

function computeTermDteRange(termResults) {
    if (!termResults || !termResults.length) return '';
    let globalMin = Infinity;
    let globalMax = -Infinity;
    let hasUnboundedMax = false;
    let hasDte = false;

    for (const r of termResults) {
        if (!r || !r.filterConfig) continue;
        try {
            const cfg = typeof r.filterConfig === 'string' ? JSON.parse(r.filterConfig) : r.filterConfig;
            if (!cfg) continue;

            let minDTE = (cfg.minDTE !== undefined && cfg.minDTE !== null && cfg.minDTE !== '') ? Number(cfg.minDTE) : null;
            let maxDTE = (cfg.maxDTE !== undefined && cfg.maxDTE !== null && cfg.maxDTE !== '') ? Number(cfg.maxDTE) : null;
            const targetDTE = (cfg.targetDTE !== undefined && cfg.targetDTE !== null && cfg.targetDTE !== '') ? Number(cfg.targetDTE) : null;

            if (Array.isArray(cfg.conditions)) {
                for (const cond of cfg.conditions) {
                    if (typeof cond !== 'string') continue;
                    const m = cond.trim().match(/^DTE\s*(>=|>|<=|<|==|=)\s*(\d+(?:\.\d+)?)$/i);
                    if (!m) continue;
                    const op = m[1];
                    const num = Number(m[2]);
                    if (op === '>=' || op === '>') minDTE = minDTE !== null ? Math.max(minDTE, num) : num;
                    else if (op === '<=' || op === '<') maxDTE = maxDTE !== null ? Math.min(maxDTE, num) : num;
                    else if (op === '==' || op === '=') { minDTE = num; maxDTE = num; }
                }
            }

            if (minDTE !== null && !isNaN(minDTE)) {
                globalMin = Math.min(globalMin, minDTE);
                hasDte = true;
                if (maxDTE !== null && !isNaN(maxDTE)) {
                    globalMax = Math.max(globalMax, maxDTE);
                } else {
                    hasUnboundedMax = true;
                }
            } else if (targetDTE !== null && !isNaN(targetDTE) && targetDTE > 0) {
                globalMin = Math.min(globalMin, targetDTE);
                globalMax = Math.max(globalMax, targetDTE);
                hasDte = true;
            } else if (maxDTE !== null && !isNaN(maxDTE)) {
                globalMin = Math.min(globalMin, 0);
                globalMax = Math.max(globalMax, maxDTE);
                hasDte = true;
            }
        } catch (_) { /* ignore */ }
    }

    if (!hasDte) return '';

    if (hasUnboundedMax && globalMax === -Infinity) {
        return `${globalMin}+`;
    }
    if (globalMin !== Infinity && globalMax !== -Infinity) {
        if (globalMin === globalMax) return `${globalMin}`;
        return hasUnboundedMax ? `${globalMin} - ${globalMax}+` : `${globalMin} - ${globalMax}`;
    }
    if (hasUnboundedMax && globalMin !== Infinity) {
        return `${globalMin}+`;
    }
    return '';
}

function renderTermGroups(container, results, badgeText = 'Standard') {
    const groups = new Map();

    for (const r of results) {
        let term = 'Other';
        if (r.filterConfig) {
            try {
                const cfg = typeof r.filterConfig === 'string' ? JSON.parse(r.filterConfig) : r.filterConfig;
                if (cfg && cfg.termType) term = cfg.termType;
            } catch (_) { /* ignore */ }
        }
        if (!groups.has(term)) groups.set(term, []);
        groups.get(term).push(r);
    }

    function termWeight(label) {
        if (label === 'Other') return -1;
        const l = label.toLowerCase();
        if (l.includes('extra long')) return 70;
        if (l.includes('long'))       return 60;
        if (l.includes('medium term 2') || l.includes('medium 2')) return 45;
        if (l.includes('up to'))      return 35;
        if (l.includes('medium'))     return 40;
        if (l.includes('short'))      return 30;
        if (l.includes('daily'))      return 20;
        return 10;
    }

    const orderedKeys = [...groups.keys()].toSorted((a, b) => {
        const wa = termWeight(a), wb = termWeight(b);
        if (wb !== wa) return wb - wa;
        return b.localeCompare(a);
    });

    for (const term of orderedKeys) {
        const termResults = groups.get(term);
        const groupId = 'term-group-' + term.replace(/\s+/g, '-').toLowerCase();
        const dteRange = computeTermDteRange(termResults);
        const dteHtml = dteRange ? `<span class="term-group-dte">| ${dteRange}</span>` : '';

        const groupEl = document.createElement('div');
        groupEl.className = 'term-group';

        const header = document.createElement('div');
        header.className = 'term-group-header';
        header.innerHTML = `
            <span class="card-arrow" id="arrow-${groupId}">▶</span>
            <span class="term-group-label">${term}</span>
            ${dteHtml}
            <span class="term-group-count">(${termResults.length})</span>`;

        const body = document.createElement('div');
        body.className = 'term-group-body hidden';
        body.id = groupId;

        for (const r of termResults) {
            body.appendChild(buildResultCard(r, badgeText));
        }

        header.addEventListener('click', () => {
            body.classList.toggle('hidden');
            const arrowEl = header.querySelector('.card-arrow') || document.getElementById(`arrow-${groupId}`);
            if (arrowEl) arrowEl.classList.toggle('open');
            updateToggleAllTermsButtonState(container);
        });

        groupEl.appendChild(header);
        groupEl.appendChild(body);
        container.appendChild(groupEl);
    }

    updateToggleAllTermsButtonState(container);
}

// ── Dashboard Page Initialization ──

async function initDashboard() {
    const authed = await initAuth();
    if (!authed) return;
    await loadStrategyColumnsConfig();
    await loadFilterDescriptions();
    await loadOptionsStrategies();
    await loadOptionsResults();
    await checkExecutionStatus();
    fetchAndRenderMarketStatus();
}

async function loadOptionsStrategies() {
    const strategyContainer = document.getElementById('strategy-checkboxes');

    if (strategyContainer) {
        try {
            const strategies = await API.get('/api/strategies');
            strategyContainer.innerHTML = strategies.map(s => {
                const parts = [s.name, s.termType].filter(Boolean);
                const displayName = parts.join(' - ');
                return `
                <div class="flex items-center gap-sm" style="margin-bottom: 8px;">
                    <label class="checkbox-label" style="margin: 0;">
                        <input type="checkbox" value="${s.index}" data-type="strategy">
                        <span>${displayName}</span>
                    </label>
                    ${renderDocInfoBtn(s.descriptionFile, displayName)}
                </div>`;
            }).join('');
            const badge = document.getElementById('strategy-count-badge');
            if (badge) badge.textContent = `(${strategies.length})`;
        } catch (e) {
            strategyContainer.innerHTML = `<span class="text-muted">Failed to load strategies</span>`;
        }
    }
}

async function loadStrategies() {
    await loadOptionsStrategies();
    const screenerContainer = document.getElementById('screener-checkboxes');

    if (screenerContainer) {
        try {
            const screeners = await API.get('/api/screeners');
            if (screeners.length === 0) {
                screenerContainer.innerHTML = `<span class="text-muted">No screeners configured</span>`;
            } else {
                screenerContainer.innerHTML = screeners.map(s => `
                    <div class="flex items-center gap-sm" style="margin-bottom: 8px;">
                        <label class="checkbox-label" style="margin: 0;">
                            <input type="checkbox" value="${s.index}" data-type="screener">
                            <span>${s.name}</span>
                        </label>
                    </div>`).join('');
            }
            const badge = document.getElementById('screener-count-badge');
            if (badge) badge.textContent = `(${screeners.length})`;
        } catch (e) {
            screenerContainer.innerHTML = `<span class="text-muted">Failed to load screeners</span>`;
        }
    }
}

async function loadOptionsResults() {
    const optionsContainer = document.getElementById('results-container');
    if (!optionsContainer) return;

    getWinOrLocal('resetDashboardFilter', resetDashboardFilter)('options');

    try {
        const optionResults = await API.get('/api/results');

        optionsContainer.replaceChildren();
        if (!optionResults || optionResults.length === 0) {
            optionsContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">📊</div>No option strategy results yet. Execute a strategy to see results.</div>';
            getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('options');
            updateToggleAllTermsButtonState(optionsContainer);
        } else {
            renderTermGroups(optionsContainer, optionResults);
            getWinOrLocal('fetchAndInjectTodayPerformance', fetchAndInjectTodayPerformance)(optionsContainer);
            getWinOrLocal('showDashboardFilterBar', showDashboardFilterBar)('options');
        }
    } catch (e) {
        optionsContainer.innerHTML = `<div class="empty-state text-danger">Failed to load results: ${e.message}</div>`;
        getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('options');
        updateToggleAllTermsButtonState(optionsContainer);
        if (typeof checkExecutionStatus === 'function') {
            checkExecutionStatus();
        }
    }
}

async function loadResults() {
    const optionsContainer = document.getElementById('results-container');
    const screenerContainer = document.getElementById('screener-results-container');
    
    if (!optionsContainer && !screenerContainer) return;

    try {
        const [optionResults, screenerResults] = await Promise.all([
            optionsContainer ? API.get('/api/results') : Promise.resolve([]),
            screenerContainer ? API.get('/api/results/screeners').catch(() => []) : Promise.resolve([])
        ]);

        if (optionsContainer) {
            optionsContainer.replaceChildren();
            if (!optionResults || optionResults.length === 0) {
                optionsContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">📊</div>No option strategy results yet. Execute a strategy to see results.</div>';
                updateToggleAllTermsButtonState(optionsContainer);
            } else {
                renderTermGroups(optionsContainer, optionResults);
                getWinOrLocal('fetchAndInjectTodayPerformance', fetchAndInjectTodayPerformance)(optionsContainer);
            }
        }

        if (screenerContainer) {
            screenerContainer.replaceChildren();
            if (!screenerResults || screenerResults.length === 0) {
                screenerContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">🔎</div>No technical screener results yet.</div>';
            } else {
                for (const r of screenerResults) {
                    screenerContainer.appendChild(buildScreenerCard(r));
                }
            }
        }
    } catch (e) {
        if (optionsContainer) {
            optionsContainer.innerHTML = `<div class="empty-state text-danger">Failed to load results: ${e.message}</div>`;
            updateToggleAllTermsButtonState(optionsContainer);
        }
        if (screenerContainer) screenerContainer.replaceChildren();
        if (typeof checkExecutionStatus === 'function') {
            checkExecutionStatus();
        }
    }
}

async function checkExecutionStatus() {
    try {
        const status = await API.get('/api/status');
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || "";
            setDashboardBusy(true);
            startTimer(status.startTimeMs);
            getWinOrLocal('startPolling', startPolling)(() => {
                setDashboardBusy(false);
                loadResults();
                showToast('Execution completed!');
            });
        }
    } catch (e) { /* ignore */ }
}

async function executeSelected() {
    const checkedStrategies = document.querySelectorAll('#strategy-checkboxes input[type="checkbox"]:checked');
    const checkedScreeners = document.querySelectorAll('#screener-checkboxes input[type="checkbox"]:checked');
    const strategyIndices = Array.from(checkedStrategies).map(c => parseInt(c.value));
    const screenerIndices = Array.from(checkedScreeners).map(c => parseInt(c.value));
    if (strategyIndices.length === 0 && screenerIndices.length === 0) {
        showToast('Select at least one strategy or screener', 'error');
        return;
    }
    try {
        setDashboardBusy(true);
        const res = await API.post('/api/execute', { strategyIndices, screenerIndices });
        showToast(res.message);
        startTimer(Date.now());
        getWinOrLocal('startPolling', startPolling)(() => {
            setDashboardBusy(false);
            loadResults();
            showToast('Execution completed!');
        });
    } catch (e) {
        setDashboardBusy(false);
        showToast(e.message, 'error');
    }
}

uiHooks.checkExecutionStatus = checkExecutionStatus;
registerActions({
    'confirm-delete-custom-result': (el) => confirmDeleteCustomResult(el.dataset.resultId, el.closest('.card')),
    'execute-selected': () => executeSelected(),
    'toggle-all-terms': () => toggleAllTermGroups()
});

const DASHBOARD_EXPORTS = {
    buildResultCard,
    renderTermGroups,
    computeTermDteRange,
    updateToggleAllTermsButtonState,
    toggleAllTermGroups,
    initDashboard,
    loadOptionsStrategies,
    loadStrategies,
    loadOptionsResults,
    loadResults,
    checkExecutionStatus,
    executeSelected
};

registerModuleExports(DASHBOARD_EXPORTS);

export * from './filter-panel.js';
export * from './trade-table.js';
export * from './custom-cards.js';
export { fetchAndRenderMarketStatus, cancelExecution } from './auth-api.js';
export {
    buildResultCard,
    renderTermGroups,
    computeTermDteRange,
    updateToggleAllTermsButtonState,
    toggleAllTermGroups,
    initDashboard,
    loadOptionsStrategies,
    loadStrategies,
    loadOptionsResults,
    loadResults,
    checkExecutionStatus,
    executeSelected
};
