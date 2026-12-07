/**
 * @fileoverview Learning Center — Option Greeks Catalog & Detail Guide (`option-greeks.html`, `greek-detail.html`).
 * Fetches Greek guides from `/api/learning/greeks`, filters by derivative order/query, and renders Markdown detail guides.
 */

import { registerModuleExports, escapeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { appState } from '../core/state.js';
import {
    fetchLearningCatalog, updateActiveChipState, renderFilteredCatalogGrid,
    renderGuideLoadingState, renderGuideErrorState, renderMarkdownIntoElement, fetchFirstAvailableMarkdown
} from '../components/learning-core.js';

let _learningGreeks = [];
let _activeGreekOrderFilter = 'ALL';

/** Builds HTML for a single option Greek card link. */
function renderGreekCard(greek) {
    const isFirstOrder = (greek.order || '').toLowerCase().includes('first');
    const orderBadgeClass = isFirstOrder ? 'badge-info' : 'badge-purple';
    const detailUrl = `/greek-detail.html?greek=${encodeURIComponent(greek.id)}`;

    return `
        <a href="${detailUrl}" class="strategy-learning-card" data-greek-id="${escapeAttr(greek.id)}">
            <div>
                <div class="strategy-card-header" style="display:flex; align-items:flex-start; gap:12px;">
                    <div class="greek-symbol-avatar">${escapeAttr(greek.symbol || greek.name.charAt(0))}</div>
                    <div style="flex:1; min-width:0;">
                        <div style="display:flex; align-items:center; justify-content:space-between; gap:8px;">
                            <h3 class="strategy-card-title" style="margin:0;">${escapeAttr(greek.name)}</h3>
                            <span class="badge ${orderBadgeClass}">${escapeAttr(greek.order || 'First-Order')}</span>
                        </div>
                        <div class="greek-formula-pill">${escapeAttr(greek.derivative || '')}</div>
                    </div>
                </div>
                <p class="strategy-card-summary">${escapeAttr(greek.summary || '')}</p>
            </div>
            <div>
                <div class="greek-card-impact">
                    <strong>Exposure:</strong> ${escapeAttr(greek.exposure || '')}
                </div>
                <div class="strategy-card-footer">
                    <span class="text-muted small">${escapeAttr(greek.impact || '')}</span>
                    <span class="strategy-read-link">
                        Read Guide <span class="link-arrow">→</span>
                    </span>
                </div>
            </div>
        </a>
    `;
}

/** Filters the Option Greeks list by search query and derivative order classification. */
function filterGreeks(greeks, query, order = 'ALL') {
    if (!Array.isArray(greeks)) return [];
    let result = greeks;

    if (order && order !== 'ALL') {
        const targetOrder = order.toLowerCase();
        result = result.filter(g => (g.order || '').toLowerCase().includes(targetOrder));
    }

    if (query && query.trim()) {
        const q = query.trim().toLowerCase();
        result = result.filter(g => {
            const name = (g.name || '').toLowerCase();
            const id = (g.id || '').toLowerCase();
            const symbol = (g.symbol || '').toLowerCase();
            const derivative = (g.derivative || '').toLowerCase();
            const summary = (g.summary || '').toLowerCase();
            const exposure = (g.exposure || '').toLowerCase();
            const impact = (g.impact || '').toLowerCase();
            const orderStr = (g.order || '').toLowerCase();
            return name.includes(q) || id.includes(q) || symbol.includes(q) ||
                   derivative.includes(q) || summary.includes(q) || exposure.includes(q) ||
                   impact.includes(q) || orderStr.includes(q);
        });
    }

    return result;
}

/** Returns currently loaded option Greeks from state or local cache. */
function getActiveGreeks() {
    if (Array.isArray(appState.learningGreeks) && appState.learningGreeks.length > 0) {
        return appState.learningGreeks;
    }
    if (_learningGreeks && _learningGreeks.length > 0) {
        return _learningGreeks;
    }
    return [];
}

/** Re-renders the Option Greeks card grid based on current search query and order filter state. */
function renderFilteredGreeks() {
    return renderFilteredCatalogGrid({
        containerId: 'greeks-grid',
        countBadgeId: 'greek-count-badge',
        searchInputId: 'greek-search-input',
        clearBtnId: 'clear-greek-search',
        items: getActiveGreeks(),
        filterFn: filterGreeks,
        activeChipFilter: _activeGreekOrderFilter,
        singularLabel: 'Greek',
        pluralLabel: 'Greeks',
        emptyHeading: 'No Option Greeks found',
        emptySubtext: 'No Greeks matched your search criteria.',
        clearFnName: 'clearGreekSearch',
        renderCardFn: renderGreekCard
    });
}

/** Handles derivative order chip selection (All Greeks, First-Order, Second-Order). */
function setGreekOrderFilter(order, buttonElement) {
    _activeGreekOrderFilter = order || 'ALL';
    updateActiveChipState('#greek-filter-chips .strategy-chip', 'data-order', _activeGreekOrderFilter, buttonElement);
    return renderFilteredGreeks();
}

/** Handles real-time search input on the Option Greeks page. */
function handleGreekSearch(query) {
    return renderFilteredGreeks();
}

/** Clears search input and resets derivative order filter to ALL. */
function clearGreekSearch() {
    const input = document.getElementById('greek-search-input');
    if (input) {
        input.value = '';
        input.focus();
    }

    _activeGreekOrderFilter = 'ALL';
    updateActiveChipState('#greek-filter-chips .strategy-chip', 'data-order', 'ALL');
    return renderFilteredGreeks();
}

/** Initializes the Option Greeks listing page. */
async function initOptionGreeksPage() {
    const countBadge = document.getElementById('greek-count-badge');

    _learningGreeks = await fetchLearningCatalog(
        '/api/learning/greeks',
        [],
        'Failed to fetch option Greeks from API:'
    );

    appState.learningGreeks = _learningGreeks;

    if (countBadge) {
        countBadge.textContent = `${_learningGreeks.length} Greeks`;
    }

    _activeGreekOrderFilter = 'ALL';
    renderFilteredGreeks();

    const searchInput = document.getElementById('greek-search-input');
    if (searchInput) {
        searchInput.addEventListener('input', (e) => handleGreekSearch(e.target.value));
    }
}

/** Initializes the Option Greek Detail page. */
async function initGreekDetailPage() {
    const params = new URLSearchParams(window.location.search);
    let greekParam = params.get('greek') || params.get('id') || params.get('file');

    if (!greekParam) {
        greekParam = 'delta';
    }

    let cleanId = greekParam.trim().toLowerCase();
    if (cleanId.startsWith('greeks/')) {
        cleanId = cleanId.substring(7);
    }
    if (cleanId.endsWith('.md')) {
        cleanId = cleanId.slice(0, -3);
    }

    const filename = `${cleanId}.md`;
    const contentEl = document.getElementById('greek-markdown-content');
    const switcherEl = document.getElementById('greek-select-switcher');

    try {
        const greeks = await fetchLearningCatalog('/api/learning/greeks', []);

        if (switcherEl) {
            switcherEl.innerHTML = greeks.map(g => {
                const selected = g.id.toLowerCase() === cleanId ? 'selected' : '';
                const symbolText = g.symbol ? ` (${g.symbol})` : '';
                return `<option value="${escapeAttr(g.id)}" ${selected}>${escapeAttr(g.name)}${symbolText}</option>`;
            }).join('');

            switcherEl.addEventListener('change', (e) => {
                window.location.href = `/greek-detail.html?greek=${encodeURIComponent(e.target.value)}`;
            });
        }
    } catch (e) {
        console.warn('Could not populate Greek switcher:', e);
    }

    try {
        renderGuideLoadingState(contentEl, 'Loading Greek guide...');

        const markdownText = await fetchFirstAvailableMarkdown(
            [`/descriptions/greeks/${filename}`, `/descriptions/${filename}`],
            (status) => `Option Greek guide "${filename}" not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ')) {
            document.title = `${firstLine.substring(2).trim()} — Option Greeks`;
        } else {
            document.title = `${cleanId.toUpperCase()} — Option Greeks`;
        }

        renderMarkdownIntoElement(contentEl, markdownText);
    } catch (err) {
        console.error('Failed to load Greek description:', err);
        renderGuideErrorState(
            contentEl,
            'Greek Guide Not Found',
            `Could not load documentation for "${escapeAttr(filename)}".`,
            '/option-greeks.html',
            '← Back to Option Greeks'
        );
    }
}

registerActions({
    'set-greek-order-filter': (el) => setGreekOrderFilter(el.dataset.order, el),
    'handle-greek-search': (el) => handleGreekSearch(el.value),
    clearGreekSearch: () => clearGreekSearch()
});

const LEARNING_GREEKS_EXPORTS = {
    renderGreekCard,
    filterGreeks,
    renderFilteredGreeks,
    setGreekOrderFilter,
    handleGreekSearch,
    clearGreekSearch,
    initOptionGreeksPage,
    initGreekDetailPage
};

registerModuleExports(LEARNING_GREEKS_EXPORTS);

export {
    renderGreekCard,
    filterGreeks,
    renderFilteredGreeks,
    setGreekOrderFilter,
    handleGreekSearch,
    clearGreekSearch,
    initOptionGreeksPage,
    initGreekDetailPage
};
