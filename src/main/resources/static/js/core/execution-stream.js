/**
 * @fileoverview Execution Timers, Alert Panel, Cancellation, SSE Stream & Polling Fallback.
 * Tracks live execution elapsed timers, renders dismissible alert banners, and streams
 * status/log events via `/api/events/stream` with automatic 3-second polling fallback.
 */

import { escapeAttr } from './formatters.js';
import { registerActions, showToast } from './dom-actions.js';
import { API } from './auth-api.js';
import { appState } from './state.js';

let timerInterval = null;
let pollInterval = null;
let activeEventStream = null;

/**
 * Starts or restarts the 1-second execution elapsed time counter in `#elapsed-text`.
 *
 * @param {number} startTimeMs - Epoch milliseconds when execution started
 */
function startTimer(startTimeMs) {
    const el = document.getElementById('elapsed-text');
    if (!el) return;
    clearInterval(timerInterval);
    timerInterval = setInterval(() => {
        const elapsed = Math.floor((Date.now() - startTimeMs) / 1000);
        const mins = Math.floor(elapsed / 60);
        const secs = elapsed % 60;
        const taskText = appState.currentExecutionTaskName ? ` — Executing: ${appState.currentExecutionTaskName}` : '';
        el.textContent = `Elapsed: ${mins}m ${secs}s${taskText}`;
    }, 1000);
}

/**
 * Stops the execution elapsed timer interval.
 */
function stopTimer() {
    clearInterval(timerInterval);
}

/**
 * Requests server-side cancellation for the currently running execution job.
 */
async function cancelExecution() {
    try {
        appState.cancellationRequested = true;
        await API.post('/api/cancel');
        showToast('Cancellation requested');
    } catch (e) {
        showToast(e.message, 'error');
    }
}

/**
 * Renders or replaces the fixed top alert panel displaying execution errors and warnings.
 *
 * @param {Array<Object>} alerts - Array of `{ severity, source, message, timestamp }` alerts
 */
function showErrorPanel(alerts) {
    if (!alerts || alerts.length === 0) return;

    const existingPanel = document.getElementById('error-panel');
    if (existingPanel) existingPanel.remove();

    const panel = document.createElement('div');
    panel.id = 'error-panel';
    panel.className = 'error-panel';

    const header = document.createElement('div');
    header.className = 'error-panel-header';

    const errorCount = alerts.filter(a => a.severity === 'ERROR').length;
    const warnCount = alerts.filter(a => a.severity === 'WARNING').length;
    const countParts = [];
    if (errorCount > 0) countParts.push(`${errorCount} error${errorCount > 1 ? 's' : ''}`);
    if (warnCount > 0) countParts.push(`${warnCount} warning${warnCount > 1 ? 's' : ''}`);

    header.innerHTML = `
        <div class="error-panel-title">
            <span class="error-panel-icon">⚠️</span>
            <strong>Execution Alerts</strong>
            <span class="error-panel-count">${countParts.join(', ')}</span>
        </div>
        <button class="error-panel-dismiss-all" data-action="dismiss-error-panel" title="Dismiss All">Dismiss All ✕</button>`;
    panel.appendChild(header);

    const list = document.createElement('div');
    list.className = 'error-panel-list';

    alerts.forEach((alert, idx) => {
        const item = document.createElement('div');
        item.className = `error-panel-item error-panel-item-${alert.severity.toLowerCase()}`;
        item.dataset.index = idx;

        const icon = alert.severity === 'ERROR' ? '🔴' : '🟡';
        const timeStr = new Date(alert.timestamp).toLocaleTimeString();

        item.innerHTML = `
            <span class="error-item-icon">${icon}</span>
            <span class="error-item-source">${escapeAttr(alert.source)}</span>
            <span class="error-item-message">${escapeAttr(alert.message)}</span>
            <span class="error-item-time">${timeStr}</span>
            <button class="error-item-dismiss" data-action="dismiss-single-alert" title="Dismiss">✕</button>`;
        list.appendChild(item);
    });

    panel.appendChild(list);
    document.body.prepend(panel);
}

/**
 * Removes the execution alert panel from the DOM and clears alerts server-side.
 *
 * @returns {Promise<void>}
 */
async function dismissErrorPanel() {
    const panel = document.getElementById('error-panel');
    if (panel) panel.remove();
    try {
        await API.post('/api/clear-errors');
    } catch (e) { /* ignore */ }
}

