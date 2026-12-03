/**
 * Trading Bot — Authentication & API Client
 * Supabase auth initialization, REST API client helper, timers, error panel, and SSE streaming.
 */

import { registerModuleExports, registerActions, escapeAttr, showToast } from './utils.js';
import { appState, uiHooks } from './state.js';

let _supabaseClient = null;

const isJsdom = typeof navigator !== 'undefined' && navigator.userAgent && navigator.userAgent.includes('jsdom');

/**
 * Normalizes a URL path for consistent RBAC route guarding and nav-link matching.
 * Handles trailing slashes, leading slashes, .html extensions, index/root mapping,
 * and strips query parameters or hash fragments.
 * Example: '/screeners.html' -> '/screeners', 'config' -> '/config', '/' or '/index.html' -> '/'
 */
function normalizePath(p) {
    if (!p) return '/';
    let s = String(p).trim().split('?')[0].split('#')[0];
    if (!s.startsWith('/')) s = '/' + s;
    if (s.length > 1 && s.endsWith('/')) s = s.slice(0, -1);
    if (s.toLowerCase().endsWith('.html')) s = s.slice(0, -5);
    if (s.toLowerCase() === '/index' || s === '') return '/';
    return s.toLowerCase();
}

/**
 * Checks whether a given path or link href is allowed for a user based on the allowedPages list.
 * Root ('/') and '/login' are always accessible to prevent user lockout.
 */
function isPathAllowed(path, allowedPages) {
    if (!path || path === '#' || path.startsWith('javascript:')) return true;
    const normalizedTarget = normalizePath(path);
    if (normalizedTarget === '/' || normalizedTarget === '/login') return true;

    const list = Array.isArray(allowedPages) ? allowedPages : ['/', '/screeners.html'];
    const normalizedAllowed = list.map(p => normalizePath(p));
    return normalizedAllowed.includes(normalizedTarget);
}

/**
 * Initializes the Supabase client for authentication and guards protected pages.
 */
async function initAuth() {
    try {
        const res = await fetch('/api/auth/config');

        const config = await res.json();
        _supabaseClient = supabase.createClient(config.supabaseUrl, config.supabaseAnonKey);

        const { data: { session } } = await _supabaseClient.auth.getSession();
        if (!session) {
            if (!isJsdom && window.location) window.location.href = '/login.html';
            return false;
        }

        // Set the token on the API object
        API._accessToken = session.access_token;

        // Fetch user role and allowed pages from backend
        try {
            const roleRes = await API.get('/api/auth/role');
            appState.userRole = roleRes.role || 'ADMIN';
            appState.allowedPages = roleRes.allowedPages || [];
            if (typeof sessionStorage !== 'undefined') {
                sessionStorage.setItem('userRole', appState.userRole);
                sessionStorage.setItem('allowedPages', JSON.stringify(appState.allowedPages));
            }
        } catch (e) {
            console.warn('Role fetch failed, defaulting to ADMIN:', e);
            appState.userRole = 'ADMIN';
            appState.allowedPages = [];
        }

        if (appState.userRole === 'ADMIN') {
            if (typeof document !== 'undefined' && document.documentElement) {
                document.documentElement.removeAttribute('data-user-role');
            }
            const earlyStyle = typeof document !== 'undefined' && document.getElementById('rbac-early-style');
            if (earlyStyle) earlyStyle.remove();
        }

        // Enforce page access for READONLY users
        if (appState.userRole === 'READONLY') {
            const currentPage = window.location.pathname;
            if (!isPathAllowed(currentPage, appState.allowedPages)) {
                console.warn(`[RBAC] Access denied to ${currentPage} for READONLY role. Redirecting to home.`);
                if (!isJsdom && window.location) window.location.href = '/';
                return false;
            }
        }

        // Listen for auth state changes (auto-refresh, sign out)
        _supabaseClient.auth.onAuthStateChange((event, session) => {
            if (event === 'SIGNED_OUT' || !session) {
                if (!isJsdom && window.location) window.location.href = '/login.html';
            } else if (event === 'TOKEN_REFRESHED' && session) {
                API._accessToken = session.access_token;
            }
        });

        // Inject user info + logout into the sidebar
        injectUserInfo(session.user);

        // Apply read-only restrictions
        if (appState.userRole === 'READONLY') {
            applyReadOnlyRestrictions();
        }

        // Hide the auth loading overlay if present (e.g. logs.html)
        const authOverlay = document.getElementById('authLoading');
        if (authOverlay) authOverlay.style.display = 'none';

        return true;
    } catch (e) {
        console.error('Auth initialization failed:', e);
        if (!isJsdom && window.location) window.location.href = '/login.html';
        return false;
    }
}

/**
 * Injects a user info row and logout link into the sidebar.
 */
