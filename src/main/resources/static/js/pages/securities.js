/**
 * @fileoverview Trading Bot — Securities Analysis Page Script.
 * Fetches discovered securities groups, loads precalculated indicators from Supabase,
 * and renders modern interactive cards with dynamic indicator tracking.
 */

import { escapeHtml, escapeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import { createSecurityCardHtml, createPendingCardHtml } from '../components/security-card.js';
import '../components/expected-move-modal.js';

let securitiesGroups = [];
let filterConfig = null;
const indicatorsCache = new Map();
const loadedGroups = new Set();
let globalSearchQuery = '';

/**
 * Initializes the Securities page by loading filter metadata and discovered groups in parallel.
 *
 * @returns {Promise<void>}
 */
async function initSecuritiesPage() {
    await Promise.all([
        loadFilterConfig(),
        loadSecuritiesGroups()
    ]);
}

/**
 * Loads simplified filter config from /api/securities/filter-config
 */
async function loadFilterConfig() {
    try {
        filterConfig = await API.get('/api/securities/filter-config');
        renderFilterSummary(filterConfig);
    } catch (e) {
        console.warn('Failed to load filter config:', e);
        renderFilterSummaryFallback();
    }
}

/**
 * Populates the indicator summary chips from the loaded filter configuration.
 *
 * @param {object} cfg - Payload returned by `/api/securities/filter-config`.
 */
function renderFilterSummary(cfg) {
    const f = cfg?.filters || {};
    const rsi = f.rsi;
    const bb = f.bollinger;
    const ma = f.moving_averages;
    const ema = f.exponential_moving_averages;
    const vol = f.volume;
    const vola = f.volatility;

    if (rsi) {
        setChipText('chip-rsi', `RSI (${rsi.period}): < ${rsi.oversold} / > ${rsi.overbought}`);
    }
    if (bb) {
        setChipText('chip-bb', `BB (${bb.period}, ${bb.stdDev}σ)`);
    }
    if (ma?.periods) {
        setChipText('chip-ma', `SMAs: ${ma.periods.join(', ')}`);
    }
    if (ema?.periods) {
        setChipText('chip-ema', `EMAs: ${ema.periods.join(', ')}`);
    }
    if (vol?.sma_periods) {
        setChipText('chip-vol', `Vol SMAs: ${vol.sma_periods.join(', ')}`);
    }
    if (vola) {
        setChipText('chip-vola', `ATR (${vola.atr_period}) / HV (${vola.hv_period})`);
    }
}

/** Populates indicator summary chips with default values when config loading fails. */
function renderFilterSummaryFallback() {
    setChipText('chip-rsi', 'RSI: 14 (<30 / >70)');
    setChipText('chip-bb', 'BB: 20, 2.0σ');
    setChipText('chip-ma', 'SMAs: 20, 50, 100, 200');
    setChipText('chip-ema', 'EMAs: 9, 21, 50');
    setChipText('chip-vol', 'Vol SMAs: 20, 50');
    setChipText('chip-vola', 'ATR: 14 / HV: 20');
}

/**
 * Sets the text content of a summary chip element if present.
 *
 * @param {string} id - DOM element id of the chip.
 * @param {string} text - Label text to display.
 */
function setChipText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
}

/**
 * Loads discovered securities file blocks from /api/securities/groups
 */
async function loadSecuritiesGroups() {
    const container = document.getElementById('securities-groups-container');
    try {
        securitiesGroups = await API.get('/api/securities/groups');

        if (!securitiesGroups || securitiesGroups.length === 0) {
            container.innerHTML = `
                <div class="empty-state card">
                    <p>No securities files found in <code>src/main/resources/securities/</code>.</p>
                </div>`;
            return;
        }

        renderSecuritiesGroups(securitiesGroups);

        // Automatically expand the first group for immediate visual richness
        if (securitiesGroups.length > 0) {
            toggleGroupBlock(securitiesGroups[0].id, true);
        }
    } catch (e) {
        console.error('Failed to load securities groups:', e);
        container.innerHTML = `
            <div class="error-state card">
                <p>Failed to load securities groups: ${escapeHtml(e.message)}</p>
                <button class="btn btn-primary" data-action="reload-securities-groups" style="margin-top:12px;">Retry</button>
            </div>`;
    }
}