/**
 * Dismisses a single alert item row and updates remaining severity counts (or removes the panel).
 *
 * @param {HTMLElement} btn - Dismiss button inside `.error-panel-item`
 */
function dismissSingleAlert(btn) {
    const item = btn.closest('.error-panel-item');
    if (item) item.remove();

    const panel = document.getElementById('error-panel');
    if (panel) {
        const remaining = panel.querySelectorAll('.error-panel-item');
        if (remaining.length === 0) {
            dismissErrorPanel();
        } else {
            const errors = panel.querySelectorAll('.error-panel-item-error').length;
            const warnings = panel.querySelectorAll('.error-panel-item-warning').length;
            const parts = [];
            if (errors > 0) parts.push(`${errors} error${errors > 1 ? 's' : ''}`);
            if (warnings > 0) parts.push(`${warnings} warning${warnings > 1 ? 's' : ''}`);
            const countEl = panel.querySelector('.error-panel-count');
            if (countEl) countEl.textContent = parts.join(', ');
        }
    }
}

/**
 * Parses buffered SSE text frames and dispatches complete events.
 * Returns any incomplete trailing frame remainder for subsequent stream reads.
 *
 * @param {string} buffer - Accumulated SSE UTF-8 chunk buffer
 * @param {Function} onEvent - Callback receiving `(eventName, parsedData)`
 * @returns {string} incomplete trailing frame buffer
 */
function parseSseFrames(buffer, onEvent) {
    const normalized = buffer.replace(/\r\n/g, '\n');
    const frames = normalized.split('\n\n');
    const remainder = frames.pop();

    for (const frame of frames) {
        if (!frame.trim()) continue;
        let eventName = 'message';
        const dataLines = [];
        for (const line of frame.split('\n')) {
            if (line.startsWith(':')) continue;
            if (line.startsWith('event:')) {
                eventName = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
                dataLines.push(line.slice(5).trimStart());
            }
        }
        if (dataLines.length === 0) continue;
        const rawData = dataLines.join('\n');
        let parsed = rawData;
        try {
            parsed = JSON.parse(rawData);
        } catch (e) {
            // Keep raw text if frame payload is not JSON
        }
        if (onEvent) onEvent(eventName, parsed);
    }
    return remainder;
}

/**
 * Opens an authenticated Server-Sent Events stream against `/api/events/stream`.
 * Reuses a single streaming `TextDecoder` with `{ stream: true }` + final flush so
 * split multi-byte UTF-8 sequences reassemble cleanly. Calls `onFallback` when streaming
 * is unsupported or the connection closes unexpectedly.
 *
 * @param {Object} [handlers] - Stream event callbacks `{ onStatus, onLogs, onFallback }`
 * @returns {{ close: Function }|null} stream handle or null if streaming is unsupported
 */
function openEventStream({ onStatus, onLogs, onFallback } = {}) {
    if (typeof fetch !== 'function' || typeof TextDecoder === 'undefined' || typeof AbortController === 'undefined') {
        if (onFallback) onFallback();
        return null;
    }

    const controller = new AbortController();
    let closed = false;
    const close = () => {
        if (closed) return;
        closed = true;
        controller.abort();
    };

    const headers = { 'Accept': 'text/event-stream' };
    if (API && API._accessToken) {
        headers['Authorization'] = `Bearer ${API._accessToken}`;
    }

    (async () => {
        try {
            const response = await fetch('/api/events/stream', {
                method: 'GET',
                headers,
                signal: controller.signal
            });
            if (!response || !response.ok || !response.body || typeof response.body.getReader !== 'function') {
                if (!closed && onFallback) onFallback();
                return;
            }

            const reader = response.body.getReader();
            const decoder = new TextDecoder();
            let buffer = '';

            while (!closed) {
                const { value, done } = await reader.read();
                if (done) break;
                buffer += decoder.decode(value, { stream: true });
                buffer = parseSseFrames(buffer, (eventName, data) => {
                    if (eventName === 'status' && onStatus) onStatus(data);
                    else if (eventName === 'logs' && onLogs) onLogs(data);
                });
            }
            buffer += decoder.decode();
            parseSseFrames(buffer + '\n\n', (eventName, data) => {
                if (eventName === 'status' && onStatus) onStatus(data);
                else if (eventName === 'logs' && onLogs) onLogs(data);
            });
            if (!closed && onFallback) onFallback();
        } catch (err) {
            if (!closed && onFallback) onFallback();
        }
    })();

    return { close };
}

