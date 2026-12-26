/**
 * @fileoverview Modals, Help Tooltip Balloons, On-Demand Markdown/KaTeX Loader & Documentation Dialogs.
 * Manages native `<dialog>` modals, lazy-loaded Marked/KaTeX assets, filter help tooltips, and info dialogs.
 */

import { appState, isNodeTestEnv } from '../core/state.js';
import { escapeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';

let activeTooltip = null;

const INFO_ICON_SVG = '<svg class="info-icon" aria-hidden="true" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="16" x2="12" y2="12"></line><line x1="12" y1="8" x2="12.01" y2="8"></line></svg>';

/** Builds a filter help tooltip button with the shared info SVG icon. */
function renderFilterHelpBtn(key, label, styleAttr = '') {
    const style = styleAttr ? ` style="${styleAttr}"` : '';
    const safeLabel = escapeAttr(label);
    return `<button type="button" class="info-btn"${style} aria-label="Help for ${safeLabel}" data-action="show-filter-help" data-filter-key="${escapeAttr(key)}" data-filter-label="${safeLabel}">${INFO_ICON_SVG}</button>`;
}

/** Builds a markdown documentation modal button with the shared info SVG icon. */
function renderDocInfoBtn(descriptionFile, title, styleAttr = '') {
    if (!descriptionFile) return '';
    const style = styleAttr ? ` style="${styleAttr}"` : '';
    const safeTitle = escapeAttr(title);
    return `<button type="button" class="info-btn"${style} aria-label="Documentation for ${safeTitle}" data-action="show-info" data-description-file="${escapeAttr(descriptionFile)}" data-info-title="${safeTitle}">${INFO_ICON_SVG}</button>`;
}

const MARKDOWN_CSS_ASSET = {
    href: 'https://cdn.jsdelivr.net/npm/katex@0.16.11/dist/katex.min.css',
    integrity: 'sha384-nB0miv6/jRmo5UMMR1wu3Gz6NLsoTkbqJghGIsx//Rlm+ZU03BU6SQNC66uf4l5+'
};

const MARKDOWN_SCRIPT_ASSETS = [
    {
        src: 'https://cdn.jsdelivr.net/npm/katex@0.16.11/dist/katex.min.js',
        integrity: 'sha384-7zkQWkzuo3B5mTepMUcHkMB5jZaolc2xDwL6VFqjFALcbeS9Ggm/Yr2r3Dy4lfFg'
    },
    {
        src: 'https://cdn.jsdelivr.net/npm/marked@15.0.7/marked.min.js',
        integrity: 'sha384-H+hy9ULve6xfxRkWIh/YOtvDdpXgV2fmAGQkIDTxIgZwNoaoBal14Di2YTMR6MzR'
    },
    {
        src: 'https://cdn.jsdelivr.net/npm/marked-katex-extension@5.1.2/lib/index.umd.js',
        integrity: 'sha384-XxGEZv9F7hWupeJBnhRjriQyXeFcyOlXo3zlrowvdAwLwShaBaRBTAOUaFCxfO7J'
    }
];

const MERMAID_SCRIPT_ASSET = {
    src: 'https://cdn.jsdelivr.net/npm/mermaid@11.6.0/dist/mermaid.min.js',
    integrity: 'sha384-zkWMJO4sgpPUzyuOgDx8HB/K55glbAwajEpk1Go2NWRuPkPA/wIhoEJTuSkmOYrV'
};

let _markdownAssetsPromise = null;
let _mermaidAssetPromise = null;

/**
 * Dynamically lazy-loads Mermaid.js on demand when rendering guide pages containing Mermaid blocks.
 *
 * @param {boolean} [forceLoad=false] - Bypasses the Node/Jest short-circuit for unit tests
 * @returns {Promise<void>} resolves once Mermaid is loaded or already available
 */
function ensureMermaidLoaded(forceLoad = false) {
    if (typeof globalThis !== 'undefined' && globalThis.mermaid && !forceLoad) return Promise.resolve();
    if (typeof document === 'undefined' || !document.head) return Promise.resolve();
    if (!forceLoad && isNodeTestEnv()) return Promise.resolve();
    if (_mermaidAssetPromise && !forceLoad) return _mermaidAssetPromise;

    const existing = document.querySelector(`script[src="${MERMAID_SCRIPT_ASSET.src}"]`);
    if (existing && !forceLoad) return Promise.resolve();

    const loadPromise = new Promise((resolve) => {
        const script = document.createElement('script');
        script.src = MERMAID_SCRIPT_ASSET.src;
        script.integrity = MERMAID_SCRIPT_ASSET.integrity;
        script.crossOrigin = 'anonymous';
        script.referrerPolicy = 'no-referrer';
        script.onload = () => resolve();
        script.onerror = () => resolve();
        document.head.appendChild(script);
    });

    if (!forceLoad) _mermaidAssetPromise = loadPromise;
    return loadPromise;
}

/**
 * Dynamically lazy-loads KaTeX CSS, KaTeX JS, Marked, and marked-katex-extension
 * on demand when opening documentation modals on pages without eager guide tags.
 *
 * @param {boolean} [forceLoad=false] - Bypasses the Node/Jest short-circuit for unit tests
 * @returns {Promise<void>} resolves once assets are loaded or already present
 */
function ensureMarkdownAssetsLoaded(forceLoad = false) {
    if (typeof marked !== 'undefined') return Promise.resolve();
    if (typeof document === 'undefined' || !document.head) return Promise.resolve();
    if (!forceLoad && isNodeTestEnv()) return Promise.resolve();
    if (_markdownAssetsPromise) return _markdownAssetsPromise;

    _markdownAssetsPromise = (async () => {
        if (!document.querySelector(`link[href="${MARKDOWN_CSS_ASSET.href}"]`)) {
            const link = document.createElement('link');
            link.rel = 'stylesheet';
            link.href = MARKDOWN_CSS_ASSET.href;
            link.integrity = MARKDOWN_CSS_ASSET.integrity;
            link.crossOrigin = 'anonymous';
            link.referrerPolicy = 'no-referrer';
            document.head.appendChild(link);
        }
        for (const asset of MARKDOWN_SCRIPT_ASSETS) {
            if (document.querySelector(`script[src="${asset.src}"]`)) continue;
            await new Promise((resolve) => {
                const script = document.createElement('script');
                script.src = asset.src;
                script.integrity = asset.integrity;
                script.crossOrigin = 'anonymous';
                script.referrerPolicy = 'no-referrer';
                script.onload = () => resolve();
                script.onerror = () => resolve();
                document.head.appendChild(script);
            });
        }
    })();

    return _markdownAssetsPromise;
}

/**
 * Configures marked with KaTeX math formula rendering if available.
 */
function initMarkedMath() {
    if (typeof marked !== 'undefined' && typeof markedKatex !== 'undefined') {
        const katexExt = typeof markedKatex === 'function' ? markedKatex : (markedKatex.default || markedKatex);
        if (typeof katexExt === 'function' && !marked.__katexConfigured) {
            marked.use(katexExt({ throwOnError: false, nonStandard: true, strict: false }));
            marked.__katexConfigured = true;
        }
    }
}

/**
 * Parses markdown text into HTML with KaTeX math formula support.
 */
function renderMarkdown(text) {
    if (!text) return '';
    initMarkedMath();
    if (typeof marked !== 'undefined') {
        return marked.parse(text);
    }
    return `<pre style="white-space: pre-wrap; font-family: var(--font-sans);">${escapeAttr(text)}</pre>`;
}

/**
 * Creates and mounts a native modal <dialog> overlay with light-dismiss fallback,
 * backdrop click dismissal, and Escape-key dismissal.
 */
function createModalOverlay({
    id = '',
    overlayClass = '',
    modalId = '',
    modalStyle = '',
    overlayStyle = '',
    ariaLabel = 'Dialog',
    contentHtml = ''
} = {}) {
    const overlay = document.createElement('dialog');
    if (id) overlay.id = id;
    overlay.className = ['modal-overlay', overlayClass].filter(Boolean).join(' ');
    overlay.setAttribute('closedby', 'any');
    overlay.setAttribute('aria-label', ariaLabel);
    if (overlayStyle) overlay.style.cssText = overlayStyle;

    overlay.innerHTML = `
        <div class="modal"${modalId ? ` id="${modalId}"` : ''}${modalStyle ? ` style="${modalStyle}"` : ''}>
            ${contentHtml}
        </div>`;

    const closeOverlay = () => {
        document.removeEventListener('keydown', onKeyDown);
        if (typeof overlay.close === 'function' && overlay.open) {
            overlay.close();
        }
        overlay.remove();
    };

    const onKeyDown = (e) => {
        if (e.key === 'Escape') {
            closeOverlay();
        }
    };

    overlay.addEventListener('close', () => {
        overlay.returnValue = '';
        document.removeEventListener('keydown', onKeyDown);
        overlay.remove();
    });

    const supportsClosedBy = typeof HTMLDialogElement !== 'undefined' && ('closedBy' in HTMLDialogElement.prototype);
    if (!supportsClosedBy) {
        const outside = (e) => {
            const rect = overlay.getBoundingClientRect ? overlay.getBoundingClientRect() : null;
            if (!rect || (rect.width === 0 && rect.height === 0)) return e.target === overlay;
            return e.clientX < rect.left || e.clientX > rect.right || e.clientY < rect.top || e.clientY > rect.bottom;
        };
        let pressedOutside = false;
        overlay.addEventListener('pointerdown', (e) => { pressedOutside = outside(e); });
        overlay.addEventListener('pointerup', (e) => { if (pressedOutside && outside(e)) closeOverlay(); });
    }

    overlay.addEventListener('click', (e) => {
        if (e.target === overlay) {
            closeOverlay();
        }
    });

    document.addEventListener('keydown', onKeyDown);
    overlay._cleanupModal = closeOverlay;
    document.body.appendChild(overlay);
    if (typeof overlay.showModal === 'function') {
        try { overlay.showModal(); } catch (e) { overlay.setAttribute('open', ''); }
    } else {
        overlay.setAttribute('open', '');
    }
    return overlay;
}

/**
 * Closes and removes an active modal overlay while cleaning up its global Escape listener.
 */
function closeModalOverlay(targetOrId) {
    const overlay = typeof targetOrId === 'string'
        ? document.getElementById(targetOrId)
        : (targetOrId && typeof targetOrId.closest === 'function' ? targetOrId.closest('.modal-overlay') : targetOrId);
    if (!overlay) return;
    if (typeof overlay._cleanupModal === 'function') {
        overlay._cleanupModal();
    } else {
        if (typeof overlay.close === 'function' && overlay.open) overlay.close();
        overlay.remove();
    }
}

/**
 * Populates info SVG icons inside declarative `[data-filter-help]` / `[data-tech-filter-help]` buttons.
 */
function hydrateFilterHelpButtons(root = document) {
    if (!root || typeof root.querySelectorAll !== 'function') return;
    root.querySelectorAll('[data-filter-help], [data-tech-filter-help]').forEach(btn => {
        if (!btn.querySelector('svg')) {
            btn.innerHTML = INFO_ICON_SVG;
        }
    });
}

let _filterHelpDelegatedDoc = null;
if (typeof document !== 'undefined' && _filterHelpDelegatedDoc !== document) {
    _filterHelpDelegatedDoc = document;
    document.addEventListener('click', (e) => {
        const btn = e.target && e.target.closest ? e.target.closest('[data-filter-help], [data-tech-filter-help]') : null;
        if (!btn) return;
        const fakeEvent = {
            currentTarget: btn,
            target: e.target,
            stopPropagation: () => e.stopPropagation(),
            preventDefault: () => e.preventDefault()
        };
        if (btn.hasAttribute('data-tech-filter-help')) {
            showTechFilterHelp(fakeEvent, btn.getAttribute('data-tech-filter-help'));
        } else {
            showFilterHelp(fakeEvent, btn.getAttribute('data-filter-help'), btn.getAttribute('data-help-label') || '');
        }
    });
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => hydrateFilterHelpButtons(document));
    } else {
        hydrateFilterHelpButtons(document);
    }
}

