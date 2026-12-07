/**
 * @fileoverview Trade & Option Tables, Sorting & Live Quote Performance.
 * Renders strategy trade tables, manages column sorting via `CardStore`, and injects live daily price changes.
 */

import { registerModuleExports, escapeAttr, escapeHtmlContent, formatCompanyName, formatLegs, formatBreakeven, formatExpiryDate } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import { initResultsFilterBars, getActiveFilterForElement, applyFilterToCardRows } from './results-filter-bar.js';
import { appState, CardStore, uiHooks } from '../core/state.js';

const TABLE_SORT_COLLATOR = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });

/** Shared builder for sortable table column headers */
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

// ── Configurable Strategy Columns ──

/**
 * Extracts explicit or trade-details fallback capital cost savings percentage for LEAP setups.
 *
 * @param {Object} t - Trade DTO
 * @returns {number|null} cost savings percent or null
 */
function getTradeCostSavings(t) {
    if (typeof t.costSavingsPercent === 'number') {
        return t.costSavingsPercent;
    }
    if (t.tradeDetails) {
        const match = t.tradeDetails.match(/([+-]?\d+(?:\.\d+)?)%\s+cheaper/i);
        if (match) {
            return parseFloat(match[1]);
        }
    }
    return null;
}

/** Computes or parses a trade's annualized Return-on-Risk (CAGR) percentage */
function computeTradeRorCagr(t) {
    let rorCagr = t.returnOnRiskCAGR;
    if (typeof rorCagr === 'string') rorCagr = parseFloat(rorCagr);
    if (rorCagr == null && t.returnOnRisk != null && t.dte > 0 && t.maxLoss > 0) {
        const rawRoR = t.returnOnRisk / 100.0;
        rorCagr = (Math.pow(1.0 + rawRoR, 365.0 / t.dte) - 1.0) * 100.0;
    }
    return rorCagr;
}

const AVAILABLE_TRADE_COLUMNS = {
    ticker: {
        header: 'Ticker',
        sortable: true,
        render: (t) => `<td><strong>${t.symbol || ''}</strong></td>`,
        getSortVal: (t) => t.symbol || ''
    },
    company: {
        header: 'Company',
        sortable: false,
        render: (t) => `<td><span class="text-muted" title="${t.companyName || ''}">${formatCompanyName(t.companyName)}</span></td>`
    },
    price: {
        header: 'Price',
        sortable: false,
        render: (t) => `<td class="text-mono">$${(t.underlyingPrice || 0).toFixed(2)}</td>`,
        getSortVal: (t) => t.currentPrice || t.underlyingPrice || 0
    },
    todayPct: {
        header: 'Today',
        sortable: true,
        render: (t) => `<td class="today-perf" data-symbol="${escapeAttr(t.symbol || '')}"><span class="text-muted">--</span></td>`,
        getSortVal: (t) => t._todayPct != null ? t._todayPct : -Infinity
    },
    type: {
        header: 'Type',
        sortable: false,
        render: (t) => `<td>${formatLegs(t)}</td>`
    },
    expiry: {
        header: 'Expiry',
        sortable: true,
        render: (t) => `<td>${formatExpiryDate(t.expiryDate)} <span class="text-muted">(${t.dte || 0}d)</span></td>`,
        getSortVal: (t) => t.dte || 0
    },
    creditDebit: {
        header: 'Credit/Debit',
        sortable: false,
        render: (t) => {
            const credit = t.netCredit || 0;
            const creditStr = credit >= 0
                ? `<span class="text-success">$${credit.toFixed(2)}</span>`
                : `<span class="text-danger">-$${Math.abs(credit).toFixed(2)}</span>`;
            return `<td>${creditStr}</td>`;
        }
    },
    maxLoss: {
        header: 'Max Loss',
        sortable: true,
        render: (t) => `<td class="text-danger">$${(t.maxLoss || 0).toFixed(2)}</td>`,
        getSortVal: (t) => t.maxLoss || 0
    },
    extrinsic: {
        header: 'Extrinsic',
        sortable: true,
        render: (t) => `<td>$${(t.netExtrinsicValue || 0).toFixed(2)} <span class="text-muted">(${(t.anulizedNetExtrinsicValueToCapitalPercentage || 0).toFixed(1)}%)</span></td>`,
        getSortVal: (t) => t.anulizedNetExtrinsicValueToCapitalPercentage || 0
    },
    breakeven: {
        header: 'Breakeven',
        sortable: true,
        render: (t) => `<td>${formatBreakeven(t)}</td>`,
        getSortVal: (t) => {
            const hasCagr = t.breakevenCAGR != null;
            return hasCagr ? t.breakevenCAGR : (t.breakEvenPercent || 0);
        }
    },
    ror: {
        header: 'ROR%',
        sortable: true,
        render: (t) => {
            const rorClass = (t.returnOnRisk || 0) >= 0 ? 'text-success' : 'text-danger';
            const rorCagr = computeTradeRorCagr(t);
            let rorCagrDisplay = '';
            if (rorCagr != null && !isNaN(rorCagr) && isFinite(rorCagr)) {
                rorCagrDisplay = ` <span class="text-muted">(${rorCagr.toFixed(1)}% CAGR)</span>`;
            }
            return `<td class="${rorClass}">${(t.returnOnRisk || 0).toFixed(1)}%${rorCagrDisplay}</td>`;
        },
        getSortVal: (t) => {
            const c = computeTradeRorCagr(t);
            if (c == null || isNaN(c) || !isFinite(c)) {
                return t.maxReturnOnRiskPercentage || t.returnOnRisk || 0;
            }
            return c;
        }
    },
    costSavings: {
        header: 'Savings %',
        sortable: true,
        render: (t) => {
            const savings = getTradeCostSavings(t);
            if (savings == null) return '<td><span class="text-muted">-</span></td>';
            const cls = savings >= 0 ? 'text-success' : 'text-danger';
            return `<td class="${cls}">${savings.toFixed(1)}%</td>`;
        },
        getSortVal: (t) => getTradeCostSavings(t) ?? -Infinity
    }
};

