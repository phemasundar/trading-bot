/**
 * @fileoverview Core Value Formatters, HTML Escapers & Test Export Registry.
 * Pure formatting helpers for HTML attributes, timestamps, volumes, breakevens, option legs, and Greek pills.
 */

import { isNodeTestEnv } from './state.js';

/** Escapes HTML special characters for safe embedding inside double-quoted attributes. */
function escapeAttr(str) {
    if (!str) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

/** Escapes `<`, `>`, and `&` inside text nodes without altering quotes. */
function escapeHtmlContent(str) {
    return (str || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

/** Escapes HTML special characters for body text and attribute fragments. */
function escapeHtml(str) {
    if (!str) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#039;');
}

/** Decodes HTML-escaped attribute strings back to raw JSON/text. */
function decodeAttr(str) {
    return (str || '').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&lt;/g, '<').replace(/&gt;/g, '>');
}

/** Formats an ISO date/timestamp string as a compact relative elapsed label. */
function timeAgo(dateStr) {
    if (!dateStr) return 'Unknown';
    const normalized = /^\d{4}-\d{2}-\d{2}$/.test(String(dateStr)) ? `${dateStr}T00:00:00` : dateStr;
    const diff = Date.now() - new Date(normalized).getTime();
    if (diff < 60000) return 'Just now';

    const mins = Math.floor(diff / 60000);
    const hours = Math.floor(diff / 3600000);
    const days = Math.floor(diff / 86400000);

    if (days > 0) return `${days}d ago`;
    if (hours > 0) return `${hours}h ago`;
    if (mins > 0) return `${mins}m ago`;
    return 'Just now';
}

/** Formats an execution duration in milliseconds into `Xm Ys`, `X.Ys`, or `Xms`. */
function formatDuration(ms) {
    if (!ms || ms <= 0) return null;
    if (ms >= 60000) return `${(ms / 60000).toFixed(1)}m`;
    if (ms >= 1000) return `${(ms / 1000).toFixed(1)}s`;
    return `${ms}ms`;
}

/** Formats numeric counts using `K` or `M` compact suffixes. */
function formatLargeNumber(num) {
    if (!num && num !== 0) return '-';
    if (num >= 1000000) return (num / 1000000).toFixed(1) + 'M';
    if (num >= 1000) return (num / 1000).toFixed(1) + 'K';
    return num.toString();
}

/** Formats share volume with K/M/B suffixes, defaulting to `'0'` when empty. */
function formatVolume(vol) {
    if (vol == null || isNaN(vol) || vol === 0) return '0';
    if (vol >= 1_000_000_000) return (vol / 1_000_000_000).toFixed(2) + 'B';
    if (vol >= 1_000_000) return (vol / 1_000_000).toFixed(2) + 'M';
    if (vol >= 1_000) return (vol / 1_000).toFixed(1) + 'K';
    return String(Math.round(vol));
}

/** Formats market capitalization in billions (`$XX.XXB`). */
function formatMarketCap(capB) {
    if (capB == null || isNaN(Number(capB))) return '-';
    return `$${Number(capB).toFixed(2)}B`;
}

/** Truncates long company names to 10 characters with an ellipsis. */
function formatCompanyName(name) {
    if (!name) return '-';
    return name.length > 10 ? name.substring(0, 10) + '...' : name;
}

/** Formats corporate revenue figures into `$X.XXB`, `$X.XM`, or comma-separated USD. */
function formatRevenue(value) {
    if (value == null) return '—';
    const num = Number(value);
    if (isNaN(num)) return '—';
    if (num >= 1e9) return `$${(num / 1e9).toFixed(2)}B`;
    if (num >= 1e6) return `$${(num / 1e6).toFixed(1)}M`;
    return `$${num.toLocaleString()}`;
}

/** Renders a BMO/AMC/unknown earnings timing pill badge. */
function formatHourBadge(hour) {
    if (hour === 'bmo') return '<span class="cal-hour-badge bmo">BMO</span>';
    if (hour === 'amc') return '<span class="cal-hour-badge amc">AMC</span>';
    return '<span class="cal-hour-badge unknown">—</span>';
}

/** Renders an RSI numeric value with oversold (`<30`) / overbought (`>70`) semantic styling. */
function rsiValue(val) {
    if (val === null || val === undefined || isNaN(val)) return 'N/A';
    const cls = val < 30 ? 'text-success' : (val > 70 ? 'text-danger' : '');
    return `<span class="${cls}">${Number(val).toFixed(1)}</span>`;
}

/** Formats a trade's option legs as stacked BUY/SELL strike chips. */
function formatLegs(trade) {
    if (!trade || !trade.legs || !Array.isArray(trade.legs) || trade.legs.length === 0) {
        return '-';
    }
    return trade.legs.map(l => {
        const action = l.action || '';
        const type = l.optionType || '';
        const strike = l.strike ? l.strike.toFixed(0) : '';
        const qty = (l.quantity && l.quantity > 1) ? `${l.quantity}x ` : '';
        return `<span class="leg-chip ${action === 'SELL' ? 'leg-sell' : 'leg-buy'}">${action} ${qty}${strike} ${type}</span>`;
    }).join('<br>');
}

/** Formats lower/upper breakeven prices, percentage offsets, and LEAP breakeven CAGR. */
function formatBreakeven(trade) {
    const parts = [];
    if (trade.breakEvenPrice) {
        let be = `$${trade.breakEvenPrice.toFixed(2)}`;
        if (trade.breakEvenPercent) {
            be += ` <span class="text-muted">(${trade.breakEvenPercent.toFixed(1)}%)</span>`;
        }
        parts.push(be);
    }
    if (trade.upperBreakEvenPrice && Math.abs(trade.upperBreakEvenPrice - (trade.breakEvenPrice || 0)) > 0.01) {
        let ube = `$${trade.upperBreakEvenPrice.toFixed(2)}`;
        if (trade.upperBreakEvenPercent) {
            ube += ` <span class="text-muted">(${trade.upperBreakEvenPercent.toFixed(1)}%)</span>`;
        }
        parts.push(ube);
    }

    if (trade.breakevenCAGR != null) {
        parts.push(`CAGR: ${trade.breakevenCAGR.toFixed(1)}%`);
    }

    return parts.join('<br>') || '-';
}

/** Extracts `YYYY-MM-DD` from an expiration timestamp string. */
function formatExpiryDate(dateStr) {
    if (!dateStr) return '';
    return dateStr.substring(0, 10);
}

/** Renders Delta/Gamma/Theta/Vega static polarity indicator pills for a strategy card. */
function renderGreeksPills(greeks) {
    if (!greeks) return '';
    const labels = [
        { key: 'delta', symbol: 'Δ' },
        { key: 'gamma', symbol: 'Γ' },
        { key: 'theta', symbol: 'Θ' },
        { key: 'vega', symbol: 'V' }
    ];
    const pills = labels.map(({ key, symbol }) => {
        const val = (greeks[key] || 'neutral').toLowerCase();
        const cls = val === 'positive' ? 'greek-positive'
            : val === 'negative' ? 'greek-negative'
                : 'greek-neutral';
        const sign = val === 'positive' ? '+' : val === 'negative' ? '−' : '';
        return `<span class="greek-pill ${cls}" title="${key.charAt(0).toUpperCase() + key.slice(1)}: ${val}">${symbol}${sign}</span>`;
    }).join('');
    return `<span class="greek-pills">${pills}</span>`;
}

/**
 * Registers module symbols onto `globalThis`/`window` only in Node/Jest test environments.
 */
function registerModuleExports(exportsObj) {
    if (!isNodeTestEnv()) return;
    if (typeof globalThis !== 'undefined') Object.assign(globalThis, exportsObj);
    if (typeof window !== 'undefined') Object.assign(window, exportsObj);
}

const FORMATTER_EXPORTS = {
    registerModuleExports, escapeAttr, escapeHtmlContent, escapeHtml, decodeAttr, timeAgo,
    formatDuration, formatLargeNumber, formatVolume, formatMarketCap, formatCompanyName,
    formatRevenue, formatHourBadge, rsiValue, formatLegs, formatBreakeven, formatExpiryDate,
    renderGreeksPills
};

registerModuleExports(FORMATTER_EXPORTS);

export {
    registerModuleExports, escapeAttr, escapeHtmlContent, escapeHtml, decodeAttr, timeAgo,
    formatDuration, formatLargeNumber, formatVolume, formatMarketCap, formatCompanyName,
    formatRevenue, formatHourBadge, rsiValue, formatLegs, formatBreakeven, formatExpiryDate,
    renderGreeksPills
};
