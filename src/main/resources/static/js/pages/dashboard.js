/**
 * @fileoverview Options Dashboard Controller (`index.html`).
 * Initializes strategy checkbox selectors, loads term-grouped results, and triggers global executions.
 */

import { registerModuleExports } from '../core/formatters.js';
import { registerActions, setDashboardBusy, showToast, updateToggleAllTermsButtonState } from '../core/dom-actions.js';
import { initAuth, fetchAndRenderMarketStatus, API } from '../core/auth-api.js';
import { startTimer, showErrorPanel, startPolling } from '../core/execution-stream.js';
import { appState, uiHooks } from '../core/state.js';
import { renderDocInfoBtn, loadFilterDescriptions } from '../components/modals-help.js';
import { showDashboardFilterBar, hideDashboardFilterBar, resetDashboardFilter } from '../components/results-filter-bar.js';
import { loadStrategyColumnsConfig, fetchAndInjectTodayPerformance } from '../components/trade-table.js';
import { renderTermGroups } from '../components/strategy-cards.js';
import { buildScreenerCard } from '../components/screener-table.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

/** Initializes the main Options Dashboard (`index.html`). */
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

/** Fetches `/api/strategies` and renders selectable strategy checkboxes with guide info buttons. */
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

/** Loads both options strategy and technical screener checkboxes. */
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

/** Loads latest options strategy results from `/api/results`, groups by term, and injects quotes. */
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

/** Reloads options and/or screener dashboard results depending on present DOM containers. */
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

/** Polls `/api/status` on page load to restore progress indicators, alerts, or active SSE monitoring. */
async function checkExecutionStatus() {
    try {
        const status = await API.get('/api/status');
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || '';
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

/** Dispatches `/api/execute` for all checked strategy and screener checkboxes. */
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
    'execute-selected': () => executeSelected()
});

const DASHBOARD_EXPORTS = {
    initDashboard,
    loadOptionsStrategies,
    loadStrategies,
    loadOptionsResults,
    loadResults,
    checkExecutionStatus,
    executeSelected
};

registerModuleExports(DASHBOARD_EXPORTS);

export {
    initDashboard,
    loadOptionsStrategies,
    loadStrategies,
    loadOptionsResults,
    loadResults,
    checkExecutionStatus,
    executeSelected
};
