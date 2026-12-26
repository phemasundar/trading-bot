/**
 * @fileoverview Trade & Option Tables, Column Configuration & Live Quote Performance.
 * Renders strategy trade tables with `CardStore`-backed row metadata and live daily price changes.
 */

import { escapeAttr, escapeHtmlContent, formatCompanyName, formatLegs, formatBreakeven, formatExpiryDate } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import { initResultsFilterBars, getActiveFilterForElement, applyFilterToCardRows } from './results-filter-bar.js';
import { appState, CardStore, uiHooks } from '../core/state.js';
import {
    TABLE_SORT_COLLATOR,
    SCREENER_SORT_EXTRACTORS,
    createSortableHeaderFn,
    computeTradeRorCagr,
    getTradeCostSavings,
    compareTableRows,
    reorderExistingTableRows
} from './table-sorter.js';

const AVAILABLE_TRADE_COLUMNS = {
    ticker: {
        header: 'Ticker',
        sortable: true,
        mobileZone: 'identity',
        render: (t) => `<td><strong>${t.symbol || ''}</strong></td>`,
        getSortVal: (t) => t.symbol || ''
    },
    company: {
        header: 'Company',
        sortable: false,
        mobileZone: 'identity',
        render: (t) => `<td><span class="text-muted" title="${t.companyName || ''}">${formatCompanyName(t.companyName)}</span></td>`
    },
    price: {
        header: 'Price',
        sortable: false,
        mobileZone: 'identity',
        render: (t) => `<td class="text-mono">$${(t.underlyingPrice || 0).toFixed(2)}</td>`,
        getSortVal: (t) => t.currentPrice || t.underlyingPrice || 0
    },
    todayPct: {
        header: 'Today',
        sortable: true,
        mobileZone: 'identity',
        render: (t) => `<td class="today-perf" data-symbol="${escapeAttr(t.symbol || '')}"><span class="text-muted">--</span></td>`,
        getSortVal: (t) => t._todayPct != null ? t._todayPct : -Infinity
    },
    type: {
        header: 'Type',
        sortable: false,
        mobileZone: 'legs',
        render: (t) => `<td>${formatLegs(t)}</td>`
    },
    expiry: {
        header: 'Expiry',
        sortable: true,
        mobileZone: 'identity',
        render: (t) => `<td>${formatExpiryDate(t.expiryDate)} <span class="text-muted">(${t.dte || 0}d)</span></td>`,
        getSortVal: (t) => t.dte || 0
    },
    creditDebit: {
        header: 'Credit/Debit',
        sortable: false,
        mobileZone: 'metric',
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
        mobileZone: 'metric',
        render: (t) => `<td class="text-danger">$${(t.maxLoss || 0).toFixed(2)}</td>`,
        getSortVal: (t) => t.maxLoss || 0
    },
    extrinsic: {
        header: 'Extrinsic',
        sortable: true,
        mobileZone: 'metric',
        render: (t) => `<td>$${(t.netExtrinsicValue || 0).toFixed(2)} <span class="text-muted">(${(t.annualizedNetExtrinsicValueToCapitalPercentage || 0).toFixed(1)}%)</span></td>`,
        getSortVal: (t) => t.annualizedNetExtrinsicValueToCapitalPercentage || 0
    },
    breakeven: {
        header: 'Breakeven',
        sortable: true,
        mobileZone: 'metric',
        render: (t) => `<td>${formatBreakeven(t)}</td>`,
        getSortVal: (t) => {
            const hasCagr = t.breakevenCAGR != null;
            return hasCagr ? t.breakevenCAGR : (t.breakEvenPercent || 0);
        }
    },
    ror: {
        header: 'ROR%',
        sortable: true,
        mobileZone: 'metric',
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
        mobileZone: 'metric',
        render: (t) => {
            const savings = getTradeCostSavings(t);
            if (savings == null) return '<td><span class="text-muted">-</span></td>';
            const cls = savings >= 0 ? 'text-success' : 'text-danger';
            return `<td class="${cls}">${savings.toFixed(1)}%</td>`;
        },
        getSortVal: (t) => getTradeCostSavings(t) ?? -Infinity
    }
};

/** Annotates a rendered trade table cell with mobile ledger zone, key, and header label metadata. */
function renderTradeCell(col, trade) {
    const zone = col.mobileZone || 'metric';
    const attrs = ` data-label="${escapeAttr(col.header)}" data-zone="${escapeAttr(zone)}" data-col="${escapeAttr(col.key)}"`;
    return col.render(trade).replace(/^<td\b/, `<td${attrs}`);
}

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

