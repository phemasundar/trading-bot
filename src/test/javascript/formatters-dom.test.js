const {
    formatMarketCap,
    formatLargeNumber,
    formatDuration,
    timeAgo,
    formatCompanyName,
    toggleSidebar,
    escapeAttr,
    showToast,
    renderGreeksPills,
    formatLegs,
    formatBreakeven,
    formatExpiryDate,
    escapeHtmlContent,
    decodeAttr,
    formatRevenue,
    formatHourBadge,
    rsiValue,
    buildTradeTable,
    buildResultCard,
    renderTermGroups,
    toggleCard,
    handleTableSort,
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable,
    renderFilterGrid,
    renderTechFiltersGrid,
    renderFundamentalFiltersGrid,
    showErrorPanel,
    dismissErrorPanel,
    dismissSingleAlert,
    startTimer,
    stopTimer,
    API,
    injectUserInfo,
    loadOptionsStrategies,
    loadOptionsResults,
    setDashboardBusy,
    showInfo,
    checkExecutionStatus,
    executeSelected,
    cancelExecution,
    toggleSection,
    selectAll,
    selectAllScreeners,
    loadScreenerStrategies,
    loadScreenerResults,
    initExecutePage,
    initConfigPage,
    initDashboard,
    showDashboardFilterBar,
    hideDashboardFilterBar,
    resetDashboardFilter,
    onFilterColumnChange,
    getDashboardItemValue,
    matchesDashboardFilter,
    applyDashboardFilter,
    clearDashboardFilter,
    checkScreenerExecutionStatus,
    executeScreenersSelected,
    STRATEGY_TYPES,
    checkCustomExecutionStatus,
    renderStrategyTemplates,
    loadTemplateParams,
    loadFiltersFromResult,
    fillTechFiltersForm,
    renderSpecificFilters,
    executeCustom,
    loadCustomResults,
    renderConfig,
    renderInternalFilterGrid,
    fetchAndRenderMarketStatus,
    loadLogs,
    clearLogs,
    renderLogGroups,
    renderLogSymbolGroups,
    renderLogSymbolContent,
    renderLogFilterRow,
    toggleLogGroup,
    SCREENER_TYPE_META,
    onScreenerTypeChange,
    renderScreenerTemplates,
    loadScreenerTemplateParams,
    loadScreenerFiltersFromResult,
    executeCustomScreener,
    getTechnicalFiltersFromDOM,
    loadCustomScreenerResults,
    initEarningsCalendar,
    renderCalendar,
    calNavigate,
    calGoToday,
    onDayClick,
    formatDateKey,
    createDayCell,
    confirmDeleteCustomResult,
    deleteCustomResult,
    deleteCustomScreenerResult,
    renderOptionDataTable,
    initTradeRowClicks,
    showFilterHelp,
    showTechFilterHelp,
    showScreenerTypeHelp,
    loadFilterDescriptions,
    initAuth,
    injectTodayPerformance,
    fetchAndInjectTodayPerformance,
    checkCustomScreenerExecutionStatus,
    appState,
    CardStore,
    logout
} = require('../../main/resources/static/app');

Element.prototype.scrollIntoView = jest.fn();


const domActions = require('../../main/resources/static/js/core/dom-actions');
const executionStream = require('../../main/resources/static/js/core/execution-stream');


describe('App Utility Functions', () => {
    test('formatMarketCap should format billions correctly', () => {
        expect(formatMarketCap(1.5)).toBe('$1.50B');
        expect(formatMarketCap(0.5)).toBe('$0.50B');
        expect(formatMarketCap(null)).toBe('-');
        expect(formatMarketCap(undefined)).toBe('-');
    });

    test('formatLargeNumber should format numbers appropriately', () => {
        expect(formatLargeNumber(1500000000)).toBe('1500.0M');
        expect(formatLargeNumber(1500000)).toBe('1.5M');
        expect(formatLargeNumber(1500)).toBe('1.5K');
        expect(formatLargeNumber(null)).toBe('-');
    });

    test('formatCompanyName should truncate and format names', () => {
        expect(formatCompanyName('Apple Inc.')).toBe('Apple Inc.');
        expect(formatCompanyName('A very long company name that exceeds the limit')).toBe('A very lon...');
        expect(formatCompanyName(null)).toBe('-');
    });

    test('formatDuration should handle milliseconds', () => {
        expect(formatDuration(1500)).toBe('1.5s');
        expect(formatDuration(0)).toBeNull();
    });

    test('timeAgo should calculate relative time', () => {
        const now = new Date();
        const tenSecondsAgo = new Date(now.getTime() - 10000);
        const oneHourAgo = new Date(now.getTime() - 3600000);
        
        expect(timeAgo(tenSecondsAgo.toISOString())).toBe('Just now');
        expect(timeAgo(oneHourAgo.toISOString())).toMatch(/1h|60m/); // Depends on exact rounding
    });
});

