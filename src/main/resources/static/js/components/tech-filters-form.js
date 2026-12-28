/**
 * @fileoverview Shared `[data-tech-filters]` Technical Filters Form Renderer & Serializer.
 * Hydrates and serializes technical filter controls across Strategy and Screener execution pages.
 */

import { registerActions } from '../core/dom-actions.js';
import { appState } from '../core/state.js';
import { hydrateFilterHelpButtons } from './modals-help.js';
import { MA_VARIABLES, VOLUME_VARIABLES, ATR_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES } from './filter-schemas.js';
import { addConditionRow, getConditionsFromContainer } from './condition-builder.js';

/**
 * Populates a technical filter condition container from a config array or `{ conditions }` object.
 *
 * @param {Object} opts - `{ val, containerId, variables }`
 */
function populateTechConditionSection({ val, containerId, variables }) {
    const conds = (val && typeof val === 'object' && Array.isArray(val.conditions))
        ? val.conditions
        : null;
    const container = document.getElementById(containerId);
    if (container && Array.isArray(conds)) {
        conds.forEach(cond => {
            if (cond && typeof cond === 'string') addConditionRow(containerId, variables, cond);
        });
    }
}

const TECH_SECTION_MAP = {
    SIMPLE_MOVING_AVERAGE: ['ma-conditions', MA_VARIABLES],
    EXP_MOVING_AVERAGE: ['ma-conditions', MA_VARIABLES],
    DOLLAR_VOLUME: ['volume-conditions', VOLUME_VARIABLES],
    VOLUME_SMA: ['volume-conditions', VOLUME_VARIABLES],
    AVERAGE_TRUE_RANGE: ['atr-conditions', ATR_VARIABLES],
    HISTORICAL_VOLATILITY: ['hv-conditions', HV_VARIABLES],
    VOLATILITY: ['hv-conditions', HV_VARIABLES],
    IMPLIED_VOLATILITY: ['hv-conditions', HV_VARIABLES],
    PRICE_DROP: ['priceDrop-conditions', PRICE_DROP_VARIABLES]
};

/**
 * Populates all `[data-tech-filter]` controls and condition lists from a `technicalFilters` config.
 *
 * @param {Object|string|null} techFilters - Technical filter object or preset key
 */
function fillTechFiltersForm(techFilters) {
    document.querySelectorAll('[data-tech-filter]').forEach(inp => {
        inp.value = '';
    });

    ['ma-conditions', 'volume-conditions', 'atr-conditions', 'hv-conditions', 'priceDrop-conditions'].forEach(id => {
        const c = document.getElementById(id);
        if (c) c.replaceChildren();
    });

    if (!techFilters) return;
    if (typeof techFilters === 'string' && appState.appConfig && appState.appConfig.technicalFilters) {
        techFilters = appState.appConfig.technicalFilters[techFilters] || {};
    }
    if (typeof techFilters !== 'object') return;

    for (const [filterKey, val] of Object.entries(techFilters)) {
        const secMapping = TECH_SECTION_MAP[filterKey];
        if (secMapping) {
            populateTechConditionSection({ val, containerId: secMapping[0], variables: secMapping[1] });
            if (filterKey === 'SIMPLE_MOVING_AVERAGE') continue;
        }

        if (val && typeof val === 'object') {
            for (const [fieldKey, fieldVal] of Object.entries(val)) {
                if (fieldKey === 'condition') {
                    if (typeof fieldVal === 'string') {
                        const el = document.querySelector(`[data-tech-filter="${filterKey}"][data-tech-field="condition"]`);
                        if (el) el.value = fieldVal;
                    } else if (typeof fieldVal === 'object') {
                        for (const [condKey, condVal] of Object.entries(fieldVal)) {
                            const mappedKey = condKey === 'type' ? 'condition' : condKey;
                            const el = document.querySelector(`[data-tech-filter="${filterKey}"][data-tech-field="${mappedKey}"]`);
                            if (el) {
                                el.value = condVal;
                                if (mappedKey === 'condition' && typeof el.onchange === 'function') {
                                    el.onchange();
                                }
                            }
                        }
                    }
                } else if (fieldKey === 'config' && typeof fieldVal === 'object') {
                    const domFilterKey = (filterKey === 'VOLATILITY' || filterKey === 'IMPLIED_VOLATILITY')
                        ? 'HISTORICAL_VOLATILITY'
                        : filterKey;
                    for (const [cfgKey, cfgVal] of Object.entries(fieldVal)) {
                        const el = document.querySelector(`[data-tech-filter="${domFilterKey}"][data-tech-field="${cfgKey}"]`);
                        if (el) el.value = cfgVal;
                    }
                }
            }
        }
    }
}