/**
 * Processes an execution status snapshot, updating alerts and settling polling on completion.
 *
 * @param {Object} status - Execution status DTO
 * @param {Function} [onComplete] - Callback invoked once `status.running` becomes false
 * @returns {Object|undefined} resolved API client reference
 */
function handleExecutionStatusUpdate(status, onComplete) {
    if (!status) return;
    if (!status.running) {
        appState.currentExecutionTaskName = '';
        stopPolling();
        stopTimer();
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (onComplete) onComplete(status);
    } else {
        appState.currentExecutionTaskName = status.currentTask || '';
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
    }
    return API;
}

/**
 * Starts the 3-second `/api/status` polling fallback when SSE streaming cannot sustain a connection.
 *
 * @param {Function} onComplete - Callback invoked upon execution completion
 */
function startPollingFallback(onComplete) {
    clearInterval(pollInterval);
    pollInterval = setInterval(async () => {
        try {
            const status = await API.get('/api/status');
            handleExecutionStatusUpdate(status, onComplete);
        } catch (e) {
            clearInterval(pollInterval);
        }
    }, 3000);
}

/**
 * Stops active polling intervals and closes any open SSE event stream.
 */
function stopPolling() {
    clearInterval(pollInterval);
    pollInterval = null;
    if (activeEventStream) {
        activeEventStream.close();
        activeEventStream = null;
    }
}

/**
 * Begins listening for execution completion over SSE, falling back to HTTP polling if needed.
 *
 * @param {Function} onComplete - Callback invoked with final status when execution ends
 */
function startPolling(onComplete) {
    stopPolling();
    const canStream = typeof fetch === 'function'
        && typeof ReadableStream !== 'undefined'
        && typeof TextDecoder !== 'undefined';

    if (canStream) {
        let settled = false;
        activeEventStream = openEventStream({
            onStatus: (status) => {
                if (status && !status.running) settled = true;
                handleExecutionStatusUpdate(status, onComplete);
            },
            onFallback: () => {
                if (!settled && !pollInterval) {
                    startPollingFallback(onComplete);
                }
            }
        });
        if (activeEventStream) return;
    }

    startPollingFallback(onComplete);
}

/**
 * Returns a Promise that resolves with final execution status once monitoring completes.
 *
 * @param {number} [delayMs=300] - Initial delay before connecting stream/poll loop
 * @returns {Promise<Object>} resolved final status payload
 */
function pollUntilComplete(delayMs = 300) {
    return new Promise((resolve) => {
        setTimeout(() => {
            startPolling((status) => {
                resolve(status);
            });
        }, delayMs);
    });
}

/**
 * Checks `/api/status` on page load, displays any alerts, and attaches timer/polling when a job is active.
 *
 * @param {Object} opts - Status sync callbacks
 * @param {Function} [opts.beforeCheckFn] - Optional guard returning false to skip checking
 * @param {Function} [opts.onRunning] - Invoked with the status payload when an execution is running
 * @param {Function} opts.onComplete - Invoked after polling completes and the timer stops
 * @param {string} [opts.completeToast] - Optional toast message displayed upon completion
 * @returns {Promise<void>}
 */
async function syncActiveExecutionStatus({ beforeCheckFn = null, onRunning = null, onComplete, completeToast = '' } = {}) {
    try {
        if (beforeCheckFn && !beforeCheckFn()) return;
        const status = await API.get('/api/status');
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || '';
            if (onRunning) onRunning(status);
            startTimer(status.startTimeMs);
            startPolling(() => {
                stopTimer();
                if (onComplete) onComplete();
                if (completeToast) showToast(completeToast);
            });
        }
    } catch (e) { /* ignore */ }
}

/**
 * Stops both active execution polling/SSE streams and elapsed timers (test cleanup hook).
 */
function resetPollingAndStreams() {
    stopPolling();
    stopTimer();
}

registerActions({
    'dismiss-error-panel': () => dismissErrorPanel(),
    'dismiss-single-alert': (el) => dismissSingleAlert(el),
    'cancel-execution': () => cancelExecution()
});

export {
    startTimer, stopTimer, cancelExecution, showErrorPanel, dismissErrorPanel, dismissSingleAlert,
    parseSseFrames, openEventStream, stopPolling, startPolling, pollUntilComplete,
    syncActiveExecutionStatus, resetPollingAndStreams
};
