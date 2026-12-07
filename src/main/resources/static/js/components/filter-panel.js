/**
 * @fileoverview Filter Details Grid Formatter.
 * Renders collapsible option, technical, and fundamental filter summaries inside cards.
 */

import { registerModuleExports } from '../core/formatters.js';
import { appState } from '../core/state.js';

// ── Filter Details Shared UI ──

/**
 * Renders the collapsible Filter Details accordion section for a result card.
 *
 * @param {string|Object} filterConfig - JSON string or object describing strategy/screener filters
 * @param {string} filterId - Unique DOM ID for the toggleable details body
 * @returns {string} HTML markup or empty string when no filters are set
 */
function renderFilterDetailsSection(filterConfig, filterId) {
    if (!filterConfig) return '';
    try {
        const cfg = typeof filterConfig === 'string' ? JSON.parse(filterConfig) : filterConfig;
        const filterGrid = renderFilterGrid(cfg);
        if (filterGrid && !filterGrid.includes('No filters configured')) {
            return `
                <div class="filter-details-section">
                    <div class="filter-details-toggle" data-target="${filterId}">
                        <span class="card-arrow" id="arrow-${filterId}">▶</span>
                        <span>Filter Details</span>
                    </div>
                    <div class="filter-details-body" id="${filterId}">
                        ${filterGrid}
                    </div>
                </div>`;
        }
    } catch (e) { /* ignore parse errors */ }
    return '';
}

/**
 * Wires click expansion toggling onto a card's `.filter-details-toggle` header.
 *
 * @param {HTMLElement} card - Card element containing `.filter-details-toggle`
 */
function attachFilterDetailsToggle(card) {
    const filterToggle = card.querySelector('.filter-details-toggle');
    if (filterToggle) {
        filterToggle.addEventListener('click', (e) => {
            e.stopPropagation();
            const targetId = filterToggle.dataset.target;
            const safeTargetId = (typeof CSS !== 'undefined' && CSS.escape) ? CSS.escape(targetId) : targetId;
            const safeArrowId = (typeof CSS !== 'undefined' && CSS.escape) ? CSS.escape('arrow-' + targetId) : ('arrow-' + targetId);
            const body = card.querySelector('#' + safeTargetId);
            const arrowEl = card.querySelector('#' + safeArrowId);
            if (body) body.classList.toggle('open');
            if (arrowEl) arrowEl.classList.toggle('open');
        });
    }
}

/**
 * Resolves static screener configuration metadata for a screener result from `appConfig`.
 *
 * @param {Object} result - Screener result DTO
 * @returns {Object|null} normalized filter config object or null
 */
function getScreenerConfigFallback(result) {
    if (!result) return null;
    const name = result.screenerName || result.screenerId || '';
    const screeners = (appState.appConfig && appState.appConfig.technicalScreeners)
        || (typeof window !== 'undefined' && window.screenerConfigs) || [];
    const matched = screeners.find(s => (s.alias && s.alias === name) || s.screenerType === name || s.name === name);
    if (!matched) return null;
    const cfg = {};
    if (matched.screenerType) cfg.screenerType = matched.screenerType;
    if (matched.alias) cfg.alias = matched.alias;
    if (matched.securitiesFile) cfg.securitiesFile = matched.securitiesFile;
    if (matched.securities) cfg.securities = matched.securities;
    if (matched.technicalFilters) cfg.technicalFilters = matched.technicalFilters;
    if (matched.fundamentalFilters) cfg.fundamentalFilters = matched.fundamentalFilters;
    return cfg;
}

// ── Filter Params Formatter ──

/**
 * Formats a technical filter condition or configuration value into a human-readable string.
 * Recursively handles arrays, objects (conditions, config, custom range, rules), numbers, and strings,
 * avoiding raw "[object Object]" serialization.
 *
 * @param {*} val - Technical filter condition/config value
 * @returns {string|null} Formatted readable string or null if empty
 */