/**
 * Reads `[data-tech-filter]` inputs and condition containers into a `technicalFilters` request payload.
 *
 * @param {HTMLElement|Document} [container=document] - Scope container
 * @returns {Object|undefined} serialized technical filters map or undefined when empty
 */
function getTechnicalFiltersFromDOM(container = document) {
    const technicalFilters = {};
    container.querySelectorAll('[data-tech-filter]').forEach(input => {
        const filterKey = input.dataset.techFilter;
        const fieldKey = input.dataset.techField;
        const rawVal = (input.tagName === 'SELECT' ? input.value : input.value.trim());
        if (!rawVal) return;

        if (!technicalFilters[filterKey]) technicalFilters[filterKey] = {};

        if (fieldKey === 'condition') {
            if (typeof technicalFilters[filterKey].condition === 'object') {
                technicalFilters[filterKey].condition.type = rawVal;
            } else {
                technicalFilters[filterKey].condition = rawVal;
            }
        } else if (fieldKey === 'period') {
            const num = parseInt(rawVal);
            if (!isNaN(num)) {
                if (!technicalFilters[filterKey].config) technicalFilters[filterKey].config = {};
                technicalFilters[filterKey].config.period = num;
            }
        } else if (['min', 'max', 'lookbackDays'].includes(fieldKey)) {
            const num = parseFloat(rawVal);
            if (!isNaN(num)) {
                if (fieldKey === 'lookbackDays') {
                    if (!technicalFilters[filterKey].config) technicalFilters[filterKey].config = {};
                    technicalFilters[filterKey].config.lookbackDays = num;
                } else {
                    if (!technicalFilters[filterKey].condition || typeof technicalFilters[filterKey].condition === 'string') {
                        const existingType = typeof technicalFilters[filterKey].condition === 'string' ? technicalFilters[filterKey].condition : null;
                        technicalFilters[filterKey].condition = {};
                        if (existingType) technicalFilters[filterKey].condition.type = existingType;
                    }
                    technicalFilters[filterKey].condition[fieldKey] = num;
                }
            }
        }
    });

    const checkContainerConditions = (containerId, filterKey) => {
        const el = (container && container.querySelector)
            ? container.querySelector('#' + containerId)
            : (typeof document !== 'undefined' ? document.getElementById(containerId) : null);
        if (el) {
            const conditions = getConditionsFromContainer(el);
            if (conditions.length > 0) {
                if (!technicalFilters[filterKey]) technicalFilters[filterKey] = {};
                technicalFilters[filterKey].conditions = conditions;
            }
        }
    };

    checkContainerConditions('ma-conditions', 'SIMPLE_MOVING_AVERAGE');
    checkContainerConditions('volume-conditions', 'DOLLAR_VOLUME');
    checkContainerConditions('atr-conditions', 'AVERAGE_TRUE_RANGE');
    checkContainerConditions('hv-conditions', 'HISTORICAL_VOLATILITY');
    checkContainerConditions('priceDrop-conditions', 'PRICE_DROP');

    if (Object.keys(technicalFilters).length === 0) {
        return undefined;
    }

    if (technicalFilters.RSI && technicalFilters.RSI.condition && technicalFilters.RSI.condition.type === 'CUSTOM_RANGE') {
        if (technicalFilters.RSI.condition.min === undefined || technicalFilters.RSI.condition.max === undefined) {
            throw new Error('Min RSI and Max RSI are mandatory for Custom Range condition.');
        }
    }

    return technicalFilters;
}

