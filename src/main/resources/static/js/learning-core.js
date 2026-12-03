/**
 * Trading Bot — Learning Center Shared Rendering & Educational Guides
 * Shared catalog fetchers, filter chips, Markdown/Mermaid renderers, Volatility and Expected Move pages.
 */

import { registerModuleExports, escapeAttr, initMarkedMath, renderMarkdown } from './utils.js';
import { API } from './auth-api.js';

/**
 * Shared helpers for Learning Center catalog fetching, filtering, and Markdown guide rendering.
 */
async function fetchLearningCatalog(endpoint, defaultCatalog, warnMessage = null) {
    try {
        const res = await API.get(endpoint);
        if (Array.isArray(res) && res.length > 0) {
            return res;
        }
    } catch (e) {
        if (warnMessage) {
            console.warn(warnMessage, e);
        }
    }
    return defaultCatalog;
}

function updateActiveChipState(selector, attrName, activeValue, buttonElement = null) {
    if (typeof document === 'undefined') return;
    const chips = document.querySelectorAll(selector);
    chips.forEach(chip => {
        const chipVal = chip.getAttribute(attrName);
        const matches = buttonElement
            ? (chip === buttonElement || (chipVal && chipVal.toLowerCase() === activeValue.toLowerCase()))
            : (chipVal === activeValue);
        if (matches) {
            chip.classList.add('active');
        } else {
            chip.classList.remove('active');
        }
    });
}

function renderFilteredCatalogGrid({
    containerId,
    countBadgeId,
    searchInputId,
    clearBtnId,
    items,
    filterFn,
    activeChipFilter,
    singularLabel,
    pluralLabel,
    emptyHeading,
    emptySubtext,
    clearFnName,
    renderCardFn
}) {
    const container = document.getElementById(containerId);
    const countBadge = document.getElementById(countBadgeId);
    const searchInput = document.getElementById(searchInputId);
    const clearBtn = document.getElementById(clearBtnId);

    const query = searchInput ? searchInput.value : '';
    if (clearBtn) {
        clearBtn.style.display = query && query.length > 0 ? 'inline-block' : 'none';
    }

    const filtered = filterFn(items, query, activeChipFilter);

    if (countBadge) {
        countBadge.textContent = `${filtered.length} ${filtered.length === 1 ? singularLabel : pluralLabel}`;
    }

    if (!container) return filtered;

    if (filtered.length === 0) {
        container.innerHTML = `
            <div class="empty-state" style="grid-column: 1 / -1; padding: 40px 20px;">
                <div class="empty-state-icon text-muted">🔍</div>
                <h3>${emptyHeading}</h3>
                <p class="text-muted">${emptySubtext}</p>
                <button class="btn btn-ghost btn-sm" data-action="${escapeAttr(clearFnName)}" style="margin-top: 8px;">Clear Filters</button>
            </div>
        `;
        return filtered;
    }

    container.innerHTML = filtered.map(renderCardFn).join('');
    return filtered;
}

function renderGuideLoadingState(contentEl, loadingText) {
    if (!contentEl) return;
    contentEl.innerHTML = `
        <div class="loading-state" style="padding: 40px 20px;">
            <div class="spinner"></div>
            <p>${loadingText}</p>
        </div>
    `;
}

function renderGuideErrorState(contentEl, heading, message, backHref, backLabel) {
    if (!contentEl) return;
    contentEl.innerHTML = `
        <div class="empty-state" style="padding: 40px 20px;">
            <div class="empty-state-icon text-warning">⚠️</div>
            <h3>${heading}</h3>
            <p class="text-muted">${message}</p>
            <a href="${backHref}" class="btn btn-primary btn-sm" style="margin-top: 12px;">${backLabel}</a>
        </div>
    `;
}

function renderMarkdownIntoElement(contentEl, markdownText) {
    if (!contentEl) return;
    const mdFn = (typeof globalThis !== 'undefined' && 'renderMarkdown' in globalThis) ? globalThis.renderMarkdown : renderMarkdown;
    if (typeof mdFn === 'function') {
        contentEl.innerHTML = mdFn(markdownText);
    } else if (typeof marked !== 'undefined') {
        if (typeof initMarkedMath === 'function') initMarkedMath();
        contentEl.innerHTML = marked.parse(markdownText);
    } else {
        contentEl.innerHTML = `<pre style="white-space: pre-wrap; font-family: var(--font-sans);">${escapeAttr(markdownText)}</pre>`;
    }
}

