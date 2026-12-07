/**
 * @fileoverview Custom Card Actions, Deletion Modals, Accordions & Batch Re-Execution.
 * Shared UI helpers for Load/Execute/Delete card buttons, template lists, and sequential batch runs.
 */

import { registerModuleExports, escapeAttr } from '../core/formatters.js';
import { registerActions, showToast } from '../core/dom-actions.js';
import { createModalOverlay, closeModalOverlay } from './modals-help.js';
import { API } from '../core/auth-api.js';
import { startTimer, stopTimer, startPolling, pollUntilComplete } from '../core/execution-stream.js';
import { showDashboardFilterBar, hideDashboardFilterBar, resetDashboardFilter } from './results-filter-bar.js';
import { appState } from '../core/state.js';

const getWindowOrLocal = (name, localFn) => (typeof window !== 'undefined' && name in window) ? window[name] : localFn;

// ── Card Action Buttons Component ──

/**
 * Standardized card action buttons (Load, Execute, Delete) across Strategy and Screener cards.
 */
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

// ── Common Card Deletion & Confirmation Modal ──

/**
 * Displays a unified confirmation modal before permanently deleting an execution record.
 */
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

/**
 * Performs animated card deletion from DOM following successful API deletion.
 */
async function deleteCardWithAnimation(card, deletePromiseFn, successMessage) {
    const toastFn = getWindowOrLocal('showToast', showToast);
    try {
        await deletePromiseFn();
        if (card) {
            card.style.transition = 'opacity 0.3s, transform 0.3s';
            card.style.opacity = '0';
            card.style.transform = 'translateX(20px)';
            setTimeout(() => card.remove(), 320);
        }
        toastFn(successMessage);
    } catch (e) {
        toastFn(`Failed to delete: ${e.message}`, 'error');
    }
}

/** Opens a deletion confirmation modal for a custom strategy result card. */
function confirmDeleteCustomResult(resultId, card) {
    showDeleteConfirmationModal({
        title: 'Delete Execution Result?',
        message: 'This action cannot be undone. The record will be permanently removed from the database.',
        onConfirm: () => deleteCustomResult(resultId, card)
    });
}

/** Deletes a custom card via API, animates removal, and updates header badge counts. */
async function deleteCustomCardAndRefreshCount({ card, apiDeleteFn, toastMessage, containerId, btnId, countBadgeId, filterPrefix = null }) {
    await deleteCardWithAnimation(card, apiDeleteFn, toastMessage);
    const container = document.getElementById(containerId);
    if (container) {
        const remaining = container.querySelectorAll('.card').length - (card ? 1 : 0);
        updateExecuteAllButtonState({
            btnId,
            countBadgeId,
            count: Math.max(0, remaining)
        });
        if (filterPrefix && remaining <= 0) {
            getWindowOrLocal('resetDashboardFilter', resetDashboardFilter)(filterPrefix);
            getWindowOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)(filterPrefix);
        }
    }
}

/** Deletes a custom strategy execution record and updates `#custom-results` state. */
async function deleteCustomResult(resultId, card) {
    await deleteCustomCardAndRefreshCount({
        card,
        apiDeleteFn: () => API.delete(`/api/results/custom/${resultId}`),
        toastMessage: 'Execution result deleted.',
        containerId: 'custom-results',
        btnId: 'execute-all-custom-btn',
        countBadgeId: 'custom-results-count-badge',
        filterPrefix: 'custom-options'
    });
}

/** Opens a deletion confirmation modal for a custom screener result card. */
function confirmDeleteCustomScreenerResult(resultId, card) {
    showDeleteConfirmationModal({
        title: 'Delete Screener Result',
        message: 'Are you sure you want to permanently delete this custom screener execution? This action cannot be undone.',
        onConfirm: () => deleteCustomScreenerResult(resultId, card)
    });
}

/** Deletes a custom screener execution record and updates `#screener-custom-results` state. */
async function deleteCustomScreenerResult(resultId, card) {
    await deleteCustomCardAndRefreshCount({
        card,
        apiDeleteFn: () => API.delete(`/api/results/custom/screeners/${resultId}`),
        toastMessage: 'Screener execution result deleted.',
        containerId: 'screener-custom-results',
        btnId: 'execute-all-screener-btn',
        countBadgeId: 'screener-custom-results-count-badge'
    });
}