const TECH_COND_SECTIONS = [
    { key: 'movingAverageRules', title: 'Moving Average Conditions', containerId: 'ma-conditions', varsExpr: 'MA_VARIABLES' },
    { key: 'volumeRules', title: 'Volume Conditions', containerId: 'volume-conditions', varsExpr: 'VOLUME_VARIABLES' },
    { key: 'atrRules', title: 'Average True Range Conditions', containerId: 'atr-conditions', varsExpr: 'ATR_VARIABLES', compactLabel: 'Period (Days):', compactFilter: 'AVERAGE_TRUE_RANGE', compactField: 'period', compactPlaceholder: '14', compactStep: '1' },
    { key: 'hvRules', title: 'Historical Volatility Conditions', containerId: 'hv-conditions', varsExpr: 'HV_VARIABLES', compactLabel: 'Period (Days):', compactFilter: 'HISTORICAL_VOLATILITY', compactField: 'period', compactPlaceholder: '20', compactStep: '1' },
    { key: 'priceDropRules', title: 'Price Drop Conditions', containerId: 'priceDrop-conditions', varsExpr: 'PRICE_DROP_VARIABLES', id: 'sc-priceDropRules-group', controlsId: 'sc-lookbackDays-group', compactLabel: 'Lookback Days:', compactFilter: 'PRICE_DROP', compactField: 'lookbackDays', compactId: 'sc-lookbackDays', compactPlaceholder: '0', compactMin: '0' }
];

const CONDITION_VARS_MAP = { MA_VARIABLES, VOLUME_VARIABLES, ATR_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES };

/**
 * Populates declarative `[data-tech-filters]` cards with the shared Technical Filters UI.
 *
 * @param {Document|HTMLElement} [root=document] - Scope root element
 */