/** Opens a modal dialog rendering a Markdown strategy/screener guide. */
async function showInfo(event, filename, strategyName) {
    if (event) {
        event.stopPropagation();
        event.preventDefault();
    }

    if (document.querySelector('.info-modal-overlay')) return;

    const overlay = createModalOverlay({
        overlayClass: 'info-modal-overlay',
        modalStyle: 'max-width: 600px;',
        contentHtml: `
            <div class="flex justify-between items-center" style="margin-bottom: 12px; border-bottom: 1px solid var(--border); padding-bottom: 8px;">
                <h2 style="margin:0;">${strategyName}</h2>
                <button type="button" class="btn-icon modal-close" aria-label="Close modal" style="background:none; border:none; color:var(--text-muted); font-size:1.2rem; cursor:pointer;" data-action="close-modal">✕</button>
            </div>
            <div class="markdown-body">
                <div class="loading-spinner">
                    <span class="loading-spinner-icon">⏳</span>
                    <p>Loading description...</p>
                </div>
            </div>`
    });

    try {
        const res = await fetch(`/descriptions/${filename}`);
        if (!res.ok) throw new Error('File not found');
        const text = await res.text();

        await ensureMarkdownAssetsLoaded();
        const bodyEl = overlay.querySelector('.markdown-body');
        bodyEl.innerHTML = renderMarkdown(text);
    } catch (e) {
        overlay.querySelector('.markdown-body').innerHTML = `
            <div class="empty-state">
                <div class="empty-state-icon text-warning">⚠️</div>
                <p>Could not load description.</p>
                <small class="text-muted">${e.message}</small>
            </div>`;
    }
}