/** Shared helper to load and render custom execution / screener cards while preserving open card & filter state */
async function loadCustomCardsList({
    containerId,
    endpoint,
    executeAllBtnId,
    countBadgeId,
    emptyMessage,
    errorPrefix = 'Failed to load',
    updatedResultId = null,
    filterPrefix = null,
    buildCardFn,
    getIdFn,
    hasItemsFn,
    onLoadedFn = null,
    onErrorFn = null
}) {
    const container = document.getElementById(containerId);
    if (!container) return;
    if (filterPrefix) getWindowOrLocal('resetDashboardFilter', resetDashboardFilter)(filterPrefix);
    try {
        const openCardIds = new Set();
        container.querySelectorAll('.card-content.open').forEach(el => {
            openCardIds.add(el.id.replace(/^content-/, ''));
        });
        const openFilterIds = new Set();
        container.querySelectorAll('.filter-details-body.open').forEach(el => {
            openFilterIds.add(el.id);
        });

        const apiClient = (typeof window !== 'undefined' && window.API) || API;
        const results = await apiClient.get(endpoint);
        container.replaceChildren();
        if (typeof updateExecuteAllButtonState === 'function') {
            updateExecuteAllButtonState({
                btnId: executeAllBtnId,
                countBadgeId,
                count: results ? results.length : 0
            });
        }
        if (!results || results.length === 0) {
            container.innerHTML = `<div class="empty-state"><div class="empty-state-icon">🔬</div>${emptyMessage}</div>`;
            if (filterPrefix) getWindowOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)(filterPrefix);
            return;
        }
        for (const r of results) {
            const cardEl = buildCardFn(r);
            container.appendChild(cardEl);
            const rawId = getIdFn(r);
            const cardId = String(rawId || '').replace(/\s+/g, '-');
            const shouldOpen = openCardIds.has(cardId) || (updatedResultId && String(rawId) === String(updatedResultId));
            if (shouldOpen && hasItemsFn(r)) {
                const content = cardEl.querySelector(`[id="content-${cardId}"]`);
                const arrow = cardEl.querySelector(`[id="arrow-${cardId}"]`);
                if (content) content.classList.add('open');
                if (arrow) arrow.classList.add('open');
            }
            if (openFilterIds.has(`filters-${cardId}`)) {
                const filterBody = cardEl.querySelector(`[id="filters-${cardId}"]`);
                const filterArrow = cardEl.querySelector(`[id="arrow-filters-${cardId}"]`);
                if (filterBody) filterBody.classList.add('open');
                if (filterArrow) filterArrow.classList.add('open');
            }
        }
        if (filterPrefix) getWindowOrLocal('showDashboardFilterBar', showDashboardFilterBar)(filterPrefix);
        if (onLoadedFn) onLoadedFn(container);
    } catch (e) {
        container.innerHTML = `<div class="empty-state text-danger">${errorPrefix}: ${e.message}</div>`;
        if (filterPrefix) getWindowOrLocal('hideDashboardFilterBar', hideDashboardFilterBar)(filterPrefix);
        if (typeof updateExecuteAllButtonState === 'function') {
            updateExecuteAllButtonState({
                btnId: executeAllBtnId,
                countBadgeId,
                count: 0
            });
        }
        if (onErrorFn) onErrorFn();
    }
}

/** Shared helper for single-card in-place re-execution on execute and execute-screener pages */
async function reexecuteSingleCustomCard({ btn, resultId, isProgressActiveFn, loadFiltersFn, executeFn, logLabel }) {
    if (!resultId) return;
    if (isProgressActiveFn && isProgressActiveFn()) {
        showToast('An execution is already in progress', 'error');
        return;
    }

    const originalText = btn.innerHTML;
    btn.disabled = true;
    btn.innerHTML = '⏳ Executing...';

    try {
        loadFiltersFn(btn, true);
        const success = await executeFn(resultId);
        if (success === false) {
            btn.disabled = false;
            btn.innerHTML = originalText;
        }
    } catch (e) {
        console.error(`Error re-executing ${logLabel}:`, e);
        btn.disabled = false;
        btn.innerHTML = originalText;
    }
}

