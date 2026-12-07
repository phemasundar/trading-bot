/**
 * @fileoverview Centralized Frontend State Store.
 * Holds shared UI state and CardStore registry without polluting browser window globals.
 */

/** Returns true when executing inside Node/Jest or explicit test mode. */
function isNodeTestEnv() {
    return (typeof process !== 'undefined' && process.versions != null && process.versions.node != null)
        || (typeof globalThis !== 'undefined' && globalThis.__TEST_ENV__ === true);
}

const appState = {
    appConfig: null,
    userRole: 'ADMIN',
    allowedPages: [],
    cancellationRequested: false,
    currentExecutionTaskName: '',
    logSortColumn: null,
    logSortAsc: true,
    tableSortState: {},
    tradeDataMap: {},
    tradeStrategyIdMap: {},
    tradeStrategyTypeMap: {},
    strategyColumnsConfig: null,
    activeDashboardFilters: {},
    learningStrategies: [],
    learningGreeks: []
};

/**
 * Late-bound UI hooks registered by page/component modules to avoid static circular ES module imports.
 */
const uiHooks = {
    buildScreenerTable: null,
    buildDropScreenerTable: null,
    checkExecutionStatus: null
};

const CardStore = {
    getTrades(cardId) {
        return (appState.tradeDataMap && appState.tradeDataMap[cardId]) || [];
    },
    setTrades(cardId, trades, type = null) {
        if (!appState.tradeDataMap) appState.tradeDataMap = {};
        appState.tradeDataMap[cardId] = trades || [];
        if (type && appState.tradeDataMap[cardId]) {
            appState.tradeDataMap[cardId]._type = type;
        }
    },
    getStrategyId(cardId) {
        return (appState.tradeStrategyIdMap && appState.tradeStrategyIdMap[cardId]) || null;
    },
    setStrategyId(cardId, strategyId) {
        if (!appState.tradeStrategyIdMap) appState.tradeStrategyIdMap = {};
        appState.tradeStrategyIdMap[cardId] = strategyId;
    },
    getStrategyType(cardId) {
        return (appState.tradeStrategyTypeMap && appState.tradeStrategyTypeMap[cardId]) || null;
    },
    setStrategyType(cardId, strategyType) {
        if (!appState.tradeStrategyTypeMap) appState.tradeStrategyTypeMap = {};
        if (cardId && strategyType) {
            appState.tradeStrategyTypeMap[cardId] = strategyType;
        }
    },
    getSortState(cardId) {
        return (appState.tableSortState && appState.tableSortState[cardId]) || null;
    },
    setSortState(cardId, state) {
        if (!appState.tableSortState) appState.tableSortState = {};
        appState.tableSortState[cardId] = state;
    },
    toggleSort(cardId, column) {
        const current = this.getSortState(cardId);
        if (!current || current.column !== column) {
            this.setSortState(cardId, { column, direction: 'asc' });
        } else if (current.direction === 'asc') {
            current.direction = 'desc';
        } else {
            this.setSortState(cardId, { column: null, direction: null });
        }
        return this.getSortState(cardId);
    }
};

/** Resets all mutable UI state fields in `appState` between test runs. */
function resetAppState() {
    appState.appConfig = null;
    appState.userRole = 'ADMIN';
    appState.allowedPages = [];
    appState.cancellationRequested = false;
    appState.currentExecutionTaskName = '';
    appState.logSortColumn = null;
    appState.logSortAsc = true;
    appState.tableSortState = {};
    appState.tradeDataMap = {};
    appState.tradeStrategyIdMap = {};
    appState.tradeStrategyTypeMap = {};
    appState.strategyColumnsConfig = null;
    appState.activeDashboardFilters = {};
    appState.learningStrategies = [];
    appState.learningGreeks = [];
}

const WINDOW_STATE_KEY_MAP = {
    appConfig: 'appConfig',
    _userRole: 'userRole',
    _allowedPages: 'allowedPages',
    cancellationRequested: 'cancellationRequested',
    currentExecutionTaskName: 'currentExecutionTaskName',
    logSortColumn: 'logSortColumn',
    logSortAsc: 'logSortAsc',
    tableSortState: 'tableSortState',
    tradeDataMap: 'tradeDataMap',
    tradeStrategyIdMap: 'tradeStrategyIdMap',
    tradeStrategyTypeMap: 'tradeStrategyTypeMap',
    strategyColumnsConfig: 'strategyColumnsConfig',
    activeDashboardFilters: 'activeDashboardFilters',
    _learningStrategies: 'learningStrategies',
    _learningGreeks: 'learningGreeks'
};

/**
 * Proxies legacy `window.*` state keys onto `appState` strictly inside Node/Jest test environments.
 */
function bindTestStateGlobals() {
    if (!isNodeTestEnv() || typeof window === 'undefined') return;
    for (const [winKey, stateKey] of Object.entries(WINDOW_STATE_KEY_MAP)) {
        const desc = Object.getOwnPropertyDescriptor(window, winKey);
        if (desc && desc.get) continue;
        if (winKey in window && window[winKey] !== undefined) {
            appState[stateKey] = window[winKey];
        }
        Object.defineProperty(window, winKey, {
            configurable: true,
            enumerable: true,
            get() { return appState[stateKey]; },
            set(val) { appState[stateKey] = val; }
        });
    }
}

bindTestStateGlobals();

export { isNodeTestEnv, appState, uiHooks, CardStore, bindTestStateGlobals, resetAppState };
