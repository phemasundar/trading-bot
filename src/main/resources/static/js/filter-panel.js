/**
 * Trading Bot — Filter Details & Results Filter Bar
 * Renders option/technical/fundamental filter summaries and interactive results filter bars.
 */

import { registerModuleExports, registerActions, escapeHtmlContent, updateToggleAllTermsButtonState } from './utils.js';
import { appState, CardStore } from './state.js';

// ── Filter Details Shared UI ──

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
        if (key === 'maxDTE' && val === 2147483647) continue;
        if ((key === 'targetDTE' || key === 'minDTE' || key === 'minReturnOnRisk' || key === 'minReturnOnRiskCAGR') && val === 0) continue;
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


// ── Shared Results Filter Bar Component ──

/**
 * Builds standard element ID mappings for a results filter bar instance.
 */
function createFilterBarConfig(prefix, containerId, supportsDate = true) {
    return {
        barId: `${prefix}-filter-bar`,
        columnSelectId: `${prefix}-filter-column`,
        textInputId: `${prefix}-filter-text`,
        dateGroupId: supportsDate ? `${prefix}-filter-date-group` : null,
        dateModeId: supportsDate ? `${prefix}-filter-date-mode` : null,
        dateInputId: supportsDate ? `${prefix}-filter-date` : null,
        searchBtnId: `${prefix}-filter-btn`,
        clearBtnId: `${prefix}-filter-clear`,
        summaryId: `${prefix}-filter-summary`,
        containerId,
        supportsDate
    };
}

const DASHBOARD_FILTER_CONFIG = {
    options: createFilterBarConfig('options', 'results-container', true),
    'custom-options': createFilterBarConfig('custom-options', 'custom-results', true),
    screeners: createFilterBarConfig('screeners', 'screener-results-container', false)
};

/**
 * Triggers results filtering on Enter while ignoring IME composition confirmation keystrokes.
 */
function handleFilterInputKeydown(event, prefix) {
    if (event && event.key === 'Enter') {
        if (typeof event.preventDefault === 'function') event.preventDefault();
        if (event.isComposing || event.keyCode === 229) return;
        applyDashboardFilter(prefix);
    }
}

/**
 * Renders the shared results filter bar component into its mount element.
 */
function renderResultsFilterBar(prefix, targetEl = null) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg || typeof document === 'undefined') return null;

    const bar = targetEl || document.getElementById(cfg.barId);
    if (!bar) return null;
    if (document.getElementById(cfg.columnSelectId)) return bar;

    const dateOptionHtml = cfg.supportsDate
        ? '<option value="expiry">Expiry Date</option>'
        : '';
    const dateGroupHtml = cfg.supportsDate ? `
        <div id="${cfg.dateGroupId}" class="filter-date-group" style="display:none;">
            <select id="${cfg.dateModeId}" class="filter-select filter-select-sm" aria-label="Expiry date comparison">
                <option value="before">On or Before</option>
                <option value="after">On or After</option>
            </select>
            <input type="date" id="${cfg.dateInputId}" class="filter-input filter-input-date"
                   aria-label="Expiry date"
                   data-keydown-action="filter-input-keydown" data-prefix="${prefix}" />
        </div>` : '';

    bar.innerHTML = `
        <search class="filter-bar-row">
            <select id="${cfg.columnSelectId}" class="filter-select" aria-label="Filter column" data-change-action="filter-column-change" data-prefix="${prefix}">
                <option value="ticker" selected>Ticker</option>
                ${dateOptionHtml}
            </select>
            <input type="text" id="${cfg.textInputId}" class="filter-input"
                   aria-label="Ticker symbol"
                   placeholder="e.g. AAPL"
                   autocorrect="off" autocapitalize="none" spellcheck="false"
                   data-keydown-action="filter-input-keydown" data-prefix="${prefix}" />${dateGroupHtml}
            <button type="button" id="${cfg.searchBtnId}" class="btn btn-primary btn-sm filter-search-btn"
                    data-action="apply-dashboard-filter" data-prefix="${prefix}">
                🔍 Search
            </button>
            <button type="button" id="${cfg.clearBtnId}" class="btn btn-ghost btn-sm"
                    style="display:none;" data-action="clear-dashboard-filter" data-prefix="${prefix}">
                ✕ Clear
            </button>
        </search>
        <div id="${cfg.summaryId}" class="filter-summary-text" role="status" aria-live="polite"></div>`;

    return bar;
}

/**
 * Mounts all declarative `[data-results-filter]` filter bar placeholders in the document.
 */
function initResultsFilterBars() {
    if (typeof document === 'undefined') return;
    document.querySelectorAll('[data-results-filter]').forEach(el => {
        const prefix = el.getAttribute('data-results-filter');
        if (prefix) renderResultsFilterBar(prefix, el);
    });
}

