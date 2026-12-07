/**
 * @fileoverview Centralized CSP-Safe Page Bootstrapper.
 * Reads `document.body.dataset.page` and initializes the matching ES module page controller.
 */

import './core/dom-actions.js';
import { initAuth } from './core/auth-api.js';

const PAGE_BOOTSTRAPPERS = {
    dashboard: async () => (await import('./pages/dashboard.js')).initDashboard(),
    screeners: async () => (await import('./pages/screeners-dashboard.js')).initScreenerDashboard(),
    execute: async () => (await import('./pages/custom-execute.js')).initExecutePage(),
    'execute-screener': async () => (await import('./pages/screener-execute.js')).initExecuteScreenerPage(),
    config: async () => (await import('./pages/config-page.js')).initConfigPage(),
    logs: async () => {
        await initAuth();
        (await import('./pages/logs-page.js')).initLogsPage();
    },
    'earnings-calendar': async () => {
        await initAuth();
        (await import('./pages/earnings-calendar.js')).initEarningsCalendar();
    },
    securities: async () => {
        const authed = await initAuth();
        if (authed) (await import('./pages/securities.js')).initSecuritiesPage();
    },
    login: async () => (await import('./pages/login-page.js')).initLoginPage(),
    'option-strategies': async () => {
        await initAuth();
        await (await import('./pages/learning-strategies.js')).initOptionStrategiesPage();
    },
    'strategy-detail': async () => {
        await initAuth();
        await (await import('./pages/learning-strategies.js')).initStrategyDetailPage();
    },
    'option-greeks': async () => {
        await initAuth();
        await (await import('./pages/learning-greeks.js')).initOptionGreeksPage();
    },
    'greek-detail': async () => {
        await initAuth();
        await (await import('./pages/learning-greeks.js')).initGreekDetailPage();
    },
    volatility: async () => {
        await initAuth();
        await (await import('./pages/learning-guides.js')).initVolatilityPage();
    },
    'expected-move': async () => {
        await initAuth();
        await (await import('./pages/learning-guides.js')).initExpectedMovePage();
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
