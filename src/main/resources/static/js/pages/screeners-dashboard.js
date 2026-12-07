/**
 * @fileoverview Technical Screeners Dashboard Controller (`screeners.html`).
 * Initializes screener checkboxes, loads saved results, and dispatches technical screener executions.
 */

import { registerModuleExports } from '../core/formatters.js';
import { registerActions, setDashboardBusy, showToast } from '../core/dom-actions.js';
import { initAuth, fetchAndRenderMarketStatus, API } from '../core/auth-api.js';
import { startTimer, showErrorPanel, startPolling } from '../core/execution-stream.js';
import { appState } from '../core/state.js';
import { renderDocInfoBtn } from '../components/modals-help.js';
import { showDashboardFilterBar, hideDashboardFilterBar, resetDashboardFilter } from '../components/results-filter-bar.js';
import { buildScreenerCard } from '../components/screener-table.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

/**
 * Initializes the Screeners Dashboard (`screeners.html`).
 *
 * @returns {Promise<void>}
 */
async function initScreenerDashboard() {
    const authed = await initAuth();
    if (!authed) return;
    if (!appState.appConfig) {
        try {
            appState.appConfig = await API.get('/api/config');
        } catch (e) { /* ignore */ }
    }
    await loadScreenerStrategies();
    await loadScreenerResults();
    await checkScreenerExecutionStatus();
    fetchAndRenderMarketStatus();
}

/**
 * Fetches `/api/screeners` and renders selectable technical screener checkboxes.
 *
 * @returns {Promise<void>}
 */
async function loadScreenerStrategies() {
    const screenerContainer = document.getElementById('screener-checkboxes');
    if (!screenerContainer) return;

    try {
        const screeners = await API.get('/api/screeners');
        if (screeners.length === 0) {
            screenerContainer.innerHTML = `<span class="text-muted">No screeners configured</span>`;
        } else {
            screenerContainer.innerHTML = screeners.map(s => {
                const infoBtn = renderDocInfoBtn(s.descriptionFile, s.name, 'margin-left: 4px;');
                return `
                <div class="flex items-center" style="margin-bottom: 8px;">
                    <label class="checkbox-label" style="margin: 0;">
                        <input type="checkbox" value="${s.index}" data-type="screener">
                        <span>${s.name}</span>
                    </label>
                    ${infoBtn}
                </div>`;
            }).join('');
        }
        const badge = document.getElementById('screener-count-badge');
        if (badge) badge.textContent = `(${screeners.length})`;
    } catch (e) {
        screenerContainer.innerHTML = `<span class="text-muted">Failed to load screeners</span>`;
    }
}

/**
 * Loads latest screener results from `/api/results/screeners` and renders cards + filter bar.
 *
 * @returns {Promise<void>}
 */
async function loadScreenerResults() {
    const screenerContainer = document.getElementById('screener-results-container');
    if (!screenerContainer) return;

    getWinOrLocal('resetDashboardFilter', resetDashboardFilter)('screeners');

    try {
        const screenerResults = await API.get('/api/results/screeners').catch(() => []);
        screenerContainer.replaceChildren();
        if (!screenerResults || screenerResults.length === 0) {
            screenerContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">🔎</div>No technical screener results yet. Execute a screener to see results.</div>';
            getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('screeners');
        } else {
            for (const r of screenerResults) {
                screenerContainer.appendChild(buildScreenerCard(r));
            }
            getWinOrLocal('showDashboardFilterBar', showDashboardFilterBar)('screeners');
        }
    } catch (e) {
        screenerContainer.innerHTML = `<div class="empty-state text-danger">Failed to load screener results: ${e.message}</div>`;
        getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('screeners');
    }
}

/**
 * Checks `/api/status` on page load and attaches polling if a screener execution is running.
 *
 * @returns {Promise<void>}
 */
async function checkScreenerExecutionStatus() {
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
                loadScreenerResults();
                showToast('Execution completed!');
            });
        }
    } catch (e) { /* ignore */ }
}

/**
 * Submits selected technical screener indices to `/api/execute`.
 *
 * @returns {Promise<void>}
 */
async function executeScreenersSelected() {
    const checkedScreeners = document.querySelectorAll('#screener-checkboxes input[type="checkbox"]:checked');
    const screenerIndices = Array.from(checkedScreeners).map(c => parseInt(c.value));
    if (screenerIndices.length === 0) {
        showToast('Select at least one screener', 'error');
        return;
    }
    try {
        setDashboardBusy(true);
        const res = await API.post('/api/execute', { strategyIndices: [], screenerIndices });
        showToast(res.message);
        startTimer(Date.now());
        getWinOrLocal('startPolling', startPolling)(() => {
            setDashboardBusy(false);
            loadScreenerResults();
            showToast('Screener execution completed!');
        });
    } catch (e) {
        setDashboardBusy(false);
        showToast(e.message, 'error');
    }
}

registerActions({
    'execute-screeners-selected': () => executeScreenersSelected()
});

const SCREENERS_DASHBOARD_EXPORTS = {
    initScreenerDashboard,
    loadScreenerStrategies,
    loadScreenerResults,
    checkScreenerExecutionStatus,
    executeScreenersSelected
};

registerModuleExports(SCREENERS_DASHBOARD_EXPORTS);

export {
    initScreenerDashboard,
    loadScreenerStrategies,
    loadScreenerResults,
    checkScreenerExecutionStatus,
    executeScreenersSelected
};