function showDashboardFilterBar(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;
    const bar = document.getElementById(cfg.barId);
    if (bar) {
        if (bar.hasAttribute('data-results-filter')) renderResultsFilterBar(prefix, bar);
        bar.style.display = '';
    }
}

function hideDashboardFilterBar(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;
    const bar = document.getElementById(cfg.barId);
    if (bar) bar.style.display = 'none';
}

function resetDashboardFilter(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;

    if (appState.activeDashboardFilters) {
        delete appState.activeDashboardFilters[prefix];
    }

    const bar = document.getElementById(cfg.barId);
    if (bar && bar.hasAttribute('data-results-filter')) renderResultsFilterBar(prefix, bar);

    const colSelect = document.getElementById(cfg.columnSelectId);
    const textInput = document.getElementById(cfg.textInputId);
    const dateGroup = cfg.dateGroupId ? document.getElementById(cfg.dateGroupId) : null;
    const dateInput = cfg.dateInputId ? document.getElementById(cfg.dateInputId) : null;
    const searchBtn = document.getElementById(cfg.searchBtnId);
    const clearBtn = document.getElementById(cfg.clearBtnId);
    const summary = document.getElementById(cfg.summaryId);

    if (colSelect) colSelect.value = 'ticker';
    if (textInput) { textInput.value = ''; textInput.style.display = 'inline-block'; }
    if (dateGroup) dateGroup.style.display = 'none';
    if (dateInput) dateInput.value = '';
    if (searchBtn) searchBtn.style.display = 'inline-block';
    if (clearBtn) clearBtn.style.display = 'none';
    if (summary) summary.replaceChildren();
}

function onFilterColumnChange(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;

    const colSelect = document.getElementById(cfg.columnSelectId);
    const textInput = document.getElementById(cfg.textInputId);
    const dateGroup = cfg.dateGroupId ? document.getElementById(cfg.dateGroupId) : null;
    const searchBtn = document.getElementById(cfg.searchBtnId);
    const clearBtn = document.getElementById(cfg.clearBtnId);
    const summary = document.getElementById(cfg.summaryId);

    const selected = colSelect ? colSelect.value : '';

    if (!selected) {
        if (textInput) { textInput.value = ''; textInput.style.display = 'none'; }
        if (dateGroup) dateGroup.style.display = 'none';
        if (searchBtn) searchBtn.style.display = 'none';
        if (clearBtn) clearBtn.style.display = 'none';
        if (summary) summary.replaceChildren();
        return;
    }

    const isDate = (selected === 'expiry');

    if (textInput) {
        textInput.style.display = isDate ? 'none' : '';
        if (!isDate) { textInput.value = ''; setTimeout(() => textInput.focus(), 50); }
    }
    if (dateGroup) {
        dateGroup.style.display = isDate ? '' : 'none';
    }
    if (searchBtn) searchBtn.style.display = '';
    if (clearBtn) clearBtn.style.display = 'none';
    if (summary) summary.replaceChildren();
}

const DASHBOARD_FILTER_EXTRACTORS = {
    ticker: item => (item.symbol || '').toLowerCase(),
    expiry: item => (item.expiryDate || '').substring(0, 10)
};

function getDashboardItemValue(item, columnKey) {
    const extractor = DASHBOARD_FILTER_EXTRACTORS[columnKey];
    return extractor ? extractor(item) : '';
}

function matchesDashboardFilter(itemOrOpts, columnKey, filterValue, dateMode = 'before') {
    let item = itemOrOpts;
    if (itemOrOpts && typeof itemOrOpts === 'object' && 'item' in itemOrOpts && 'columnKey' in itemOrOpts) {
        ({ item, columnKey, filterValue, dateMode = 'before' } = itemOrOpts);
    }

    const itemValue = getDashboardItemValue(item, columnKey);
    if (!itemValue) return false;

    if (columnKey === 'expiry') {
        if (!filterValue) return false;
        return dateMode === 'after'
            ? itemValue >= filterValue
            : itemValue <= filterValue;
    }

    return itemValue.includes(filterValue.toLowerCase().trim());
}

/**
 * Resolves the active dashboard filter state for a DOM element based on its owning results container.
 */
function getActiveFilterForElement(el) {
    if (!el || !appState.activeDashboardFilters) return null;
    for (const [prefix, cfg] of Object.entries(DASHBOARD_FILTER_CONFIG)) {
        const activeFilter = appState.activeDashboardFilters[prefix];
        if (!activeFilter) continue;
        const container = document.getElementById(cfg.containerId);
        if (container && container.contains(el)) {
            return activeFilter;
        }
    }
    return null;
}

/**
 * Applies an active dashboard filter to all `.trade-row` elements inside a card or table container,
 * toggling `.filter-hidden` and `.filter-match` classes and returning the matched row count.
 */