const DEFAULT_STRATEGY_COLUMNS = {
    availableColumns: [
        'ticker', 'company', 'price', 'todayPct', 'type', 'expiry',
        'creditDebit', 'maxLoss', 'extrinsic', 'breakeven', 'ror', 'costSavings'
    ],
    default: [
        'ticker', 'company', 'price', 'todayPct', 'type', 'expiry',
        'creditDebit', 'maxLoss', 'extrinsic', 'breakeven', 'ror'
    ]
};

/**
 * Fetches backend column visibility preferences from `/api/config/columns`.
 *
 * @returns {Promise<Object>} resolved column config or default fallback
 */
async function loadStrategyColumnsConfig() {
    try {
        const data = await API.get('/api/config/columns');
        if (data && typeof data === 'object') {
            appState.strategyColumnsConfig = data;
        }
    } catch (e) {
        // Fallback to DEFAULT_STRATEGY_COLUMNS
    }
    return appState.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
}

/**
 * Resolves ordered visible column definitions for the given `strategyType`.
 *
 * @param {string|null} strategyType - Strategy enum name
 * @returns {Array<Object>} ordered column descriptor objects
 */
function getTradeColumns(strategyType) {
    const cfg = appState.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
    const colKeys = (strategyType && cfg[strategyType]) || cfg.default || DEFAULT_STRATEGY_COLUMNS.default;
    return colKeys
        .map(k => AVAILABLE_TRADE_COLUMNS[k] ? { key: k, ...AVAILABLE_TRADE_COLUMNS[k] } : null)
        .filter(Boolean);
}

/**
 * Renders the sortable HTML options trade table for a result card or history modal.
 *
 * @param {Array<Object>|Object} tradesOrOpts - Trade array or options bag `{ trades, cardId, strategyId, isHistoryModal, strategyType }`
 * @param {string|null} [cardId=null] - Card store key
 * @param {string|null} [strategyId=null] - Canonical strategy identifier
 * @param {boolean} [isHistoryModal=false] - True when rendering historical matches inside a modal
 * @param {string|null} [strategyType=null] - Strategy enum name
 * @returns {string} HTML markup
 */
