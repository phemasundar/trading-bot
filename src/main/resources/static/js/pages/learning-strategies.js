/**
 * @fileoverview Learning Center — Option Strategies Catalog & Detail Guide (`option-strategies.html`, `strategy-detail.html`).
 * Fetches strategy guides from `/api/learning/strategies`, filters by directional bias/query, and loads Markdown detail guides.
 */

import { registerModuleExports, escapeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { isReadOnly } from '../core/auth-api.js';
import { appState } from '../core/state.js';
import {
    fetchLearningCatalog, updateActiveChipState, renderFilteredCatalogGrid,
    renderGuideLoadingState, renderGuideErrorState, renderMarkdownIntoElement, fetchFirstAvailableMarkdown
} from '../components/learning-core.js';

let _learningStrategies = [];
let _activeBiasFilter = 'ALL';

const STRATEGY_TYPE_MAP = {
    'strategies/bullish_broken_wing_butterfly.md': 'BULLISH_BROKEN_WING_BUTTERFLY',
    'bullish_broken_wing_butterfly.md': 'BULLISH_BROKEN_WING_BUTTERFLY',
    'bullish_bwb.md': 'BULLISH_BROKEN_WING_BUTTERFLY',
    'strategies/bullish_zebra.md': 'BULLISH_ZEBRA',
    'bullish_zebra.md': 'BULLISH_ZEBRA',
    'strategies/call_credit_spread.md': 'CALL_CREDIT_SPREAD',
    'call_credit_spread.md': 'CALL_CREDIT_SPREAD',
    'strategies/iron_condor.md': 'IRON_CONDOR',
    'iron_condor.md': 'IRON_CONDOR',
    'strategies/long_call_leap.md': 'LONG_CALL_LEAP',
    'long_call_leap.md': 'LONG_CALL_LEAP',
    'strategies/put_credit_spread.md': 'PUT_CREDIT_SPREAD',
    'put_credit_spread.md': 'PUT_CREDIT_SPREAD',
    'strategies/short_put.md': 'SHORT_PUT',
    'short_put.md': 'SHORT_PUT',
    'strategies/short_strangle.md': 'SHORT_STRANGLE',
    'short_strangle.md': 'SHORT_STRANGLE'
};

/** Builds HTML for a single strategy card link. */
function renderStrategyCard(strategy) {
    const bias = (strategy.bias || 'Neutral').toLowerCase();
    let badgeClass = 'badge-neutral';
    if (bias.includes('bullish')) badgeClass = 'badge-success';
    else if (bias.includes('bearish')) badgeClass = 'badge-danger';
    else if (bias.includes('neutral')) badgeClass = 'badge-info';

    const greeksHtml = strategy.greeks ? Object.entries(strategy.greeks).map(([k, v]) => {
        let symbol = k;
        if (k === 'Delta') symbol = 'Δ';
        else if (k === 'Gamma') symbol = 'Γ';
        else if (k === 'Theta') symbol = 'Θ';
        else if (k === 'Vega') symbol = 'V';
        return `<span class="greek-pill"><strong>${symbol}</strong> ${escapeAttr(v)}</span>`;
    }).join('') : '';

    const detailUrl = `/strategy-detail.html?strategy=${encodeURIComponent(strategy.filename || strategy.id + '.md')}`;

    return `
        <a href="${detailUrl}" class="strategy-learning-card" data-strategy-id="${escapeAttr(strategy.id)}">
            <div>
                <div class="strategy-card-header">
                    <h3 class="strategy-card-title">${escapeAttr(strategy.name)}</h3>
                    <span class="badge ${badgeClass}">${escapeAttr(strategy.bias || 'Neutral')}</span>
                </div>
                <p class="strategy-card-summary">${escapeAttr(strategy.summary || '')}</p>
            </div>
            <div>
                <div class="strategy-card-greeks">
                    ${greeksHtml}
                </div>
                <div class="strategy-card-footer">
                    <span class="text-muted small">${escapeAttr(strategy.category || 'Option Strategy')}</span>
                    <span class="strategy-read-link">
                        Read Guide <span class="link-arrow">→</span>
                    </span>
                </div>
            </div>
        </a>
    `;
}

/** Filters the strategy list according to a search query and optional directional bias. */
function filterStrategies(strategies, query, bias = 'ALL') {
    if (!Array.isArray(strategies)) return [];
    let result = strategies;

    if (bias && bias !== 'ALL') {
        const targetBias = bias.toLowerCase();
        result = result.filter(s => (s.bias || '').toLowerCase().includes(targetBias));
    }

    if (query && query.trim()) {
        const q = query.trim().toLowerCase();
        result = result.filter(s => {
            const name = (s.name || '').toLowerCase();
            const id = (s.id || '').toLowerCase();
            const summary = (s.summary || '').toLowerCase();
            const biasStr = (s.bias || '').toLowerCase();
            const greeksStr = s.greeks ? Object.values(s.greeks).join(' ').toLowerCase() : '';
            return name.includes(q) || id.includes(q) || summary.includes(q) || biasStr.includes(q) || greeksStr.includes(q);
        });
    }

    return result;
}

/** Returns currently loaded option strategies from state or local cache. */
function getActiveStrategies() {
    if (Array.isArray(appState.learningStrategies) && appState.learningStrategies.length > 0) {
        return appState.learningStrategies;
    }
    if (_learningStrategies && _learningStrategies.length > 0) {
        return _learningStrategies;
    }
    return [];
}

/** Re-renders the strategy card grid based on current search query and bias filter state. */
function renderFilteredStrategies() {
    return renderFilteredCatalogGrid({
        containerId: 'strategies-grid',
        countBadgeId: 'strategy-count-badge',
        searchInputId: 'strategy-search-input',
        clearBtnId: 'clear-strategy-search',
        items: getActiveStrategies(),
        filterFn: filterStrategies,
        activeChipFilter: _activeBiasFilter,
        singularLabel: 'Strategy',
        pluralLabel: 'Strategies',
        emptyHeading: 'No strategies found',
        emptySubtext: 'No option strategies matched your criteria.',
        clearFnName: 'clearStrategySearch',
        renderCardFn: renderStrategyCard
    });
}

/** Handles directional bias chip selection (All, Bullish, Neutral, Bearish). */
function setBiasFilter(bias, buttonElement) {
    _activeBiasFilter = bias || 'ALL';
    updateActiveChipState('.strategy-filter-chips .strategy-chip', 'data-bias', _activeBiasFilter, buttonElement);
    return renderFilteredStrategies();
}

/** Handles real-time search input on the Option Strategies page. */
function handleStrategySearch(query) {
    return renderFilteredStrategies();
}

/** Clears search input and resets directional bias filter to ALL. */
function clearStrategySearch() {
    const input = document.getElementById('strategy-search-input');
    if (input) {
        input.value = '';
        input.focus();
    }

    _activeBiasFilter = 'ALL';
    updateActiveChipState('.strategy-filter-chips .strategy-chip', 'data-bias', 'ALL');
    return renderFilteredStrategies();
}

/** Initializes the Option Strategies listing page. */
async function initOptionStrategiesPage() {
    const countBadge = document.getElementById('strategy-count-badge');

    _learningStrategies = await fetchLearningCatalog(
        '/api/learning/strategies',
        [],
        'Failed to fetch learning strategies from API:'
    );

    appState.learningStrategies = _learningStrategies;

    if (countBadge) {
        countBadge.textContent = `${_learningStrategies.length} Strategies`;
    }

    _activeBiasFilter = 'ALL';
    renderFilteredStrategies();

    const searchInput = document.getElementById('strategy-search-input');
    if (searchInput) {
        searchInput.addEventListener('input', (e) => handleStrategySearch(e.target.value));
    }
}

/** Initializes the Strategy Detail page. */
async function initStrategyDetailPage() {
    const params = new URLSearchParams(window.location.search);
    let strategyParam = params.get('strategy') || params.get('id') || params.get('file');

    if (!strategyParam) {
        strategyParam = 'strategies/iron_condor.md';
    }

    let filename = strategyParam.trim();
    if (!filename.endsWith('.md')) {
        filename += '.md';
    }
    const strategyId = filename.slice(0, -3);

    const titleEl = document.getElementById('strategy-detail-title');
    const contentEl = document.getElementById('strategy-markdown-content');
    const switcherEl = document.getElementById('strategy-select-switcher');
    const execBtn = document.getElementById('execute-strategy-btn');

    if (execBtn) {
        const readOnly = (typeof isReadOnly === 'function' && isReadOnly()) ||
                         appState.userRole === 'READONLY' ||
                         (typeof sessionStorage !== 'undefined' && sessionStorage.getItem('userRole') === 'READONLY');
        if (readOnly) {
            execBtn.style.display = 'none';
        } else {
            const stratType = STRATEGY_TYPE_MAP[filename.toLowerCase()] || STRATEGY_TYPE_MAP[strategyId.toLowerCase() + '.md'];
            if (stratType) {
                execBtn.href = `/execute.html?strategy=${encodeURIComponent(stratType)}`;
            } else {
                execBtn.href = '/execute.html';
            }
        }
    }

    try {
        const strategies = await fetchLearningCatalog('/api/learning/strategies', []);

        if (switcherEl) {
            switcherEl.innerHTML = strategies.map(s => {
                const sFile = s.filename || s.id + '.md';
                const selected = sFile.toLowerCase() === filename.toLowerCase() ? 'selected' : '';
                return `<option value="${escapeAttr(sFile)}" ${selected}>${escapeAttr(s.name)}</option>`;
            }).join('');

            switcherEl.addEventListener('change', (e) => {
                window.location.href = `/strategy-detail.html?strategy=${encodeURIComponent(e.target.value)}`;
            });
        }
    } catch (e) {
        console.warn('Could not populate strategy switcher:', e);
    }

    try {
        renderGuideLoadingState(contentEl, 'Loading strategy guide...');

        const candidateUrls = [`/descriptions/${filename}`];
        if (!filename.startsWith('strategies/')) {
            candidateUrls.push(`/descriptions/strategies/${filename}`);
        } else {
            candidateUrls.push(`/descriptions/${filename.substring(11)}`);
        }

        const markdownText = await fetchFirstAvailableMarkdown(
            candidateUrls,
            (status) => `Strategy description file "${filename}" not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ') && titleEl) {
            titleEl.textContent = firstLine.substring(2).trim();
            document.title = `${firstLine.substring(2).trim()} — Option Strategies`;
        } else if (titleEl) {
            titleEl.textContent = strategyId.replace(/_/g, ' ').toUpperCase();
        }

        renderMarkdownIntoElement(contentEl, markdownText);
    } catch (err) {
        console.error('Failed to load strategy description:', err);
        renderGuideErrorState(
            contentEl,
            'Strategy Guide Not Found',
            `Could not load documentation for "${escapeAttr(filename)}".`,
            '/option-strategies.html',
            '← Back to Option Strategies'
        );
    }
}

registerActions({
    'set-bias-filter': (el) => setBiasFilter(el.dataset.bias, el),
    'handle-strategy-search': (el) => handleStrategySearch(el.value),
    clearStrategySearch: () => clearStrategySearch()
});

const LEARNING_STRATEGIES_EXPORTS = {
    STRATEGY_TYPE_MAP,
    renderStrategyCard,
    filterStrategies,
    renderFilteredStrategies,
    setBiasFilter,
    handleStrategySearch,
    clearStrategySearch,
    initOptionStrategiesPage,
    initStrategyDetailPage
};

registerModuleExports(LEARNING_STRATEGIES_EXPORTS);

export {
    STRATEGY_TYPE_MAP,
    renderStrategyCard,
    filterStrategies,
    renderFilteredStrategies,
    setBiasFilter,
    handleStrategySearch,
    clearStrategySearch,
    initOptionStrategiesPage,
    initStrategyDetailPage
};