async function fetchFirstAvailableMarkdown(urls, buildErrorFn) {
    let lastStatus = 404;
    for (const url of urls) {
        const res = await fetch(url);
        if (res.ok) {
            return res.text();
        }
        lastStatus = res.status;
    }
    throw new Error(buildErrorFn(lastStatus));
}


/**
 * Initializes the Volatility Learning Center page.
 */
async function initVolatilityPage() {
    const contentEl = document.getElementById('volatility-markdown-content');
    if (!contentEl) return;

    try {
        renderGuideLoadingState(contentEl, 'Loading Volatility guide...');

        const markdownText = await fetchFirstAvailableMarkdown(
            ['/descriptions/Volatility.md', '/descriptions/volatility.md'],
            (status) => `Volatility guide not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ')) {
            document.title = `${firstLine.substring(2).trim()} — Learning Center`;
        }

        renderMarkdownIntoElement(contentEl, markdownText);
    } catch (err) {
        console.error('Failed to load volatility guide:', err);
        renderGuideErrorState(
            contentEl,
            'Volatility Guide Not Found',
            'Could not load documentation for Volatility.',
            '/option-strategies.html',
            '← Back to Learning Center'
        );
    }
}

/**
 * Converts fenced ```mermaid blocks rendered by marked into <div class="mermaid">
 * elements and runs Mermaid.js rendering if available in the browser environment.
 */
async function renderMermaidDiagrams(container) {
    if (!container || typeof document === 'undefined') return;
    const codeBlocks = container.querySelectorAll('pre > code.language-mermaid');
    if (!codeBlocks || codeBlocks.length === 0) return;

    const nodes = [];
    codeBlocks.forEach(codeEl => {
        const preEl = codeEl.parentElement;
        if (!preEl || !preEl.parentNode) return;
        const mermaidDiv = document.createElement('div');
        mermaidDiv.className = 'mermaid';
        mermaidDiv.textContent = codeEl.textContent || '';
        preEl.parentNode.replaceChild(mermaidDiv, preEl);
        nodes.push(mermaidDiv);
    });

    if (nodes.length > 0 && typeof mermaid !== 'undefined') {
        try {
            const currentTheme = (document.documentElement && document.documentElement.getAttribute('data-theme')) || 'dark';
            if (typeof mermaid.initialize === 'function') {
                mermaid.initialize({
                    startOnLoad: false,
                    theme: currentTheme === 'light' ? 'default' : 'dark'
                });
            }
            if (typeof mermaid.run === 'function') {
                await mermaid.run({ nodes });
            }
        } catch (err) {
            console.warn('Failed to render Mermaid diagrams:', err);
        }
    }
}

/**
 * Initializes the Expected Move Learning Center page.
 */
async function initExpectedMovePage() {
    const contentEl = document.getElementById('expected-move-markdown-content');
    if (!contentEl) return;

    try {
        renderGuideLoadingState(contentEl, 'Loading Expected Move guide...');

        const markdownText = await fetchFirstAvailableMarkdown(
            ['/descriptions/expected-move.md', '/descriptions/ExpectedMove.md'],
            (status) => `Expected Move guide not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ')) {
            document.title = `${firstLine.substring(2).trim()} — Learning Center`;
        }

        renderMarkdownIntoElement(contentEl, markdownText);
        await renderMermaidDiagrams(contentEl);
    } catch (err) {
        console.error('Failed to load expected move guide:', err);
        renderGuideErrorState(
            contentEl,
            'Expected Move Guide Not Found',
            'Could not load documentation for Expected Move.',
            '/option-strategies.html',
            '← Back to Learning Center'
        );
    }
}

const LEARNING_CORE_EXPORTS = {
    fetchLearningCatalog,
    updateActiveChipState,
    renderFilteredCatalogGrid,
    renderGuideLoadingState,
    renderGuideErrorState,
    renderMarkdownIntoElement,
    fetchFirstAvailableMarkdown,
    initVolatilityPage,
    renderMermaidDiagrams,
    initExpectedMovePage
};

registerModuleExports(LEARNING_CORE_EXPORTS);

export {
    fetchLearningCatalog,
    updateActiveChipState,
    renderFilteredCatalogGrid,
    renderGuideLoadingState,
    renderGuideErrorState,
    renderMarkdownIntoElement,
    fetchFirstAvailableMarkdown,
    initVolatilityPage,
    renderMermaidDiagrams,
    initExpectedMovePage
};
