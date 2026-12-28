/**
 * @fileoverview Technical Screener Card & Table Renderer.
 * Renders expandable screener result cards and sortable standard & price-drop tables.
 */

import { escapeAttr, timeAgo, formatDuration, formatLargeNumber, formatMarketCap, formatCompanyName, rsiValue } from '../core/formatters.js';
import { registerActions, toggleCard } from '../core/dom-actions.js';
import { renderFilterDetailsSection, attachFilterDetailsToggle } from './filter-panel.js';
import { createSortableHeaderFn } from './table-sorter.js';
import './trade-details-modal.js';
import { renderCardActionButtons } from './card-dialogs-templates.js';
import { confirmDeleteCustomScreenerResult } from './custom-cards.js';
import { appState, CardStore, uiHooks } from '../core/state.js';

/**
 * Renders an expandable screener result card element (shared by dashboard and custom screener pages).
 *
 * @param {Object} result - Screener execution result DTO
 * @param {boolean} [isCustom=false] - True for custom saved execution cards
 * @returns {HTMLDivElement} rendered card element
 */
function buildScreenerCard(result, isCustom = false) {
    const card = document.createElement('div');
    const hasResults = result.results && result.results.length > 0;
    card.className = hasResults ? 'card' : 'card disabled';

    const cardId = (result.screenerId || 'screener-' + Math.random()).replace(/\s+/g, '-');
    const arrow = `<span class="card-arrow" id="arrow-${cardId}">▶</span>`;

    const isDropScreener = hasResults && result.results[0].dropType && result.results[0].dropType.length > 0;
    CardStore.setTrades(cardId, result.results || [], isDropScreener ? 'drop' : 'screener');

    const isExecuteScreenerPage = !!document.getElementById('screener-type');
    const filterConfig = result.filterConfig;
    const hasConfig = !!filterConfig && typeof filterConfig === 'object';
    const hasId = !!(result.screenerId && !isNaN(result.screenerId));

    const hasLoadBtn = isCustom && isExecuteScreenerPage && hasConfig;
    const hasExecuteBtn = isCustom && isExecuteScreenerPage && hasConfig && hasId;
    const hasDeleteBtn = isCustom && (hasId || !!result.screenerId);

    const screenerNameStr = result.screenerName || '';
    if (hasConfig) {
        CardStore.setFilterConfig(cardId, filterConfig);
    }
    CardStore.setCardName(cardId, screenerNameStr);

    const actionButtons = renderCardActionButtons({
        hasLoad: hasLoadBtn,
        loadAction: 'load-screener-filters-from-result',
        hasExecute: hasExecuteBtn,
        executeAction: 'reexecute-custom-screener',
        hasDelete: hasDeleteBtn,
        deleteAction: 'confirm-delete-custom-screener',
        dataAttrs: {
            'data-card-id': cardId,
            'data-result-id': result.screenerId || ''
        }
    });
    const loadFiltersBtn = actionButtons.loadBtn;
    const executeBtn = actionButtons.executeBtn;
    const deleteBtn = actionButtons.deleteBtn;

    const filterId = `filters-${cardId}`;
    const filterDetailsHtml = renderFilterDetailsSection(filterConfig, filterId);

    card.innerHTML = `
        <div class="card-header" data-target="${cardId}">
            <div class="flex items-center gap-sm flex-wrap" style="width: 100%;">
                ${arrow}
                <span class="card-name">${result.screenerName || 'Screener'}</span>
                <span class="card-badge" style="background-color: var(--primary); color: #fff;">Screener</span>
                ${loadFiltersBtn}
                ${executeBtn}
                ${deleteBtn}
            </div>
            <span class="card-stats">Last run: ${timeAgo(result.updatedAt)} · Found: ${result.resultsFound || 0}${(() => { const d = formatDuration(result.executionTimeMs); return d ? ` · ⏱ ${d}` : ''; })()}</span>
        </div>
        ${filterDetailsHtml}
        <div class="card-content" id="content-${cardId}">
            ${buildScreenerTable(result.results || [], cardId)}
        </div>`;

    if (hasResults) {
        card.querySelector('.card-header').addEventListener('click', () => toggleCard(cardId));
    } else {
        card.querySelector('.card-header').style.cursor = 'default';
    }

    attachFilterDetailsToggle(card);

    return card;
}