function injectUserInfo(user) {
    const sidebar = document.querySelector('.sidebar');
    if (!sidebar || sidebar.querySelector('.user-info')) return;
    if (sidebar.hasAttribute('data-sidebar') && !sidebar.querySelector('.sidebar-brand') && typeof renderAppSidebar === 'function') {
        renderAppSidebar(sidebar);
    }

    const email = user?.email || '';
    const avatar = user?.user_metadata?.avatar_url || '';
    const name = user?.user_metadata?.full_name || email?.split('@')[0] || 'User';

    const userDiv = document.createElement('div');
    userDiv.className = 'user-info';
    userDiv.innerHTML = avatar
        ? `<img class="user-avatar" src="${avatar}" alt="" referrerpolicy="no-referrer"><span title="${email}">${name}</span>`
        : `<span title="${email}">👤 ${name}</span>`;

    const brand = sidebar.querySelector('.sidebar-brand');
    if (brand) brand.after(userDiv);

    // Inject read-only badge if applicable
    if (appState.userRole === 'READONLY') {
        const badge = document.createElement('span');
        badge.className = 'role-badge readonly';
        badge.textContent = 'Read Only';
        userDiv.appendChild(badge);
    }

    const logoutLink = document.createElement('a');
    logoutLink.href = '#';
    logoutLink.className = 'nav-link nav-link-logout';
    logoutLink.innerHTML = '<span class="nav-icon">🚪</span><span>Sign Out</span>';
    logoutLink.onclick = async (e) => {
        e.preventDefault();
        await logout();
    };
    sidebar.appendChild(logoutLink);
}

/**
 * Signs the user out and redirects to the login page.
 */
async function logout() {
    localStorage.removeItem('authRedirectReason');
    if (typeof sessionStorage !== 'undefined') {
        sessionStorage.removeItem('userRole');
        sessionStorage.removeItem('allowedPages');
    }
    if (_supabaseClient) {
        await _supabaseClient.auth.signOut();
    }
    if (!isJsdom && window.location) window.location.href = '/login.html';
}

/**
 * Applies UI restrictions for read-only users: hides admin-only elements
 * and dynamically displays or hides sidebar navigation based on allowed pages.
 */
function applyReadOnlyRestrictions() {
    if (typeof document !== 'undefined' && document.documentElement) {
        document.documentElement.setAttribute('data-user-role', 'READONLY');
    }

    // Hide admin-only elements
    document.querySelectorAll('[data-admin-only]').forEach(el => el.style.display = 'none');

    // Restrict sidebar navigation to allowed pages
    document.querySelectorAll('.sidebar .nav-link').forEach(link => {
        if (link.classList.contains('nav-link-logout')) return;
        const href = link.getAttribute('href');
        const allowed = isPathAllowed(href, appState.allowedPages);
        link.style.display = allowed ? '' : 'none';
    });

    // Hide sidebar section titles that have no visible links, show sections that do
    document.querySelectorAll('.sidebar .sidebar-section').forEach(section => {
        const links = section.querySelectorAll('.nav-link:not(.nav-link-logout)');
        const hasVisible = Array.from(links).some(link => isPathAllowed(link.getAttribute('href'), appState.allowedPages));
        section.style.display = hasVisible ? '' : 'none';
    });
}

/** Returns true if the current user has read-only access. */
function isReadOnly() {
    return appState.userRole === 'READONLY';
}

// ── API Client ──

const API = {
    _accessToken: null,

    async request(method, path, body) {
        const opts = {
            method,
            headers: { 'Content-Type': 'application/json' }
        };
        if (this._accessToken) {
            opts.headers['Authorization'] = `Bearer ${this._accessToken}`;
        }
        if (body) {
            opts.body = JSON.stringify(body);
        }
        const res = await fetch(path, opts);
        if (res.status === 401 || res.status === 403) {
            let errorMessage = res.status === 403 ? 'User not authorized.' : 'Session expired. Please sign in again.';
            try {
                const errorData = await res.json();
                if (errorData && errorData.error) {
                    errorMessage = errorData.error;
                }
            } catch(e) {}

            // If it's a read-only permission rejection on a mutating action, do not sign out or redirect
            if (res.status === 403 && errorMessage.toLowerCase().includes('read-only')) {
                throw new Error(errorMessage);
            }

            try { 
                if (_supabaseClient) await _supabaseClient.auth.signOut(); 
            } catch(e) {}
            
            localStorage.setItem('authError', errorMessage);
            window.location.href = '/login.html';
            throw new Error('Unauthorized');
        }
        if (res.status === 503) {
            throw new Error('Service unavailable');
        }
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.error || data.message || 'Request failed');
        return data;
    },

    get(path) { return this.request('GET', path); },
    post(path, body) { return this.request('POST', path, body); },
    delete(path) { return this.request('DELETE', path); }
};

