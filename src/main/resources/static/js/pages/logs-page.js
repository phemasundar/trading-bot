/**
 * @fileoverview Execution Filter Logs Viewer (`logs.html`).
 * Renders strategy/symbol/expiry filter funnel counts, sorting controls, and live SSE/polling updates.
 */

import { registerActions, showToast } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import * as executionStream from '../core/execution-stream.js';
import { appState } from '../core/state.js';
import { renderLogGroups, toggleLogGroup, focusSymbol } from '../components/log-tree-renderer.js';

let _logsPollInterval = null;
let _logsEventStream = null;
let currentLogsData = [];

/** Toggles sort column/direction for filter log tables and re-renders grouped logs. */
function handleLogSort(column, event) {
    if (event) event.stopPropagation();
    if (appState.logSortColumn === column) {
        if (appState.logSortAsc) {
            appState.logSortAsc = false;
        } else {
            appState.logSortColumn = null;
            appState.logSortAsc = true;
        }
    } else {
        appState.logSortColumn = column;
        appState.logSortAsc = true;
    }
    const container = document.getElementById('logsContainer');
    if (container && currentLogsData.length > 0) {
        renderLogGroups(currentLogsData, container);
    }
};

/** Initializes the execution logs page and starts SSE/polling log listeners. */
async function initLogsPage() {
    await loadLogs();
    startLogPolling();
}

/** Updates execution status badge and top alert panel from streamed or polled status updates. */
function applyLogStatusUpdate(status) {
    const badge = document.getElementById('executionBadge');
    const label = document.getElementById('badgeLabel');
    if (status && status.running) {
        if (badge) badge.classList.remove('hidden');
        if (label) label.textContent = status.currentTask || 'Running...';
    } else if (badge) {
        badge.classList.add('hidden');
    }
    if (status && status.alerts && status.alerts.length > 0) {
        executionStream.showErrorPanel(status.alerts);
    }
}

/** Stops active log polling intervals and closes any active log SSE stream. */
function stopLogPolling() {
    clearInterval(_logsPollInterval);
    _logsPollInterval = null;
    if (_logsEventStream) {
        _logsEventStream.close();
        _logsEventStream = null;
    }
}

/** Starts 3-second polling fallback for execution logs when SSE streaming is unavailable. */
function startLogPollingFallback() {
    clearInterval(_logsPollInterval);
    _logsPollInterval = setInterval(async () => {
        try {
            const status = await API.get('/api/status');
            applyLogStatusUpdate(status);
            if (status.running) {
                await loadLogs();
            }
        } catch (e) { /* ignore */ }
    }, 3000);
}

/** Connects SSE `/api/events/stream` for real-time execution logs, falling back to polling. */
function startLogPolling() {
    stopLogPolling();
    const canStream = typeof executionStream.openEventStream === 'function'
        && typeof fetch === 'function'
        && typeof ReadableStream !== 'undefined'
        && typeof TextDecoder !== 'undefined';

    if (canStream) {
        _logsEventStream = executionStream.openEventStream({
            onStatus: (status) => {
                applyLogStatusUpdate(status);
            },
            onLogs: () => {
                loadLogs();
            },
            onFallback: () => {
                if (!_logsPollInterval) {
                    startLogPollingFallback();
                }
            }
        });
        if (_logsEventStream) return;
    }
    startLogPollingFallback();
}

/**
 * Fetches `/api/filter-logs` and renders the grouped log tree, or shows the empty state / an error message.
 *
 * @returns {Promise<void>}
 */
async function loadLogs() {
    const container = document.getElementById('logsContainer');
    const empty = document.getElementById('logsEmpty');
    if (!container) return;
    try {
        const logs = await API.get('/api/filter-logs');
        currentLogsData = logs || [];
        if (currentLogsData.length === 0) {
            container.replaceChildren();
            if (empty) empty.style.display = 'flex';
            return;
        }
        if (empty) empty.style.display = 'none';
        renderLogGroups(currentLogsData, container);
    } catch (e) {
        container.innerHTML = '<div class="empty-state text-danger">Failed to load logs: ' + e.message + '</div>';
    }
}

/**
 * Clears server-side filter logs via `/api/filter-logs/clear`, reloads the view and shows a toast with the outcome.
 *
 * @returns {Promise<void>}
 */
async function clearLogs() {
    try {
        await API.post('/api/filter-logs/clear');
        await loadLogs();
        showToast('Logs cleared.');
    } catch (e) {
        showToast('Failed to clear logs: ' + e.message, 'error');
    }
}

registerActions({
    'focus-log-symbol': (el) => focusSymbol(el.dataset.stratSlug, el.dataset.symSlug),
    'toggle-log-group': (el) => toggleLogGroup(el.dataset.groupId),
    'handle-log-sort': (el, e) => handleLogSort(el.dataset.col, e),
    'load-logs': () => loadLogs(),
    'clear-logs': () => clearLogs()
});

export {
    handleLogSort,
    initLogsPage,
    startLogPolling,
    stopLogPolling,
    loadLogs,
    clearLogs
};
