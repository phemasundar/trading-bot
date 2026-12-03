/**
 * Trading Bot — Centralized CSP-Safe Page Bootstrapper
 * Reads `document.body.dataset.page` and initializes the matching ES module controller.
 */

import { initAuth } from './auth-api.js';

const PAGE_BOOTSTRAPPERS = {
    dashboard: async () => (await import('./dashboard.js')).initDashboard(),
    screeners: async () => (await import('./screeners-dashboard.js')).initScreenerDashboard(),
    execute: async () => (await import('./custom-execute.js')).initExecutePage(),
    'execute-screener': async () => (await import('./screener-execute.js')).initExecuteScreenerPage(),
    config: async () => (await import('./config-page.js')).initConfigPage(),
    logs: async () => {
        await initAuth();
        (await import('./logs-page.js')).initLogsPage();
    },
    'earnings-calendar': async () => {
        await initAuth();
        (await import('./earnings-calendar.js')).initEarningsCalendar();
    },
    securities: async () => {
        const authed = await initAuth();
        if (authed) (await import('./securities.js')).initSecuritiesPage();
    },
    login: async () => (await import('./auth-api.js')).initLoginPage(),
    'option-strategies': async () => {
        await initAuth();
        await (await import('./learning-center.js')).initOptionStrategiesPage();
    },
    'strategy-detail': async () => {
        await initAuth();
        await (await import('./learning-center.js')).initStrategyDetailPage();
    },
    'option-greeks': async () => {
        await initAuth();
        await (await import('./learning-center.js')).initOptionGreeksPage();
    },
    'greek-detail': async () => {
        await initAuth();
        await (await import('./learning-center.js')).initGreekDetailPage();
    },
    volatility: async () => {
        await initAuth();
        await (await import('./learning-core.js')).initVolatilityPage();
    },
    'expected-move': async () => {
        await initAuth();
        await (await import('./learning-core.js')).initExpectedMovePage();
    }
};

/** Bootstraps the page matching `pageName` (or `document.body.dataset.page`). */
async function bootstrapCurrentPage(pageName) {
    if (typeof document === 'undefined' && !pageName) return false;
    const key = pageName || (document.body && document.body.dataset ? document.body.dataset.page : '');
    const loader = PAGE_BOOTSTRAPPERS[key];
    if (!loader) return false;
    await loader();
    return true;
}

if (typeof document !== 'undefined') {
    const startBootstrap = () => {
        if (document.body && document.body.dataset && document.body.dataset.page) {
            bootstrapCurrentPage();
        }
    };
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', startBootstrap);
    } else {
        startBootstrap();
    }
}

export { PAGE_BOOTSTRAPPERS, bootstrapCurrentPage };
