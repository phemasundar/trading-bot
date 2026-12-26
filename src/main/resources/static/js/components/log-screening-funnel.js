/**
 * @fileoverview Stock Screening Funnel Aggregation & Log Filter Table Renderer (`logs.html`).
 * Aggregates stock-level log entries, renders qualified/eliminated summaries, and builds sortable filter tables.
 */

import { escapeHtml, escapeAttr } from '../core/formatters.js';
import { appState } from '../core/state.js';

/** Returns true when a filter log entry belongs to stock-level screening rather than options expiry filtering. */
function isStockLevelEntry(e) {
    if (e.expiry) return false;
    const stage = e.filterStage || '';
    if (stage.startsWith('Technical:') || stage.startsWith('Fundamental:')) return true;
    if (stage === 'Technical Data Error' || stage === 'Technical Filter') return true;
    if (stage === 'Quote Data Missing' || stage === 'Price/52W High Invalid' || stage === 'Price History Missing') return true;
    if (stage.startsWith('Insufficient Bars') || stage === 'Reference Price Invalid') return true;
    if (stage.includes('HV_RANK') || stage.includes('IV_RANK') || stage.includes('IV_PERCENTILE') || stage.includes('HISTORICAL_VOLATILITY')) {
        return true;
    }
    return false;
}

/** Aggregates per-stage counts, qualified tickers, and eliminated ticker failure reasons across stock entries. */
function aggregateStockScreening(stockEntries) {
    const stageMap = new Map();
    const allSymbols = new Set();
    const failedMap = new Map();
    const stageSymbols = new Map();

    for (const e of stockEntries) {
        if (e.symbol) {
            allSymbols.add(e.symbol);
            if (e.tradesOut === 0 && !failedMap.has(e.symbol)) {
                failedMap.set(e.symbol, { stage: e.filterStage || '', details: e.details || '' });
            }
        }

        const stage = e.filterStage || 'Stock Screening';
        if (!stageMap.has(stage)) {
            stageMap.set(stage, { filterStage: stage, tradesIn: 0, tradesOut: 0 });
            stageSymbols.set(stage, new Set());
        }

        const s = stageMap.get(stage);
        const seen = stageSymbols.get(stage);

        if (e.symbol) {
            if (!seen.has(e.symbol)) {
                seen.add(e.symbol);
                s.tradesIn += (e.tradesIn != null ? e.tradesIn : 1);
                s.tradesOut += (e.tradesOut != null ? e.tradesOut : 0);
            }
        } else {
            s.tradesIn += (e.tradesIn != null ? e.tradesIn : 1);
            s.tradesOut += (e.tradesOut != null ? e.tradesOut : 0);
        }
    }

    const qualifiedSymbols = Array.from(allSymbols).filter(sym => !failedMap.has(sym)).toSorted();
    const eliminatedList = Array.from(failedMap.entries())
        .map(([symbol, failInfo]) => ({ symbol, stage: failInfo.stage, details: failInfo.details }))
        .toSorted((a, b) => a.symbol.localeCompare(b.symbol));

    return {
        allSymbols,
        totalEvaluated: allSymbols.size,
        stages: Array.from(stageMap.values()),
        qualifiedSymbols,
        eliminatedList
    };
}

/** Sorts log filter rows according to active `appState.logSortColumn` and direction. */
function sortLogEntries(arr) {
    if (!appState.logSortColumn) return arr;
    return arr.toSorted((a, b) => {
        let valA, valB;
        if (appState.logSortColumn === 'filterStage') { valA = a.filterStage || ''; valB = b.filterStage || ''; }
        else if (appState.logSortColumn === 'tradesIn') { valA = a.tradesIn || 0; valB = b.tradesIn || 0; }
        else if (appState.logSortColumn === 'tradesOut') { valA = a.tradesOut || 0; valB = b.tradesOut || 0; }
        else if (appState.logSortColumn === 'filtered') { valA = (a.tradesIn || 0) - (a.tradesOut || 0); valB = (b.tradesIn || 0) - (b.tradesOut || 0); }
        else if (appState.logSortColumn === 'passRate') { valA = a.tradesIn > 0 ? (a.tradesOut / a.tradesIn) : 1; valB = b.tradesIn > 0 ? (b.tradesOut / b.tradesIn) : 1; }
        if (valA < valB) return appState.logSortAsc ? -1 : 1;
        if (valA > valB) return appState.logSortAsc ? 1 : -1;
        return 0;
    });
}