/**
 * Renders the collapsible accordion blocks for each securities file
 */
function renderSecuritiesGroups(groups) {
    const container = document.getElementById('securities-groups-container');
    container.innerHTML = groups.map(group => `
        <div class="securities-group-block card" id="group-card-${group.id}">
            <div class="group-header" data-action="toggle-security-group" data-group-id="${escapeAttr(group.id)}">
                <div class="group-header-left">
                    <span class="card-arrow" id="arrow-${group.id}">▶</span>
                    <span class="group-icon">📁</span>
                    <span class="group-title">${escapeHtml(group.displayName)}</span>
                    <span class="badge badge-subtle">${escapeHtml(group.fileName)}</span>
                </div>
                <div class="group-header-right">
                    <span class="badge badge-count" id="count-badge-${group.id}">${group.symbolCount} symbols</span>
                    <span class="status-indicator" id="status-ind-${group.id}">Click to view</span>
                </div>
            </div>
            <div class="group-body" id="body-${group.id}" style="display:none;">
                <div class="group-inner-toolbar">
                    <div class="group-search-wrapper">
                        <span class="search-icon">🔍</span>
                        <input type="text" class="form-input group-search-input"
                               placeholder="Filter within ${escapeHtml(group.displayName)}..."
                               data-input-action="filter-security-group" data-group-id="${escapeAttr(group.id)}">
                    </div>
                    <div class="group-stats-label" id="stats-${group.id}">
                        Showing ${group.symbolCount} securities
                    </div>
                </div>
                <div class="securities-cards-grid" id="grid-${group.id}">
                    <div class="loading-inline">
                        <div class="spinner-sm"></div>
                        <span>Fetching indicator records from Supabase...</span>
                    </div>
                </div>
            </div>
        </div>
    `).join('');
}

/**
 * Toggles a group block open/closed and triggers lazy indicator fetching
 */
async function toggleGroupBlock(groupId, forceOpen = false) {
    const body = document.getElementById(`body-${groupId}`);
    const arrow = document.getElementById(`arrow-${groupId}`);
    const statusInd = document.getElementById(`status-ind-${groupId}`);
    if (!body || !arrow) return;

    const isOpen = body.style.display !== 'none';
    const shouldOpen = forceOpen ? true : !isOpen;

    if (shouldOpen) {
        body.style.display = 'block';
        arrow.classList.add('open');
        if (statusInd) statusInd.textContent = 'Loaded';

        // Lazy load data if not yet loaded
        if (!loadedGroups.has(groupId)) {
            await loadGroupData(groupId);
        } else {
            renderGroupCards(groupId);
        }
    } else {
        body.style.display = 'none';
        arrow.classList.remove('open');
    }
}

/**
 * Fetches indicator data for symbols in a group from /api/securities/data
 */
async function loadGroupData(groupId) {
    const group = securitiesGroups.find(g => g.id === groupId);
    if (!group) return;

    const grid = document.getElementById(`grid-${groupId}`);
    const statusInd = document.getElementById(`status-ind-${groupId}`);

    // Identify symbols needing fetch
    const symbolsToFetch = group.symbols.filter(s => !indicatorsCache.has(s.toUpperCase()));

    if (symbolsToFetch.length > 0) {
        try {
            if (statusInd) statusInd.textContent = 'Syncing...';
            const data = await API.post('/api/securities/data', { symbols: symbolsToFetch });
            if (data) {
                Object.entries(data).forEach(([sym, result]) => {
                    indicatorsCache.set(sym.toUpperCase(), result);
                });
            }
        } catch (e) {
            console.error(`Failed to fetch indicators for group ${groupId}:`, e);
        }
    }

    loadedGroups.add(groupId);
    if (statusInd) statusInd.textContent = 'Active';
    renderGroupCards(groupId);
}