function applyFilterToCardRows(scopeEl, cardId, filterState) {
    if (!scopeEl || !cardId || !filterState) return 0;
    const rawData = typeof CardStore !== 'undefined' ? CardStore.getTrades(cardId) : [];
    if (!rawData || !Array.isArray(rawData)) return 0;

    const { columnKey, filterValue, dateMode } = filterState;
    const matchingSymbols = new Set();
    rawData.forEach(item => {
        if (matchesDashboardFilter({ item, columnKey, filterValue, dateMode })) {
            matchingSymbols.add(getDashboardItemValue(item, 'ticker'));
        }
    });

    const rows = scopeEl.querySelectorAll('tbody .trade-row');
    let cardMatchCount = 0;

    rows.forEach(row => {
        const sym = (row.dataset.symbol || row.querySelector('td strong')?.textContent || '').toLowerCase();

        let isMatch;
        if (columnKey === 'expiry') {
            const rowExpiry = row.dataset ? row.dataset.expiry : '';
            const rawItem = rowExpiry
                ? { symbol: sym, expiryDate: rowExpiry }
                : rawData.find(d => (d.symbol || '').toLowerCase() === sym);
            isMatch = rawItem ? matchesDashboardFilter({ item: rawItem, columnKey, filterValue, dateMode }) : false;
        } else {
            isMatch = matchingSymbols.has(sym);
        }

        row.classList.toggle('filter-hidden', !isMatch);
        row.classList.toggle('filter-match', isMatch);
        if (isMatch) cardMatchCount++;
    });

    return cardMatchCount;
}

function applyDashboardFilter(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;

    const colSelect = document.getElementById(cfg.columnSelectId);
    const textInput = document.getElementById(cfg.textInputId);
    const dateInput = cfg.dateInputId ? document.getElementById(cfg.dateInputId) : null;
    const dateModeSelect = cfg.dateModeId ? document.getElementById(cfg.dateModeId) : null;
    const clearBtn = document.getElementById(cfg.clearBtnId);
    const summary = document.getElementById(cfg.summaryId);
    const container = document.getElementById(cfg.containerId);

    const columnKey = colSelect ? colSelect.value : '';
    if (!columnKey) {
        if (summary) summary.innerHTML = '<span class="filter-no-match">Please select a column to filter by.</span>';
        return;
    }

    const isDate = (columnKey === 'expiry');
    const filterValue = isDate
        ? (dateInput ? dateInput.value : '')
        : (textInput ? textInput.value.trim() : '');

    if (!filterValue) {
        if (summary) summary.innerHTML = '<span class="filter-no-match">Please enter a value to search for.</span>';
        return;
    }

    const dateMode = dateModeSelect ? dateModeSelect.value : 'before';
    const activeFilter = { columnKey, filterValue, dateMode };
    if (!appState.activeDashboardFilters) appState.activeDashboardFilters = {};
    appState.activeDashboardFilters[prefix] = activeFilter;

    const cards = container ? container.querySelectorAll('.card') : [];
    let totalMatches = 0;
    let cardsWithMatches = 0;
    const termGroupsWithMatches = new Set();

    cards.forEach(card => {
        const cardId = card.querySelector('.card-header')?.dataset?.target;
        if (!cardId) return;

        const rawData = typeof CardStore !== 'undefined' ? CardStore.getTrades(cardId) : [];
        if (!rawData || !Array.isArray(rawData)) return;

        const cardMatchCount = applyFilterToCardRows(card, cardId, activeFilter);

        const detailPanels = card.querySelectorAll('.trade-detail-panel');
        detailPanels.forEach(panel => panel.remove());

        const contentEl = document.getElementById(`content-${cardId}`);
        const arrowEl = document.getElementById(`arrow-${cardId}`);

        if (cardMatchCount > 0) {
            if (contentEl && !contentEl.classList.contains('open')) {
                contentEl.classList.add('open');
                if (arrowEl) arrowEl.classList.add('open');
            }
            
            const termGroupBody = card.closest('.term-group-body');
            if (termGroupBody) {
                termGroupsWithMatches.add(termGroupBody.id);
                if (termGroupBody.classList.contains('hidden')) {
                    termGroupBody.classList.remove('hidden');
                    const termArrowEl = document.getElementById(`arrow-${termGroupBody.id}`);
                    if (termArrowEl) termArrowEl.classList.add('open');
                }
            }

            totalMatches += cardMatchCount;
            cardsWithMatches++;
        } else {
            if (contentEl) contentEl.classList.remove('open');
            if (arrowEl) arrowEl.classList.remove('open');
        }
    });

    if (container) {
        container.querySelectorAll('.term-group-body').forEach(body => {
            if (!termGroupsWithMatches.has(body.id)) {
                body.classList.add('hidden');
                const arrowEl = document.getElementById(`arrow-${body.id}`);
                if (arrowEl) arrowEl.classList.remove('open');
            }
        });
        updateToggleAllTermsButtonState(container);
    }

    if (clearBtn) clearBtn.style.display = '';
    if (summary) {
        if (totalMatches === 0) {
            summary.innerHTML = `<span class="filter-no-match">No matches found for "${escapeHtmlContent(filterValue)}".</span>`;
        } else {
            const stratWord = cardsWithMatches === 1 ? 'strategy' : 'strategies';
            summary.innerHTML = `<span class="filter-match-count">${totalMatches} match${totalMatches !== 1 ? 'es' : ''}</span> across <span class="filter-match-count">${cardsWithMatches} ${stratWord}</span>.`;
        }
    }
}

