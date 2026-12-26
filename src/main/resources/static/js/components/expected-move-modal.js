/**
 * @fileoverview Pre-Calculated Expected Move Modal Component (`securities.html`).
 * Displays DB-persisted 1-sigma / 2-sigma Expected Move term structure from
 * `GET /api/securities/{symbol}/expected-moves` with zero on-demand Schwab API calls.
 */

import { escapeHtml } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import { createModalOverlay } from './modals-help.js';
import {
    getTodayMarketDate,
    computeCalendarDte,
    isSnapshotStale,
    formatCalculatedTimestamp,
    formatNextEarnings,
    formatMoveDisplay,
    formatTierFullLabel,
    computeSpectrumLayout,
    prepareActiveExpirations,
    selectDefaultExpiry,
    renderSpotlightHtml,
    renderTermStructureTableHtml,
    renderLoadedModalContent,
    renderEmptyModalHtml
} from './expected-move-view.js';

const snapshotCache = new Map();
let activeModalState = null;

/** Clears the session-scoped Expected Move snapshot cache (used in tests). */
function clearExpectedMoveCache() {
    snapshotCache.clear();
    activeModalState = null;
}

/** Re-renders the spotlight summary and term-structure table for the active modal state. */
function rerenderActiveModalBody() {
    if (!activeModalState) return;
    const spotlightEl = document.getElementById('em-spotlight-container');
    const tableEl = document.getElementById('em-table-container');
    if (!spotlightEl || !tableEl) return;

    const selectedExp = activeModalState.activeExpirations.find(
        e => e.expiryDate === activeModalState.selectedExpiryDate
    ) || activeModalState.activeExpirations[0] || null;

    spotlightEl.innerHTML = renderSpotlightHtml(selectedExp, activeModalState.snapshot);
    tableEl.innerHTML = renderTermStructureTableHtml(activeModalState);
}

/** Handles clicking a cycle filter pill inside the Expected Move modal. */
function setExpectedMoveFilter(filterType) {
    if (!activeModalState || !filterType) return;
    activeModalState.activeFilter = filterType;
    const visible = filterType === 'ALL'
        ? activeModalState.activeExpirations
        : activeModalState.activeExpirations.filter(e => e.expirationType === filterType);
    if (visible.length > 0 && !visible.some(e => e.expiryDate === activeModalState.selectedExpiryDate)) {
        activeModalState.selectedExpiryDate = visible[0].expiryDate;
    }
    rerenderActiveModalBody();
}

/** Handles selecting a specific expiration row in the Expected Move modal table. */
function selectExpectedMoveExpiry(expiryDate) {
    if (!activeModalState || !expiryDate) return;
    activeModalState.selectedExpiryDate = expiryDate;
    rerenderActiveModalBody();
}

/**
 * Opens the native `<dialog>` Expected Move modal for `symbol`, reading strictly from
 * Supabase via `GET /api/securities/{symbol}/expected-moves`.
 *
 * @param {string} symbol - Ticker symbol
 * @param {string} [companyName] - Display company name
 * @param {string} [expectedUpdatedAt] - Known latest snapshot timestamp for cache invalidation
 */
async function openExpectedMoveModal(symbol, companyName = '', expectedUpdatedAt = '') {
    if (!symbol) return;
    const normSym = String(symbol).trim().toUpperCase();

    const existing = document.getElementById('expected-move-modal-overlay');
    if (existing) {
        if (typeof existing._cleanupModal === 'function') existing._cleanupModal();
        else existing.remove();
    }

    const overlay = createModalOverlay({
        id: 'expected-move-modal-overlay',
        modalId: 'expectedMoveModal',
        ariaLabel: `${normSym} Expected Move`,
        contentHtml: `
            <header class="em-header">
                <div class="em-header-left">
                    <span class="em-ticker-badge">${escapeHtml(normSym)}</span>
                    <h2 class="em-company-title" id="em-modal-title">${escapeHtml(companyName || normSym)}</h2>
                </div>
                <div class="em-header-right">
                    <button type="button" class="em-close-btn" data-action="close-modal" aria-label="Close Expected Move modal">Close ✕</button>
                </div>
            </header>
            <div class="em-body">
                <div class="em-empty-state">
                    <div class="spinner"></div>
                    <p>Loading pre-calculated Expected Move snapshot...</p>
                </div>
            </div>`
    });

    const modalEl = overlay.querySelector('#expectedMoveModal');
    if (modalEl) {
        modalEl.classList.add('em-modal-shell');
    }

    try {
        let snapshot = snapshotCache.get(normSym);
        if (!snapshot || (expectedUpdatedAt && snapshot.updatedAt !== expectedUpdatedAt)) {
            snapshot = await API.get(`/api/securities/${encodeURIComponent(normSym)}/expected-moves`);
            if (snapshot) {
                snapshotCache.set(normSym, snapshot);
            }
        }

        if (!document.getElementById('expectedMoveModal')) return;

        if (!snapshot) {
            modalEl.innerHTML = renderEmptyModalHtml(normSym, companyName, 'No Expected Move snapshot found in database.');
            return;
        }

        const todayMarket = getTodayMarketDate();
        const { activeExpirations, hiddenExpiredCount } = prepareActiveExpirations(snapshot.expirations, todayMarket);
        const selectedExpiryDate = selectDefaultExpiry(activeExpirations);

        activeModalState = {
            symbol: normSym,
            companyName: companyName || normSym,
            snapshot,
            todayMarket,
            activeExpirations,
            hiddenExpiredCount,
            activeFilter: 'ALL',
            selectedExpiryDate
        };

        modalEl.innerHTML = renderLoadedModalContent(activeModalState);
    } catch (err) {
        const currentModal = document.getElementById('expectedMoveModal');
        if (!currentModal) return;
        const msg = err?.message || 'Unable to load Expected Move snapshot.';
        currentModal.innerHTML = renderEmptyModalHtml(normSym, companyName, msg);
    }
}

registerActions({
    'open-expected-move': (el) => openExpectedMoveModal(
        el.dataset.symbol,
        el.dataset.company || '',
        el.dataset.emUpdatedAt || ''
    ),
    'em-filter-type': (el) => setExpectedMoveFilter(el.dataset.filterType),
    'em-select-expiry': (el) => selectExpectedMoveExpiry(el.dataset.expiryDate)
});

export {
    openExpectedMoveModal,
    setExpectedMoveFilter,
    selectExpectedMoveExpiry,
    clearExpectedMoveCache,
    getTodayMarketDate,
    computeCalendarDte,
    isSnapshotStale,
    formatCalculatedTimestamp,
    formatNextEarnings,
    formatMoveDisplay,
    formatTierFullLabel,
    computeSpectrumLayout,
    prepareActiveExpirations,
    selectDefaultExpiry
};
