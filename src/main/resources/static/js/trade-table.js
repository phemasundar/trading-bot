/**
 * Trading Bot — Trade & Option Tables, Sorting, Live Performance & Trade History Modal
 */

import { registerModuleExports } from './utils.js';
import './auth-api.js';
import './filter-panel.js';

// ── Global State & CardStore Registry for Sorting & Strategy Mapping ──
if (typeof window !== 'undefined') {
    window.tableSortState = window.tableSortState || {};
    window.tradeDataMap = window.tradeDataMap || {};
    window.tradeStrategyIdMap = window.tradeStrategyIdMap || {};
    window.tradeStrategyTypeMap = window.tradeStrategyTypeMap || {};
    window.strategyColumnsConfig = window.strategyColumnsConfig || null;
    window.activeDashboardFilters = window.activeDashboardFilters || {};
}

const TABLE_SORT_COLLATOR = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });

const CardStore = {
    getTrades(cardId) {
        return (typeof window !== 'undefined' && window.tradeDataMap && window.tradeDataMap[cardId]) || [];
    },
    setTrades(cardId, trades, type = null) {
        if (typeof window === 'undefined') return;
        if (!window.tradeDataMap) window.tradeDataMap = {};
        window.tradeDataMap[cardId] = trades || [];
        if (type && window.tradeDataMap[cardId]) {
            window.tradeDataMap[cardId]._type = type;
        }
    },
    getStrategyId(cardId) {
        return (typeof window !== 'undefined' && window.tradeStrategyIdMap && window.tradeStrategyIdMap[cardId]) || null;
    },
    setStrategyId(cardId, strategyId) {
        if (typeof window === 'undefined') return;
        if (!window.tradeStrategyIdMap) window.tradeStrategyIdMap = {};
        window.tradeStrategyIdMap[cardId] = strategyId;
    },
    getStrategyType(cardId) {
        return (typeof window !== 'undefined' && window.tradeStrategyTypeMap && window.tradeStrategyTypeMap[cardId]) || null;
    },
    setStrategyType(cardId, strategyType) {
        if (typeof window === 'undefined') return;
        if (!window.tradeStrategyTypeMap) window.tradeStrategyTypeMap = {};
        if (cardId && strategyType) {
            window.tradeStrategyTypeMap[cardId] = strategyType;
        }
    },
    getSortState(cardId) {
        return (typeof window !== 'undefined' && window.tableSortState && window.tableSortState[cardId]) || null;
    },
    setSortState(cardId, state) {
        if (typeof window === 'undefined') return;
        if (!window.tableSortState) window.tableSortState = {};
        window.tableSortState[cardId] = state;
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

/** Shared builder for sortable table column headers */
function createSortableHeaderFn(cardId, state) {
    return (key, label) => {
        if (!cardId) return `<th scope="col">${label}</th>`;
        const active = !!(state && state.column === key && state.direction);
        const arrow = active ? (state.direction === 'asc' ? ' ↑' : ' ↓') : '';
        const cls = active ? 'sort-header active' : 'sort-header';
        const ariaSort = active ? ` aria-sort="${state.direction === 'asc' ? 'ascending' : 'descending'}"` : '';
        return `<th scope="col" class="${cls}" data-sort-key="${escapeAttr(key)}" data-sort-label="${escapeAttr(label)}"${ariaSort} onclick="handleTableSort('${cardId}', '${key}')" title="Sort by ${label}">${label}${arrow}</th>`;
    };
}

// ── Configurable Strategy Columns ──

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

async function loadStrategyColumnsConfig() {
    try {
        const data = await API.get('/api/config/columns');
        if (data && typeof data === 'object') {
            window.strategyColumnsConfig = data;
        }
    } catch (e) {
        // Fallback to DEFAULT_STRATEGY_COLUMNS
    }
    return window.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
}

function getTradeColumns(strategyType) {
    const cfg = window.strategyColumnsConfig || DEFAULT_STRATEGY_COLUMNS;
    const colKeys = (strategyType && cfg[strategyType]) || cfg.default || DEFAULT_STRATEGY_COLUMNS.default;
    return colKeys
        .map(k => AVAILABLE_TRADE_COLUMNS[k] ? { key: k, ...AVAILABLE_TRADE_COLUMNS[k] } : null)
        .filter(Boolean);
}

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
        const foundDateDisplay = (t.foundDate && t.foundDate !== '1969-12-31' && t.foundDate !== '1970-01-01' && t.foundDate !== 'null')
            ? t.foundDate
            : (t.executionTimeMs && Number(t.executionTimeMs) > 86400000
                ? new Date(Number(t.executionTimeMs)).toISOString().slice(0, 10)
                : '--');

        html += `<tr class="trade-row" data-card-id="${escapeAttr(cardId || '')}" data-row-index="${idx}" data-details="${detailsEscaped}" data-tech-indicators="${techIndicatorsAttr}" data-legs-option-data="${legsAttr}" data-symbol="${escapeAttr(sym)}" data-expiry="${escapeAttr(formatExpiryDate(t.expiryDate))}">
            ${isHistoryModal ? `<td><span class="text-muted text-mono">${escapeHtmlContent(foundDateDisplay)}</span></td>` : ''}
            ${columns.map(col => col.render(t)).join('\n            ')}
            ${!isHistoryModal ? `<td onclick="event.stopPropagation(); showTradeHistoryModal('${escapeAttr(effectiveStrategyId)}', this.dataset.trade, event)" data-trade="${tradeEscaped}">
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
    if (tableType === 'drop' && typeof buildDropScreenerTable === 'function') {
        contentDiv.innerHTML = buildDropScreenerTable(data, cardId);
    } else if (tableType === 'screener' && typeof buildScreenerTable === 'function') {
        contentDiv.innerHTML = buildScreenerTable(data, cardId);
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

        for (const [cardId, trades] of Object.entries(window.tradeDataMap || {})) {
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

// ── Trade Detail Popup ──

function renderOptionDataTable(legsOptionData) {
    if (!legsOptionData || legsOptionData.length === 0) return '';

    const fmt = (v, digits = 2) => (v != null && v !== 0) ? (typeof v === 'number' ? v.toFixed(digits) : v) : '—';
    const fmtDollar = (v) => (v != null && v !== 0) ? `$${Math.abs(v).toFixed(2)}` : '—';
    const fmtInt = (v) => (v != null && v !== 0) ? v.toLocaleString() : '—';

    let html = `<div style="margin-top: 10px; border: 1px solid var(--border); border-radius: 6px; overflow: hidden;">
        <div style="padding: 7px 12px; background: var(--bg-secondary); border-bottom: 1px solid var(--border); font-size: 0.78rem; font-weight: 600; letter-spacing: 0.06em; color: var(--text-muted); text-transform: uppercase;">
            Option Chain Data
        </div>`;

    for (const leg of legsOptionData) {
        const d = leg.optionData;
        const actionCls = leg.action === 'SELL' ? 'leg-sell' : 'leg-buy';
        const legLabel = `<span class="leg-chip ${actionCls}" style="font-size:0.75rem; padding:2px 7px;">${leg.action} ${leg.optionType}</span>`;

        if (!d) {
            html += `<div style="padding: 8px 12px; font-size:0.82rem; color: var(--text-muted);">${legLabel} <span style="margin-left:8px;">No option data available (re-run strategy to populate)</span></div>`;
            continue;
        }

        const rows = [
            ['Symbol', escapeHtmlContent(d.symbol || '—')],
            ['Bid / Ask', `${fmtDollar(d.bid)} / ${fmtDollar(d.ask)}`],
            ['Mark', fmtDollar(d.mark)],
            ['Last', fmtDollar(d.last)],
            ['Bid×Ask Size', escapeHtmlContent(d.bidAskSize || '—')],
            ['Volume', fmtInt(d.totalVolume)],
            ['Open Interest', fmtInt(d.openInterest)],
            ['IV (Volatility)', d.volatility != null ? `${fmt(d.volatility, 1)}%` : '—'],
            ['Delta', fmt(d.delta, 4)],
            ['Gamma', fmt(d.gamma, 4)],
            ['Theta', fmt(d.theta, 4)],
            ['Vega', fmt(d.vega, 4)],
            ['Rho', fmt(d.rho, 4)],
            ['Intrinsic Value', fmtDollar(d.intrinsicValue)],
            ['Extrinsic Value', fmtDollar(d.extrinsicValue)],
            ['Time Value', fmtDollar(d.timeValue)],
            ['Theoretical Value', fmtDollar(d.theoreticalOptionValue)],
            ['% Change', d.percentChange != null ? `${fmt(d.percentChange, 2)}%` : '—'],
            ['In The Money', d.inTheMoney ? 'Yes' : 'No'],
            ['Days to Expiry', d.daysToExpiration != null ? d.daysToExpiration : '—'],
            ['Expiration Date', escapeHtmlContent(d.expirationDate || '—')],
            ['Strike', fmtDollar(d.strikePrice)],
            ['52W High', fmtDollar(d.high52Week)],
            ['52W Low', fmtDollar(d.low52Week)],
        ];

        html += `<div style="padding: 8px 12px 6px; border-bottom: 1px solid var(--border);">
            <div style="margin-bottom: 6px;">${legLabel} <span style="font-size:0.78rem; color:var(--text-muted); margin-left:6px;">${escapeHtmlContent(d.description || '')}</span></div>
            <div style="display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 3px 16px;">`;

        for (const [label, val] of rows) {
            html += `<div style="display:flex; justify-content:space-between; font-size:0.8rem; padding: 2px 0; border-bottom: 1px solid var(--border); gap:8px;">
                <span style="color:var(--text-muted); white-space:nowrap;">${label}</span>
                <span style="color:var(--text-primary); font-family:var(--font-mono); text-align:right;">${val}</span>
            </div>`;
        }

        html += `</div></div>`;
    }

    html += `</div>`;
    return html;
}

function formatExpectedMoveDetail(trade) {
    if (!trade || trade.expectedMoveLowerPrice == null || trade.expectedMoveUpperPrice == null) {
        return '';
    }
    const tier = trade.expectedMoveTier || 'EM';
    const lower = Number(trade.expectedMoveLowerPrice).toFixed(2);
    const upper = Number(trade.expectedMoveUpperPrice).toFixed(2);
    const up = trade.expectedMoveUpsideDollars != null ? Number(trade.expectedMoveUpsideDollars) : null;
    const down = trade.expectedMoveDownsideDollars != null ? Number(trade.expectedMoveDownsideDollars) : null;
    const upPct = trade.expectedMoveUpsidePct != null ? Number(trade.expectedMoveUpsidePct) : null;
    const downPct = trade.expectedMoveDownsidePct != null ? Number(trade.expectedMoveDownsidePct) : null;

    let line;
    if (up != null && down != null && Math.abs(up - down) > 0.01) {
        const pctSuffix = (upPct != null && downPct != null)
            ? `, -${downPct.toFixed(2)}% / +${upPct.toFixed(2)}%`
            : '';
        line = `EM (1σ, ${tier}): $${lower} – $${upper} (-$${down.toFixed(2)} / +$${up.toFixed(2)}${pctSuffix})`;
    } else if (up != null) {
        const pctSuffix = upPct != null ? ` / ±${upPct.toFixed(2)}%` : '';
        line = `EM (1σ, ${tier}): $${lower} – $${upper} (±$${up.toFixed(2)}${pctSuffix})`;
    } else {
        line = `EM (1σ, ${tier}): $${lower} – $${upper}`;
    }

    const reason = trade.expectedMoveReason ? String(trade.expectedMoveReason).trim() : '';
    return reason ? `${line}\nEM tier selection notes: ${reason}` : line;
}

function initTradeRowClicks() {
    document.addEventListener('click', (e) => {
        const row = e.target.closest('.trade-row');
        if (!row) return;

        const existing = document.querySelector('.trade-detail-panel');
        if (existing) {
            if (existing.dataset.rowId === row.dataset.details) {
                existing.remove();
                row.classList.remove('selected');
                return;
            }
            existing.remove();
            document.querySelectorAll('.trade-row.selected').forEach(r => r.classList.remove('selected'));
        }

        const details = row.dataset.details;
        if (!details) return;

        const techIndicators = row.dataset.techIndicators;

        row.classList.add('selected');

        const symbol = row.querySelector('td strong')?.textContent || '';
        let legsOptionData = null;
        let cachedTrade = null;
        if (row.dataset.cardId && row.dataset.rowIndex !== undefined) {
            cachedTrade = CardStore.getTrades(row.dataset.cardId)[Number(row.dataset.rowIndex)];
            if (cachedTrade && Array.isArray(cachedTrade.legs)) {
                legsOptionData = cachedTrade.legs.map(l => ({ action: l.action, optionType: l.optionType, optionData: l.optionData || null }));
            }
        }
        if (!legsOptionData) {
            try {
                const raw = row.dataset.legsOptionData ? decodeAttr(row.dataset.legsOptionData) : null;
                legsOptionData = raw ? JSON.parse(raw) : null;
            } catch(e) {}
        }

        let renderedDetails = decodeAttr(details);
        if (cachedTrade) {
            if (!renderedDetails.includes('EM (1σ')) {
                const emLine = formatExpectedMoveDetail(cachedTrade);
                if (emLine) {
                    renderedDetails += `\n${emLine}`;
                }
            } else if (cachedTrade.expectedMoveReason
                    && !renderedDetails.includes('EM tier selection notes:')
                    && !renderedDetails.includes('EM Reason:')) {
                renderedDetails += `\nEM tier selection notes: ${String(cachedTrade.expectedMoveReason).trim()}`;
            }
        }
        
        const panel = document.createElement('tr');
        panel.className = 'trade-detail-panel';
        panel.dataset.rowId = details;
        panel.innerHTML = `
            <td colspan="10">
                <div class="trade-detail">
                    <div class="trade-detail-header">
                        ▶ ${symbol} — Trade Details
                    </div>
                    <pre class="trade-detail-body">${escapeHtmlContent(renderedDetails)}</pre>
                    ${techIndicators ? `
                    <div class="trade-detail-header" style="margin-top: 15px;">
                        ▶ ${symbol} — Tech Indicators
                    </div>
                    <pre class="trade-detail-body">${decodeAttr(techIndicators)}</pre>
                    ` : ''}
                    ${legsOptionData ? renderOptionDataTable(legsOptionData) : ''}
                    <div class="iv-data-panel" style="margin-top: 10px; font-family: var(--font-mono); font-size: 0.85rem; padding: 8px; background: var(--bg-alt); border-radius: 4px; border: 1px solid var(--border);">
                        <span class="text-muted">Loading Volatility Data...</span>
                    </div>
                </div>
            </td>`;
        row.after(panel);

        if (symbol) {
            const ivPanel = panel.querySelector('.iv-data-panel');
            API.get(`/api/iv-rank?symbol=${symbol}`)
                .then(data => {
                    if (data && data.currentIV !== undefined) {
                        ivPanel.innerHTML = `
                            <div style="font-weight: 600; margin-bottom: 4px; color: var(--text-primary);">Volatility Context (1Y)</div>
                            <div class="flex gap-md flex-wrap">
                                <div><span class="text-muted">IV Rank:</span> <strong>${data.ivRank.toFixed(1)}</strong></div>
                                <div><span class="text-muted">IV Percentile:</span> <strong>${data.ivPercentile !== undefined ? data.ivPercentile.toFixed(1) : 'N/A'}</strong></div>
                                <div><span class="text-muted">Current IV:</span> <strong>${data.currentIV.toFixed(1)}%</strong></div>
                                <div><span class="text-muted">52W Low:</span> ${data.minIV.toFixed(1)}%</div>
                                <div><span class="text-muted">52W High:</span> ${data.maxIV.toFixed(1)}%</div>
                            </div>
                        `;
                    } else {
                        ivPanel.innerHTML = `<span class="text-muted">No IV data available</span>`;
                    }
                })
                .catch(e => {
                    ivPanel.innerHTML = `<span class="text-muted">IV Data not available</span>`;
                });
        }
    });
}

function showTradeHistoryModal(cardId, tradeRaw, event) {
    if (event) event.stopPropagation();

    let trade = tradeRaw;
    if (typeof tradeRaw === 'string') {
        try {
            trade = JSON.parse(decodeAttr(tradeRaw));
        } catch (e) {
            trade = tradeRaw;
        }
    }

    if (!trade || !trade.symbol) return;

    let existingOverlay = document.getElementById('history-modal-overlay');
    if (existingOverlay) existingOverlay.remove();

    const symbolEscaped = escapeHtmlContent(trade.symbol || '');
    const expiryEscaped = escapeHtmlContent(trade.expiryDate || '');

    createModalOverlay({
        id: 'history-modal-overlay',
        overlayStyle: 'z-index: 1000;',
        modalId: 'historyModal',
        modalStyle: 'max-width: 960px; width: 92%; max-height: 85vh; overflow-y: auto;',
        contentHtml: `
            <div class="flex items-center justify-between" style="margin-bottom: 16px; border-bottom: 1px solid var(--border); padding-bottom: 12px;">
                <div>
                    <h3 style="margin: 0; font-size: 1.25rem; color: var(--text-primary);">🕒 Similar Historical Trades</h3>
                    <span class="text-muted small">Target: <strong>${symbolEscaped}</strong> (${expiryEscaped})</span>
                </div>
                <button type="button" class="btn btn-secondary" onclick="closeModalOverlay(this)">✕ Close</button>
            </div>
            <div id="history-modal-body">
                <div class="empty-state"><div class="spinner"></div>Loading similar historical trades...</div>
            </div>`
    });

    const strategyId = cardId ? cardId.replace(/-[0-9a-fA-F-]+$/, '') : '';
    API.post('/api/strategies/history/similar-trades', { strategyId: strategyId, trade: trade, limit: 20 })
        .then(matches => {
            const bodyEl = document.getElementById('history-modal-body');
            if (!bodyEl) return;

            if (!matches || !Array.isArray(matches) || matches.length === 0) {
                bodyEl.innerHTML = '<div class="empty-state"><div class="empty-state-icon">📜</div>No matching historical trades found in database</div>';
                return;
            }

            bodyEl.innerHTML = buildTradeTable({ trades: matches, cardId: 'history-modal-table', isHistoryModal: true });
            const symbols = [...new Set(matches.map(m => m.symbol).filter(Boolean))];
            if (symbols.length > 0) {
                injectTodayPerformance(symbols, bodyEl);
            }
        })
        .catch(err => {
            const bodyEl = document.getElementById('history-modal-body');
            if (bodyEl) {
                bodyEl.innerHTML = `<div class="empty-state text-danger">Failed to load trade history: ${escapeHtmlContent(err.message || 'Error')}</div>`;
            }
        });
}

if (typeof document !== 'undefined') {
    document.addEventListener('DOMContentLoaded', () => {
        initTradeRowClicks();
        initResultsFilterBars();
    });
}

const TRADE_TABLE_EXPORTS = {
    CardStore, TABLE_SORT_COLLATOR, SCREENER_SORT_EXTRACTORS, createSortableHeaderFn,
    computeTradeRorCagr, compareTableRows, reorderExistingTableRows, AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS, loadStrategyColumnsConfig, getTradeColumns, getTradeCostSavings,
    buildTradeTable, handleTableSort, injectTodayPerformance, fetchAndInjectTodayPerformance,
    renderOptionDataTable, formatExpectedMoveDetail, initTradeRowClicks, showTradeHistoryModal
};

registerModuleExports(TRADE_TABLE_EXPORTS);

export {
    CardStore, TABLE_SORT_COLLATOR, SCREENER_SORT_EXTRACTORS, createSortableHeaderFn,
    computeTradeRorCagr, compareTableRows, reorderExistingTableRows, AVAILABLE_TRADE_COLUMNS,
    DEFAULT_STRATEGY_COLUMNS, loadStrategyColumnsConfig, getTradeColumns, getTradeCostSavings,
    buildTradeTable, handleTableSort, injectTodayPerformance, fetchAndInjectTodayPerformance,
    renderOptionDataTable, formatExpectedMoveDetail, initTradeRowClicks, showTradeHistoryModal
};
