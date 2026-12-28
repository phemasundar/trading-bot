/**
 * @fileoverview Test-only ES Module Barrel for Jest unit suites.
 * Re-exports all segregated core, component, and page ES modules under `src/main/resources/static/js/`.
 */

// ── Core Infrastructure ──
export * from '../../../main/resources/static/js/core/state.js';
export * from '../../../main/resources/static/js/core/formatters.js';
export * from '../../../main/resources/static/js/core/dom-actions.js';
export * from '../../../main/resources/static/js/core/auth-api.js';
export * from '../../../main/resources/static/js/core/execution-stream.js';

// ── Reusable UI Components ──
export * from '../../../main/resources/static/js/components/modals-help.js';
export * from '../../../main/resources/static/js/components/filter-schemas.js';
export * from '../../../main/resources/static/js/components/filter-panel.js';
export * from '../../../main/resources/static/js/components/results-filter-bar.js';
export * from '../../../main/resources/static/js/components/table-sorter.js';
export * from '../../../main/resources/static/js/components/trade-table.js';
export * from '../../../main/resources/static/js/components/trade-details-modal.js';
export * from '../../../main/resources/static/js/components/card-dialogs-templates.js';
export * from '../../../main/resources/static/js/components/custom-cards.js';
export * from '../../../main/resources/static/js/components/strategy-cards.js';
export * from '../../../main/resources/static/js/components/screener-table.js';
export * from '../../../main/resources/static/js/components/screener-form-hydrator.js';
export * from '../../../main/resources/static/js/components/condition-builder.js';
export * from '../../../main/resources/static/js/components/tech-filters-form.js';
export * from '../../../main/resources/static/js/components/log-screening-funnel.js';
export * from '../../../main/resources/static/js/components/log-tree-renderer.js';
export * from '../../../main/resources/static/js/components/security-card.js';
export * from '../../../main/resources/static/js/components/expected-move-view.js';
export * from '../../../main/resources/static/js/components/expected-move-modal.js';
export * from '../../../main/resources/static/js/components/strategy-form-hydrator.js';
export * from '../../../main/resources/static/js/components/learning-core.js';

// ── Page Controllers ──
export * from '../../../main/resources/static/js/pages/login-page.js';
export * from '../../../main/resources/static/js/pages/dashboard.js';
export * from '../../../main/resources/static/js/pages/screeners-dashboard.js';
export * from '../../../main/resources/static/js/pages/screener-execute.js';
export * from '../../../main/resources/static/js/pages/custom-execute.js';
export * from '../../../main/resources/static/js/pages/config-page.js';
export * from '../../../main/resources/static/js/pages/logs-page.js';
export * from '../../../main/resources/static/js/pages/earnings-calendar.js';
export * from '../../../main/resources/static/js/pages/securities.js';
export * from '../../../main/resources/static/js/pages/learning-strategies.js';
export * from '../../../main/resources/static/js/pages/learning-greeks.js';
export * from '../../../main/resources/static/js/pages/learning-guides.js';

import { appState } from '../../../main/resources/static/js/core/state.js';

/** Resets all mutable UI state fields in `appState` between Jest test runs. */
export function resetAppState() {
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
    appState.expectedMoveCache = new Map();
}

// ── Router Bootstrapper ──
export * from '../../../main/resources/static/js/page-bootstrap.js';