/** Shared helper to render collapsible template cards on execute and execute-screener pages */
async function renderTemplateAccordionList({ containerId, configKey, filterFn, buildHeaderContentFn, buildBodyContentFn }) {
    const container = document.getElementById(containerId);
    if (!container) return;

    if (!appState.appConfig) {
        try {
            appState.appConfig = await API.get('/api/config');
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

// ── Common "Execute All" Orchestrator ──

/** Updates visibility of Execute All buttons and count badges for custom result lists. */
function updateExecuteAllButtonState({ btnId, countBadgeId, count = 0 }) {
    const btn = document.getElementById(btnId);
    const badge = document.getElementById(countBadgeId);
    if (btn) {
        btn.style.display = count > 0 ? 'inline-flex' : 'none';
    }
    if (badge) {
        if (count > 0) {
            badge.textContent = count;
            badge.style.display = 'inline-block';
        } else {
            badge.style.display = 'none';
        }
    }
}

async function executeAllCustomCards({
    containerId,
    executeAllBtnId,
    cardBtnSelector,
    batchApiEndpoint,
    buildRequestFn,
    reloadResultsFn,
    entityNameSingular = 'item',
    entityNamePlural = 'items',
    isProgressActiveFn
}) {
    const toastFn = getWindowOrLocal('showToast', showToast);
    const timerStartFn = getWindowOrLocal('startTimer', startTimer);
    const timerStopFn = getWindowOrLocal('stopTimer', stopTimer);
    const apiClient = (typeof globalThis !== 'undefined' && globalThis.API) || getWindowOrLocal('API', API);
    if (isProgressActiveFn && isProgressActiveFn()) {
        toastFn('An execution is already in progress', 'info');
        return;
    }

    const container = document.getElementById(containerId);
    if (!container) return;

    const cards = Array.from(container.querySelectorAll('.card')).filter(c => c.querySelector(cardBtnSelector));
    if (cards.length === 0) {
        toastFn(`No ${entityNamePlural} to execute`, 'info');
        return;
    }

    const executeAllBtn = document.getElementById(executeAllBtnId);
    const originalAllText = executeAllBtn ? executeAllBtn.innerHTML : '▶ Execute All';
    if (executeAllBtn) {
        executeAllBtn.disabled = true;
        executeAllBtn.innerHTML = '⏳ Executing...';
    }

    const allExecBtns = Array.from(container.querySelectorAll(cardBtnSelector));
    allExecBtns.forEach(b => b.disabled = true);

    try {
        const requests = [];
        for (const card of cards) {
            const execBtn = card.querySelector(cardBtnSelector);
            if (!execBtn) continue;
            const req = typeof buildRequestFn === 'function' ? buildRequestFn(card, execBtn) : null;
            if (req) requests.push(req);
        }

        if (requests.length === 0) {
            toastFn(`No valid ${entityNamePlural} found to execute`, 'error');
            if (executeAllBtn) {
                executeAllBtn.disabled = false;
                executeAllBtn.innerHTML = originalAllText;
            }
            allExecBtns.forEach(b => b.disabled = false);
            return;
        }

        const res = await apiClient.post(batchApiEndpoint, requests);
        toastFn(res.message);
        timerStartFn(Date.now());

        const pollFn = getWindowOrLocal('pollUntilComplete', pollUntilComplete);
        if (typeof pollFn === 'function') {
            await pollFn();
            timerStopFn();
            if (executeAllBtn) {
                executeAllBtn.disabled = false;
                executeAllBtn.innerHTML = originalAllText;
            }
            allExecBtns.forEach(b => {
                b.disabled = false;
                b.innerHTML = '▶ Execute';
            });
            if (reloadResultsFn) {
                await reloadResultsFn();
            }
            toastFn(`Batch execution of ${entityNamePlural} completed!`);
        } else {
            getWindowOrLocal('startPolling', startPolling)(() => {
                timerStopFn();
                if (executeAllBtn) {
                    executeAllBtn.disabled = false;
                    executeAllBtn.innerHTML = originalAllText;
                }
                allExecBtns.forEach(b => {
                    b.disabled = false;
                    b.innerHTML = '▶ Execute';
                });
                if (reloadResultsFn) {
                    reloadResultsFn();
                }
                toastFn(`Batch execution of ${entityNamePlural} completed!`);
            });
        }
    } catch (e) {
        console.error(`Error in batch execute (${entityNamePlural}):`, e);
        toastFn(`Failed to start batch execution: ${e.message}`, 'error');
        if (executeAllBtn) {
            executeAllBtn.disabled = false;
            executeAllBtn.innerHTML = originalAllText;
        }
        allExecBtns.forEach(b => {
            b.disabled = false;
            b.innerHTML = '▶ Execute';
        });
    }
}

const CUSTOM_CARDS_EXPORTS = {
    renderCardActionButtons,
    showDeleteConfirmationModal,
    deleteCardWithAnimation,
    deleteCustomCardAndRefreshCount,
    confirmDeleteCustomResult,
    deleteCustomResult,
    confirmDeleteCustomScreenerResult,
    deleteCustomScreenerResult,
    loadCustomCardsList,
    reexecuteSingleCustomCard,
    renderTemplateAccordionList,
    updateExecuteAllButtonState,
    executeAllCustomCards
};

registerModuleExports(CUSTOM_CARDS_EXPORTS);

export {
    renderCardActionButtons,
    showDeleteConfirmationModal,
    deleteCardWithAnimation,
    deleteCustomCardAndRefreshCount,
    confirmDeleteCustomResult,
    deleteCustomResult,
    confirmDeleteCustomScreenerResult,
    deleteCustomScreenerResult,
    loadCustomCardsList,
    reexecuteSingleCustomCard,
    renderTemplateAccordionList,
    updateExecuteAllButtonState,
    executeAllCustomCards
};
