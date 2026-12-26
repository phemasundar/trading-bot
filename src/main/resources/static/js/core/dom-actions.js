/**
 * @fileoverview Core Delegated DOM Action Dispatcher, Toasts & Layout Toggles.
 * Binds CSP-safe `[data-*action]` listeners and manages shared sidebar/card/section controls.
 */

const ACTION_HANDLERS = Object.create(null);

/** Displays an auto-dismissing success/info toast or persistent dismissible error toast. */
function showToast(message, type = 'success') {
    const toast = document.createElement('div');
    toast.className = `toast toast-${type}`;

    if (type === 'error') {
        toast.innerHTML = `
            <span class="toast-message">${message}</span>
            <button class="toast-dismiss" data-action="dismiss-toast" title="Dismiss">✕</button>
        `;
    } else {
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

/** Toggles mobile sidebar visibility. */
function toggleSidebar() {
    document.querySelector('.sidebar').classList.toggle('open');
}

/** Toggles expand/collapse state for a result card body and header arrow. */
function toggleCard(id) {
    const content = document.getElementById(`content-${id}`);
    const arrow = document.getElementById(`arrow-${id}`);
    if (!content) return;
    content.classList.toggle('open');
    if (arrow) arrow.classList.toggle('open');
}

/** Toggles a collapsible form/dashboard section body and header arrow. */
function toggleSection(sectionId) {
    const body = document.getElementById(sectionId);
    const arrow = document.getElementById('arrow-' + sectionId);
    if (body) body.classList.toggle('open');
    if (arrow) arrow.classList.toggle('open');
}

/** Checks or unchecks all options strategy checkboxes and opens the section when selecting all. */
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

/** Checks or unchecks all technical screener checkboxes and opens the section when selecting all. */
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

/** Updates execution button, stop button, and progress bar state for active jobs. */
function setDashboardBusy(busy) {
    const execBtn = document.getElementById('execute-btn');
    const stopBtn = document.getElementById('stop-btn');
    const progress = document.getElementById('progress-container');
    if (execBtn) execBtn.disabled = busy;
    if (stopBtn) stopBtn.style.display = busy ? 'inline-flex' : 'none';
    if (progress) progress.className = busy ? 'progress-container active' : 'progress-container';
}

/** Dynamically sizes compact condition `<select>` inputs when `field-sizing: content` is unsupported. */
function autoAdjustSelectWidth(selectEl) {
    if (!selectEl) return;
    if (window.innerWidth <= 768) {
        selectEl.style.width = '';
        return;
    }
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

/** Updates the "Expand All / Collapse All" term group toggle button and bar visibility. */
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
/**
 * Sizes existing `.condition-row .form-select` inputs and keeps them synced on change and viewport resize.
 */
function initConditionSelectAutoResize() {
    const syncAll = () => {
        document.querySelectorAll('.condition-row .form-select').forEach(sel => {
            autoAdjustSelectWidth(sel);
        });
    };
    document.querySelectorAll('.condition-row .form-select').forEach(sel => {
        autoAdjustSelectWidth(sel);
        sel.addEventListener('change', () => autoAdjustSelectWidth(sel));
    });
    window.addEventListener('resize', syncAll);
}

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
    'dismiss-toast': (el) => { const t = el.closest('.toast'); if (t) t.remove(); }
});
initDelegatedEvents();

export {
    registerActions, initDelegatedEvents, showToast, toggleSidebar, toggleCard, toggleSection,
    selectAll, selectAllScreeners, setDashboardBusy, autoAdjustSelectWidth, initConditionSelectAutoResize, updateToggleAllTermsButtonState
};
