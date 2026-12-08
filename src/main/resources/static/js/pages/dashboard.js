/**
 * @fileoverview Options Dashboard Controller (`index.html`).
 * Initializes strategy checkbox selectors, loads term-grouped results, and triggers global executions.
 */

import { registerActions, setDashboardBusy, showToast, updateToggleAllTermsButtonState } from '../core/dom-actions.js';
import { initAuth, fetchAndRenderMarketStatus, API } from '../core/auth-api.js';
import * as executionStream from '../core/execution-stream.js';
import { appState, uiHooks } from '../core/state.js';
import { renderDocInfoBtn, loadFilterDescriptions } from '../components/modals-help.js';
import * as resultsFilterBar from '../components/results-filter-bar.js';
import * as tradeTable from '../components/trade-table.js';
import { renderTermGroups } from '../components/strategy-cards.js';

/** Initializes the main Options Dashboard (`index.html`). */
async function initDashboard() {
    const authed = await initAuth();
    if (!authed) return;
    await tradeTable.loadStrategyColumnsConfig();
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

/** Loads latest options strategy results from `/api/results`, groups by term, and injects quotes. */
async function loadOptionsResults() {
    const optionsContainer = document.getElementById('results-container');
    if (!optionsContainer) return;

    resultsFilterBar.resetDashboardFilter('options');

    try {
        const optionResults = await API.get('/api/results');

        optionsContainer.replaceChildren();
        if (!optionResults || optionResults.length === 0) {
            optionsContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">📊</div>No option strategy results yet. Execute a strategy to see results.</div>';
            resultsFilterBar.hideDashboardFilterBar('options');
            updateToggleAllTermsButtonState(optionsContainer);
        } else {
            renderTermGroups(optionsContainer, optionResults);
            tradeTable.fetchAndInjectTodayPerformance(optionsContainer);
            resultsFilterBar.showDashboardFilterBar('options');
        }
    } catch (e) {
        optionsContainer.innerHTML = `<div class="empty-state text-danger">Failed to load results: ${e.message}</div>`;
        resultsFilterBar.hideDashboardFilterBar('options');
        updateToggleAllTermsButtonState(optionsContainer);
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
            executionStream.showErrorPanel(status.alerts);
        }
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || '';
            setDashboardBusy(true);
            executionStream.startTimer(status.startTimeMs);
            executionStream.startPolling(() => {
                setDashboardBusy(false);
                loadOptionsResults();
                showToast('Execution completed!');
            });
        }
    } catch (e) { /* ignore */ }
}

/** Dispatches `/api/execute` for all checked strategy checkboxes. */
async function executeSelected() {
    const checkedStrategies = document.querySelectorAll('#strategy-checkboxes input[type="checkbox"]:checked');
    const strategyIndices = Array.from(checkedStrategies).map(c => parseInt(c.value));
    if (strategyIndices.length === 0) {
        showToast('Select at least one strategy', 'error');
        return;
    }
    try {
        setDashboardBusy(true);
        const res = await API.post('/api/execute', { strategyIndices });
        showToast(res.message);
        executionStream.startTimer(Date.now());
        executionStream.startPolling(() => {
            setDashboardBusy(false);
            loadOptionsResults();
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

export {
    initDashboard,
    loadOptionsStrategies,
    loadOptionsResults,
    checkExecutionStatus,
    executeSelected
};