function formatTechFilterValue(val) {
    if (val === null || val === undefined || val === '') return null;
    if (typeof val === 'boolean') return val ? 'Yes' : 'No';
    if (typeof val === 'number' || typeof val === 'string') return String(val);

    if (Array.isArray(val)) {
        if (val.length === 0) return null;
        return val
            .map(item => (typeof item === 'object' && item !== null) ? formatTechFilterValue(item) : String(item))
            .filter(Boolean)
            .join(', ');
    }

    if (typeof val === 'object') {
        let condStr = '';
        if (val.conditions !== undefined && val.conditions !== null) {
            if (Array.isArray(val.conditions)) {
                condStr = val.conditions
                    .map(c => (typeof c === 'object' && c !== null) ? formatTechFilterValue(c) : String(c))
                    .filter(Boolean)
                    .join(', ');
            } else if (typeof val.conditions === 'object') {
                condStr = formatTechFilterValue(val.conditions);
            } else {
                condStr = String(val.conditions);
            }
        } else if (val.condition !== undefined && val.condition !== null && val.condition !== '') {
            if (typeof val.condition === 'object') {
                if ((val.condition.type === 'CUSTOM_RANGE' || val.condition.condition === 'CUSTOM_RANGE') && (val.condition.min !== undefined || val.condition.max !== undefined)) {
                    condStr = `Custom Range (${val.condition.min ?? ''} - ${val.condition.max ?? ''})`;
                } else if (val.condition.type || val.condition.condition) {
                    const typeKey = val.condition.type || val.condition.condition;
                    const condLabel = TECH_CONDITION_LABELS[typeKey] || typeKey;
                    const extra = Object.entries(val.condition)
                        .filter(([k]) => k !== 'type' && k !== 'condition')
                        .map(([k, v]) => `${k}: ${typeof v === 'object' ? formatTechFilterValue(v) : v}`)
                        .join(', ');
                    condStr = extra ? `${condLabel} (${extra})` : condLabel;
                } else {
                    condStr = Object.entries(val.condition)
                        .map(([k, v]) => `${k}: ${typeof v === 'object' ? formatTechFilterValue(v) : v}`)
                        .join(', ');
                }
            } else if (val.condition === 'CUSTOM_RANGE' && (val.min !== undefined || val.max !== undefined)) {
                condStr = `Custom Range (${val.min ?? ''} - ${val.max ?? ''})`;
            } else {
                condStr = TECH_CONDITION_LABELS[String(val.condition)] || String(val.condition);
            }
        } else if (val.type === 'CUSTOM_RANGE' && (val.min !== undefined || val.max !== undefined)) {
            condStr = `Custom Range (${val.min ?? ''} - ${val.max ?? ''})`;
        } else if (val.type && (val.min !== undefined || val.max !== undefined)) {
            const rangeParts = [val.min !== undefined ? `min: ${val.min}` : '', val.max !== undefined ? `max: ${val.max}` : ''].filter(Boolean);
            const condLabel = TECH_CONDITION_LABELS[val.type] || val.type;
            condStr = `${condLabel} (${rangeParts.join(', ')})`;
        } else if (val.rules !== undefined && val.rules !== null) {
            condStr = Array.isArray(val.rules) ? val.rules.join(', ') : String(val.rules);
        } else if (val.min !== undefined && val.max !== undefined) {
            condStr = `${val.min} - ${val.max}`;
        }

        const configParts = [];
        if (val.config !== undefined && val.config !== null && val.config !== 'default') {
            if (typeof val.config === 'object') {
                if (val.config.period !== undefined) configParts.push(`Period: ${val.config.period}`);
                for (const [ck, cv] of Object.entries(val.config)) {
                    if (ck !== 'period' && cv !== null && cv !== undefined && cv !== '') {
                        configParts.push(`${ck}: ${typeof cv === 'object' ? formatTechFilterValue(cv) : cv}`);
                    }
                }
            } else if (typeof val.config === 'string') {
                configParts.push(`Config: ${val.config}`);
            }
        } else if (val.period !== undefined) {
            configParts.push(`Period: ${val.period}`);
        }
        if (val.lookbackDays !== undefined && val.lookbackDays !== null) {
            configParts.push(`Lookback: ${val.lookbackDays}d`);
        }

        const configStr = configParts.join(', ');

        if (condStr && configStr) {
            return `${condStr} (${configStr})`;
        }
        if (condStr) return condStr;
        if (configStr) return configStr;

        const fallback = Object.entries(val)
            .filter(([k, v]) => v !== null && v !== undefined && v !== '' && (k !== 'config' || v !== 'default'))
            .map(([k, v]) => `${k}: ${typeof v === 'object' ? formatTechFilterValue(v) : v}`)
            .join(', ');

        return fallback || null;
    }

    return String(val);
}

/**
 * Renders a structured key/value grid for strategy filters and nested option/earnings/technical sections.
 *
 * @param {Object} cfg - Filter configuration object
 * @returns {string} HTML markup
 */