/** Fetches filter field tooltip descriptions from `/filter-descriptions.json`. */
async function loadFilterDescriptions() {
    try {
        const res = await fetch('/filter-descriptions.json');
        if (res.ok) {
            appState.filterDescriptions = await res.json();
        }
    } catch (e) {
        console.error('Failed to load filter descriptions:', e);
    }
}

/** Displays a floating help tooltip balloon next to a filter button. */
function showFilterHelp(event, key, label) {
    if (event) {
        event.stopPropagation();
        event.preventDefault();
    }

    if (activeTooltip) {
        activeTooltip.remove();
        if (activeTooltip.dataset.key === key) {
            activeTooltip = null;
            return;
        }
    }

    const description = (appState.filterDescriptions && appState.filterDescriptions[key])
        || 'No description available for this filter.';
    const target = event.currentTarget;
    const rect = target.getBoundingClientRect();

    const tooltip = document.createElement('div');
    tooltip.className = 'tooltip-balloon';
    tooltip.dataset.key = key;
    tooltip.innerHTML = `
        <div style="font-weight: 600; font-size: 0.75rem; color: var(--primary); margin-bottom: 4px; text-transform: uppercase;">${label}</div>
        <div>${description}</div>
        <div class="tooltip-arrow"></div>
    `;

    document.body.appendChild(tooltip);

    const tooltipRect = tooltip.getBoundingClientRect();
    let left = rect.left + (rect.width / 2) - (tooltipRect.width / 2);
    let top = rect.top - tooltipRect.height - 12;
    let placement = 'top';

    if (top < 10) {
        top = rect.bottom + 12;
        placement = 'bottom';
    }

    const padding = 10;
    if (left < padding) left = padding;
    if (left + tooltipRect.width > window.innerWidth - padding) {
        left = window.innerWidth - tooltipRect.width - padding;
    }

    tooltip.style.left = `${left}px`;
    tooltip.style.top = `${top}px`;
    tooltip.setAttribute('data-placement', placement);

    const arrow = tooltip.querySelector('.tooltip-arrow');
    const arrowLeft = rect.left + (rect.width / 2) - left;
    arrow.style.left = `${arrowLeft}px`;

    setTimeout(() => tooltip.classList.add('active'), 10);

    activeTooltip = tooltip;

    const closeHandler = (e) => {
        if (!tooltip.contains(e.target) && e.target !== target) {
            tooltip.classList.remove('active');
            setTimeout(() => tooltip.remove(), 150);
            document.removeEventListener('click', closeHandler);
            if (activeTooltip === tooltip) activeTooltip = null;
        }
    };
    setTimeout(() => document.addEventListener('click', closeHandler), 10);
}