function buildTradeTable(tradesOrOpts, cardId = null, strategyId = null, isHistoryModal = false, strategyType = null) {
    let trades = tradesOrOpts;
    if (tradesOrOpts && typeof tradesOrOpts === 'object' && !Array.isArray(tradesOrOpts)) {
        ({
            trades = [],
            cardId = null,
            strategyId = null,
            isHistoryModal = false,
            strategyType = null
        } = tradesOrOpts);
    }

    if (!trades || trades.length === 0) {
        return '<div class="empty-state"><div class="empty-state-icon">📊</div>No trades found</div>';
    }

    const resolvedStrategyType = strategyType
        || (cardId ? CardStore.getStrategyType(cardId) : null)
        || (trades && trades[0] && trades[0].strategyType)
        || (strategyId && /LONG_CALL_LEAP|LEAP/i.test(strategyId) ? 'LONG_CALL_LEAP' : null)
        || (trades && trades.some(t => t.costSavingsPercent != null) ? 'LONG_CALL_LEAP' : null);

    const state = cardId ? (CardStore.getSortState(cardId) || { column: null, direction: 'asc' }) : null;
    const th = createSortableHeaderFn(cardId, state);

    const columns = getTradeColumns(resolvedStrategyType);

    let html = `<table class="data-table">
        <thead><tr>
            ${isHistoryModal ? '<th>Date Found</th>' : ''}
            ${columns.map(col => col.sortable ? th(col.key, col.header) : `<th>${col.header}</th>`).join('\n            ')}
            ${!isHistoryModal ? '<th>History</th>' : ''}
        </tr></thead><tbody>`;

    for (let idx = 0; idx < trades.length; idx++) {
        const t = trades[idx];
        const detailsEscaped = escapeAttr(t.tradeDetails || '');
        const techIndicatorsAttr = t.techIndicators ? escapeAttr(t.techIndicators) : '';
        const sym = t.symbol || '';
        const legsOptionData = (t.legs || []).map(l => ({ action: l.action, optionType: l.optionType, optionData: l.optionData || null }));
        const legsAttr = escapeAttr(JSON.stringify(legsOptionData));
        const tradeEscaped = escapeAttr(JSON.stringify(t));

        const effectiveStrategyId = strategyId || (cardId ? CardStore.getStrategyId(cardId) : '') || cardId || '';
        const foundDateDisplay = t.foundDate || '--';

        html += `<tr class="trade-row" data-card-id="${escapeAttr(cardId || '')}" data-row-index="${idx}" data-details="${detailsEscaped}" data-tech-indicators="${techIndicatorsAttr}" data-legs-option-data="${legsAttr}" data-symbol="${escapeAttr(sym)}" data-expiry="${escapeAttr(formatExpiryDate(t.expiryDate))}">
            ${isHistoryModal ? `<td><span class="text-muted text-mono">${escapeHtmlContent(foundDateDisplay)}</span></td>` : ''}
            ${columns.map(col => col.render(t)).join('\n            ')}
            ${!isHistoryModal ? `<td data-action="show-trade-history" data-stop-propagation="true" data-strategy-id="${escapeAttr(effectiveStrategyId)}" data-trade="${tradeEscaped}">
                <button class="btn-history-icon" title="View Similar Historical Trades" style="background:none;border:none;cursor:pointer;font-size:1.1rem;padding:2px 6px;">🕒</button>
            </td>` : ''}
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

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

/**
 * Compares two trade or screener rows for a given sort column and direction multiplier.
 */
function compareTableRows(a, b, col, dirMultiplier) {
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
    const extractor = SCREENER_SORT_EXTRACTORS[col] || (AVAILABLE_TRADE_COLUMNS[col] && AVAILABLE_TRADE_COLUMNS[col].getSortVal);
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

/**
 * Toggles sorting for a card table column, preserving DOM rows and active filters when possible.
 *
 * @param {string} cardId - Card store key
 * @param {string} column - Column key to sort by
 */
function handleTableSort(cardId, column) {
    const originalData = CardStore.getTrades(cardId);
    if (!originalData || originalData.length === 0) return;

    const state = CardStore.toggleSort(cardId, column);
    const tableType = originalData._type;
    let indexedData = originalData.map((item, idx) => ({ item, idx }));

    if (state && state.column && state.direction) {
        const dirMultiplier = state.direction === 'asc' ? 1 : -1;
        const col = state.column;
        indexedData = indexedData.toSorted((a, b) => compareTableRows(a.item, b.item, col, dirMultiplier));
    } else if (tableType === 'drop') {
        indexedData = indexedData.toSorted((a, b) => (b.item.dropPercent || 0) - (a.item.dropPercent || 0));
    }

    const contentDiv = document.getElementById(`content-${cardId}`);
    if (!contentDiv) return;

    if (reorderExistingTableRows(contentDiv, indexedData, state)) {
        return;
    }

    const data = indexedData.map(entry => entry.item);
    const buildDropFn = (typeof window !== 'undefined' && typeof window.buildDropScreenerTable === 'function')
        ? window.buildDropScreenerTable : uiHooks.buildDropScreenerTable;
    const buildScreenerFn = (typeof window !== 'undefined' && typeof window.buildScreenerTable === 'function')
        ? window.buildScreenerTable : uiHooks.buildScreenerTable;
    if (tableType === 'drop' && typeof buildDropFn === 'function') {
        contentDiv.innerHTML = buildDropFn(data, cardId);
    } else if (tableType === 'screener' && typeof buildScreenerFn === 'function') {
        contentDiv.innerHTML = buildScreenerFn(data, cardId);
    } else {
        const actualStrategyId = CardStore.getStrategyId(cardId);
        const strategyType = CardStore.getStrategyType(cardId);
        contentDiv.innerHTML = buildTradeTable({ trades: data, cardId, strategyId: actualStrategyId, isHistoryModal: false, strategyType });
        const symbols = [...new Set(data.map(t => t.symbol).filter(Boolean))];
        if (symbols.length > 0) {
            injectTodayPerformance(symbols, contentDiv);
        }
    }

    const renderedRows = contentDiv.querySelectorAll('tbody tr.trade-row');
    renderedRows.forEach((row, i) => {
        if (indexedData[i]) {
            row.dataset.rowIndex = String(indexedData[i].idx);
        }
    });

    const activeFilter = getActiveFilterForElement(contentDiv);
    if (activeFilter) {
        applyFilterToCardRows(contentDiv, cardId, activeFilter);
    }
}

// ── Today's Performance Injection ──

/**
 * Fetches live quotes for `symbols` and updates `.today-perf[data-symbol]` cells in `scope`.
 *
 * @param {string[]} symbols - Unique uppercase stock symbols
 * @param {HTMLElement|Document} [scope=document] - Target DOM scope
 * @returns {Promise<void>}
 */
async function injectTodayPerformance(symbols, scope = document) {
    if (!symbols || symbols.length === 0) return;
    try {
        const data = await API.get(`/api/quotes?symbols=${symbols.join(',')}`);
        if (!Array.isArray(data)) return;

        const quoteMap = {};
        for (const q of data) {
            quoteMap[q.symbol] = q;
        }

        const cells = scope.querySelectorAll('.today-perf[data-symbol]');
        cells.forEach(cell => {
            const sym = cell.getAttribute('data-symbol') || (cell.dataset && cell.dataset.symbol);
            const q = quoteMap[sym];
            if (!q || q.netChange == null || q.netPercentChange == null) {
                cell.innerHTML = '<span class="text-muted">N/A</span>';
                return;
            }
            const chg = q.netChange;
            const pct = q.netPercentChange;
            const sign = chg >= 0 ? '+' : '';
            const cls = chg >= 0 ? 'text-success' : 'text-danger';
            const chgStr = `${sign}$${Math.abs(chg).toFixed(2)}`;
            const pctStr = `(${sign}${pct.toFixed(2)}%)`;
            cell.innerHTML = `<span class="${cls}" style="font-size:0.82rem; white-space:nowrap;">${chgStr} ${pctStr}</span>`;
        });

        for (const [cardId, trades] of Object.entries(appState.tradeDataMap || {})) {
            if (!Array.isArray(trades)) continue;
            trades.forEach(t => {
                const q = quoteMap[t.symbol];
                if (q && q.netPercentChange != null) {
                    t._todayPct = q.netPercentChange;
                }
            });
        }
    } catch (e) {
        console.warn('Today performance fetch failed:', e.message);
    }
}

/**
 * Collects unique `.today-perf[data-symbol]` tickers under `container` and injects live quotes.
 *
 * @param {HTMLElement} container - Container element holding rendered trade tables
 * @returns {Promise<void>}
 */
async function fetchAndInjectTodayPerformance(container) {
    if (!container) return;
    const symbols = [...new Set(
        [...container.querySelectorAll('.today-perf[data-symbol]')]
            .map(el => el.dataset.symbol)
            .filter(Boolean)
    )];
    if (symbols.length > 0) {
        await injectTodayPerformance(symbols, container);
    }
}

if (typeof document !== 'undefined') {
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => initResultsFilterBars());
    } else {
        initResultsFilterBars();
    }
}

registerActions({
    'sort-table': (el) => handleTableSort(el.dataset.cardId, el.dataset.sortKey)
});

const TRADE_TABLE_EXPORTS = {
    CardStore, TABLE_SORT_COLLATOR, SCREENER_SORT_EXTRACTORS, createSortableHeaderFn,
    computeTradeRorCagr, compareTableRows, reorderExistingTableRows, AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS, loadStrategyColumnsConfig, getTradeColumns, getTradeCostSavings,
    buildTradeTable, handleTableSort, injectTodayPerformance, fetchAndInjectTodayPerformance
};

registerModuleExports(TRADE_TABLE_EXPORTS);

export {
    TABLE_SORT_COLLATOR, SCREENER_SORT_EXTRACTORS, createSortableHeaderFn,
    computeTradeRorCagr, compareTableRows, reorderExistingTableRows, AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS, loadStrategyColumnsConfig, getTradeColumns, getTradeCostSavings,
    buildTradeTable, handleTableSort, injectTodayPerformance, fetchAndInjectTodayPerformance
};