describe('DOM and String Utilities', () => {
    beforeEach(() => {
        document.body.innerHTML = '';
        delete window.location;
        window.location = { href: '', assign: jest.fn() };
        jest.restoreAllMocks();
    });

    afterEach(() => {
        jest.useRealTimers();
    });

    test('escapeAttr should escape HTML entities', () => {
        expect(escapeAttr('<script>alert("xss & \'")</script>'))
            .toBe('&lt;script&gt;alert(&quot;xss &amp; &#39;&quot;)&lt;/script&gt;');
        expect(escapeAttr(null)).toBe('');
    });

    test('toggleSidebar should toggle open class', () => {
        document.body.innerHTML = '<div class="sidebar"></div>';
        toggleSidebar();
        expect(document.querySelector('.sidebar').classList.contains('open')).toBe(true);
        toggleSidebar();
        expect(document.querySelector('.sidebar').classList.contains('open')).toBe(false);
    });

    test('showToast should render success toast and auto-dismiss', () => {
        jest.useFakeTimers();
        showToast('Operation successful', 'success');
        const toast = document.querySelector('.toast');
        expect(toast).not.toBeNull();
        expect(toast.classList.contains('toast-success')).toBe(true);
        expect(toast.textContent).toBe('Operation successful');
        
        jest.advanceTimersByTime(3500);
        expect(document.querySelector('.toast-success')).toBeNull(); // it removes itself
        jest.useRealTimers();
    });

    test('showToast should render error toast that persists', () => {
        showToast('Operation failed', 'error');
        const toast = document.querySelector('.toast');
        expect(toast).not.toBeNull();
        expect(toast.classList.contains('toast-error')).toBe(true);
        expect(toast.innerHTML).toContain('Operation failed');
        expect(toast.innerHTML).toContain('<button'); // has dismiss button
        
        jest.advanceTimersByTime(5000);
        expect(document.querySelector('.toast')).not.toBeNull(); // does not auto-dismiss
    });

    test('renderGreeksPills should render HTML based on greeks data', () => {
        const greeks = { delta: 'positive', gamma: 'negative', theta: 'neutral' };
        const html = renderGreeksPills(greeks);
        expect(html).toContain('greek-positive');
        expect(html).toContain('greek-negative');
        expect(html).toContain('greek-neutral');
        expect(renderGreeksPills(null)).toBe('');
    });
});

describe('API and Auth Functions', () => {
    let originalFetch;

    beforeEach(() => {
        originalFetch = global.fetch;
        global.fetch = jest.fn();
        API._accessToken = 'test-token';
    });

    afterEach(() => {
        global.fetch = originalFetch;
    });

    test('API.get should perform successful GET request', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: true,
            status: 200,
            json: async () => ({ success: true })
        });
        
        const data = await API.get('/api/test');
        expect(global.fetch).toHaveBeenCalledWith('/api/test', expect.objectContaining({
            method: 'GET',
            headers: expect.objectContaining({
                'Authorization': 'Bearer test-token'
            })
        }));
        expect(data).toEqual({ success: true });
    });

    test('API.post should perform successful POST request with body', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: true,
            status: 200,
            json: async () => ({ created: true })
        });
        
        const data = await API.post('/api/test', { name: 'test' });
        expect(global.fetch).toHaveBeenCalledWith('/api/test', expect.objectContaining({
            method: 'POST',
            body: JSON.stringify({ name: 'test' })
        }));
        expect(data).toEqual({ created: true });
    });

    test('API request should handle 401/403 unauthorized and throw Unauthorized', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: false,
            status: 401,
            json: async () => ({ error: 'Token expired' })
        });
        
        await expect(API.get('/api/test')).rejects.toThrow('Unauthorized');
        expect(localStorage.getItem('authError')).toBe('Token expired');
    });

    test('API request should handle 503 Service Unavailable', async () => {
        global.fetch.mockResolvedValueOnce({
            ok: false,
            status: 503
        });
        
        await expect(API.get('/api/test')).rejects.toThrow('Service unavailable');
    });

    test('injectUserInfo should update sidebar DOM with user info', () => {
        document.body.innerHTML = `
            <div class="sidebar">
                <div class="sidebar-brand">Brand</div>
            </div>
        `;
        
        const user = {
            email: 'test@example.com',
            user_metadata: {
                full_name: 'Test User',
                avatar_url: 'http://example.com/avatar.jpg'
            }
        };
        
        injectUserInfo(user);
        
        const sidebar = document.querySelector('.sidebar');
        expect(sidebar.querySelector('.user-info')).not.toBeNull();
        expect(sidebar.querySelector('img').src).toBe('http://example.com/avatar.jpg');
        expect(sidebar.innerHTML).toContain('Test User');
        expect(sidebar.querySelector('.nav-link-logout')).not.toBeNull();
    });
});

