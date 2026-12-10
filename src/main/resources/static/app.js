/**
 * @fileoverview Central Frontend ES Module Barrel.
 * Re-exports all segregated core, component, and page ES modules for unified Jest/consumer imports.
 */

// ── Core Infrastructure ──
export * from './js/core/state.js';
export * from './js/core/formatters.js';
export * from './js/core/dom-actions.js';
export * from './js/core/auth-api.js';
export * from './js/core/execution-stream.js';

// ── Reusable UI Components ──
export * from './js/components/modals-help.js';
export * from './js/components/filter-schemas.js';
export * from './js/components/filter-panel.js';
export * from './js/components/results-filter-bar.js';
export * from './js/components/trade-table.js';
export * from './js/components/trade-details-modal.js';
export * from './js/components/custom-cards.js';
export * from './js/components/strategy-cards.js';
export * from './js/components/screener-table.js';
export * from './js/components/condition-builder.js';
export * from './js/components/tech-filters-form.js';
export * from './js/components/log-tree-renderer.js';
export * from './js/components/security-card.js';
export * from './js/components/expected-move-modal.js';
export * from './js/components/strategy-form-hydrator.js';
export * from './js/components/learning-core.js';

// ── Page Controllers ──
export * from './js/pages/login-page.js';
export * from './js/pages/dashboard.js';
export * from './js/pages/screeners-dashboard.js';
export * from './js/pages/screener-execute.js';
export * from './js/pages/custom-execute.js';
export * from './js/pages/config-page.js';
export * from './js/pages/logs-page.js';
export * from './js/pages/earnings-calendar.js';
export * from './js/pages/securities.js';
export * from './js/pages/learning-strategies.js';
export * from './js/pages/learning-greeks.js';
export * from './js/pages/learning-guides.js';

// ── Router Bootstrapper ──
export * from './js/page-bootstrap.js';