function renderFilterGrid(cfg) {
    if (!cfg || typeof cfg !== 'object') return '';
    const entries = Object.entries(cfg);
    if (entries.length === 0) return '';

    const formatLabel = (key) => {
        if (!key) return '';
        const ACRONYMS = new Set(['RSI', 'SMA', 'EMA', 'ATR', 'BB', 'HV', 'DTE', 'CAGR', 'IV', 'PE']);
        if (key.includes('_')) {
            return key.split('_')
                .map(w => ACRONYMS.has(w.toUpperCase()) ? w.toUpperCase() : (w.charAt(0).toUpperCase() + w.slice(1).toLowerCase()))
                .join(' ');
        }
        if (/^[A-Z0-9]+$/.test(key)) {
            return key;
        }
        return key
            .replace(/([A-Z])/g, ' $1')
            .replace(/^./, s => s.toUpperCase())
            .replace(/([a-z])(\d)/g, '$1 $2')
            .trim();
    };

    const formatValue = (v, key) => {
        if (v === null || v === undefined || v === '') return null;
        if (key === 'screenerType' && typeof v === 'string') {
            return SCREENER_TYPE_LABELS[v] || formatLabel(v);
        }
        if (typeof v === 'boolean') return v ? 'Yes' : 'No';
        if (Array.isArray(v)) {
            if (v.length === 0) return null;
            return v.map(item => (typeof item === 'object' && item !== null) ? formatTechFilterValue(item) : String(item)).join(', ');
        }
        if (typeof v === 'object') {
            return formatTechFilterValue(v);
        }
        return String(v);
    };

    let html = '';
    let rootHtml = '';
    let techFiltersHtml = '';
    let fundamentalFiltersHtml = '';
    const nested = [];
    const SKIP_KEYS = new Set(['greeks', 'strategyType', 'strategyId', 'customResultId', 'technicalFilterSummary', 'earningsFilterExpressions', 'earnings_filter_expressions']);

    for (const [key, val] of entries) {
        if (SKIP_KEYS.has(key)) continue;
        if (key === 'targetDTE' && val === 0) continue;
        if (key === 'technicalFilters' && val) {
            if (typeof val === 'string') {
                rootHtml += `<div class="config-item" style="grid-column: 1 / -1"><span class="config-item-label" style="color:var(--accent)">🔬 Tech Filters (Preset)</span><span class="config-item-value">${formatValue(val, key) || String(val)}</span></div>`;
            } else if (typeof val === 'object') {
                techFiltersHtml = renderTechFiltersGrid(val);
            }
            continue;
        }
        if (key === 'fundamentalFilters' && val) {
            if (typeof val === 'object') {
                fundamentalFiltersHtml = renderFundamentalFiltersGrid(val);
            }
            continue;
        }
        if (val !== null && typeof val === 'object' && !Array.isArray(val)) {
            nested.push([key, val]);
        } else {
            const formattedVal = formatValue(val, key);
            if (formattedVal !== null) {
                rootHtml += `<div class="config-item"><span class="config-item-label">${formatLabel(key)}</span><span class="config-item-value">${formattedVal}</span></div>`;
            }
        }
    }
    
    if (rootHtml) {
        html += `<div class="config-grid">${rootHtml}</div>`;
    }

    for (const [key, obj] of nested) {
        const nestedEntries = Object.entries(obj);
        if (nestedEntries.length === 0) continue;
        let nestedHtml = '';
        for (const [k, v] of nestedEntries) {
            const formattedVal = formatValue(v, k);
            if (formattedVal !== null) {
                nestedHtml += `<div class="config-item"><span class="config-item-label">${formatLabel(k)}</span><span class="config-item-value">${formattedVal}</span></div>`;
            }
        }
        if (nestedHtml) {
            const headingPrefix = (key === 'technicalFilters' || key === 'technicalFilter') ? '🔬 '
                : (key === 'fundamentalFilters' || key === 'fundamentalFilter') ? '📊 '
                : (key === 'earningsFilters' || key === 'earningsFilter') ? '📅 ' : '';
            html += `<div class="nested-section"><div class="nested-heading">${headingPrefix}${formatLabel(key)}</div><div class="config-grid">${nestedHtml}</div></div>`;
        }
    }

    if (techFiltersHtml) {
        html += techFiltersHtml;
    }
    if (fundamentalFiltersHtml) {
        html += fundamentalFiltersHtml;
    }

    return html;
}

/** Human-friendly labels for technical filter keys. */
const TECH_FILTER_LABELS = {
    RSI:                   'RSI Condition',
    BOLLINGER_BAND:        'Bollinger Band',
    VOLUME:                'Volume Rules',
    DOLLAR_VOLUME:         'Dollar Volume Rules',
    HISTORICAL_VOLATILITY: 'Historical Volatility',
    PRICE_DROP:            'Price Drop',
    SIMPLE_MOVING_AVERAGE: 'Moving Average Rules',
    EXP_MOVING_AVERAGE:    'Exponential Moving Average Rules',
    HIGH_52W_DROP:         '52-Week High Drop',
    AVERAGE_TRUE_RANGE:    'Average True Range',
};