/** Displays contextual help for technical filter controls (RSI, Bollinger Bands, etc.). */
function showTechFilterHelp(event, filterKey) {
    if (filterKey === 'RSI') {
        const sel = document.querySelector('[data-tech-filter="RSI"][data-tech-field="condition"]');
        const cond = sel && sel.value;
        const key = cond ? `RSI.${cond}` : 'RSI';
        const label = cond && sel.options[sel.selectedIndex] ? `RSI (${sel.options[sel.selectedIndex].text})` : 'RSI Condition';
        showFilterHelp(event, key, label);
    } else if (filterKey === 'BOLLINGER_BAND') {
        const sel = document.querySelector('[data-tech-filter="BOLLINGER_BAND"][data-tech-field="condition"]');
        const cond = sel && sel.value;
        const key = cond ? `BOLLINGER_BAND.${cond}` : 'BOLLINGER_BAND';
        const label = cond && sel.options[sel.selectedIndex] ? `Bollinger Band (${sel.options[sel.selectedIndex].text})` : 'Bollinger Band Condition';
        showFilterHelp(event, key, label);
    } else {
        const label = filterKey.replace(/([A-Z])/g, ' $1').replace(/^./, s => s.toUpperCase());
        showFilterHelp(event, filterKey, label);
    }
}

