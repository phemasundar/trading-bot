/**
 * @fileoverview Login & OAuth Authentication Page (`login.html`).
 * Manages Google/Apple OAuth sign-in triggers, `/api/status` JWT verification, and access error display.
 */

import { registerModuleExports } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';

let _loginClient = null;

/**
 * Renders an error message in `#login-error` on the login page.
 *
 * @param {string} msg - Error text to display
 */
function showLoginError(msg) {
    const el = document.getElementById('login-error');
    if (!el) return;
    el.textContent = msg;
    el.style.display = 'block';
}

/**
 * Toggles the login loading spinner visibility and status message.
 *
 * @param {boolean} show - True to show spinner and hide OAuth buttons
 * @param {string} [text='Signing in...'] - Status text
 */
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

/**
 * Validates the signed-in JWT against `/api/status` and redirects to `/` or displays access errors.
 *
 * @param {string} token - Supabase JWT access token
 * @returns {Promise<void>}
 */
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

/**
 * Initiates Supabase OAuth login with the specified provider (`google` or `apple`).
 *
 * @param {string} provider - OAuth provider identifier
 * @returns {Promise<void>}
 */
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

/** Launches Google OAuth sign-in flow. */
function signInWithGoogle() { return signInWithOAuthProvider('google'); }

/** Launches Apple OAuth sign-in flow. */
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

registerActions({
    'sign-in-google': () => signInWithGoogle(),
    'sign-in-apple': () => signInWithApple()
});

const LOGIN_PAGE_EXPORTS = {
    initLoginPage, verifyLoginAccess, signInWithGoogle, signInWithApple,
    showLoginError, showLoginLoading
};

registerModuleExports(LOGIN_PAGE_EXPORTS);

export {
    initLoginPage, verifyLoginAccess, signInWithGoogle, signInWithApple,
    showLoginError, showLoginLoading
};
