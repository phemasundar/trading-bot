/**
 * @fileoverview Authentication, RBAC Navigation Guards & Authenticated REST API Client.
 * Manages Supabase Auth OAuth sessions, read-only role restrictions, market session badges, and `/api/*` requests.
 */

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

        API._accessToken = session.access_token;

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

        if (appState.userRole === 'READONLY') {
            const currentPage = window.location.pathname;
            if (!isPathAllowed(currentPage, appState.allowedPages)) {
                console.warn(`[RBAC] Access denied to ${currentPage} for READONLY role. Redirecting to home.`);
                if (!isJsdom && window.location) window.location.href = '/';
                return false;
            }
        }

        _supabaseClient.auth.onAuthStateChange((event, session) => {
            if (event === 'SIGNED_OUT' || !session) {
                if (!isJsdom && window.location) window.location.href = '/login.html';
            } else if (event === 'TOKEN_REFRESHED' && session) {
                API._accessToken = session.access_token;
            }
        });

        injectUserInfo(session.user);

        if (appState.userRole === 'READONLY') {
            applyReadOnlyRestrictions();
        }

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
    if (sidebar.hasAttribute('data-sidebar') && !sidebar.querySelector('.sidebar-brand')
        && typeof window !== 'undefined' && window.TradingBotTheme
        && typeof window.TradingBotTheme.renderAppSidebar === 'function') {
        window.TradingBotTheme.renderAppSidebar(sidebar);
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

    document.querySelectorAll('[data-admin-only]').forEach(el => el.style.display = 'none');

    document.querySelectorAll('.sidebar .nav-link').forEach(link => {
        if (link.classList.contains('nav-link-logout')) return;
        const href = link.getAttribute('href');
        const allowed = isPathAllowed(href, appState.allowedPages);
        link.style.display = allowed ? '' : 'none';
    });

    document.querySelectorAll('.sidebar .sidebar-section').forEach(section => {
        const links = section.querySelectorAll('.nav-link:not(.nav-link-logout)');
        const hasVisible = Array.from(links).some(link => isPathAllowed(link.getAttribute('href'), appState.allowedPages));
        section.style.display = hasVisible ? '' : 'none';
    });

    document.querySelectorAll('.mobile-bottom-nav a.mobile-nav-item').forEach(link => {
        const href = link.getAttribute('href');
        const allowed = isPathAllowed(href, appState.allowedPages);
        link.style.display = allowed ? '' : 'none';
    });
}

/** Returns true if the current user has read-only access. */
function isReadOnly() {
    return appState.userRole === 'READONLY';
}

// ── API Client ──

/**
 * Authenticated JSON HTTP client for backend `/api/*` endpoints.
 */
const API = {
    _accessToken: null,

    /**
     * Executes a JSON `fetch` request, attaching the bearer token when present.
     * On `401`/`403`, throws directly for read-only denials; otherwise signs out and redirects to `/login.html`.
     * Throws `'Service unavailable'` on `503` and the server error message for other non-OK statuses.
     *
     * @param {string} method - HTTP method (`GET`, `POST`, `DELETE`, etc.).
     * @param {string} path - Relative API URL path.
     * @param {object} [body] - Optional JSON request payload.
     * @returns {Promise<any>} Parsed JSON response body (or `{}` if empty/non-JSON).
     */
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
            } catch (e) {}

            if (res.status === 403 && errorMessage.toLowerCase().includes('read-only')) {
                throw new Error(errorMessage);
            }

            try {
                if (_supabaseClient) await _supabaseClient.auth.signOut();
            } catch (e) {}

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

    /** Performs an authenticated `GET` request to `path`. */
    get(path) { return this.request('GET', path); },
    /** Performs an authenticated `POST` request to `path` with JSON `body`. */
    post(path, body) { return this.request('POST', path, body); },
    /** Performs an authenticated `DELETE` request to `path`. */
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
        if (typeof uiHooks.checkExecutionStatus === 'function') {
            uiHooks.checkExecutionStatus();
        }
    }
}

export {
    initAuth, injectUserInfo, applyReadOnlyRestrictions, isReadOnly, logout, normalizePath, isPathAllowed,
    fetchAndRenderMarketStatus, API
};
