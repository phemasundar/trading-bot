/**
 * @fileoverview Trade Row Expansion & Similar Historical Trades Modal.
 * Renders expandable option-chain contract grids, Expected Move annotations,
 * live IV rank context, and historical trade similarity modals.
 */

import { registerModuleExports, escapeHtmlContent, decodeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { createModalOverlay } from './modals-help.js';
import { API } from '../core/auth-api.js';
import { CardStore } from '../core/state.js';
import { buildTradeTable, injectTodayPerformance } from './trade-table.js';

/**
 * Renders an option-chain attribute grid for each leg of an expanded trade row.
 *
 * @param {Array<Object>} legsOptionData - Per-leg action, optionType, and raw optionData entries
 * @returns {string} HTML markup for the option-chain details panel
 */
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
            ['52W Low', fmtDollar(d.low52Week)]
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

/**
 * Formats 1-sigma Expected Move price boundaries and tier notes for trade details display.
 *
 * @param {Object} trade - Trade DTO containing Expected Move metrics
 * @returns {string} formatted multi-line Expected Move summary or empty string
 */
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

let _tradeRowClicksDoc = null;

/**
 * Binds idempotent document-level click handling to expand/collapse `.trade-row` detail panels
 * and fetch 1Y IV Rank / Percentile context on expansion.
 */
function initTradeRowClicks() {
    if (typeof document === 'undefined' || _tradeRowClicksDoc === document) return;
    _tradeRowClicksDoc = document;
    document.addEventListener('click', (e) => {
        const row = e.target && e.target.closest ? e.target.closest('.trade-row') : null;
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
            } catch (err) {}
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
                            </div>`;
                    } else {
                        ivPanel.innerHTML = `<span class="text-muted">No IV data available</span>`;
                    }
                })
                .catch(() => {
                    ivPanel.innerHTML = `<span class="text-muted">IV Data not available</span>`;
                });
        }
    });
}

/**
 * Opens a modal displaying historical trades similar to the selected trade setup.
 *
 * @param {string} cardId - Owning card or strategy identifier
 * @param {Object|string} tradeRaw - Trade DTO or HTML-escaped JSON string
 * @param {Event|null} [event] - Originating click event to stop row propagation
 */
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

    const existingOverlay = document.getElementById('history-modal-overlay');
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
                <button type="button" class="btn btn-secondary" data-action="close-modal">✕ Close</button>
            </div>
            <div id="history-modal-body">
                <div class="empty-state"><div class="spinner"></div>Loading similar historical trades...</div>
            </div>`
    });

    const strategyId = cardId ? cardId.replace(/-[0-9a-fA-F-]+$/, '') : '';
    API.post('/api/strategies/history/similar-trades', { strategyId, trade, limit: 20 })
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
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => initTradeRowClicks());
    } else {
        initTradeRowClicks();
    }
}

registerActions({
    'show-trade-history': (el, e) => showTradeHistoryModal(el.dataset.strategyId, el.dataset.trade, e)
});

const TRADE_DETAILS_MODAL_EXPORTS = {
    renderOptionDataTable, formatExpectedMoveDetail, initTradeRowClicks, showTradeHistoryModal
};

registerModuleExports(TRADE_DETAILS_MODAL_EXPORTS);

export {
    renderOptionDataTable, formatExpectedMoveDetail, initTradeRowClicks, showTradeHistoryModal
};