function renderTechnicalFiltersPanel(root = document) {
    if (!root || typeof root.querySelectorAll !== 'function') return;
    root.querySelectorAll('[data-tech-filters]').forEach(card => {
        if (card.querySelector('[data-tech-filter]')) return;
        const title = card.dataset.title || 'Technical Filters';
        const subtitle = card.dataset.subtitle ? ` <span style="font-size:0.75rem; font-weight:400; color:var(--text-muted);">${card.dataset.subtitle}</span>` : '';
        const contentIdAttr = card.dataset.contentId ? ` id="${card.dataset.contentId}"` : '';
        const sectionsHtml = TECH_COND_SECTIONS.map(s => {
            const helpBtn = `<button type="button" class="info-btn" data-filter-help="${s.key}" data-help-label="${s.title}" aria-label="Help for ${s.title}"></button>`;
            const addBtn = `<button type="button" class="btn btn-ghost btn-sm condition-add-btn" data-action="add-tech-condition" data-container-id="${s.containerId}" data-vars-key="${s.varsExpr}">+ Add Condition</button>`;
            const rightHtml = s.compactField
                ? `<div class="condition-section-controls"${s.controlsId ? ` id="${s.controlsId}"` : ''}>
                        <span class="form-label" style="margin: 0; font-size: 0.75rem; white-space: nowrap;">${s.compactLabel}</span>
                        <input type="number"${s.compactId ? ` id="${s.compactId}"` : ''} class="form-input form-input-compact" data-tech-filter="${s.compactFilter}" data-tech-field="${s.compactField}" placeholder="${s.compactPlaceholder}"${s.compactStep ? ` step="${s.compactStep}"` : ''}${s.compactMin != null ? ` min="${s.compactMin}"` : ''}>
                        ${addBtn}
                   </div>`
                : addBtn;
            return `<div class="condition-section"${s.id ? ` id="${s.id}"` : ''}>
                <div class="condition-section-header"><label class="condition-section-title">${s.title} ${helpBtn}</label>${rightHtml}</div>
                <div id="${s.containerId}" class="conditions-list"></div>
            </div>`;
        }).join('');
        card.innerHTML = `
            <div class="card-header" data-action="toggle-card-accordion">
                <h3 style="font-size:0.9rem; margin-bottom:0; color:var(--text-secondary)"><span class="card-arrow">▶</span> ${title} <button type="button" class="info-btn" data-filter-help="technicalFilters" data-help-label="${title}" aria-label="Help for ${title}"></button>${subtitle}</h3>
            </div>
            <div class="card-content" style="overflow-x: visible;"${contentIdAttr}>
                <div class="form-grid">
                    <div class="form-group" style="grid-column: span 2">
                        <label class="form-label" for="execute-rsiCondition">RSI Condition <button type="button" class="info-btn" data-tech-filter-help="RSI" aria-label="Help for RSI Condition"></button></label>
                        <select id="execute-rsiCondition" class="form-select" data-tech-filter="RSI" data-tech-field="condition" data-change-action="toggle-rsi-custom-range">
                            <option value="">— None —</option>
                            <option value="OVERSOLD">Oversold (&lt;30)</option>
                            <option value="BULLISH_CROSSOVER">Bullish Crossover (RSI crossed ↑30)</option>
                            <option value="OVERBOUGHT">Overbought (&gt;70)</option>
                            <option value="BEARISH_CROSSOVER">Bearish Crossover (RSI crossed ↓70)</option>
                            <option value="CUSTOM_RANGE">Custom Range</option>
                        </select>
                    </div>
                    <div id="rsi-custom-range-inputs" style="display:none; gap: 1rem; grid-column: span 2;">
                        <div style="flex: 1;">
                            <label class="form-label" for="execute-minRsi">Min RSI <button type="button" class="info-btn" data-filter-help="RSI.CUSTOM_RANGE" data-help-label="Min RSI" aria-label="Help for Min RSI"></button></label>
                            <input type="number" id="execute-minRsi" class="form-input" data-tech-filter="RSI" data-tech-field="min" placeholder="e.g. 40" step="0.1">
                        </div>
                        <div style="flex: 1;">
                            <label class="form-label" for="execute-maxRsi">Max RSI <button type="button" class="info-btn" data-filter-help="RSI.CUSTOM_RANGE" data-help-label="Max RSI" aria-label="Help for Max RSI"></button></label>
                            <input type="number" id="execute-maxRsi" class="form-input" data-tech-filter="RSI" data-tech-field="max" placeholder="e.g. 60" step="0.1">
                        </div>
                    </div>
                    <div class="form-group" style="grid-column: span 2">
                        <label class="form-label" for="execute-bollingerCondition">Bollinger Band Condition <button type="button" class="info-btn" data-tech-filter-help="BOLLINGER_BAND" aria-label="Help for Bollinger Band Condition"></button></label>
                        <select id="execute-bollingerCondition" class="form-select" data-tech-filter="BOLLINGER_BAND" data-tech-field="condition">
                            <option value="">— None —</option>
                            <option value="LOWER_BAND">At/below lower band</option>
                            <option value="UPPER_BAND">At/above upper band</option>
                        </select>
                    </div>
                </div>
                ${sectionsHtml}
            </div>`;
        hydrateFilterHelpButtons(card);
    });
}

if (typeof document !== 'undefined') {
    document.addEventListener('DOMContentLoaded', () => renderTechnicalFiltersPanel(document));
}

registerActions({
    'add-tech-condition': (el) => addConditionRow(el.dataset.containerId, CONDITION_VARS_MAP[el.dataset.varsKey] || []),
    'toggle-rsi-custom-range': (el) => {
        const inp = document.getElementById('rsi-custom-range-inputs');
        if (inp) inp.style.display = el.value === 'CUSTOM_RANGE' ? 'flex' : 'none';
    }
});

export {
    populateTechConditionSection,
    fillTechFiltersForm,
    getTechnicalFiltersFromDOM,
    renderTechnicalFiltersPanel
};
