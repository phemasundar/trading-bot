/**
 * @fileoverview Shared Table Sorting & Metric Extractor Utilities.
 * Provides locale-aware numeric sorting (`Intl.Collator`), sortable headers, and in-place DOM row reordering.
 */

import { escapeAttr } from '../core/formatters.js';

const TABLE_SORT_COLLATOR = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });

const SCREENER_SORT_EXTRACTORS = {
    volume: a => a.volume || a.totalVolume || 0,
    marketCapB: a => a.marketCapB || 0,
    rsi: a => a.rsi || 0,
    ma200: a => a.ma200 || 0,
    ma100: a => a.ma100 || 0,
    ma50: a => a.ma50 || 0,
    ma20: a => a.ma20 || 0,
    refPrice: a => a.referencePrice || 0,
    dropPct: a => a.dropPercent || 0
};

/** Shared builder for sortable table column headers with `aria-sort` synchronization. */
function createSortableHeaderFn(cardId, state) {
    return (key, label) => {
        if (!cardId) return `<th scope="col">${label}</th>`;
        const active = !!(state && state.column === key && state.direction);
        const arrow = active ? (state.direction === 'asc' ? ' ↑' : ' ↓') : '';
        const cls = active ? 'sort-header active' : 'sort-header';
        const ariaSort = active ? ` aria-sort="${state.direction === 'asc' ? 'ascending' : 'descending'}"` : '';
        return `<th scope="col" class="${cls}" data-action="sort-table" data-card-id="${escapeAttr(cardId)}" data-sort-key="${escapeAttr(key)}" data-sort-label="${escapeAttr(label)}"${ariaSort} title="Sort by ${label}">${label}${arrow}</th>`;
    };
}

/**
 * Extracts explicit capital cost savings percentage for LEAP setups.
 *
 * @param {Object} t - Trade DTO
 * @returns {number|null} cost savings percent or null
 */
function getTradeCostSavings(t) {
    return typeof t.costSavingsPercent === 'number' ? t.costSavingsPercent : null;
}

/** Computes or parses a trade's annualized Return-on-Risk (CAGR) percentage. */
function computeTradeRorCagr(t) {
    let rorCagr = t.returnOnRiskCAGR;
    if (typeof rorCagr === 'string') rorCagr = parseFloat(rorCagr);
    if (rorCagr == null && t.returnOnRisk != null && t.dte > 0 && t.maxLoss > 0) {
        const rawRoR = t.returnOnRisk / 100.0;
        rorCagr = (Math.pow(1.0 + rawRoR, 365.0 / t.dte) - 1.0) * 100.0;
    }
    return rorCagr;
}

/**
 * Compares two trade or screener rows for a given sort column and direction multiplier.
 *
 * @param {Object} a - First row DTO
 * @param {Object} b - Second row DTO
 * @param {string} col - Sort column key
 * @param {number} dirMultiplier - `1` for ascending, `-1` for descending
 * @param {Object} [tradeColumns={}] - Trade column descriptor map with `getSortVal` hooks
 * @returns {number} comparison result
 */
function compareTableRows(a, b, col, dirMultiplier, tradeColumns = {}) {
    if (col === 'ticker') {
        return TABLE_SORT_COLLATOR.compare(a.symbol || '', b.symbol || '') * dirMultiplier;
    }
    if (col === 'breakeven') {
        const hasCagr = a.breakevenCAGR != null && b.breakevenCAGR != null;
        const valA = hasCagr ? a.breakevenCAGR : (a.breakEvenPercent || 0);
        const valB = hasCagr ? b.breakevenCAGR : (b.breakEvenPercent || 0);
        return (valA - valB) * dirMultiplier;
    }
    if (col.startsWith('ma_')) {
        const period = col.slice(3);
        const valA = (a.maValues && a.maValues[period]) || 0;
        const valB = (b.maValues && b.maValues[period]) || 0;
        return (valA - valB) * dirMultiplier;
    }
    const extractor = SCREENER_SORT_EXTRACTORS[col] || (tradeColumns[col] && tradeColumns[col].getSortVal);
    if (extractor) {
        return (extractor(a) - extractor(b)) * dirMultiplier;
    }
    return 0;
}

/**
 * Reorders existing `<tr>` elements in place within `<tbody>` so row-level filter state
 * (`.filter-hidden`/`.filter-match`) and live quote cells are preserved across sorts.
 */
function reorderExistingTableRows(contentDiv, indexedData, state) {
    const table = contentDiv.querySelector('table.data-table');
    const tbody = table && table.tBodies && table.tBodies[0];
    if (!tbody) return false;

    const existingRows = Array.from(tbody.querySelectorAll('tr.trade-row'));
    if (existingRows.length !== indexedData.length) return false;

    const rowByIndex = new Map();
    for (const row of existingRows) {
        if (row.dataset.rowIndex === undefined) return false;
        const idx = Number(row.dataset.rowIndex);
        if (Number.isNaN(idx)) return false;
        rowByIndex.set(idx, row);
    }
    if (rowByIndex.size !== indexedData.length) return false;

    tbody.querySelectorAll('.trade-detail-panel').forEach(panel => panel.remove());
    existingRows.forEach(row => row.classList.remove('selected'));

    const moveRow = typeof tbody.moveBefore === 'function'
        ? (row) => tbody.moveBefore(row, null)
        : (row) => tbody.appendChild(row);

    for (const entry of indexedData) {
        const row = rowByIndex.get(entry.idx);
        if (row) moveRow(row);
    }

    const headers = table.querySelectorAll('thead th.sort-header[data-sort-key]');
    headers.forEach(th => {
        const key = th.dataset.sortKey;
        const label = th.dataset.sortLabel || th.textContent.replace(/\s*[↑↓]$/, '');
        const isActive = !!(state && state.column === key && state.direction);
        th.classList.toggle('active', isActive);
        if (isActive) {
            th.setAttribute('aria-sort', state.direction === 'asc' ? 'ascending' : 'descending');
            th.textContent = `${label}${state.direction === 'asc' ? ' ↑' : ' ↓'}`;
        } else {
            th.removeAttribute('aria-sort');
            th.textContent = label;
        }
    });

    return true;
}

export {
    TABLE_SORT_COLLATOR,
    SCREENER_SORT_EXTRACTORS,
    createSortableHeaderFn,
    computeTradeRorCagr,
    getTradeCostSavings,
    compareTableRows,
    reorderExistingTableRows
};