/** Human-friendly labels for technical screener types. */
const SCREENER_TYPE_LABELS = {
    RSI_BB_BULLISH_CROSSOVER: 'RSI BB Bullish Crossover',
    RSI_BB_BEARISH_CROSSOVER: 'RSI BB Bearish Crossover',
    RSI_OVERSOLD:             'RSI Oversold',
    BB_LOWER:                 'Bollinger Band Lower',
    BELOW_200_DAY_SMA:        'Below 200 Day SMA',
    PRICE_DROP:               'Price Drop',
    HIGH_52W_DROP:            '52-Week High Drop',
    ATR:                      'Average True Range'
};

/** Human-friendly labels for technical filter condition values. */
const TECH_CONDITION_LABELS = {
    OVERSOLD:          'Oversold (<30)',
    BULLISH_CROSSOVER: 'Bullish Crossover (RSI ↑30)',
    OVERBOUGHT:        'Overbought (>70)',
    BEARISH_CROSSOVER: 'Bearish Crossover (RSI ↓70)',
    CUSTOM_RANGE:      'Custom Range',
    LOWER_BAND:        'At/below lower band',
    UPPER_BAND:        'At/above upper band',
};

/**
 * Renders the nested Technical Filters summary grid from a `technicalFilters` object or preset string.
 *
 * @param {Object|string} technicalFilters - Technical filter config or preset name
 * @returns {string} HTML markup or empty string
 */
function renderTechFiltersGrid(technicalFilters) {
    if (!technicalFilters) return '';
    if (typeof technicalFilters === 'string') {
        return `<div class="nested-section"><div class="nested-heading">🔬 Technical Filters (Preset)</div><div class="config-grid"><div class="config-item"><span class="config-item-label">Preset</span><span class="config-item-value">${technicalFilters}</span></div></div></div>`;
    }
    if (typeof technicalFilters !== 'object') return '';

    const parts = [];
    for (const [key, val] of Object.entries(technicalFilters)) {
        const formatted = formatTechFilterValue(val);
        if (formatted !== null && formatted !== undefined && formatted !== '') {
            const label = TECH_FILTER_LABELS[key] || key;
            parts.push(`<div class="config-item"><span class="config-item-label">${label}</span><span class="config-item-value">${formatted}</span></div>`);
        }
    }
    if (parts.length === 0) return '';
    return `<div class="nested-section"><div class="nested-heading">🔬 Technical Filters</div><div class="config-grid">${parts.join('')}</div></div>`;
}


/**
 * Renders the nested Fundamental Filters summary grid from a `fundamentalFilters` object.
 *
 * @param {Object} fundamentalFilters - Fundamental filter conditions map
 * @returns {string} HTML markup or empty string
 */
function renderFundamentalFiltersGrid(fundamentalFilters) {
    if (!fundamentalFilters || typeof fundamentalFilters !== 'object') return '';
    const parts = [];
    for (const [key, val] of Object.entries(fundamentalFilters)) {
        let formatted = '';
        if (val && typeof val === 'object' && Array.isArray(val.conditions)) {
            if (val.conditions.length > 0) {
                formatted = val.conditions.map(c => (typeof c === 'object' && c !== null) ? formatTechFilterValue(c) : String(c)).join(', ');
            }
        } else if (val && typeof val === 'object') {
            formatted = formatTechFilterValue(val);
        } else if (val !== null && val !== undefined && val !== '') {
            formatted = String(val);
        }
        if (formatted) {
            parts.push(`<div class="config-item"><span class="config-item-label">${key}</span><span class="config-item-value">${formatted}</span></div>`);
        }
    }
    if (parts.length === 0) return '';
    return `<div class="nested-section"><div class="nested-heading">📊 Fundamental Filters</div><div class="config-grid">${parts.join('')}</div></div>`;
}

const FILTER_PANEL_EXPORTS = {
    TECH_FILTER_LABELS, TECH_CONDITION_LABELS, SCREENER_TYPE_LABELS,
    formatTechFilterValue, renderFilterGrid, renderTechFiltersGrid, renderFundamentalFiltersGrid,
    renderFilterDetailsSection, attachFilterDetailsToggle, getScreenerConfigFallback
};

registerModuleExports(FILTER_PANEL_EXPORTS);

export {
    TECH_FILTER_LABELS, TECH_CONDITION_LABELS, SCREENER_TYPE_LABELS,
    formatTechFilterValue, renderFilterGrid, renderTechFiltersGrid, renderFundamentalFiltersGrid,
    renderFilterDetailsSection, attachFilterDetailsToggle, getScreenerConfigFallback
};