/** Renders a single table row inside a log filter funnel table. */
function renderLogFilterRow(entry) {
    const filtered = (entry.tradesIn || 0) - (entry.tradesOut || 0);
    const pct = entry.tradesIn > 0 ? Math.round((entry.tradesOut / entry.tradesIn) * 100) : 100;
    const barColor = pct >= 80 ? 'var(--success)' : (pct >= 40 ? '#f5a623' : '#ef4444');
    const filteredClass = filtered > 0 ? 'text-danger' : 'text-muted';
    const detailsHtml = entry.details
        ? '<div class="log-entry-details text-muted" style="font-size:0.75rem;margin-top:2px;">' + escapeHtml(entry.details) + '</div>'
        : '';
    return '<tr>' +
        '<td>' + (entry.filterStage || '&mdash;') + detailsHtml + '</td>' +
        '<td style="text-align:right">' + (entry.tradesIn != null ? entry.tradesIn : '&mdash;') + '</td>' +
        '<td style="text-align:right"><strong>' + (entry.tradesOut != null ? entry.tradesOut : '&mdash;') + '</strong></td>' +
        '<td style="text-align:right" class="' + filteredClass + '">' + (filtered > 0 ? ('-' + filtered) : '&mdash;') + '</td>' +
        '<td style="text-align:right">' +
            '<div class="log-flow-bar"><div class="log-flow-fill" style="width:' + pct + '%;background:' + barColor + '"></div></div>' +
            '<span class="log-flow-pct">' + pct + '%</span>' +
        '</td>' +
    '</tr>';
}

/** Builds a sortable HTML filter-funnel table from log entries. */
function buildLogFilterTable(rowsArr) {
    const getSortIndicator = (col) => (appState.logSortColumn === col ? (appState.logSortAsc ? ' ↑' : ' ↓') : '');
    const sortCls = (col) => appState.logSortColumn === col ? 'sort-header active' : 'sort-header';

    return '<table class="data-table log-filter-table">' +
        '<thead><tr>' +
            '<th class="' + sortCls('filterStage') + '" data-action="handle-log-sort" data-col="filterStage" style="cursor:pointer;user-select:none;">FILTER STAGE' + getSortIndicator('filterStage') + '</th>' +
            '<th class="' + sortCls('tradesIn') + '" data-action="handle-log-sort" data-col="tradesIn" style="text-align:right;cursor:pointer;user-select:none;">IN' + getSortIndicator('tradesIn') + '</th>' +
            '<th class="' + sortCls('tradesOut') + '" data-action="handle-log-sort" data-col="tradesOut" style="text-align:right;cursor:pointer;user-select:none;">OUT' + getSortIndicator('tradesOut') + '</th>' +
            '<th class="' + sortCls('filtered') + '" data-action="handle-log-sort" data-col="filtered" style="text-align:right;cursor:pointer;user-select:none;">FILTERED' + getSortIndicator('filtered') + '</th>' +
            '<th class="' + sortCls('passRate') + '" data-action="handle-log-sort" data-col="passRate" style="text-align:right;width:120px;cursor:pointer;user-select:none;">PASS RATE' + getSortIndicator('passRate') + '</th>' +
        '</tr></thead>' +
        '<tbody>' + sortLogEntries(rowsArr).map(renderLogFilterRow).join('') + '</tbody>' +
    '</table>';
}