/**
 * Renders the HTML table for standard technical indicator screener results (delegating price drops).
 *
 * @param {Array<Object>} results - ScreeningResult rows
 * @param {string|null} [cardId=null] - Card store key for sortable headers
 * @returns {string} HTML markup
 */
function buildScreenerTable(results, cardId = null) {
    if (!results || results.length === 0) {
        return '<div class="empty-state"><div class="empty-state-icon">🔎</div>No stocks found</div>';
    }

    const isDropScreener = results[0].dropType && results[0].dropType.length > 0;

    if (isDropScreener) {
        return buildDropScreenerTable(results, cardId);
    }

    const state = cardId ? (appState.tableSortState[cardId] || { column: null, direction: 'asc' }) : null;
    const th = createSortableHeaderFn(cardId, state);

    const cfg = cardId ? CardStore.getFilterConfig(cardId) : null;
    const isAtrScreener = !!(cfg && (cfg.screenerType === 'ATR' || (cfg.technicalFilters && cfg.technicalFilters.AVERAGE_TRUE_RANGE)));
    const isVolatilityScreener = !!(cfg && (
        cfg.screenerType === 'VOLATILITY'
        || (cfg.technicalFilters && (cfg.technicalFilters.VOLATILITY || cfg.technicalFilters.IMPLIED_VOLATILITY))
    ));

    let hasRsi = false;
    let hasBb = false;
    let hasVolume = false;
    let hasMarketCap = false;
    const maPeriodsSet = new Set();

    for (const r of results) {
        if (r.rsi && r.rsi !== 0) hasRsi = true;
        if (r.bollingerLower && r.bollingerLower !== 0) hasBb = true;
        if (r.volume && r.volume !== 0) hasVolume = true;
        if (r.marketCapB != null) hasMarketCap = true;
        if (r.maValues) {
            Object.keys(r.maValues).forEach(k => maPeriodsSet.add(Number(k)));
        }
    }
    const maPeriods = Array.from(maPeriodsSet).toSorted((a, b) => b - a);
    const showAtrCols = isAtrScreener && results.some(r => r.atr != null);
    const showVolCols = isVolatilityScreener || (!hasRsi && !hasBb && !showAtrCols
        && results.some(r => r.historicalVolatility != null || r.ivPercentile != null));

    let html = `<table class="data-table ledger-table">
        <thead><tr>
            ${th('ticker', 'Ticker')}
            <th>Company</th>
            ${th('price', 'Price')}
            ${hasMarketCap ? th('marketCapB', 'Mkt Cap') : ''}
            ${hasVolume ? th('volume', 'Volume') : ''}
            ${hasRsi ? th('rsi', 'RSI') : ''}
            ${hasBb ? '<th>BB (L-U)</th>' : ''}
            ${showAtrCols ? `${th('atr', 'ATR')}\n            ${th('natr', 'NATR')}` : ''}
            ${showVolCols ? `${th('hv', 'HV %')}\n            ${th('hvRank', 'HV Rank')}\n            ${th('ivPercentile', 'IV %ile / Rank')}` : ''}
            ${maPeriods.map(p => th(`ma_${p}`, `SMA ${p}`)).join('\n            ')}
        </tr></thead><tbody>`;

    for (let idx = 0; idx < results.length; idx++) {
        const r = results[idx];
        const typeClass = r.signalType === 'BULLISH' ? 'text-success' : (r.signalType === 'BEARISH' ? 'text-danger' : 'text-muted');

        const price = (typeof r.currentPrice === 'number') ? `$${r.currentPrice.toFixed(2)}` : '-';
        const volume = formatLargeNumber(r.volume);
        const rsi = (typeof r.rsi === 'number') ? rsiValue(r.rsi) : '-';
        const bb = (typeof r.bollingerLower === 'number' && typeof r.bollingerUpper === 'number')
            ? `${r.bollingerLower.toFixed(1)} - ${r.bollingerUpper.toFixed(1)}` : '-';

        const detailLines = [];
        detailLines.push(`💰 Price: $${(typeof r.currentPrice === 'number') ? r.currentPrice.toFixed(2) : '-'}`);
        detailLines.push(`📊 Volume: ${(typeof r.volume === 'number') ? r.volume.toLocaleString() : '-'}`);

        if (typeof r.rsi === 'number' && r.rsi !== 0) {
            let rsiLine = `📈 RSI: ${r.rsi.toFixed(2)}`;
            if (typeof r.previousRsi === 'number' && r.previousRsi !== 0) rsiLine += ` (prev: ${r.previousRsi.toFixed(2)})`;
            if (r.rsiBullishCrossover) rsiLine += ' ⬆️ CROSSOVER';
            else if (r.rsiBearishCrossover) rsiLine += ' ⬇️ CROSSOVER';
            else if (r.rsiOversold) rsiLine += ' 🔴 OVERSOLD';
            else if (r.rsiOverbought) rsiLine += ' 🟢 OVERBOUGHT';
            detailLines.push(rsiLine);
        }

        if (typeof r.bollingerLower === 'number' && r.bollingerLower !== 0) {
            let bbLine = '📉 BB: ';
            if (r.priceTouchingLowerBand) bbLine += `Touching Lower ($${r.bollingerLower.toFixed(2)})`;
            else if (r.priceTouchingUpperBand) bbLine += `Touching Upper ($${r.bollingerUpper.toFixed(2)})`;
            else bbLine += `Within bands ($${r.bollingerLower.toFixed(2)} - $${r.bollingerUpper.toFixed(2)})`;
            detailLines.push(bbLine);
        }

        const belowMAs = [];
        const aboveMAs = [];
        if (r.maValues) {
            maPeriods.forEach(p => {
                const val = r.maValues[p];
                if (typeof val === 'number' && val !== 0) {
                    if (r.currentPrice < val) belowMAs.push(`SMA${p}`);
                    else aboveMAs.push(`SMA${p}`);
                }
            });
        }
        if (belowMAs.length > 0 || aboveMAs.length > 0) {
            let maLine = '📊 MAs: ';
            if (belowMAs.length > 0) maLine += `Below ${belowMAs.join(', ')}`;
            if (belowMAs.length > 0 && aboveMAs.length > 0) maLine += ' | ';
            if (aboveMAs.length > 0) maLine += `Above ${aboveMAs.join(', ')}`;
            detailLines.push(maLine);
        }

        if (typeof r.atr === 'number') {
            const natrVal = (typeof r.currentPrice === 'number' && r.currentPrice > 0)
                ? ((r.atr / r.currentPrice) * 100).toFixed(2) + '%'
                : null;
            detailLines.push(`📏 ATR: $${r.atr.toFixed(2)}${natrVal ? ` (NATR: ${natrVal})` : ''}`);
        }

        if (typeof r.historicalVolatility === 'number' || typeof r.historicalVolatilityRank === 'number') {
            const hvParts = [];
            if (typeof r.historicalVolatility === 'number') hvParts.push(`${r.historicalVolatility.toFixed(1)}%`);
            if (typeof r.historicalVolatilityRank === 'number') hvParts.push(`Rank: ${r.historicalVolatilityRank.toFixed(1)}`);
            detailLines.push(`📈 HV: ${hvParts.join(' · ')}`);
        }

        if (typeof r.ivPercentile === 'number' || typeof r.ivRank === 'number' || typeof r.currentIV === 'number') {
            const ivParts = [];
            if (typeof r.ivPercentile === 'number') ivParts.push(`%ile: ${r.ivPercentile.toFixed(1)}%`);
            if (typeof r.ivRank === 'number') ivParts.push(`Rank: ${r.ivRank.toFixed(1)}%`);
            if (typeof r.currentIV === 'number') ivParts.push(`ATM: ${r.currentIV.toFixed(1)}%`);
            detailLines.push(`📊 IV: ${ivParts.join(' · ')}`);
        }

        const atrCell = showAtrCols
            ? `<td data-zone="metric" data-col="atr" data-label="ATR" class="text-mono">${typeof r.atr === 'number' ? '$' + r.atr.toFixed(2) : '-'}</td>
            <td data-zone="metric" data-col="natr" data-label="NATR" class="text-mono">${(typeof r.atr === 'number' && typeof r.currentPrice === 'number' && r.currentPrice > 0) ? ((r.atr / r.currentPrice) * 100).toFixed(2) + '%' : '-'}</td>`
            : '';
        const ivPair = (typeof r.ivPercentile === 'number' || typeof r.ivRank === 'number')
            ? `${typeof r.ivPercentile === 'number' ? r.ivPercentile.toFixed(1) + '%' : '-'} / ${typeof r.ivRank === 'number' ? r.ivRank.toFixed(1) + '%' : '-'}`
            : '-';
        const volColsHtml = showVolCols
            ? `<td data-zone="metric" data-col="hv" data-label="HV %" class="text-mono">${typeof r.historicalVolatility === 'number' ? r.historicalVolatility.toFixed(1) + '%' : '-'}</td>
            <td data-zone="metric" data-col="hvRank" data-label="HV Rank" class="text-mono">${typeof r.historicalVolatilityRank === 'number' ? r.historicalVolatilityRank.toFixed(1) : '-'}</td>
            <td data-zone="metric" data-col="ivPercentile" data-label="IV %ile / Rank" class="text-mono">${ivPair}</td>`
            : '';

        const detailStr = escapeAttr(detailLines.join('\n'));
        const techIndicatorsAttr = escapeAttr(r.allTechnicalIndicatorsSummary || '');

        html += `<tr class="trade-row" data-row-index="${idx}" data-details="${detailStr}" data-tech-indicators="${techIndicatorsAttr}">
            <td data-zone="identity" data-col="ticker" data-label="Ticker"><strong class="${typeClass}">${r.symbol || ''}</strong></td>
            <td data-zone="identity" data-col="company" data-label="Company"><span class="text-muted" title="${r.companyName || ''}">${formatCompanyName(r.companyName)}</span></td>
            <td data-zone="identity" data-col="price" data-label="Price" class="text-mono">${price}</td>
            ${hasMarketCap ? `<td data-zone="metric" data-col="marketCapB" data-label="Mkt Cap" class="text-mono">${r.marketCapB != null ? formatMarketCap(r.marketCapB) : '-'}</td>` : ''}
            ${hasVolume ? `<td data-zone="metric" data-col="volume" data-label="Volume">${volume}</td>` : ''}
            ${hasRsi ? `<td data-zone="metric" data-col="rsi" data-label="RSI">${rsi}</td>` : ''}
            ${hasBb ? `<td data-zone="metric" data-col="bb" data-label="BB (L-U)" class="text-muted small">${bb}</td>` : ''}
            ${atrCell}
            ${volColsHtml}
            ${maPeriods.map(p => {
                const val = r.maValues && r.maValues[p];
                return `<td data-zone="metric" data-col="ma_${p}" data-label="SMA ${p}">${(typeof val === 'number' && val !== 0) ? val.toFixed(2) : '-'}</td>`;
            }).join('\n            ')}
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

/**
 * Renders a specialized sortable HTML table for Price Drop / 52W High Drop screener results.
 *
 * @param {Array<Object>} results - Price-drop ScreeningResult rows
 * @param {string|null} [cardId=null] - Card store key
 * @returns {string} HTML markup
 */
function buildDropScreenerTable(results, cardId = null) {
    const state = cardId ? (appState.tableSortState[cardId] || { column: null, direction: 'asc' }) : null;
    const th = createSortableHeaderFn(cardId, state);

    const hasMarketCapDrop = results.some(r => r.marketCapB != null);

    let html = `<table class="data-table ledger-table">
        <thead><tr>
            ${th('ticker', 'Ticker')}
            <th>Company</th>
            ${th('price', 'Current Price')}
            ${hasMarketCapDrop ? th('marketCapB', 'Mkt Cap') : ''}
            ${th('refPrice', 'Ref Price')}
            ${th('dropPct', 'Drop %')}
            ${th('volume', 'Volume')}
            <th>Type</th>
        </tr></thead><tbody>`;

    let sorted = results.map((item, idx) => ({ item, idx }));
    if (!state || !state.column) {
        sorted = sorted.toSorted((a, b) => (b.item.dropPercent || 0) - (a.item.dropPercent || 0));
    }

    for (const { item: r, idx } of sorted) {
        const price = (typeof r.currentPrice === 'number') ? `$${r.currentPrice.toFixed(2)}` : '-';
        const refPrice = (typeof r.referencePrice === 'number') ? `$${r.referencePrice.toFixed(2)}` : '-';
        const dropPct = (typeof r.dropPercent === 'number') ? r.dropPercent.toFixed(2) : '0';
        const volume = formatLargeNumber(r.volume);
        const dropType = r.dropType || '-';

        const dropVal = r.dropPercent || 0;
        const dropColor = dropVal >= 20 ? '#ff4444' : dropVal >= 10 ? '#ff6b6b' : dropVal >= 5 ? '#ffa07a' : '#ffcc80';

        const detailLines = [
            `📉 Drop: ${dropPct}% (${dropType})`,
            `💰 Current: ${price}`,
            `📌 Reference: ${refPrice}`,
            `📊 Volume: ${(typeof r.volume === 'number') ? r.volume.toLocaleString() : '-'}`,
            ...(r.marketCapB != null ? [`🏢 Mkt Cap: ${formatMarketCap(r.marketCapB)}`] : [])
        ];
        const detailStr = escapeAttr(detailLines.join('\n'));
        const techIndicatorsAttr = escapeAttr(r.allTechnicalIndicatorsSummary || '');

        html += `<tr class="trade-row" data-row-index="${idx}" data-details="${detailStr}" data-tech-indicators="${techIndicatorsAttr}">
            <td data-zone="identity" data-col="ticker" data-label="Ticker"><strong class="text-danger">${r.symbol || ''}</strong></td>
            <td data-zone="identity" data-col="company" data-label="Company"><span class="text-muted" title="${r.companyName || ''}">${formatCompanyName(r.companyName)}</span></td>
            <td data-zone="identity" data-col="price" data-label="Price" class="text-mono">${price}</td>
            ${hasMarketCapDrop ? `<td data-zone="metric" data-col="marketCapB" data-label="Mkt Cap" class="text-mono">${r.marketCapB != null ? formatMarketCap(r.marketCapB) : '-'}</td>` : ''}
            <td data-zone="metric" data-col="refPrice" data-label="Ref Price" class="text-muted text-mono">${refPrice}</td>
            <td data-zone="metric" data-col="dropPct" data-label="Drop %"><span style="color: ${dropColor}; font-weight: 700;">-${dropPct}%</span></td>
            <td data-zone="metric" data-col="volume" data-label="Volume">${volume}</td>
            <td data-zone="identity" data-col="dropType" data-label="Type" class="text-muted small">${dropType}</td>
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

uiHooks.buildScreenerTable = buildScreenerTable;
uiHooks.buildDropScreenerTable = buildDropScreenerTable;
registerActions({
    'confirm-delete-custom-screener': (el) => confirmDeleteCustomScreenerResult(el.dataset.resultId, el.closest('.card'))
});

export {
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable
};
