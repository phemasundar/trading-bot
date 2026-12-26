/**
 * @fileoverview Custom Card List Loading, Deletion Actions & Batch Re-Execution Orchestrator.
 * Delegates pure action button rendering, delete modals, and template accordions to `card-dialogs-templates.js`.
 */

import * as domActions from '../core/dom-actions.js';
import * as authApi from '../core/auth-api.js';
import * as executionStream from '../core/execution-stream.js';
import * as resultsFilterBar from './results-filter-bar.js';
import {
    renderCardActionButtons,
    showDeleteConfirmationModal,
    deleteCardWithAnimation,
    renderTemplateAccordionList
} from './card-dialogs-templates.js';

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
            resultsFilterBar.resetDashboardFilter(filterPrefix);
            resultsFilterBar.hideDashboardFilterBar(filterPrefix);
        }
    }
}

/** Deletes a custom strategy execution record and updates `#custom-results` state. */
async function deleteCustomResult(resultId, card) {
    await deleteCustomCardAndRefreshCount({
        card,
        apiDeleteFn: () => authApi.API.delete(`/api/results/custom/${resultId}`),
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
        apiDeleteFn: () => authApi.API.delete(`/api/results/custom/screeners/${resultId}`),
        toastMessage: 'Screener execution result deleted.',
        containerId: 'screener-custom-results',
        btnId: 'execute-all-screener-btn',
        countBadgeId: 'screener-custom-results-count-badge'
    });
}

/** Shared helper to load and render custom execution / screener cards while preserving open card & filter state. */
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
    if (filterPrefix) resultsFilterBar.resetDashboardFilter(filterPrefix);
    try {
        const openCardIds = new Set();
        container.querySelectorAll('.card-content.open').forEach(el => {
            openCardIds.add(el.id.replace(/^content-/, ''));
        });
        const openFilterIds = new Set();
        container.querySelectorAll('.filter-details-body.open').forEach(el => {
            openFilterIds.add(el.id);
        });

        const results = await authApi.API.get(endpoint);
        container.replaceChildren();
        updateExecuteAllButtonState({
            btnId: executeAllBtnId,
            countBadgeId,
            count: results ? results.length : 0
        });
        if (!results || results.length === 0) {
            container.innerHTML = `<div class="empty-state"><div class="empty-state-icon">🔬</div>${emptyMessage}</div>`;
            if (filterPrefix) resultsFilterBar.hideDashboardFilterBar(filterPrefix);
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
        if (filterPrefix) resultsFilterBar.showDashboardFilterBar(filterPrefix);
        if (onLoadedFn) onLoadedFn(container);
    } catch (e) {
        container.innerHTML = `<div class="empty-state text-danger">${errorPrefix}: ${e.message}</div>`;
        if (filterPrefix) resultsFilterBar.hideDashboardFilterBar(filterPrefix);
        updateExecuteAllButtonState({
            btnId: executeAllBtnId,
            countBadgeId,
            count: 0
        });
        if (onErrorFn) onErrorFn();
    }
}

/** Shared helper for single-card in-place re-execution on execute and execute-screener pages. */
async function reexecuteSingleCustomCard({ btn, resultId, isProgressActiveFn, loadFiltersFn, executeFn, logLabel }) {
    if (!resultId) return;
    if (isProgressActiveFn && isProgressActiveFn()) {
        domActions.showToast('An execution is already in progress', 'error');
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

/** Restores Execute All and per-card Execute buttons after batch completion or failure. */
function resetBatchExecuteButtons(executeAllBtn, originalAllText, allExecBtns) {
    if (executeAllBtn) {
        executeAllBtn.disabled = false;
        executeAllBtn.innerHTML = originalAllText;
    }
    allExecBtns.forEach(b => {
        b.disabled = false;
        b.innerHTML = '▶ Execute';
    });
}

/** Dispatches sequential batch execution for all saved custom cards in a container. */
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
    if (isProgressActiveFn && isProgressActiveFn()) {
        domActions.showToast('An execution is already in progress', 'info');
        return;
    }

    const container = document.getElementById(containerId);
    if (!container) return;

    const cards = Array.from(container.querySelectorAll('.card')).filter(c => c.querySelector(cardBtnSelector));
    if (cards.length === 0) {
        domActions.showToast(`No ${entityNamePlural} to execute`, 'info');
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
            domActions.showToast(`No valid ${entityNamePlural} found to execute`, 'error');
            resetBatchExecuteButtons(executeAllBtn, originalAllText, allExecBtns);
            return;
        }

        const res = await authApi.API.post(batchApiEndpoint, requests);
        domActions.showToast(res.message);
        executionStream.startTimer(Date.now());

        await executionStream.pollUntilComplete();
        executionStream.stopTimer();
        resetBatchExecuteButtons(executeAllBtn, originalAllText, allExecBtns);
        if (reloadResultsFn) await reloadResultsFn();
        domActions.showToast(`Batch execution of ${entityNamePlural} completed!`);
    } catch (e) {
        console.error(`Error in batch execute (${entityNamePlural}):`, e);
        domActions.showToast(`Failed to start batch execution: ${e.message}`, 'error');
        resetBatchExecuteButtons(executeAllBtn, originalAllText, allExecBtns);
    }
}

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
