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
    filterDescriptions: {},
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
    appState.filterDescriptions = {};
    appState.learningStrategies = [];
    appState.learningGreeks = [];
}

export { isNodeTestEnv, appState, uiHooks, CardStore, resetAppState };
