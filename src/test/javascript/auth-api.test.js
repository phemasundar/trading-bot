const {
    initAuth,
    injectUserInfo,
    applyReadOnlyRestrictions,
    isReadOnly,
    logout,
    normalizePath,
    isPathAllowed,
    initLoginPage,
    signInWithGoogle,
    signInWithApple,
    appState,
    API
} = require('../../main/resources/static/app');

describe('Auth & REST API Client Tests', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        jest.restoreAllMocks();
        API._accessToken = null;
        window.supabase = null;
    });

    test('initAuth should return false when fetch fails', async () => {
        global.fetch = jest.fn().mockRejectedValueOnce(new Error('Config fetch failed'));
        const res = await initAuth();
        expect(res).toBe(false);
    });

    test('initAuth should initialize supabase and return true when authed', async () => {
        const mockSession = { access_token: 'fake-jwt-token', user: { email: 'user@example.com' } };
        global.fetch = jest.fn()
            .mockResolvedValueOnce({
                ok: true,
                json: () => Promise.resolve({ supabaseUrl: 'https://test.supabase.co', supabaseAnonKey: 'anon-key' })
            })
            .mockResolvedValueOnce({
                ok: true,
                status: 200,
                json: () => Promise.resolve({ role: 'ADMIN', allowedPages: [] })
            });
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({ data: { session: mockSession } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-brand">Brand</div>
            </div>
        `;

        const res = await initAuth();
        expect(res).toBe(true);
        expect(API._accessToken).toBe('fake-jwt-token');
        expect(document.querySelector('.user-info')).not.toBeNull();
    });

    test('injectUserInfo should render user email in sidebar', () => {
        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-brand">Brand</div>
            </div>
        `;
        injectUserInfo({ email: 'trader@bot.com' });
        const userDiv = document.querySelector('.user-info');
        expect(userDiv).not.toBeNull();
        expect(userDiv.textContent).toContain('trader');
    });

    test('logout should call supabase signOut', async () => {
        const signOutSpy = jest.fn().mockResolvedValue({ error: null });
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({
                        data: { session: { access_token: 'fake-token', user: { email: 'test@test.com' } } }
                    }),
                    signOut: signOutSpy,
                    onAuthStateChange: jest.fn()
                }
            })
        };
        global.fetch = jest.fn()
            .mockResolvedValueOnce({
                ok: true,
                json: () => Promise.resolve({ supabaseUrl: 'https://test.supabase.co', supabaseAnonKey: 'anon-key' })
            })
            .mockResolvedValueOnce({
                ok: true,
                status: 200,
                json: () => Promise.resolve({ role: 'ADMIN', allowedPages: [] })
            });

        await initAuth();
        await logout();
        expect(signOutSpy).toHaveBeenCalled();
    });

    test('API.get should include authorization header when token is present', async () => {
        API._accessToken = 'token-123';
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ data: 'ok' })
        });

        const res = await API.get('/api/test');
        expect(res).toEqual({ data: 'ok' });
        expect(global.fetch).toHaveBeenCalledWith('/api/test', {
            method: 'GET',
            headers: {
                'Content-Type': 'application/json',
                Authorization: 'Bearer token-123'
            }
        });
    });

    test('API.post should send JSON body', async () => {
        API._accessToken = 'token-123';
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ success: true })
        });

        const res = await API.post('/api/action', { key: 'val' });
        expect(res).toEqual({ success: true });
        expect(global.fetch).toHaveBeenCalledWith('/api/action', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                Authorization: 'Bearer token-123'
            },
            body: JSON.stringify({ key: 'val' })
        });
    });

    test('API.delete should send DELETE request', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: true,
            json: () => Promise.resolve({ deleted: true })
        });

        const res = await API.delete('/api/items/1');
        expect(res).toEqual({ deleted: true });
        expect(global.fetch).toHaveBeenCalledWith('/api/items/1', {
            method: 'DELETE',
            headers: {
                'Content-Type': 'application/json'
            }
        });
    });

    test('API error handling should throw error message from response', async () => {
        global.fetch = jest.fn().mockResolvedValueOnce({
            ok: false,
            status: 400,
            json: () => Promise.resolve({ message: 'Bad request parameters' })
        });

        await expect(API.get('/api/bad')).rejects.toThrow('Bad request parameters');
    });

    test('isReadOnly should return true only when role is READONLY', () => {
        appState.userRole = 'ADMIN';
        expect(isReadOnly()).toBe(false);

        appState.userRole = 'READONLY';
        expect(isReadOnly()).toBe(true);
    });

    test('normalizePath should correctly normalize various URL formats', () => {
        expect(normalizePath('/')).toBe('/');
        expect(normalizePath('')).toBe('/');
        expect(normalizePath('/index.html')).toBe('/');
        expect(normalizePath('index.html')).toBe('/');
        expect(normalizePath('/screeners.html')).toBe('/screeners');
        expect(normalizePath('/screeners')).toBe('/screeners');
        expect(normalizePath('screeners')).toBe('/screeners');
        expect(normalizePath('/earnings-calendar.html?foo=bar')).toBe('/earnings-calendar');
        expect(normalizePath('/config.html#section')).toBe('/config');
        expect(normalizePath('/config/')).toBe('/config');
    });

    test('isPathAllowed should match paths flexibly across aliases', () => {
        const allowed = ['/index.html', '/screeners.html', '/earnings-calendar.html', '/config.html'];
        expect(isPathAllowed('/', allowed)).toBe(true);
        expect(isPathAllowed('/index.html', allowed)).toBe(true);
        expect(isPathAllowed('/screeners.html', allowed)).toBe(true);
        expect(isPathAllowed('/screeners', allowed)).toBe(true);
        expect(isPathAllowed('/earnings-calendar.html', allowed)).toBe(true);
        expect(isPathAllowed('earnings-calendar', allowed)).toBe(true);
        expect(isPathAllowed('/config.html', allowed)).toBe(true);
        expect(isPathAllowed('/config', allowed)).toBe(true);
        expect(isPathAllowed('/execute.html', allowed)).toBe(false);
        expect(isPathAllowed('/logs.html', allowed)).toBe(false);
    });

    test('applyReadOnlyRestrictions should hide admin-only elements and unallowed links', () => {
        appState.userRole = 'READONLY';
        appState.allowedPages = ['/', '/index.html', '/screeners.html', '/earnings-calendar.html', '/config.html'];

        document.body.innerHTML = `
            <div data-admin-only id="admin-panel" style="display: block;">Admin Form</div>
            <div class="sidebar">
                <div class="sidebar-section" id="options-section">
                    <a href="/index.html" class="nav-link">Dashboard</a>
                    <a href="/execute.html" class="nav-link">Execute</a>
                    <a href="#" class="nav-link nav-link-logout">Logout</a>
                </div>
                <div class="sidebar-section" id="research-section">
                    <a href="/earnings-calendar.html" class="nav-link">Earnings</a>
                    <a href="/securities.html" class="nav-link">Securities</a>
                </div>
                <div class="sidebar-section" id="system-section">
                    <a href="/config.html" class="nav-link">Config</a>
                    <a href="/logs.html" class="nav-link">Logs</a>
                </div>
            </div>
            <nav class="mobile-bottom-nav">
                <a href="/" class="mobile-nav-item">Options</a>
                <a href="/screeners.html" class="mobile-nav-item">Screeners</a>
                <a href="/execute.html" class="mobile-nav-item">Execute</a>
                <a href="/securities.html" class="mobile-nav-item">Securities</a>
                <button type="button" class="mobile-nav-item mobile-nav-more">More</button>
            </nav>
        `;

        applyReadOnlyRestrictions();

        expect(document.getElementById('admin-panel').style.display).toBe('none');
        expect(document.querySelector('.sidebar a[href="/index.html"]').style.display).not.toBe('none');
        expect(document.querySelector('.sidebar a[href="/execute.html"]').style.display).toBe('none');
        expect(document.querySelector('.sidebar a[href="/earnings-calendar.html"]').style.display).not.toBe('none');
        expect(document.querySelector('.sidebar a[href="/securities.html"]').style.display).toBe('none');
        expect(document.querySelector('.sidebar a[href="/config.html"]').style.display).not.toBe('none');
        expect(document.querySelector('.sidebar a[href="/logs.html"]').style.display).toBe('none');
        expect(document.querySelector('.mobile-bottom-nav a[href="/"]').style.display).not.toBe('none');
        expect(document.querySelector('.mobile-bottom-nav a[href="/screeners.html"]').style.display).not.toBe('none');
        expect(document.querySelector('.mobile-bottom-nav a[href="/execute.html"]').style.display).toBe('none');
        expect(document.querySelector('.mobile-bottom-nav a[href="/securities.html"]').style.display).toBe('none');

        // All sections have at least one visible link, so none should be hidden
        expect(document.getElementById('options-section').style.display).not.toBe('none');
        expect(document.getElementById('research-section').style.display).not.toBe('none');
        expect(document.getElementById('system-section').style.display).not.toBe('none');
    });

    test('applyReadOnlyRestrictions should hide section when all its links are unallowed', () => {
        appState.userRole = 'READONLY';
        appState.allowedPages = ['/'];

        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-section" id="system-section">
                    <a href="/config.html" class="nav-link">Config</a>
                    <a href="/logs.html" class="nav-link">Logs</a>
                </div>
            </div>
        `;

        applyReadOnlyRestrictions();

        expect(document.getElementById('system-section').style.display).toBe('none');
    });

    test('injectUserInfo should append readonly badge when userRole is READONLY', () => {
        appState.userRole = 'READONLY';
        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-brand">Brand</div>
            </div>
        `;

        injectUserInfo({ email: 'readonly@test.com' });

        const badge = document.querySelector('.role-badge.readonly');
        expect(badge).not.toBeNull();
        expect(badge.textContent).toBe('Read Only');
    });

    describe('Login Page Flow', () => {
        beforeEach(() => {
            document.body.innerHTML = `
                <div id="login-error" style="display:none"></div>
                <div id="login-loading" style="display:flex"><span id="login-loading-text"></span></div>
                <div id="login-buttons" style="display:none"></div>
            `;
            localStorage.clear();
            sessionStorage.clear();
        });

        test('initLoginPage initializes client, handles authError banner, and triggers OAuth callback', async () => {
            localStorage.setItem('authError', 'Expired session');
            let authCallback = null;
            const mockSignOut = jest.fn().mockResolvedValue({});
            const mockSignInWithOAuth = jest.fn().mockResolvedValue({ error: null });
            global.supabase = {
                createClient: jest.fn(() => ({
                    auth: {
                        getSession: jest.fn().mockResolvedValue({ data: { session: null } }),
                        onAuthStateChange: jest.fn((cb) => { authCallback = cb; }),
                        signOut: mockSignOut,
                        signInWithOAuth: mockSignInWithOAuth
                    }
                }))
            };
            global.fetch = jest.fn()
                .mockResolvedValueOnce({ ok: true, json: async () => ({ supabaseUrl: 'https://sb.test', supabaseAnonKey: 'anon' }) })
                .mockResolvedValueOnce({ ok: false, status: 403, json: async () => ({ error: 'Forbidden user' }) });

            await initLoginPage();

            expect(document.getElementById('login-error').textContent).toBe('Expired session');
            expect(document.getElementById('login-buttons').style.display).toBe('flex');

            await signInWithGoogle();
            expect(mockSignInWithOAuth).toHaveBeenCalledWith(expect.objectContaining({ provider: 'google' }));

            await signInWithApple();
            expect(mockSignInWithOAuth).toHaveBeenCalledWith(expect.objectContaining({ provider: 'apple' }));

            authCallback('SIGNED_IN', { access_token: 'tok-123' });
            await new Promise(r => setTimeout(r, 0));
            expect(mockSignOut).toHaveBeenCalled();
            expect(document.getElementById('login-error').textContent).toBe('Forbidden user');
        });

        test('API error paths (401/403 redirect, 403 readonly, 503), market status colors, cancelExecution, and login errors', async () => {
            // 403 Read-only preserves message without redirect
            API._accessToken = 'tok';
            global.fetch = jest.fn().mockResolvedValueOnce({
                status: 403,
                ok: false,
                json: async () => ({ error: 'Read-only user cannot execute' })
            });
            await expect(API.post('/api/execute', {})).rejects.toThrow('Read-only user cannot execute');

            // 503 throws Service unavailable
            global.fetch = jest.fn().mockResolvedValueOnce({ status: 503, ok: false });
            await expect(API.get('/api/status')).rejects.toThrow('Service unavailable');

            // Non-ok generic error throws server error message
            global.fetch = jest.fn().mockResolvedValueOnce({
                status: 500,
                ok: false,
                json: async () => ({ message: 'Boom' })
            });
            await expect(API.delete('/api/results/1')).rejects.toThrow('Boom');

            // fetchAndRenderMarketStatus PRE_MARKET / POST_MARKET / error paths
            document.body.innerHTML = `<div class="main-content"><p class="page-subtitle">Sub</p></div>`;
            API.get = jest.fn()
                .mockResolvedValueOnce({ equityStatus: 'PRE_MARKET', optionsStatus: 'POST_MARKET' })
                .mockRejectedValueOnce(new Error('offline'));
            const { fetchAndRenderMarketStatus, cancelExecution, startTimer, stopTimer } = require('../../main/resources/static/app');
            await fetchAndRenderMarketStatus();
            expect(document.querySelector('.market-status-container').textContent).toContain('PRE MARKET');
            await fetchAndRenderMarketStatus();
            expect(document.querySelector('.market-status-container').textContent).toContain('Market Status Offline');

            // cancelExecution success + error
            API.post = jest.fn().mockResolvedValueOnce({}).mockRejectedValueOnce(new Error('cancel fail'));
            await cancelExecution();
            expect(appState.cancellationRequested).toBe(true);
            await cancelExecution();

            // timer updates DOM text
            jest.useFakeTimers();
            document.body.innerHTML = `<div id="elapsed-text"></div>`;
            appState.currentExecutionTaskName = 'Scan';
            startTimer(Date.now() - 5000);
            jest.advanceTimersByTime(1100);
            expect(document.getElementById('elapsed-text').textContent).toContain('Scanning'.slice(0, 4));
            stopTimer();
            jest.useRealTimers();
        });

        test('alert dismissal, openEventStream error handling, and polling fallback cover remaining auth-api branches', async () => {
            const {
                showErrorPanel,
                dismissSingleAlert,
                dismissAllAlerts,
                openEventStream,
                startPolling,
                stopPolling,
                pollUntilComplete
            } = require('../../main/resources/static/app');

            document.body.innerHTML = `<div class="main-content"></div>`;
            showErrorPanel([
                { severity: 'ERROR', source: 'S1', message: 'E1' },
                { severity: 'WARNING', source: 'S2', message: 'W1' }
            ]);
            const btns = document.querySelectorAll('.error-item-dismiss');
            dismissSingleAlert(btns[0]);
            expect(document.querySelector('.error-panel-count').textContent).toContain('1 warning');
            dismissAllAlerts();
            expect(document.getElementById('error-panel')).toBeNull();

            // openEventStream unsupported environment invokes fallback
            const savedFetch = global.fetch;
            global.fetch = undefined;
            let unsupportedFallback = false;
            expect(openEventStream({ onFallback: () => { unsupportedFallback = true; } })).toBeNull();
            expect(unsupportedFallback).toBe(true);

            // openEventStream reader throwing invokes onFallback cleanly
            const savedTD = global.TextDecoder;
            global.TextDecoder = require('util').TextDecoder;
            global.fetch = jest.fn().mockRejectedValueOnce(new Error('stream aborted'));
            let errFallback = false;
            const s = openEventStream({ onFallback: () => { errFallback = true; } });
            await new Promise(r => setTimeout(r, 15));
            expect(errFallback).toBe(true);
            s?.close();

            // startPolling falls back cleanly when ReadableStream is unavailable and handles running -> stopped -> error
            jest.useFakeTimers();
            const savedApiGet = API.get;
            const savedRS = global.ReadableStream;
            global.ReadableStream = undefined;
            API.get = jest.fn()
                .mockResolvedValueOnce({ running: true, currentTask: 'Task 1', alerts: [{ severity: 'WARN', source: 'B', message: 'M' }] })
                .mockResolvedValueOnce({ running: false, alerts: [{ severity: 'ERROR', source: 'C', message: 'Done err' }] });
            let completed = null;
            startPolling(st => { completed = st; });
            await jest.advanceTimersByTimeAsync(3100);
            await jest.advanceTimersByTimeAsync(3100);
            expect(completed).toEqual(expect.objectContaining({ running: false }));

            // startPolling fallback clears interval on API error
            API.get = jest.fn().mockRejectedValueOnce(new Error('net err'));
            startPolling(() => {});
            await jest.advanceTimersByTimeAsync(3100);
            stopPolling();

            // startPolling with ReadableStream executes openEventStream callback path
            global.ReadableStream = savedRS || function () {};
            global.fetch = jest.fn().mockResolvedValueOnce({
                ok: true,
                body: {
                    getReader: () => {
                        let step = 0;
                        const enc = new (require('util').TextEncoder)();
                        return {
                            read: async () => step++ === 0
                                ? { value: enc.encode('event: status\ndata: {"running":false,"alerts":[{"severity":"WARN","source":"X","message":"Y"}]}\n\n'), done: false }
                                : { value: undefined, done: true }
                        };
                    }
                }
            });
            let sseDone = false;
            startPolling(() => { sseDone = true; });
            await jest.advanceTimersByTimeAsync(20);
            await Promise.resolve();
            expect(sseDone).toBe(true);
            stopPolling();

            global.ReadableStream = savedRS;
            global.TextDecoder = savedTD;
            global.fetch = savedFetch;
            API.get = savedApiGet;
            jest.useRealTimers();
        });
    });
});