/**
 * Fetches live equity & options market session hours and renders header status badges.
 */
async function fetchAndRenderMarketStatus() {
    const mainContent = document.querySelector('.main-content');
    if (!mainContent) return;

    let statusContainer = document.querySelector('.market-status-container');
    if (!statusContainer) {
        statusContainer = document.createElement('div');
        statusContainer.className = 'market-status-container flex gap-sm';
        const subtitle = mainContent.querySelector('.page-subtitle');
        if (subtitle && subtitle.nextSibling) {
            mainContent.insertBefore(statusContainer, subtitle.nextSibling);
        } else if (subtitle) {
            mainContent.appendChild(statusContainer);
        } else {
            mainContent.insertBefore(statusContainer, mainContent.firstChild);
        }
    }

    function statusColor(s) {
        if (s === 'OPEN') return 'var(--success)';
        if (s === 'PRE_MARKET' || s === 'POST_MARKET') return '#f5a623';
        return 'var(--text-muted)';
    }

    function statusLabel(s) {
        if (s === 'PRE_MARKET') return 'PRE MARKET';
        if (s === 'POST_MARKET') return 'POST MARKET';
        return s;
    }

    try {
        const data = await API.get('/api/market-status');
        const eq = data.equityStatus || 'CLOSED';
        const opt = data.optionsStatus || 'CLOSED';
        const equityColor = statusColor(eq);
        const optionsColor = statusColor(opt);

        statusContainer.innerHTML = `
            <span class="status-badge" style="border: 1px solid var(--border); color: ${equityColor}">
                <span class="status-dot" style="background:${equityColor};"></span>
                Equity: ${statusLabel(eq)}
            </span>
            <span class="status-badge" style="border: 1px solid var(--border); color: ${optionsColor}">
                <span class="status-dot" style="background:${optionsColor};"></span>
                Options: ${statusLabel(opt)}
            </span>
        `;
    } catch (e) {
        statusContainer.innerHTML = `<span class="status-badge" style="color: var(--text-muted); border: 1px solid var(--border)">Market Status Offline</span>`;
        console.error('Could not fetch market status', e);
        const checkFn = (typeof window !== 'undefined' && typeof window.checkExecutionStatus === 'function')
            ? window.checkExecutionStatus
            : uiHooks.checkExecutionStatus;
        if (checkFn) checkFn();
    }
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

let _loginClient = null;

function showLoginError(msg) {
    const el = document.getElementById('login-error');
    if (!el) return;
    el.textContent = msg;
    el.style.display = 'block';
}

function showLoginLoading(show, text = 'Signing in...') {
    const loadingEl = document.getElementById('login-loading');
    const buttonsEl = document.getElementById('login-buttons');
    if (loadingEl) loadingEl.style.display = show ? 'flex' : 'none';
    if (buttonsEl) buttonsEl.style.display = show ? 'none' : 'flex';
    if (show) {
        const textEl = document.getElementById('login-loading-text');
        if (textEl) textEl.textContent = text;
    }
}

async function verifyLoginAccess(token) {
    showLoginLoading(true);
    try {
        const res = await fetch('/api/status', {
            headers: { 'Authorization': `Bearer ${token}` }
        });
        if (res.ok) {
            window.location.href = '/';
            return;
        }
        const data = res.status === 403 ? await res.json().catch(() => ({})) : null;
        try { if (_loginClient) await _loginClient.auth.signOut(); } catch (e) {}
        localStorage.clear();
        sessionStorage.clear();
        showLoginError(res.status === 403
            ? (data && data.error) || 'You are not authorized to access this application.'
            : 'Authentication failed. The token is invalid or expired.');
        showLoginLoading(false);
    } catch (e) {
        showLoginError('Network error. Could not verify authentication.');
        try { if (_loginClient) await _loginClient.auth.signOut(); } catch (err) {}
        localStorage.clear();
        sessionStorage.clear();
        showLoginLoading(false);
    }
}

async function signInWithOAuthProvider(provider) {
    if (!_loginClient) return showLoginError('Auth not initialized. Please refresh.');
    showLoginLoading(true);
    const { error } = await _loginClient.auth.signInWithOAuth({
        provider,
        options: { redirectTo: window.location.origin + '/login.html' }
    });
    if (error) {
        showLoginError(error.message);
        showLoginLoading(false);
    }
}

function signInWithGoogle() { return signInWithOAuthProvider('google'); }
function signInWithApple() { return signInWithOAuthProvider('apple'); }

/**
 * Initializes the login page Supabase client, checks existing sessions, and hooks OAuth callbacks.
 */
async function initLoginPage() {
    const authError = localStorage.getItem('authError');
    if (authError) {
        showLoginError(authError);
        localStorage.removeItem('authError');
    }
    try {
        const res = await fetch('/api/auth/config');
        if (!res.ok) throw new Error('Failed to fetch auth config');
        const config = await res.json();
        _loginClient = supabase.createClient(config.supabaseUrl, config.supabaseAnonKey);

        const { data: { session } } = await _loginClient.auth.getSession();
        if (session) {
            window.location.href = '/';
            return;
        }
        _loginClient.auth.onAuthStateChange((event, newSession) => {
            if (event === 'SIGNED_IN' && newSession) {
                verifyLoginAccess(newSession.access_token);
            }
        });
        showLoginLoading(false);
    } catch (e) {
        showLoginError('Failed to initialize authentication. Try refreshing.');
        console.error('Auth init failed:', e);
        showLoginLoading(false);
    }
}

// ── Timers, Error Panel & SSE / Polling Helpers ──
let timerInterval = null;
let pollInterval = null;
let activeEventStream = null;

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

function stopTimer() {
    clearInterval(timerInterval);
}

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
        <button class="error-panel-dismiss-all" data-action="dismiss-error-panel" title="Dismiss All">Dismiss All ✕</button>
    `;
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
            <button class="error-item-dismiss" data-action="dismiss-single-alert" title="Dismiss">✕</button>
        `;
        list.appendChild(item);
    });

    panel.appendChild(list);
    document.body.prepend(panel);
}

