/**
 * @fileoverview Interactive Results Filter Bar Controller.
 * Renders and manages client-side ticker/expiry filtering across dashboard and custom result cards.
 */

import { registerModuleExports, escapeHtmlContent } from '../core/formatters.js';
import { registerActions, updateToggleAllTermsButtonState } from '../core/dom-actions.js';
import { appState, CardStore } from '../core/state.js';

/**
 * Builds standard element ID mappings for a results filter bar instance.
 *
 * @param {string} prefix - Filter bar prefix (`options`, `custom-options`, `screeners`)
 * @param {string} containerId - Owning results container DOM ID
 * @param {boolean} [supportsDate=true] - Whether expiry date filtering is available
 * @returns {Object} filter bar configuration object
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

/** Predefined filter bar configurations keyed by view prefix. */
const DASHBOARD_FILTER_CONFIG = {
    options: createFilterBarConfig('options', 'results-container', true),
    'custom-options': createFilterBarConfig('custom-options', 'custom-results', true),
    screeners: createFilterBarConfig('screeners', 'screener-results-container', false)
};

/** Column value extractors used by `matchesDashboardFilter`. */
const DASHBOARD_FILTER_EXTRACTORS = {
    ticker: item => (item.symbol || '').toLowerCase(),
    expiry: item => (item.expiryDate || '').substring(0, 10)
};

/**
 * Triggers results filtering on Enter while ignoring IME composition confirmation keystrokes.
 *
 * @param {KeyboardEvent} event - Keydown event from filter input
 * @param {string} prefix - Filter bar prefix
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
 *
 * @param {string} prefix - Filter bar prefix
 * @param {HTMLElement|null} [targetEl=null] - Optional explicit mount element
 * @returns {HTMLElement|null} rendered filter bar element or null
 */
function renderResultsFilterBar(prefix, targetEl = null) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg || typeof document === 'undefined') return null;

    const bar = targetEl || document.getElementById(cfg.barId);
    if (!bar) return null;
    if (document.getElementById(cfg.columnSelectId)) return bar;

    const dateOptionHtml = cfg.supportsDate ? '<option value="expiry">Expiry Date</option>' : '';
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

/**
 * Displays (and lazily renders if needed) the results filter bar for `prefix`.
 *
 * @param {string} prefix - Filter bar prefix
 */
function showDashboardFilterBar(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;
    const bar = document.getElementById(cfg.barId);
    if (bar) {
        if (bar.hasAttribute('data-results-filter')) renderResultsFilterBar(prefix, bar);
        bar.style.display = '';
    }
}

/**
 * Hides the results filter bar for `prefix`.
 *
 * @param {string} prefix - Filter bar prefix
 */
function hideDashboardFilterBar(prefix) {
    const cfg = DASHBOARD_FILTER_CONFIG[prefix];
    if (!cfg) return;
    const bar = document.getElementById(cfg.barId);
    if (bar) bar.style.display = 'none';
}

/**
 * Clears active filter state and resets all filter bar controls to default ticker mode.
 *
 * @param {string} prefix - Filter bar prefix
 */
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

/**
 * Toggles filter inputs between text search and date picker when the column selector changes.
 *
 * @param {string} prefix - Filter bar prefix
 */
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

/**
 * Extracts a normalized comparison value for `columnKey` from a trade/screener item.
 *
 * @param {Object} item - Trade or screener result row
 * @param {string} columnKey - Column identifier (`ticker` or `expiry`)
 * @returns {string} normalized value or empty string
 */
function getDashboardItemValue(item, columnKey) {
    const extractor = DASHBOARD_FILTER_EXTRACTORS[columnKey];
    return extractor ? extractor(item) : '';
}

/**
 * Tests whether a trade or screener row matches the active filter criteria.
 *
 * @param {Object} itemOrOpts - Row object or options bag `{ item, columnKey, filterValue, dateMode }`
 * @param {string} [columnKey] - Column key when positional args are passed
 * @param {string} [filterValue] - Search query or YYYY-MM-DD date string
 * @param {string} [dateMode='before'] - Date comparison mode (`before` or `after`)
 * @returns {boolean} true if the item matches
 */
function matchesDashboardFilter(itemOrOpts, columnKey, filterValue, dateMode = 'before') {
    let item = itemOrOpts;
    if (itemOrOpts && typeof itemOrOpts === 'object' && 'item' in itemOrOpts && 'columnKey' in itemOrOpts) {
        ({ item, columnKey, filterValue, dateMode = 'before' } = itemOrOpts);
    }

    const itemValue = getDashboardItemValue(item, columnKey);
    if (!itemValue) return false;

    if (columnKey === 'expiry') {
        if (!filterValue) return false;
        return dateMode === 'after' ? itemValue >= filterValue : itemValue <= filterValue;
    }

    return itemValue.includes(filterValue.toLowerCase().trim());
}

/**
 * Resolves the active dashboard filter state for a DOM element based on its owning results container.
 *
 * @param {HTMLElement} el - Element inside a results container
 * @returns {Object|null} active filter `{ columnKey, filterValue, dateMode }` or null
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
 *
 * @param {HTMLElement} scopeEl - Card or container element
 * @param {string} cardId - Card store key
 * @param {Object} filterState - `{ columnKey, filterValue, dateMode }`
 * @returns {number} number of matched rows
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

/**
 * Applies the user's filter selection across all rendered cards and term groups under `prefix`.
 *
 * @param {string} prefix - Filter bar prefix
 */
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
        card.querySelectorAll('.trade-detail-panel').forEach(panel => panel.remove());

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

/**
 * Clears active row/card filters and collapses result cards and term groups back to default.
 *
 * @param {string} prefix - Filter bar prefix
 */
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

const RESULTS_FILTER_BAR_EXPORTS = {
    DASHBOARD_FILTER_CONFIG, createFilterBarConfig, handleFilterInputKeydown,
    renderResultsFilterBar, initResultsFilterBars, showDashboardFilterBar, hideDashboardFilterBar,
    resetDashboardFilter, onFilterColumnChange, getDashboardItemValue, matchesDashboardFilter,
    getActiveFilterForElement, applyFilterToCardRows, applyDashboardFilter, clearDashboardFilter
};

registerModuleExports(RESULTS_FILTER_BAR_EXPORTS);

export {
    DASHBOARD_FILTER_CONFIG, createFilterBarConfig, handleFilterInputKeydown,
    renderResultsFilterBar, initResultsFilterBars, showDashboardFilterBar, hideDashboardFilterBar,
    resetDashboardFilter, onFilterColumnChange, getDashboardItemValue, matchesDashboardFilter,
    getActiveFilterForElement, applyFilterToCardRows, applyDashboardFilter, clearDashboardFilter
};