/**
 * Renders the cards grid for a group, respecting group search and global search
 */
function renderGroupCards(groupId) {
    const group = securitiesGroups.find(g => g.id === groupId);
    const grid = document.getElementById(`grid-${groupId}`);
    const statsLabel = document.getElementById(`stats-${groupId}`);
    if (!group || !grid) return;

    const groupSearch = (document.querySelector(`#body-${groupId} .group-search-input`)?.value || '').trim().toUpperCase();
    const effectiveSearch = globalSearchQuery || groupSearch;

    const symbols = group.symbols.filter(sym => {
        const symbolUpper = sym.toUpperCase();
        const data = indicatorsCache.get(symbolUpper);
        const companyNameUpper = (data?.companyName || '').toUpperCase();

        if (!effectiveSearch) return true;
        return symbolUpper.includes(effectiveSearch) || companyNameUpper.includes(effectiveSearch);
    });

    if (statsLabel) {
        statsLabel.textContent = `Showing ${symbols.length} of ${group.symbolCount} securities`;
    }

    if (symbols.length === 0) {
        grid.innerHTML = `
            <div class="empty-cards-notice">
                <p>No securities match "${escapeHtml(effectiveSearch)}".</p>
            </div>`;
        return;
    }

    grid.innerHTML = symbols.map(sym => {
        const symUpper = sym.toUpperCase();
        const data = indicatorsCache.get(symUpper);
        if (data && data.currentPrice > 0) {
            return createSecurityCardHtml(symUpper, data);
        } else {
            return createPendingCardHtml(symUpper);
        }
    }).join('');
}

/**
 * Filter within a specific group
 */
function filterGroupSymbols(groupId, text) {
    renderGroupCards(groupId);
}

/**
 * Global search across all groups
 */
function handleGlobalSearch(query) {
    globalSearchQuery = query.trim().toUpperCase();
    const clearBtn = document.getElementById('clear-search-btn');
    if (clearBtn) clearBtn.style.display = globalSearchQuery ? 'inline-block' : 'none';

    securitiesGroups.forEach(group => {
        const body = document.getElementById(`body-${group.id}`);
        // If searching and body is closed, open it so user sees search results
        if (globalSearchQuery && body && body.style.display === 'none') {
            toggleGroupBlock(group.id, true);
        } else {
            renderGroupCards(group.id);
        }
    });
}

/** Clears the global symbol search input and resets card filtering. */
function clearSearch() {
    const input = document.getElementById('securities-global-search');
    if (input) input.value = '';
    handleGlobalSearch('');
}

/**
 * Toggle Expand All / Collapse All blocks
 */
function toggleAllBlocks() {
    const btn = document.getElementById('toggle-all-text');
    const isExpanding = btn.textContent.includes('Expand');

    securitiesGroups.forEach(group => {
        toggleGroupBlock(group.id, isExpanding);
    });

    btn.textContent = isExpanding ? 'Collapse All' : 'Expand All';
}

registerActions({
    'reload-securities-groups': () => loadSecuritiesGroups(),
    'toggle-security-group': (el) => toggleGroupBlock(el.dataset.groupId),
    'filter-security-group': (el) => filterGroupSymbols(el.dataset.groupId, el.value),
    'toggle-all-security-blocks': () => toggleAllBlocks(),
    'securities-global-search': (el) => handleGlobalSearch(el.value),
    'clear-securities-search': () => clearSearch()
});

export {
    initSecuritiesPage,
    loadFilterConfig,
    loadSecuritiesGroups,
    toggleGroupBlock,
    loadGroupData,
    renderGroupCards,
    filterGroupSymbols,
    handleGlobalSearch,
    clearSearch,
    toggleAllBlocks
};

