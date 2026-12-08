/**
 * @fileoverview Custom Options Strategy Form Hydrator & Template Loader (`execute.html`).
 * Hydrates scalar inputs, earnings presets, strategy leg sections, saved templates, and past result configs.
 */

import { decodeAttr, escapeHtml } from '../core/formatters.js';
import { showToast } from '../core/dom-actions.js';
import { renderFilterHelpBtn } from './modals-help.js';
import { STRATEGY_TYPES, TRADE_VARIABLES, LEG_VARIABLES, STRATEGY_LEG_CONFIG, STRATEGY_SCALAR_FIELDS, EARNINGS_PRESETS } from './filter-schemas.js';
import { renderFilterGrid, renderTechFiltersGrid } from './filter-panel.js';
import { renderTemplateAccordionList } from './custom-cards.js';
import { addConditionRow } from './condition-builder.js';
import { fillTechFiltersForm } from './tech-filters-form.js';

const _strategyTemplates = [];

/** Updates `#earnings-conditions-input` when the user chooses a predefined earnings preset. */
function onEarningsPresetChange(selectEl) {
    const val = selectEl ? selectEl.value : '';
    const condInput = document.getElementById('earnings-conditions-input');
    if (!condInput) return;
    const preset = EARNINGS_PRESETS.find(p => p.value === val);
    if (preset && preset.conditions !== null) {
        condInput.value = preset.conditions.join(', ');
    }
}

/** Synchronizes `#earnings-preset-select` selection to match manual earnings condition input text. */
function syncEarningsPresetFromInput() {
    const condInput = document.getElementById('earnings-conditions-input');
    const selectEl = document.getElementById('earnings-preset-select');
    if (!condInput || !selectEl) return;
    const rawVal = condInput.value.trim();
    if (!rawVal) {
        selectEl.value = '';
        return;
    }
    const currentRules = rawVal.split(',').map(s => s.trim()).filter(Boolean);
    const matched = EARNINGS_PRESETS.find(p => {
        if (!p.conditions || p.conditions.length !== currentRules.length) return false;
        return p.conditions.every((c, i) => c === currentRules[i]);
    });
    selectEl.value = matched ? matched.value : 'CUSTOM';
}

/** Flattens a nested filter object into dotted keys (`{ 'shortLeg.delta': ... }`). */
function flattenFilterObject(ob, prefix = '') {
    const res = {};
    for (const [k, v] of Object.entries(ob || {})) {
        if (prefix === '' && k === 'conditions') continue;
        if (v !== null && typeof v === 'object' && !Array.isArray(v)) {
            Object.assign(res, flattenFilterObject(v, prefix + k + '.'));
        } else {
            res[prefix + k] = v;
        }
    }
    return res;
}

/** Clears all scalar `[data-filter]` inputs on the form. */
function resetScalarFilterInputs() {
    document.querySelectorAll('[data-filter]').forEach(inp => {
        if (inp.type === 'checkbox') {
            inp.checked = false;
        } else {
            inp.value = '';
        }
    });
}

/** Populates `[data-filter]` scalar inputs from a flattened key/value map. */
function populateScalarFilterInputs(flatFilters) {
    for (const [k, v] of Object.entries(flatFilters)) {
        const el = document.querySelector(`[data-filter="${k}"]`);
        if (el) {
            if (el.type === 'checkbox') {
                el.checked = !!v;
            } else if (Array.isArray(v)) {
                el.value = v.join(', ');
            } else if (v !== null && v !== undefined) {
                el.value = v;
            }
        }
    }
}

/** Renders configured predefined strategy templates matching `strategyType` inside `#strategy-templates`. */
async function renderStrategyTemplates(strategyType) {
    _strategyTemplates.length = 0;
    const result = await renderTemplateAccordionList({
        containerId: 'strategy-templates',
        configKey: 'optionsStrategies',
        filterFn: s => s.strategyType === strategyType,
        buildHeaderContentFn: (strategy, enabledPill) => {
            const idx = _strategyTemplates.push(strategy) - 1;
            const loadBtn = `<button type="button" class="btn btn-primary" style="padding: 2px 8px; font-size: 0.75rem; margin-left: auto;" data-template-idx="${idx}">Load Filters</button>`;
            const baseName = strategy.alias || strategy.name || (STRATEGY_TYPES.find(t => t.value === strategy.strategyType)?.label || strategy.strategyType);
            const detailedName = (strategy.termType && !baseName.toLowerCase().includes(strategy.termType.toLowerCase()))
                ? `${baseName} - ${strategy.termType}`
                : baseName;
            return `
                <span class="card-arrow">▶</span>
                <strong>${detailedName}</strong>
                <span class="card-badge">${strategy.securitiesFile || 'Custom'}</span>
                ${enabledPill}
                ${loadBtn}`;
        },
        buildBodyContentFn: (strategy) => `
            ${renderFilterGrid(strategy.filter || {})}
            ${renderTechFiltersGrid(strategy.technicalFilters)}
            ${strategy.securities ? `<div class="mt-sm"><span class="config-item-label">Securities (Inline)</span> <span class="config-item-value">${strategy.securities}</span></div>` : ''}`
    });
    const container = document.getElementById('strategy-templates');
    if (container && !container.dataset.templateDelegated) {
        container.dataset.templateDelegated = '1';
        container.addEventListener('click', (e) => {
            const btn = e.target && e.target.closest ? e.target.closest('[data-template-idx]') : null;
            if (!btn) return;
            e.stopPropagation();
            const tpl = _strategyTemplates[Number(btn.dataset.templateIdx)];
            if (tpl) loadTemplateParams(tpl);
        });
    }
    return result;
}