describe('initAuth Function', () => {
    test('initAuth should initialize Supabase client and return true when authenticated', async () => {
        delete window.location;
        window.location = { href: '' };

        global.fetch = jest.fn().mockResolvedValueOnce({
            json: jest.fn().mockResolvedValueOnce({
                supabaseUrl: 'https://example.supabase.co',
                supabaseAnonKey: 'mock-key'
            })
        });

        const mockSession = {
            access_token: 'mock-access-token',
            user: { email: 'user@example.com' }
        };

        global.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({ data: { session: mockSession } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const result = await initAuth();
        expect(result).toBe(true);
        expect(API._accessToken).toBe('mock-access-token');
    });

    test('initAuth should redirect to login and return false when session is null', async () => {
        delete window.location;
        window.location = { href: '' };

        global.fetch = jest.fn().mockResolvedValueOnce({
            json: jest.fn().mockResolvedValueOnce({
                supabaseUrl: 'https://example.supabase.co',
                supabaseAnonKey: 'mock-key'
            })
        });

        global.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({ data: { session: null } }),
                    onAuthStateChange: jest.fn()
                }
            })
        };

        const result = await initAuth();
        expect(result).toBe(false);
    });
});

describe('Time and Duration Formatters', () => {
    test('timeAgo should format minutes and hours correctly', () => {
        const fiveMinsAgo = new Date(Date.now() - 5 * 60 * 1000).toISOString();
        expect(timeAgo(fiveMinsAgo)).toBe('5m ago');

        const twoHoursAgo = new Date(Date.now() - 2 * 3600 * 1000).toISOString();
        expect(timeAgo(twoHoursAgo)).toBe('2h ago');
    });

    test('formatDuration should format ms, seconds, and minutes', () => {
        expect(formatDuration(412)).toBe('412ms');
        expect(formatDuration(5300)).toBe('5.3s');
        expect(formatDuration(125000)).toBe('2.1m');
        expect(formatDuration(0)).toBeNull();
    });
});

describe('Auth & Logout Deep Coverage', () => {
    test('logout should sign out from supabase', async () => {
        const signOutSpy = jest.fn().mockResolvedValue({ error: null });
        global.fetch = jest.fn().mockResolvedValue({
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });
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
        await initAuth();
        await logout();
        expect(signOutSpy).toHaveBeenCalled();
    });

    test('initAuth should return false when fetch or session fails', async () => {
        global.fetch = jest.fn().mockRejectedValueOnce(new Error('Config fetch failed'));
        const res = await initAuth();
        expect(res).toBe(false);
    });

    test('onAuthStateChange listener should update API token on TOKEN_REFRESHED', async () => {
        let authStateCallback;
        window.supabase = {
            createClient: jest.fn().mockReturnValue({
                auth: {
                    getSession: jest.fn().mockResolvedValue({
                        data: { session: { access_token: 'old-token', user: { email: 'user@test.com' } } }
                    }),
                    onAuthStateChange: jest.fn().mockImplementation(cb => { authStateCallback = cb; })
                }
            })
        };
        global.fetch = jest.fn().mockResolvedValue({
            json: () => Promise.resolve({ supabaseUrl: 'http://localhost', supabaseAnonKey: 'key' })
        });

        await initAuth();
        expect(authStateCallback).toBeDefined();

        // Trigger TOKEN_REFRESHED
        authStateCallback('TOKEN_REFRESHED', { access_token: 'new-token' });
        expect(API._accessToken).toBe('new-token');

        // Trigger SIGNED_OUT
        authStateCallback('SIGNED_OUT', null);
    });
});
