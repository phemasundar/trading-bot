/**
 * @fileoverview Custom Card Action Buttons, Delete Confirmation Dialogs & Template Accordions.
 * Stateless UI helpers shared by Strategy/Screener cards and execution template selectors.
 */

import { escapeAttr } from '../core/formatters.js';
import * as domActions from '../core/dom-actions.js';
import { createModalOverlay } from './modals-help.js';
import * as authApi from '../core/auth-api.js';
import { appState } from '../core/state.js';

/** Standardized card action buttons (Load, Execute, Delete) across Strategy and Screener cards. */
function renderCardActionButtons({
    hasLoad = false,
    loadAction = '',
    hasExecute = false,
    executeAction = '',
    hasDelete = false,
    deleteAction = '',
    dataAttrs = {}
}) {
    let isFirst = true;
    const getMargin = () => {
        if (isFirst) {
            isFirst = false;
            return 'margin-left: auto;';
        }
        return 'margin-left: 4px;';
    };

    let attrStr = '';
    for (const [key, val] of Object.entries(dataAttrs)) {
        if (val !== undefined && val !== null) {
            attrStr += ` ${key}="${escapeAttr(typeof val === 'string' ? val : JSON.stringify(val))}"`;
        }
    }

    const loadBtn = hasLoad
        ? `<button type="button" class="btn btn-primary btn-sm" style="${getMargin()}" data-action="${escapeAttr(loadAction)}" data-stop-propagation="true"${attrStr}>⬆ Load</button>`
        : '';

    const executeBtn = hasExecute
        ? `<button type="button" class="btn btn-primary btn-sm" style="${getMargin()}" data-action="${escapeAttr(executeAction)}" data-stop-propagation="true"${attrStr}>▶ Execute</button>`
        : '';

    const deleteBtn = hasDelete
        ? `<button type="button" class="btn btn-danger btn-sm" style="${getMargin()}" data-action="${escapeAttr(deleteAction)}" data-stop-propagation="true"${attrStr}>🗑 Delete</button>`
        : '';

    return {
        loadBtn,
        executeBtn,
        deleteBtn,
        html: `${loadBtn}${executeBtn}${deleteBtn}`
    };
}

/** Displays a unified confirmation modal before permanently deleting an execution record. */
function showDeleteConfirmationModal({
    title = 'Delete Execution Result?',
    message = 'This action cannot be undone. The record will be permanently removed from the database.',
    onConfirm
}) {
    if (document.querySelector('.delete-confirm-overlay')) return;

    const overlay = createModalOverlay({
        overlayClass: 'delete-confirm-overlay',
        modalStyle: 'max-width: 420px; text-align: center;',
        contentHtml: `
            <div style="font-size: 2.5rem; margin-bottom: 12px;">🗑</div>
            <h2 style="margin: 0 0 8px;">${title}</h2>
            <p style="color: var(--text-secondary); margin: 0 0 24px; font-size: 0.9rem;">
                ${message}
            </p>
            <div class="flex gap-sm" style="justify-content: center;">
                <button type="button" class="btn btn-secondary" id="cancel-delete-btn" data-action="close-modal">Cancel</button>
                <button class="btn btn-danger" id="confirm-delete-btn">🗑 Delete</button>
            </div>`
    });

    overlay.querySelector('#confirm-delete-btn').addEventListener('click', async () => {
        overlay.remove();
        if (onConfirm) await onConfirm();
    });
}

/** Performs animated card deletion from DOM following successful API deletion. */
async function deleteCardWithAnimation(card, deletePromiseFn, successMessage) {
    try {
        await deletePromiseFn();
        if (card) {
            card.style.transition = 'opacity 0.3s, transform 0.3s';
            card.style.opacity = '0';
            card.style.transform = 'translateX(20px)';
            setTimeout(() => card.remove(), 320);
        }
        domActions.showToast(successMessage);
    } catch (e) {
        domActions.showToast(`Failed to delete: ${e.message}`, 'error');
    }
}

/** Shared helper to render collapsible template cards on execute and execute-screener pages. */
async function renderTemplateAccordionList({ containerId, configKey, filterFn, buildHeaderContentFn, buildBodyContentFn }) {
    const container = document.getElementById(containerId);
    if (!container) return;

    if (!appState.appConfig) {
        try {
            appState.appConfig = await authApi.API.get('/api/config');
        } catch (e) {
            container.replaceChildren();
            return;
        }
    }

    const list = (appState.appConfig && appState.appConfig[configKey]) || [];
    const matching = list.filter(filterFn);

    if (matching.length === 0) {
        container.replaceChildren();
        return;
    }

    const heading = document.createElement('h4');
    heading.style.fontSize = '0.8rem';
    heading.style.color = 'var(--text-secondary)';
    heading.style.marginBottom = '8px';
    heading.textContent = 'Configured Templates (Click to view, Load to edit)';

    container.replaceChildren(heading);

    matching.forEach(item => {
        const card = document.createElement('div');
        card.className = 'config-card';
        card.style.marginBottom = '8px';

        const enabledPill = item.enabled
            ? '<span class="pill pill-enabled">Enabled</span>'
            : '<span class="pill pill-disabled">Disabled</span>';

        card.innerHTML = `
            <div class="config-card-header">
                <div class="flex items-center gap-sm flex-wrap" style="width: 100%;">
                    ${buildHeaderContentFn(item, enabledPill)}
                </div>
            </div>
            <div class="config-card-body">
                ${buildBodyContentFn(item)}
            </div>`;

        card.querySelector('.config-card-header').addEventListener('click', function (e) {
            if (e.target.tagName === 'BUTTON') return;
            this.querySelector('.card-arrow').classList.toggle('open');
            this.nextElementSibling.classList.toggle('open');
        });

        container.appendChild(card);
    });
}

export {
    renderCardActionButtons,
    showDeleteConfirmationModal,
    deleteCardWithAnimation,
    renderTemplateAccordionList
};