function clearDashboardFilter(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;

    if (appState.activeDashboardFilters) {
        delete appState.activeDashboardFilters[prefix];
    }

    const textInput = document.getElementById(cfg.textInputId);
    const dateInput = cfg.dateInputId ? document.getElementById(cfg.dateInputId) : null;
    const clearBtn = document.getElementById(cfg.clearBtnId);
    const summary = document.getElementById(cfg.summaryId);
    const container = document.getElementById(cfg.containerId);

    if (textInput) textInput.value = '';
    if (dateInput) dateInput.value = '';
    if (clearBtn) clearBtn.style.display = 'none';
    if (summary) summary.replaceChildren();
    if (container) {
        container.querySelectorAll('.trade-row.filter-hidden').forEach(row => {
            row.classList.remove('filter-hidden', 'filter-match');
        });
        container.querySelectorAll('.trade-row.filter-match').forEach(row => {
            row.classList.remove('filter-match');
        });

        container.querySelectorAll('.card').forEach(card => {
            const cardId = card.querySelector('.card-header')?.dataset?.target;
            if (!cardId) return;
            const contentEl = document.getElementById(`content-${cardId}`);
            const arrowEl = document.getElementById(`arrow-${cardId}`);
            if (contentEl) contentEl.classList.remove('open');
            if (arrowEl) arrowEl.classList.remove('open');
        });

        container.querySelectorAll('.term-group-body').forEach(body => {
            body.classList.add('hidden');
            const arrowEl = document.getElementById(`arrow-${body.id}`);
            if (arrowEl) arrowEl.classList.remove('open');
        });

        container.querySelectorAll('.trade-detail-panel').forEach(p => p.remove());
        container.querySelectorAll('.trade-row.selected').forEach(r => r.classList.remove('selected'));
        updateToggleAllTermsButtonState(container);
    }
}

registerActions({
    'filter-column-change': (el) => onFilterColumnChange(el.dataset.prefix),
    'filter-input-keydown': (el, e) => handleFilterInputKeydown(e, el.dataset.prefix),
    'apply-dashboard-filter': (el) => applyDashboardFilter(el.dataset.prefix),
    'clear-dashboard-filter': (el) => clearDashboardFilter(el.dataset.prefix)
});

const FILTER_PANEL_EXPORTS = {
    TECH_FILTER_LABELS, TECH_CONDITION_LABELS, SCREENER_TYPE_LABELS, DASHBOARD_FILTER_CONFIG,
    formatTechFilterValue, renderFilterGrid, renderTechFiltersGrid, renderFundamentalFiltersGrid,
    renderFilterDetailsSection, attachFilterDetailsToggle, getScreenerConfigFallback, createFilterBarConfig,
    handleFilterInputKeydown, renderResultsFilterBar, initResultsFilterBars, showDashboardFilterBar,
    hideDashboardFilterBar, resetDashboardFilter, onFilterColumnChange, getDashboardItemValue,
    matchesDashboardFilter, getActiveFilterForElement, applyFilterToCardRows, applyDashboardFilter, clearDashboardFilter
};

registerModuleExports(FILTER_PANEL_EXPORTS);

export {
    TECH_FILTER_LABELS, TECH_CONDITION_LABELS, SCREENER_TYPE_LABELS, DASHBOARD_FILTER_CONFIG,
    formatTechFilterValue, renderFilterGrid, renderTechFiltersGrid, renderFundamentalFiltersGrid,
    renderFilterDetailsSection, attachFilterDetailsToggle, getScreenerConfigFallback, createFilterBarConfig,
    handleFilterInputKeydown, renderResultsFilterBar, initResultsFilterBars, showDashboardFilterBar,
    hideDashboardFilterBar, resetDashboardFilter, onFilterColumnChange, getDashboardItemValue,
    matchesDashboardFilter, getActiveFilterForElement, applyFilterToCardRows, applyDashboardFilter, clearDashboardFilter
};
