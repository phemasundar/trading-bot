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
    cardFilterConfigMap: {},
    cardNameMap: {},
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

/**
 * In-memory registry mapping card IDs to trade payloads, strategy metadata, and table sort state.
 */
const CardStore = {
    /** Returns the cached trade array for `cardId` (empty array when absent). */
    getTrades(cardId) {
        return (appState.tradeDataMap && appState.tradeDataMap[cardId]) || [];
    },
    /** Stores `trades` under `cardId`, optionally tagging the array with `_type`. */
    setTrades(cardId, trades, type = null) {
        if (!appState.tradeDataMap) appState.tradeDataMap = {};
        appState.tradeDataMap[cardId] = trades || [];
        if (type && appState.tradeDataMap[cardId]) {
            appState.tradeDataMap[cardId]._type = type;
        }
    },
    /** Returns the stored strategy ID for `cardId`, or `null` if unset. */
    getStrategyId(cardId) {
        return (appState.tradeStrategyIdMap && appState.tradeStrategyIdMap[cardId]) || null;
    },
    /** Associates `strategyId` with `cardId`. */
    setStrategyId(cardId, strategyId) {
        if (!appState.tradeStrategyIdMap) appState.tradeStrategyIdMap = {};
        appState.tradeStrategyIdMap[cardId] = strategyId;
    },
    /** Returns the stored strategy type enum string for `cardId`, or `null` if unset. */
    getStrategyType(cardId) {
        return (appState.tradeStrategyTypeMap && appState.tradeStrategyTypeMap[cardId]) || null;
    },
    /** Associates a non-empty `strategyType` with `cardId`. */
    setStrategyType(cardId, strategyType) {
        if (!appState.tradeStrategyTypeMap) appState.tradeStrategyTypeMap = {};
        if (cardId && strategyType) {
            appState.tradeStrategyTypeMap[cardId] = strategyType;
        }
    },
    /** Stores `filterConfig` object for `cardId` (avoiding JSON serialization in DOM attributes). */
    setFilterConfig(cardId, filterConfig) {
        if (!appState.cardFilterConfigMap) appState.cardFilterConfigMap = {};
        if (cardId && filterConfig) {
            appState.cardFilterConfigMap[String(cardId)] = filterConfig;
        }
    },
    /** Returns the stored `filterConfig` object for `cardId`, or `null` if absent. */
    getFilterConfig(cardId) {
        return (appState.cardFilterConfigMap && appState.cardFilterConfigMap[String(cardId)]) || null;
    },
    /** Stores display name for `cardId`. */
    setCardName(cardId, name) {
        if (!appState.cardNameMap) appState.cardNameMap = {};
        if (cardId) {
            appState.cardNameMap[String(cardId)] = name || '';
        }
    },
    /** Returns the stored display name for `cardId`, or an empty string. */
    getCardName(cardId) {
        return (appState.cardNameMap && appState.cardNameMap[String(cardId)]) || '';
    },
    /** Returns the current `{ column, direction }` sort state for `cardId`, or `null`. */
    getSortState(cardId) {
        return (appState.tableSortState && appState.tableSortState[cardId]) || null;
    },
    /** Replaces the sort state object stored for `cardId`. */
    setSortState(cardId, state) {
        if (!appState.tableSortState) appState.tableSortState = {};
        appState.tableSortState[cardId] = state;
    },
    /** Cycles `cardId`'s sort state for `column` through `asc` -> `desc` -> cleared. */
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
    appState.cardFilterConfigMap = {};
    appState.cardNameMap = {};
    appState.strategyColumnsConfig = null;
    appState.activeDashboardFilters = {};
    appState.filterDescriptions = {};
    appState.learningStrategies = [];
    appState.learningGreeks = [];
}

export { isNodeTestEnv, appState, uiHooks, CardStore, resetAppState };