/** Fetches backend column visibility preferences from `/api/config/columns`. */
async function loadStrategyColumnsConfig() {
    try {
        const data = await API.get('/api/config/columns');
        if (data && typeof data === 'object' && !Array.isArray(data)) {
            appState.strategyColumnsConfig = data;
        }
    } catch (e) {
        // Fallback to DEFAULT_STRATEGY_COLUMNS
    }
    return appState.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
}

/** Resolves ordered visible column definitions for the given `strategyType`. */
function getTradeColumns(strategyType) {
    const cfg = appState.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
    const colKeys = (strategyType && cfg[strategyType]) || cfg.default || DEFAULT_STRATEGY_COLUMNS.default;
    return colKeys
        .map(k => AVAILABLE_TRADE_COLUMNS[k] ? { key: k, ...AVAILABLE_TRADE_COLUMNS[k] } : null)
        .filter(Boolean);
}

/**
 * Renders the sortable HTML options trade table for a result card or history modal.
 * Row payloads are resolved from `CardStore` via `data-card-id` / `data-row-index` (no duplicate JSON in DOM).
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
        || null;

    const state = cardId ? (CardStore.getSortState(cardId) || { column: null, direction: 'asc' }) : null;
    const th = createSortableHeaderFn(cardId, state);

    const columns = getTradeColumns(resolvedStrategyType);

    let html = `<table class="data-table ledger-table">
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
        const effectiveStrategyId = strategyId || (cardId ? CardStore.getStrategyId(cardId) : '') || cardId || '';
        const foundDateDisplay = t.foundDate || '--';

        html += `<tr class="trade-row" data-card-id="${escapeAttr(cardId || '')}" data-row-index="${idx}" data-details="${detailsEscaped}" data-tech-indicators="${techIndicatorsAttr}" data-symbol="${escapeAttr(sym)}" data-expiry="${escapeAttr(formatExpiryDate(t.expiryDate))}">
            ${isHistoryModal ? `<td data-zone="identity" data-col="foundDate" data-label="Date Found"><span class="text-muted text-mono">${escapeHtmlContent(foundDateDisplay)}</span></td>` : ''}
            ${columns.map(col => renderTradeCell(col, t)).join('\n            ')}
            ${!isHistoryModal ? `<td data-zone="action" data-col="history" data-label="History" data-action="show-trade-history" data-stop-propagation="true" data-strategy-id="${escapeAttr(effectiveStrategyId)}">
                <button class="btn-history-icon" title="View Similar Historical Trades" aria-label="View similar historical trades" style="background:none;border:none;cursor:pointer;font-size:1.1rem;padding:2px 6px;">🕒</button>
            </td>` : ''}
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

/** Toggles sorting for a card table column, preserving DOM rows and active filters when possible. */
function handleTableSort(cardId, column) {
    const originalData = CardStore.getTrades(cardId);
    if (!originalData || originalData.length === 0) return;

    const state = CardStore.toggleSort(cardId, column);
    const tableType = originalData._type;
    let indexedData = originalData.map((item, idx) => ({ item, idx }));

    if (state && state.column && state.direction) {
        const dirMultiplier = state.direction === 'asc' ? 1 : -1;
        const col = state.column;
        indexedData = indexedData.toSorted((a, b) => compareTableRows(a.item, b.item, col, dirMultiplier, AVAILABLE_TRADE_COLUMNS));
    } else if (tableType === 'drop') {
        indexedData = indexedData.toSorted((a, b) => (b.item.dropPercent || 0) - (a.item.dropPercent || 0));
    }

    const contentDiv = document.getElementById(`content-${cardId}`);
    if (!contentDiv) return;

    if (reorderExistingTableRows(contentDiv, indexedData, state)) {
        return;
    }

    const data = indexedData.map(entry => entry.item);
    if (tableType === 'drop' && typeof uiHooks.buildDropScreenerTable === 'function') {
        contentDiv.innerHTML = uiHooks.buildDropScreenerTable(data, cardId);
    } else if (tableType === 'screener' && typeof uiHooks.buildScreenerTable === 'function') {
        contentDiv.innerHTML = uiHooks.buildScreenerTable(data, cardId);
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

/** Fetches live quotes for `symbols` and updates `.today-perf[data-symbol]` cells in `scope`. */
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

/** Collects unique `.today-perf[data-symbol]` tickers under `container` and injects live quotes. */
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

export {
    TABLE_SORT_COLLATOR, SCREENER_SORT_EXTRACTORS, createSortableHeaderFn,
    computeTradeRorCagr, compareTableRows, reorderExistingTableRows, AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS, loadStrategyColumnsConfig, getTradeColumns, getTradeCostSavings,
    buildTradeTable, handleTableSort, injectTodayPerformance, fetchAndInjectTodayPerformance
};