async function dismissErrorPanel() {
    const panel = document.getElementById('error-panel');
    if (panel) panel.remove();
    try {
        await API.post('/api/clear-errors');
    } catch (e) { /* ignore */ }
}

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

function dismissAllAlerts() {
    dismissErrorPanel();
}

/**
 * Parses buffered SSE text frames and dispatches complete events.
 * Returns any incomplete trailing frame remainder for subsequent stream reads.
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
    const apiClient = (typeof window !== 'undefined' && window.API) ? window.API : API;
    if (apiClient && apiClient._accessToken) {
        headers['Authorization'] = `Bearer ${apiClient._accessToken}`;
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

function handleExecutionStatusUpdate(status, onComplete) {
    if (!status) return;
    const apiClient = (typeof window !== 'undefined' && window.API) ? window.API : API;
    if (!status.running) {
        appState.currentExecutionTaskName = "";
        stopPolling();
        stopTimer();
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (onComplete) onComplete(status);
    } else {
        appState.currentExecutionTaskName = status.currentTask || "";
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
    }
    return apiClient;
}

function startPollingFallback(onComplete) {
    clearInterval(pollInterval);
    const apiClient = (typeof window !== 'undefined' && window.API) ? window.API : API;
    pollInterval = setInterval(async () => {
        try {
            const status = await apiClient.get('/api/status');
            handleExecutionStatusUpdate(status, onComplete);
        } catch (e) {
            clearInterval(pollInterval);
        }
    }, 3000);
}

function stopPolling() {
    clearInterval(pollInterval);
    pollInterval = null;
    if (activeEventStream) {
        activeEventStream.close();
        activeEventStream = null;
    }
}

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

function pollUntilComplete(delayMs = 300) {
    return new Promise((resolve) => {
        setTimeout(() => {
            startPolling((status) => {
                resolve(status);
            });
        }, delayMs);
    });
}

function resetPollingAndStreams() {
    stopPolling();
    stopTimer();
}

registerActions({
    'cancel-execution': () => cancelExecution(),
    'dismiss-error-panel': () => dismissErrorPanel(),
    'dismiss-single-alert': (el) => dismissSingleAlert(el),
    'sign-in-google': () => signInWithGoogle(),
    'sign-in-apple': () => signInWithApple()
});

const AUTH_API_EXPORTS = {
    initAuth, injectUserInfo, applyReadOnlyRestrictions, isReadOnly, logout, normalizePath, isPathAllowed,
    fetchAndRenderMarketStatus, cancelExecution, initLoginPage, verifyLoginAccess, signInWithGoogle, signInWithApple,
    showLoginError, showLoginLoading, API, startTimer, stopTimer, showErrorPanel, dismissErrorPanel,
    dismissSingleAlert, dismissAllAlerts, parseSseFrames, openEventStream, stopPolling, startPolling, pollUntilComplete, resetPollingAndStreams
};

registerModuleExports(AUTH_API_EXPORTS);

export {
    initAuth, injectUserInfo, applyReadOnlyRestrictions, isReadOnly, logout, normalizePath, isPathAllowed,
    fetchAndRenderMarketStatus, cancelExecution, initLoginPage, verifyLoginAccess, signInWithGoogle, signInWithApple,
    showLoginError, showLoginLoading, API, startTimer, stopTimer, showErrorPanel, dismissErrorPanel,
    dismissSingleAlert, dismissAllAlerts, parseSseFrames, openEventStream, stopPolling, startPolling, pollUntilComplete, resetPollingAndStreams
};