/** Loads a predefined strategy template's parameters into the Custom Execute form. */
function loadTemplateParams(strategyOrJson) {
    try {
        const strategy = typeof strategyOrJson === 'string' ? JSON.parse(decodeAttr(strategyOrJson)) : strategyOrJson;

        const baseName = strategy.alias || strategy.name || (STRATEGY_TYPES.find(t => t.value === strategy.strategyType)?.label || strategy.strategyType || '');
        const detailedName = (strategy.termType && !baseName.toLowerCase().includes(strategy.termType.toLowerCase()))
            ? `${baseName} - ${strategy.termType}`
            : baseName;

        const aliasEl = document.getElementById('alias-input');
        if (aliasEl) aliasEl.value = detailedName ? (detailedName + ' (Custom)') : '';

        const secInput = document.getElementById('securities-input');
        if (secInput) secInput.value = strategy.securities || '';

        const secFileInput = document.getElementById('securities-file-input');
        if (secFileInput) secFileInput.value = strategy.securitiesFile || '';

        resetScalarFilterInputs();

        const tradeCondContainer = document.getElementById('trade-conditions');
        if (tradeCondContainer) tradeCondContainer.replaceChildren();

        const filter = strategy.filter || {};
        if (Array.isArray(filter.conditions)) {
            filter.conditions.forEach(cond => addConditionRow('trade-conditions', TRADE_VARIABLES, cond));
        }

        const stratType = strategy.strategyType;
        const typeObj = STRATEGY_TYPES.find(s => s.value === stratType);
        const legs = (typeObj && STRATEGY_LEG_CONFIG[typeObj.group]) || [];
        legs.forEach(leg => {
            const legContainer = document.getElementById(`${leg.prefix}-conditions`);
            if (legContainer) {
                legContainer.replaceChildren();
                const legObj = filter[leg.prefix];
                if (legObj && Array.isArray(legObj.conditions)) {
                    legObj.conditions.forEach(cond => addConditionRow(`${leg.prefix}-conditions`, LEG_VARIABLES, cond));
                }
            }
        });

        populateScalarFilterInputs(flattenFilterObject(filter));
        syncEarningsPresetFromInput();
        fillTechFiltersForm(strategy.technicalFilters);

        showToast('Template load complete. Verify inputs before execution.');
        window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (e) {
        console.error('Error loading template:', e);
        showToast('Failed to load template', 'error');
    }
}

/** Populates the Custom Execute form from a saved result card's `filterConfig` dataset attribute. */
function loadFiltersFromResult(btn, isReexecute = false) {
    try {
        const filterConfigStr = decodeAttr(btn.dataset.filterConfig);
        const strategyName = decodeAttr(btn.dataset.strategyName || '');
        const filterConfig = JSON.parse(filterConfigStr);

        const typeSelect = document.getElementById('strategy-type');
        let selectedStratType = null;
        if (typeSelect) {
            let matched = false;
            for (const st of STRATEGY_TYPES) {
                if (strategyName.toUpperCase().includes(st.value) ||
                    strategyName.toLowerCase().includes(st.label.toLowerCase())) {
                    typeSelect.value = st.value;
                    selectedStratType = st.value;
                    renderSpecificFilters(st.value);
                    renderStrategyTemplates(st.value);
                    matched = true;
                    break;
                }
            }
            if (!matched && filterConfig.strategyType) {
                typeSelect.value = filterConfig.strategyType;
                selectedStratType = filterConfig.strategyType;
                renderSpecificFilters(filterConfig.strategyType);
                renderStrategyTemplates(filterConfig.strategyType);
            }
        }

        const aliasEl = document.getElementById('alias-input');
        if (aliasEl) {
            if (isReexecute) {
                aliasEl.value = strategyName ? strategyName.replace(/\s*\(Reload\)$/, '') : '';
            } else {
                aliasEl.value = strategyName ? (strategyName.endsWith('(Reload)') ? strategyName : strategyName + ' (Reload)') : '';
            }
        }

        resetScalarFilterInputs();

        const tradeCondContainer = document.getElementById('trade-conditions');
        if (tradeCondContainer) tradeCondContainer.replaceChildren();

        if (Array.isArray(filterConfig.conditions)) {
            filterConfig.conditions.forEach(cond => addConditionRow('trade-conditions', TRADE_VARIABLES, cond));
        }

        const stratType = selectedStratType || filterConfig.strategyType;
        const typeObj = STRATEGY_TYPES.find(s => s.value === stratType);
        const legs = (typeObj && STRATEGY_LEG_CONFIG[typeObj.group]) || [];
        legs.forEach(leg => {
            const legContainer = document.getElementById(`${leg.prefix}-conditions`);
            if (legContainer) {
                legContainer.replaceChildren();
                const legObj = filterConfig[leg.prefix];
                if (legObj && Array.isArray(legObj.conditions)) {
                    legObj.conditions.forEach(cond => addConditionRow(`${leg.prefix}-conditions`, LEG_VARIABLES, cond));
                }
            }
        });

        const flatFilters = flattenFilterObject(filterConfig);

        if (flatFilters.securitiesFile !== undefined) {
            const secFileEl = document.getElementById('securities-file-input');
            if (secFileEl) secFileEl.value = flatFilters.securitiesFile || '';
        }
        if (flatFilters.securities !== undefined) {
            const secEl = document.getElementById('securities-input');
            if (secEl) {
                secEl.value = Array.isArray(flatFilters.securities) ? flatFilters.securities.join(', ') : flatFilters.securities || '';
            }
        }

        populateScalarFilterInputs(flatFilters);
        syncEarningsPresetFromInput();
        fillTechFiltersForm(filterConfig.technicalFilters);

        if (!isReexecute) {
            showToast('Filters loaded from previous execution. Verify inputs before running.');
            window.scrollTo({ top: 0, behavior: 'smooth' });
        }
    } catch (e) {
        console.error('Error loading filters from result:', e);
        showToast('Failed to load filters', 'error');
    }
}

/** Renders strategy-specific scalar options and option-leg condition sections into `#specific-filters`. */
function renderSpecificFilters(strategyValue) {
    const container = document.getElementById('specific-filters');
    if (!container) return;

    const type = STRATEGY_TYPES.find(s => s.value === strategyValue);
    if (!type) { container.replaceChildren(); return; }

    const legs = STRATEGY_LEG_CONFIG[type.group] || [];
    const scalarFields = STRATEGY_SCALAR_FIELDS[type.group] || [];

    if (legs.length === 0 && scalarFields.length === 0) {
        container.replaceChildren();
        return;
    }

    let html = '<h4 style="font-size:0.8rem; color:var(--text-secondary); margin: 16px 0 8px; grid-column: 1 / -1">' +
        `${type.label} Specific Leg Filters & Options</h4>`;

    for (const f of scalarFields) {
        const infoBtn = renderFilterHelpBtn(f.key, f.label);
        if (f.type === 'text') {
            html += `<div class="form-group">
                <label class="form-label">${f.label} ${infoBtn}</label>
                <input type="text" class="form-input" data-filter="${f.key}"
                       placeholder="${f.placeholder}">
            </div>`;
        } else {
            html += `<div class="form-group">
                <label class="form-label">${f.label} ${infoBtn}</label>
                <input type="number" class="form-input" data-filter="${f.key}"
                       placeholder="${f.placeholder}" step="${f.step || '1'}">
            </div>`;
        }
    }

    for (const leg of legs) {
        html += `<div class="condition-section">
            <div class="condition-section-header">
                <label class="condition-section-title">${escapeHtml(leg.title)} Conditions ${renderFilterHelpBtn('legConditions', `${leg.title} Conditions`)}</label>
                <button type="button" class="btn btn-ghost btn-sm condition-add-btn" data-action="add-leg-condition" data-container-id="${leg.prefix}-conditions">+ Add Condition</button>
            </div>
            <div id="${leg.prefix}-conditions" class="conditions-list"></div>
        </div>`;
    }

    container.innerHTML = html;
}

export {
    onEarningsPresetChange,
    syncEarningsPresetFromInput,
    flattenFilterObject,
    resetScalarFilterInputs,
    populateScalarFilterInputs,
    renderStrategyTemplates,
    loadTemplateParams,
    loadFiltersFromResult,
    renderSpecificFilters
};
