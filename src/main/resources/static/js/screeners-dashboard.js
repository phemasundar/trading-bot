/**
 * Trading Bot — Technical Screeners Dashboard
 * Screener strategy listing, card/table rendering, and scheduled screener execution.
 */

import { registerModuleExports, registerActions, escapeAttr, renderDocInfoBtn, showToast, timeAgo, formatDuration, formatLargeNumber, formatMarketCap, formatCompanyName, rsiValue, toggleCard, setDashboardBusy } from './utils.js';
import { initAuth, fetchAndRenderMarketStatus, API, startTimer, showErrorPanel, startPolling } from './auth-api.js';
import { renderFilterDetailsSection, attachFilterDetailsToggle, getScreenerConfigFallback, showDashboardFilterBar, hideDashboardFilterBar, resetDashboardFilter } from './filter-panel.js';
import { CardStore, createSortableHeaderFn } from './trade-table.js';
import { renderCardActionButtons, confirmDeleteCustomScreenerResult } from './custom-cards.js';
import { appState, uiHooks } from './state.js';

const getWinOrLocal = (name, fn) => (typeof window !== 'undefined' && name in window) ? window[name] : fn;

// ── Screener Card & Table Builders ──

function buildScreenerCard(result, isCustom = false) {
    const card = document.createElement('div');
    const hasResults = result.results && result.results.length > 0;
    card.className = hasResults ? 'card' : 'card disabled';

    const cardId = (result.screenerId || 'screener-' + Math.random()).replace(/\s+/g, '-');
    const arrow = `<span class="card-arrow" id="arrow-${cardId}">▶</span>`;

    const isDropScreener = hasResults && result.results[0].dropType && result.results[0].dropType.length > 0;
    CardStore.setTrades(cardId, result.results || [], isDropScreener ? 'drop' : 'screener');
    
    const isExecuteScreenerPage = !!document.getElementById('screener-type');
    const filterConfig = result.filterConfig || result.requestParams || getScreenerConfigFallback(result);
    const params = filterConfig;
    const hasConfig = !!params;
    const hasId = !!(result.screenerId && !isNaN(result.screenerId));

    const hasLoadBtn = isCustom && isExecuteScreenerPage && hasConfig;
    const hasExecuteBtn = isCustom && isExecuteScreenerPage && hasConfig && hasId;
    const hasDeleteBtn = isCustom && (hasId || !!result.screenerId);

    const paramsStr = typeof params === 'string' ? params : JSON.stringify(params);
    const screenerNameStr = result.screenerName || '';

    const actionButtons = renderCardActionButtons({
        hasLoad: hasLoadBtn,
        loadAction: 'load-screener-filters-from-result',
        hasExecute: hasExecuteBtn,
        executeAction: 'reexecute-custom-screener',
        hasDelete: hasDeleteBtn,
        deleteAction: 'confirm-delete-custom-screener',
        dataAttrs: {
            'data-result-id': result.screenerId || '',
            'data-request-params': paramsStr,
            'data-filter-config': paramsStr,
            'data-screener-name': screenerNameStr,
            'data-strategy-name': screenerNameStr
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

    let hasRsi = false;
    let hasBb = false;
    let hasVolume = false;
    let hasMarketCap = false;
    let maPeriodsSet = new Set();
    
    for (const r of results) {
        if (r.rsi && r.rsi !== 0) hasRsi = true;
        if (r.bollingerLower && r.bollingerLower !== 0) hasBb = true;
        if (r.volume && r.volume !== 0) hasVolume = true;
        if (r.marketCapB != null) hasMarketCap = true;
        if (r.maValues) {
            Object.keys(r.maValues).forEach(k => maPeriodsSet.add(Number(k)));
        }
    }
    const maPeriods = Array.from(maPeriodsSet).toSorted((a,b)=>b-a);

    let html = `<table class="data-table">
        <thead><tr>
            ${th('ticker', 'Ticker')}
            <th>Company</th>
            ${th('price', 'Price')}
            ${hasMarketCap ? th('marketCapB', 'Mkt Cap') : ''}
            ${hasVolume ? th('volume', 'Volume') : ''}
            ${hasRsi ? th('rsi', 'RSI') : ''}
            ${hasBb ? '<th>BB (L-U)</th>' : ''}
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

        const detailStr = escapeAttr(detailLines.join('\n'));
        const techIndicatorsAttr = escapeAttr(r.allTechnicalIndicatorsSummary || r.formattedSummary || '');

        html += `<tr class="trade-row" data-row-index="${idx}" data-details="${detailStr}" data-tech-indicators="${techIndicatorsAttr}">
            <td><strong class="${typeClass}">${r.symbol || ''}</strong></td>
            <td><span class="text-muted" title="${r.companyName || ''}">${formatCompanyName(r.companyName)}</span></td>
            <td class="text-mono">${price}</td>
            ${hasMarketCap ? `<td class="text-mono">${r.marketCapB != null ? formatMarketCap(r.marketCapB) : '-'}</td>` : ''}
            ${hasVolume ? `<td>${volume}</td>` : ''}
            ${hasRsi ? `<td>${rsi}</td>` : ''}
            ${hasBb ? `<td class="text-muted small">${bb}</td>` : ''}
            ${maPeriods.map(p => {
                const val = r.maValues && r.maValues[p];
                return `<td>${(typeof val === 'number' && val !== 0) ? val.toFixed(2) : '-'}</td>`;
            }).join('\n            ')}
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

function buildDropScreenerTable(results, cardId = null) {
    const state = cardId ? (appState.tableSortState[cardId] || { column: null, direction: 'asc' }) : null;
    const th = createSortableHeaderFn(cardId, state);

    const hasMarketCapDrop = results.some(r => r.marketCapB != null);

    let html = `<table class="data-table">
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
        const techIndicatorsAttr = escapeAttr(r.allTechnicalIndicatorsSummary || r.formattedSummary || '');

        html += `<tr class="trade-row" data-row-index="${idx}" data-details="${detailStr}" data-tech-indicators="${techIndicatorsAttr}">
            <td><strong class="text-danger">${r.symbol || ''}</strong></td>
            <td><span class="text-muted" title="${r.companyName || ''}">${formatCompanyName(r.companyName)}</span></td>
            <td class="text-mono">${price}</td>
            ${hasMarketCapDrop ? `<td class="text-mono">${r.marketCapB != null ? formatMarketCap(r.marketCapB) : '-'}</td>` : ''}
            <td class="text-muted text-mono">${refPrice}</td>
            <td><span style="color: ${dropColor}; font-weight: 700;">-${dropPct}%</span></td>
            <td>${volume}</td>
            <td class="text-muted small">${dropType}</td>
        </tr>`;
    }

    html += '</tbody></table>';
    return html;
}

// ── Screeners Dashboard (screeners.html) ──

async function initScreenerDashboard() {
    const authed = await initAuth();
    if (!authed) return;
    if (!appState.appConfig) {
        try {
            appState.appConfig = await API.get('/api/config');
        } catch (e) { /* ignore */ }
    }
    await loadScreenerStrategies();
    await loadScreenerResults();
    await checkScreenerExecutionStatus();
    fetchAndRenderMarketStatus();
}

async function loadScreenerStrategies() {
    const screenerContainer = document.getElementById('screener-checkboxes');
    if (!screenerContainer) return;

    try {
        const screeners = await API.get('/api/screeners');
        if (screeners.length === 0) {
            screenerContainer.innerHTML = `<span class="text-muted">No screeners configured</span>`;
        } else {
            screenerContainer.innerHTML = screeners.map(s => {
                const infoBtn = renderDocInfoBtn(s.descriptionFile, s.name, 'margin-left: 4px;');
                return `
                <div class="flex items-center" style="margin-bottom: 8px;">
                    <label class="checkbox-label" style="margin: 0;">
                        <input type="checkbox" value="${s.index}" data-type="screener">
                        <span>${s.name}</span>
                    </label>
                    ${infoBtn}
                </div>`;
            }).join('');
        }
        const badge = document.getElementById('screener-count-badge');
        if (badge) badge.textContent = `(${screeners.length})`;
    } catch (e) {
        screenerContainer.innerHTML = `<span class="text-muted">Failed to load screeners</span>`;
    }
}

async function loadScreenerResults() {
    const screenerContainer = document.getElementById('screener-results-container');
    if (!screenerContainer) return;

    getWinOrLocal('resetDashboardFilter', resetDashboardFilter)('screeners');

    try {
        const screenerResults = await API.get('/api/results/screeners').catch(() => []);
        screenerContainer.replaceChildren();
        if (!screenerResults || screenerResults.length === 0) {
            screenerContainer.innerHTML = '<div class="empty-state"><div class="empty-state-icon">🔎</div>No technical screener results yet. Execute a screener to see results.</div>';
            getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('screeners');
        } else {
            for (const r of screenerResults) {
                screenerContainer.appendChild(buildScreenerCard(r));
            }
            getWinOrLocal('showDashboardFilterBar', showDashboardFilterBar)('screeners');
        }
    } catch (e) {
        screenerContainer.innerHTML = `<div class="empty-state text-danger">Failed to load screener results: ${e.message}</div>`;
        getWinOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)('screeners');
    }
}

async function checkScreenerExecutionStatus() {
    try {
        const status = await API.get('/api/status');
        if (status.alerts && status.alerts.length > 0) {
            showErrorPanel(status.alerts);
        }
        if (status.running) {
            appState.currentExecutionTaskName = status.currentTask || "";
            setDashboardBusy(true);
            startTimer(status.startTimeMs);
            getWinOrLocal('startPolling', startPolling)(() => {
                setDashboardBusy(false);
                loadScreenerResults();
                showToast('Execution completed!');
            });
        }
    } catch (e) { /* ignore */ }
}

async function executeScreenersSelected() {
    const checkedScreeners = document.querySelectorAll('#screener-checkboxes input[type="checkbox"]:checked');
    const screenerIndices = Array.from(checkedScreeners).map(c => parseInt(c.value));
    if (screenerIndices.length === 0) {
        showToast('Select at least one screener', 'error');
        return;
    }
    try {
        setDashboardBusy(true);
        const res = await API.post('/api/execute', { strategyIndices: [], screenerIndices });
        showToast(res.message);
        startTimer(Date.now());
        getWinOrLocal('startPolling', startPolling)(() => {
            setDashboardBusy(false);
            loadScreenerResults();
            showToast('Screener execution completed!');
        });
    } catch (e) {
        setDashboardBusy(false);
        showToast(e.message, 'error');
    }
}

uiHooks.buildScreenerTable = buildScreenerTable;
uiHooks.buildDropScreenerTable = buildDropScreenerTable;
registerActions({
    'confirm-delete-custom-screener': (el) => confirmDeleteCustomScreenerResult(el.dataset.resultId, el.closest('.card')),
    'execute-screeners-selected': () => executeScreenersSelected()
});

const SCREENERS_DASHBOARD_EXPORTS = {
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable,
    initScreenerDashboard,
    loadScreenerStrategies,
    loadScreenerResults,
    checkScreenerExecutionStatus,
    executeScreenersSelected
};

registerModuleExports(SCREENERS_DASHBOARD_EXPORTS);

export {
    buildScreenerCard,
    buildScreenerTable,
    buildDropScreenerTable,
    initScreenerDashboard,
    loadScreenerStrategies,
    loadScreenerResults,
    checkScreenerExecutionStatus,
    executeScreenersSelected
};