/** Displays contextual help for the currently selected screener type on `/execute-screener.html`. */
function showScreenerTypeHelp(event) {
    const sel = document.getElementById('screener-type');
    const type = sel && sel.value;
    const key = type || 'screenerType';
    const label = type && sel.options[sel.selectedIndex] && sel.selectedIndex > 0 ? sel.options[sel.selectedIndex].text : 'Screener Type';
    showFilterHelp(event, key, label);
}

/**
 * Wraps a delegated click element and DOM event into a minimal event-like object for help popover handlers.
 *
 * @param {HTMLElement} el - Element carrying `data-action` attributes.
 * @param {Event|null} e - Original DOM event, if available.
 * @returns {{currentTarget: HTMLElement, target: EventTarget, stopPropagation: Function, preventDefault: Function}}
 */
const wrapHelpEvent = (el, e) => ({
    currentTarget: el, target: e ? e.target : el,
    stopPropagation: () => e && e.stopPropagation(), preventDefault: () => e && e.preventDefault()
});

registerActions({
    'close-modal': (el) => closeModalOverlay(el),
    'show-filter-help': (el, e) => showFilterHelp(wrapHelpEvent(el, e), el.dataset.filterKey, el.dataset.filterLabel || ''),
    'show-info': (el, e) => showInfo(wrapHelpEvent(el, e), el.dataset.descriptionFile, el.dataset.infoTitle || ''),
    'show-screener-type-help': (el, e) => showScreenerTypeHelp(wrapHelpEvent(el, e))
});

export {
    INFO_ICON_SVG, renderFilterHelpBtn, hydrateFilterHelpButtons, renderDocInfoBtn,
    createModalOverlay, closeModalOverlay, showInfo, loadFilterDescriptions,
    showFilterHelp, showTechFilterHelp, showScreenerTypeHelp,
    ensureMarkdownAssetsLoaded, ensureMermaidLoaded, initMarkedMath, renderMarkdown
};