/** Renders the Stock Screening Funnel summary card with qualified ticker pills and eliminated accordion table. */
function renderStockScreeningSection(screeningData, stratSlug, openScreening) {
    const elimId = 'elim-' + stratSlug;
    const isElimOpen = openScreening ? openScreening.has(elimId) : false;
    const tableHtml = buildLogFilterTable(screeningData.stages);

    const qualifiedBadgesHtml = screeningData.qualifiedSymbols.length > 0
        ? screeningData.qualifiedSymbols.map(sym =>
            `<span class="log-stock-badge passed" data-action="focus-log-symbol" data-strat-slug="${escapeAttr(stratSlug)}" data-sym-slug="${escapeAttr(sym.replace(/\W+/g, '-'))}" title="Click to view symbol options analysis">` +
                '✓ ' + escapeHtml(sym) +
            '</span>'
        ).join(' ')
        : '<span class="text-muted" style="font-size:0.8rem">None</span>';

    let eliminatedSectionHtml = '';
    if (screeningData.eliminatedList.length > 0) {
        eliminatedSectionHtml =
            '<div class="log-eliminated-block">' +
                `<div class="log-eliminated-header" data-action="toggle-log-group" data-group-id="${escapeAttr(elimId)}">` +
                    '<div class="flex items-center gap-sm">' +
                        '<span class="card-arrow' + (isElimOpen ? ' open' : '') + '" id="arrow-' + elimId + '">&#9658;</span>' +
                        '<span class="log-eliminated-title">Eliminated Stocks (' + screeningData.eliminatedList.length + ')</span>' +
                        '<span class="card-badge" style="font-size:0.68rem;background:rgba(239,68,68,0.12);color:#ef4444">Filtered Out</span>' +
                    '</div>' +
                '</div>' +
                '<div class="log-eliminated-body' + (isElimOpen ? ' open' : '') + '" id="' + elimId + '">' +
                    '<table class="data-table log-filter-table log-eliminated-table">' +
                        '<thead><tr>' +
                            '<th style="width:110px">SYMBOL</th>' +
                            '<th>FAILED FILTER</th>' +
                            '<th>EVALUATED DETAILS</th>' +
                        '</tr></thead>' +
                        '<tbody>' +
                        screeningData.eliminatedList.map(item =>
                            '<tr>' +
                                '<td><strong class="log-symbol-name" style="font-size:0.82rem">' + escapeHtml(item.symbol) + '</strong></td>' +
                                '<td class="text-danger">' + escapeHtml(item.stage) + '</td>' +
                                '<td class="text-muted" style="font-size:0.78rem">' + (item.details ? escapeHtml(item.details) : '&mdash;') + '</td>' +
                            '</tr>'
                        ).join('') +
                        '</tbody>' +
                    '</table>' +
                '</div>' +
            '</div>';
    }

    return '<div class="log-screening-wrapper">' +
        '<div class="log-screening-card">' +
            '<div class="log-screening-header">' +
                '<div class="flex items-center gap-sm">' +
                    '<span class="log-screening-icon">📊</span>' +
                    '<span class="log-screening-title">Stock Screening Funnel</span>' +
                    '<span class="card-badge">' + screeningData.totalEvaluated + ' symbol' + (screeningData.totalEvaluated !== 1 ? 's' : '') + ' evaluated</span>' +
                    '<span class="card-badge" style="' + (screeningData.qualifiedSymbols.length > 0 ? 'background:rgba(16,185,129,0.15);color:var(--success)' : 'background:rgba(239,68,68,0.15);color:#ef4444') + '">' +
                        screeningData.qualifiedSymbols.length + ' passed' +
                    '</span>' +
                '</div>' +
            '</div>' +
            '<div class="log-screening-table-container">' +
                tableHtml +
            '</div>' +
            '<div class="log-screening-footer">' +
                '<div class="log-qualified-row">' +
                    '<span class="log-footer-label">Qualified Stocks (' + screeningData.qualifiedSymbols.length + '):</span> ' +
                    '<div class="log-badges-wrap">' + qualifiedBadgesHtml + '</div>' +
                '</div>' +
                eliminatedSectionHtml +
            '</div>' +
        '</div>' +
    '</div>';
}

export {
    isStockLevelEntry,
    aggregateStockScreening,
    renderStockScreeningSection,
    sortLogEntries,
    buildLogFilterTable,
    renderLogFilterRow
};
