/**
 * Trading Bot — Utility Functions & Shared Helpers
 * Formatting, HTML escaping, DOM toasts, timers, tooltips, and error panels.
 */

import { isNodeTestEnv } from './state.js';

// ── Shared State ──
let FILTER_DESCRIPTIONS = {};
let activeTooltip = null;
const ACTION_HANDLERS = Object.create(null);

// ── HTML Escaping ──

/** Escapes HTML special characters to prevent XSS in dynamic content */
function escapeAttr(str) {
    if (!str) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

function escapeHtmlContent(str) {
    return (str || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function escapeHtml(str) {
    if (!str) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#039;');
}

const INFO_ICON_SVG = '<svg class="info-icon" aria-hidden="true" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="16" x2="12" y2="12"></line><line x1="12" y1="8" x2="12.01" y2="8"></line></svg>';

/** Builds a filter help tooltip button with the shared info SVG icon */
function renderFilterHelpBtn(key, label, styleAttr = '') {
    const style = styleAttr ? ` style="${styleAttr}"` : '';
    const safeLabel = escapeAttr(label);
    return `<button type="button" class="info-btn"${style} aria-label="Help for ${safeLabel}" data-action="show-filter-help" data-filter-key="${escapeAttr(key)}" data-filter-label="${safeLabel}">${INFO_ICON_SVG}</button>`;
}

/** Builds a markdown documentation modal button with the shared info SVG icon */
function renderDocInfoBtn(descriptionFile, title, styleAttr = '') {
    if (!descriptionFile) return '';
    const style = styleAttr ? ` style="${styleAttr}"` : '';
    const safeTitle = escapeAttr(title);
    return `<button type="button" class="info-btn"${style} aria-label="Documentation for ${safeTitle}" data-action="show-info" data-description-file="${escapeAttr(descriptionFile)}" data-info-title="${safeTitle}">${INFO_ICON_SVG}</button>`;
}

function decodeAttr(str) {
    return (str || '').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&lt;/g, '<').replace(/&gt;/g, '>');
}

// ── Toast Notifications ──

function showToast(message, type = 'success') {
    const toast = document.createElement('div');
    toast.className = `toast toast-${type}`;

    if (type === 'error') {
        // Error toasts persist until manually dismissed
        toast.innerHTML = `
            <span class="toast-message">${message}</span>
            <button class="toast-dismiss" data-action="dismiss-toast" title="Dismiss">✕</button>
        `;
    } else {
        // Success/info toasts auto-dismiss after 4 seconds
        toast.textContent = message;
        setTimeout(() => {
            toast.style.opacity = '0';
            setTimeout(() => {
                if (toast.parentNode) toast.parentNode.removeChild(toast);
            }, 300);
        }, 3000);
    }
    document.body.appendChild(toast);
}

// ── Time & Number Formatting ──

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

function formatDuration(ms) {
    if (!ms || ms <= 0) return null;
    if (ms >= 60000) return `${(ms / 60000).toFixed(1)}m`;
    if (ms >= 1000) return `${(ms / 1000).toFixed(1)}s`;
    return `${ms}ms`;
}

function formatLargeNumber(num) {
    if (!num && num !== 0) return '-';
    if (num >= 1000000) return (num / 1000000).toFixed(1) + 'M';
    if (num >= 1000) return (num / 1000).toFixed(1) + 'K';
    return num.toString();
}

/** Formats share volume with K/M/B suffixes, defaulting to '0' when empty */
function formatVolume(vol) {
    if (vol == null || isNaN(vol) || vol === 0) return '0';
    if (vol >= 1_000_000_000) return (vol / 1_000_000_000).toFixed(2) + 'B';
    if (vol >= 1_000_000) return (vol / 1_000_000).toFixed(2) + 'M';
    if (vol >= 1_000) return (vol / 1_000).toFixed(1) + 'K';
    return String(Math.round(vol));
}

function formatMarketCap(capB) {
    if (capB == null || isNaN(Number(capB))) return '-';
    return `$${Number(capB).toFixed(2)}B`;
}

function formatCompanyName(name) {
    if (!name) return '-';
    return name.length > 10 ? name.substring(0, 10) + '...' : name;
}

function formatRevenue(value) {
    if (value == null) return '—';
    const num = Number(value);
    if (isNaN(num)) return '—';
    if (num >= 1e9) return `$${(num / 1e9).toFixed(2)}B`;
    if (num >= 1e6) return `$${(num / 1e6).toFixed(1)}M`;
    return `$${num.toLocaleString()}`;
}

function formatHourBadge(hour) {
    if (hour === 'bmo') return '<span class="cal-hour-badge bmo">BMO</span>';
    if (hour === 'amc') return '<span class="cal-hour-badge amc">AMC</span>';
    return '<span class="cal-hour-badge unknown">—</span>';
}

function rsiValue(val) {
    if (val === null || val === undefined || isNaN(val)) return 'N/A';
    const cls = val < 30 ? 'text-success' : (val > 70 ? 'text-danger' : '');
    return `<span class="${cls}">${Number(val).toFixed(1)}</span>`;
}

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

function formatExpiryDate(dateStr) {
    if (!dateStr) return '';
    return dateStr.substring(0, 10);
}

function renderGreeksPills(greeks) {
    if (!greeks) return '';
    const labels = [
        { key: 'delta', symbol: 'Δ' },
        { key: 'gamma', symbol: 'Γ' },
        { key: 'theta', symbol: 'Θ' },
        { key: 'vega',  symbol: 'V' }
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

// ── DOM & Layout Helpers ──

function toggleSidebar() {
    document.querySelector('.sidebar').classList.toggle('open');
}

function toggleCard(id) {
    const content = document.getElementById(`content-${id}`);
    const arrow = document.getElementById(`arrow-${id}`);
    if (!content) return;
    content.classList.toggle('open');
    if (arrow) arrow.classList.toggle('open');
}

function toggleSection(sectionId) {
    const body = document.getElementById(sectionId);
    const arrow = document.getElementById('arrow-' + sectionId);
    if (body) body.classList.toggle('open');
    if (arrow) arrow.classList.toggle('open');
}

function selectAll(check) {
    document.querySelectorAll('#strategy-checkboxes input[type="checkbox"]')
        .forEach(cb => cb.checked = check);
    if (check) {
        const body = document.getElementById('strategy-section');
        const arrow = document.getElementById('arrow-strategy-section');
        if (body && !body.classList.contains('open')) {
            body.classList.add('open');
            if (arrow) arrow.classList.add('open');
        }
    }
}

function selectAllScreeners(check) {
    document.querySelectorAll('#screener-checkboxes input[type="checkbox"]')
        .forEach(cb => cb.checked = check);
    if (check) {
        const body = document.getElementById('screener-section');
        const arrow = document.getElementById('arrow-screener-section');
        if (body && !body.classList.contains('open')) {
            body.classList.add('open');
            if (arrow) arrow.classList.add('open');
        }
    }
}

function setDashboardBusy(busy) {
    const execBtn = document.getElementById('execute-btn');
    const stopBtn = document.getElementById('stop-btn');
    const progress = document.getElementById('progress-container');
    if (execBtn) execBtn.disabled = busy;
    if (stopBtn) stopBtn.style.display = busy ? 'inline-flex' : 'none';
    if (progress) progress.className = busy ? 'progress-container active' : 'progress-container';
}

// ── Modals & Help Tooltips ──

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
 * Populates info SVG icons inside declarative [data-filter-help] / [data-tech-filter-help] buttons
 * and wires single delegated click handling on the document.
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
    document.addEventListener('DOMContentLoaded', () => hydrateFilterHelpButtons(document));
}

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
        let res = await fetch(`/descriptions/${filename}`);
        if (!res.ok && !filename.startsWith('strategies/')) {
            res = await fetch(`/descriptions/strategies/${filename}`);
        }
        if (!res.ok && filename.startsWith('strategies/')) {
            res = await fetch(`/descriptions/${filename.substring(11)}`);
        }
        if (!res.ok) throw new Error('File not found');
        const text = await res.text();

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

async function loadFilterDescriptions() {
    try {
        const res = await fetch('/filter-descriptions.json');
        if (res.ok) {
            FILTER_DESCRIPTIONS = await res.json();
        }
    } catch (e) {
        console.error('Failed to load filter descriptions:', e);
    }
}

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

    const description = FILTER_DESCRIPTIONS[key] || "No description available for this filter.";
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

function showScreenerTypeHelp(event) {
    const sel = document.getElementById('screener-type');
    const type = sel && sel.value;
    const key = type || 'screenerType';
    const label = type && sel.options[sel.selectedIndex] && sel.selectedIndex > 0 ? sel.options[sel.selectedIndex].text : 'Screener Type';
    showFilterHelp(event, key, label);
}

function autoAdjustSelectWidth(selectEl) {
    if (!selectEl) return;
    // On tablet & mobile screens, let responsive CSS handle full-width and grid layout
    if (window.innerWidth <= 768) {
        selectEl.style.width = '';
        return;
    }
    // Prevent top-level form-group selects from being constrained to text width
    if (typeof selectEl.closest === 'function' && selectEl.closest('.form-group') && !selectEl.closest('.condition-row')) {
        if (selectEl.style) selectEl.style.width = '';
        return;
    }
    if (typeof CSS !== 'undefined' && CSS.supports && CSS.supports('field-sizing', 'content')) {
        if (selectEl.style) selectEl.style.width = '';
        return;
    }
    const idx = selectEl.selectedIndex;
    const text = idx >= 0 && selectEl.options && selectEl.options[idx] ? selectEl.options[idx].text : '';
    if (text && selectEl.style) {
        const approxWidth = Math.min(Math.max(text.length * 8 + 44, 130), 450);
        selectEl.style.width = `${approxWidth}px`;
    }
}


/**
 * Updates the "Expand All / Collapse All" term group toggle button and bar visibility.
 */
function updateToggleAllTermsButtonState(container) {
    const btn = document.getElementById('toggle-all-terms-btn');
    const bar = document.getElementById('term-actions-bar');
    if (!btn) return;
    const targetContainer = container || document.getElementById('results-container') || document;
    const termBodies = targetContainer.querySelectorAll('.term-group-body');
    if (termBodies.length === 0) {
        btn.style.display = 'none';
        if (bar) bar.style.display = 'none';
        return;
    }
    btn.style.display = 'inline-flex';
    if (bar) bar.style.display = 'flex';
    const allExpanded = Array.from(termBodies).every(body => !body.classList.contains('hidden'));
    const arrowEl = document.getElementById('arrow-toggle-all-terms');
    const textEl = document.getElementById('text-toggle-all-terms');
    if (arrowEl) arrowEl.classList.toggle('open', allExpanded);
    if (textEl) textEl.textContent = allExpanded ? 'Collapse All' : 'Expand All';
}

/** Registers declarative DOM action handlers for delegated click, change, input, and keydown events. */
function registerActions(handlers) {
    if (handlers) Object.assign(ACTION_HANDLERS, handlers);
}

let _delegatedEventsDoc = null;
/** Binds document-level delegated listeners for CSP-safe `[data-*action]` elements. */
function initDelegatedEvents() {
    if (typeof document === 'undefined' || _delegatedEventsDoc === document) return;
    _delegatedEventsDoc = document;
    document.addEventListener('click', (e) => {
        const el = e.target && e.target.closest ? e.target.closest('[data-action]') : null;
        if (!el) return;
        if (el.dataset.stopPropagation === 'true') e.stopPropagation();
        const handler = ACTION_HANDLERS[el.dataset.action];
        if (handler) handler(el, e);
    });
    const bindInputEvent = (eventName, selector, dataKey) => {
        document.addEventListener(eventName, (e) => {
            const el = e.target && e.target.closest ? e.target.closest(selector) : null;
            if (!el) return;
            const handler = ACTION_HANDLERS[el.dataset[dataKey]];
            if (handler) handler(el, e);
        });
    };
    bindInputEvent('change', '[data-change-action]', 'changeAction');
    bindInputEvent('input', '[data-input-action]', 'inputAction');
    bindInputEvent('keydown', '[data-keydown-action]', 'keydownAction');
}

const wrapHelpEvent = (el, e) => ({
    currentTarget: el, target: e ? e.target : el,
    stopPropagation: () => e && e.stopPropagation(), preventDefault: () => e && e.preventDefault()
});

registerActions({
    'toggle-sidebar': () => toggleSidebar(),
    'toggle-card': (el) => toggleCard(el.dataset.target),
    'toggle-card-accordion': (el) => {
        if (el.nextElementSibling) el.nextElementSibling.classList.toggle('open');
        const arrow = el.querySelector('.card-arrow');
        if (arrow) arrow.classList.toggle('open');
    },
    'toggle-section': (el) => toggleSection(el.dataset.sectionId),
    'select-all-strategies': (el) => selectAll(el.dataset.selected === 'true'),
    'select-all-screeners': (el) => selectAllScreeners(el.dataset.selected === 'true'),
    'dismiss-toast': (el) => { const t = el.closest('.toast'); if (t) t.remove(); },
    'close-modal': (el) => closeModalOverlay(el),
    'show-filter-help': (el, e) => showFilterHelp(wrapHelpEvent(el, e), el.dataset.filterKey, el.dataset.filterLabel || ''),
    'show-info': (el, e) => showInfo(wrapHelpEvent(el, e), el.dataset.descriptionFile, el.dataset.infoTitle || ''),
    'show-screener-type-help': (el, e) => showScreenerTypeHelp(wrapHelpEvent(el, e))
});
initDelegatedEvents();

/**
 * Registers module symbols onto `globalThis`/`window` only in Node/Jest test environments.
 */
function registerModuleExports(exportsObj) {
    if (!isNodeTestEnv()) return;
    if (typeof globalThis !== 'undefined') Object.assign(globalThis, exportsObj);
    if (typeof window !== 'undefined') Object.assign(window, exportsObj);
}

const UTILS_EXPORTS = {
    registerModuleExports, registerActions, initDelegatedEvents, updateToggleAllTermsButtonState,
    createModalOverlay, closeModalOverlay, escapeAttr, escapeHtmlContent, escapeHtml, INFO_ICON_SVG,
    renderFilterHelpBtn, hydrateFilterHelpButtons, renderDocInfoBtn, decodeAttr, showToast, timeAgo,
    formatDuration, formatLargeNumber, formatVolume, formatMarketCap, formatCompanyName, formatRevenue,
    formatHourBadge, rsiValue, formatLegs, formatBreakeven, formatExpiryDate, renderGreeksPills,
    toggleSidebar, toggleCard, toggleSection, selectAll, selectAllScreeners, setDashboardBusy,
    showInfo, loadFilterDescriptions, showFilterHelp, showTechFilterHelp, showScreenerTypeHelp,
    autoAdjustSelectWidth, initMarkedMath, renderMarkdown
};

registerModuleExports(UTILS_EXPORTS);

export {
    registerModuleExports, registerActions, initDelegatedEvents, updateToggleAllTermsButtonState,
    createModalOverlay, closeModalOverlay, escapeAttr, escapeHtmlContent, escapeHtml, INFO_ICON_SVG,
    renderFilterHelpBtn, hydrateFilterHelpButtons, renderDocInfoBtn, decodeAttr, showToast, timeAgo,
    formatDuration, formatLargeNumber, formatVolume, formatMarketCap, formatCompanyName, formatRevenue,
    formatHourBadge, rsiValue, formatLegs, formatBreakeven, formatExpiryDate, renderGreeksPills,
    toggleSidebar, toggleCard, toggleSection, selectAll, selectAllScreeners, setDashboardBusy,
    showInfo, loadFilterDescriptions, showFilterHelp, showTechFilterHelp, showScreenerTypeHelp,
    autoAdjustSelectWidth, initMarkedMath, renderMarkdown
};
