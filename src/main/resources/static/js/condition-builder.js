/**
 * Trading Bot — Dynamic Mathematical Condition & Technical Filter Builder
 */

import { registerModuleExports, registerActions, INFO_ICON_SVG, hydrateFilterHelpButtons, showFilterHelp, autoAdjustSelectWidth } from './utils.js';
import { appState } from './state.js';

const CONDITION_OPERATORS = ['>=', '<=', '>', '<', '=='];

const MA_VARIABLES = [
    {
        value: 'PRICE',
        label: 'PRICE (Current Price)',
        placeholder: 'e.g. SMA50 or 150',
        allowCustom: true,
        predefinedValues: [
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' },
            { value: 'EMA9', label: 'EMA9 (9-day EMA)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'BB_LOWER', label: 'BB_LOWER (Lower Bollinger Band)' },
            { value: 'BB_UPPER', label: 'BB_UPPER (Upper Bollinger Band)' }
        ]
    },
    {
        value: 'SMA20',
        label: 'SMA20 (20-day SMA)',
        placeholder: 'e.g. SMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' }
        ]
    },
    {
        value: 'SMA50',
        label: 'SMA50 (50-day SMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    },
    {
        value: 'SMA100',
        label: 'SMA100 (100-day SMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    },
    {
        value: 'SMA200',
        label: 'SMA200 (200-day SMA)',
        placeholder: 'e.g. SMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' }
        ]
    },
    {
        value: 'EMA9',
        label: 'EMA9 (9-day EMA)',
        placeholder: 'e.g. EMA21 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' }
        ]
    },
    {
        value: 'EMA21',
        label: 'EMA21 (21-day EMA)',
        placeholder: 'e.g. EMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA9', label: 'EMA9 (9-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' }
        ]
    },
    {
        value: 'EMA50',
        label: 'EMA50 (50-day EMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    }
];

const VOLUME_VARIABLES = [
    {
        value: 'DOLLAR_VOLUME',
        label: 'DOLLAR_VOLUME (Current Dollar Volume)',
        placeholder: 'e.g. 50000000',
        allowCustom: true,
        predefinedValues: [
            { value: '50000000', label: '$50,000,000 (50M)' },
            { value: '25000000', label: '$25,000,000 (25M)' },
            { value: '100000000', label: '$100,000,000 (100M)' }
        ]
    },
    {
        value: 'VOLUME',
        label: 'VOLUME (Current Volume)',
        placeholder: 'e.g. 1000000 or VOLUME_SMA20',
        allowCustom: true,
        predefinedValues: [
            { value: '1000000', label: '1,000,000 (1M)' },
            { value: '500000', label: '500,000 (500K)' },
            { value: '2000000', label: '2,000,000 (2M)' },
            { value: 'VOLUME_SMA20', label: 'VOLUME_SMA20 (20-day Avg)' },
            { value: 'VOLUME_SMA50', label: 'VOLUME_SMA50 (50-day Avg)' }
        ]
    },
    {
        value: 'VOLUME_SMA20',
        label: 'VOLUME_SMA20 (20-day Avg Volume)',
        placeholder: 'e.g. VOLUME_SMA50 * 90% or 1000000',
        allowCustom: true,
        predefinedValues: [
            { value: 'VOLUME_SMA50', label: 'VOLUME_SMA50' },
            { value: 'VOLUME_SMA50 * 90%', label: 'VOLUME_SMA50 * 90%' },
            { value: 'VOLUME_SMA50 * 80%', label: 'VOLUME_SMA50 * 80%' },
            { value: '1000000', label: '1,000,000 (1M)' }
        ]
    },
    {
        value: 'VOLUME_SMA50',
        label: 'VOLUME_SMA50 (50-day Avg Volume)',
        placeholder: 'e.g. 1000000 or VOLUME_SMA20',
        allowCustom: true,
        predefinedValues: [
            { value: 'VOLUME_SMA20', label: 'VOLUME_SMA20' },
            { value: '1000000', label: '1,000,000 (1M)' }
        ]
    }
];

const HV_VARIABLES = [
    {
        value: 'HV_RANK',
        label: 'HV_RANK (Historical Volatility Rank 0-100)',
        placeholder: 'e.g. 25',
        allowCustom: true,
        predefinedValues: [
            { value: '25', label: '25 (Moderate)' },
            { value: '50', label: '50 (Median)' },
            { value: '75', label: '75 (High)' }
        ]
    },
    {
        value: 'HISTORICAL_VOLATILITY',
        label: 'HISTORICAL_VOLATILITY (HV %)',
        placeholder: 'e.g. 30',
        allowCustom: true,
        predefinedValues: [
            { value: '20', label: '20%' },
            { value: '30', label: '30%' },
            { value: '40', label: '40%' },
            { value: '50', label: '50%' }
        ]
    }
];

const PRICE_DROP_VARIABLES = [
    {
        value: 'DROP_PCT',
        label: 'DROP_PCT (Price Drop %)',
        placeholder: 'e.g. 3.0',
        allowCustom: true,
        predefinedValues: [
            { value: '2.0', label: '2.0%' },
            { value: '3.0', label: '3.0%' },
            { value: '5.0', label: '5.0%' },
            { value: '10.0', label: '10.0%' },
            { value: '20.0', label: '20.0%' }
        ]
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_5D',
        label: 'PRICE_DROP_FROM_HIGH_5D ($ Drop from 5D High)',
        placeholder: 'e.g. 5.0'
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_20D',
        label: 'PRICE_DROP_FROM_HIGH_20D ($ Drop from 20D High)',
        placeholder: 'e.g. 10.0'
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_252D',
        label: 'PRICE_DROP_FROM_HIGH_252D ($ Drop from 52W High)',
        placeholder: 'e.g. 25.0'
    },
    {
        value: 'ATR_DROP_FROM_HIGH_5D',
        label: 'ATR_DROP_FROM_HIGH_5D (Drop from 5D High in ATR multiples)',
        placeholder: 'e.g. 2.0'
    },
    {
        value: 'ATR_DROP_FROM_HIGH_20D',
        label: 'ATR_DROP_FROM_HIGH_20D (Drop from 20D High in ATR multiples)',
        placeholder: 'e.g. 3.0'
    }
];

function parseConditionString(str, defaultVar = '') {
    if (!str || typeof str !== 'string') return null;
    str = str.trim();
    const match = str.match(/^([A-Za-z0-9_.]+)\s*(>=|<=|==|>|<|=)\s*(.+)$/);
    if (match) {
        let op = match[2].trim();
        if (op === '=') op = '==';
        return {
            variable: match[1].trim(),
            operator: op,
            value: match[3].trim()
        };
    }
    const unaryMatch = str.match(/^(>=|<=|==|>|<|=)\s*(.+)$/);
    if (unaryMatch && defaultVar) {
        let op = unaryMatch[1].trim();
        if (op === '=') op = '==';
        return {
            variable: defaultVar,
            operator: op,
            value: unaryMatch[2].trim()
        };
    }
    return null;
}

function createConditionValElement(varDef, prefillVal = '', customInputElement = null) {
    const predefined = varDef ? (varDef.predefinedValues || varDef.options) : null;
    const isAllowCustom = varDef && varDef.allowCustom === true;

    if (predefined && Array.isArray(predefined) && predefined.length > 0) {
        const valSelect = document.createElement('select');
        valSelect.className = 'form-select condition-val-input';

        const prefillStr = (prefillVal !== undefined && prefillVal !== null) ? String(prefillVal).trim() : '';
        const prefillUpper = prefillStr.toUpperCase();

        const hasMatch = predefined.some(item => {
            const val = typeof item === 'object' ? item.value : item;
            return String(val).toUpperCase() === prefillUpper;
        });

        predefined.forEach(item => {
            const opt = document.createElement('option');
            const val = typeof item === 'object' ? item.value : item;
            opt.value = val;
            opt.textContent = typeof item === 'object' ? (item.label || item.value) : item;
            if (prefillUpper && String(val).toUpperCase() === prefillUpper) opt.selected = true;
            valSelect.appendChild(opt);
        });

        if (isAllowCustom) {
            const customOpt = document.createElement('option');
            customOpt.value = '__CUSTOM__';
            customOpt.textContent = '✏️ Custom...';
            valSelect.appendChild(customOpt);

            if (prefillStr && !hasMatch) {
                customOpt.selected = true;
                valSelect.value = '__CUSTOM__';
                if (customInputElement) {
                    customInputElement.value = prefillStr;
                    customInputElement.style.display = '';
                }
            }
        } else if (prefillStr && !hasMatch) {
            const customOpt = new Option(prefillStr, prefillStr, false, true);
            valSelect.appendChild(customOpt);
        }

        if (prefillUpper && hasMatch) {
            const matched = predefined.find(item => String(typeof item === 'object' ? item.value : item).toUpperCase() === prefillUpper);
            valSelect.value = typeof matched === 'object' ? matched.value : matched;
            if (customInputElement) customInputElement.style.display = 'none';
        }

        valSelect.addEventListener('change', () => {
            const cInp = customInputElement || (valSelect.parentElement ? valSelect.parentElement.querySelector('.condition-custom-input') : null);
            if (valSelect.value === '__CUSTOM__' && cInp) {
                cInp.style.display = '';
                cInp.placeholder = varDef && varDef.placeholder ? varDef.placeholder : 'e.g. 100 or SMA50 * 90%';
                cInp.focus();
            } else if (cInp) {
                cInp.style.display = 'none';
            }
            if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(valSelect);
        });
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(valSelect);
        return valSelect;
    }

    const input = document.createElement('input');
    input.type = 'text';
    input.className = 'form-input condition-val-input';
    input.placeholder = varDef && varDef.placeholder ? varDef.placeholder : 'e.g. 25';
    if (prefillVal !== undefined && prefillVal !== null) {
        input.value = prefillVal;
    }
    if (customInputElement) {
        customInputElement.style.display = 'none';
    }
    return input;
}

function addConditionRow(containerId, variables, prefill = null) {
    const container = typeof containerId === 'string'
        ? (typeof document !== 'undefined' ? document.getElementById(containerId) : null)
        : containerId;
    if (!container) return null;

    const row = document.createElement('div');
    row.className = 'condition-row';

    const defaultVar = (variables && variables.length > 0) ? variables[0].value : '';
    const parsed = typeof prefill === 'string' ? parseConditionString(prefill, defaultVar) : prefill;

    // Variable Select
    const varSelect = document.createElement('select');
    varSelect.className = 'form-select condition-var-select';

    const prefillVar = parsed ? parsed.variable.toUpperCase() : '';
    const hasVar = variables && variables.some(v => v.value.toUpperCase() === prefillVar);
    if (prefillVar && !hasVar) {
        const customOpt = document.createElement('option');
        customOpt.value = parsed.variable;
        customOpt.textContent = parsed.variable;
        varSelect.appendChild(customOpt);
    }

    if (variables) {
        variables.forEach(v => {
            const opt = document.createElement('option');
            opt.value = v.value;
            opt.textContent = v.label;
            if (typeof FILTER_DESCRIPTIONS !== 'undefined' && FILTER_DESCRIPTIONS[v.value]) {
                opt.title = FILTER_DESCRIPTIONS[v.value];
            }
            if (prefillVar === v.value.toUpperCase()) {
                opt.selected = true;
            }
            varSelect.appendChild(opt);
        });
    }
    if (parsed && hasVar) {
        varSelect.value = variables.find(v => v.value.toUpperCase() === prefillVar).value;
    }

    // Info Button for Selected Variable
    const infoBtn = document.createElement('button');
    infoBtn.type = 'button';
    infoBtn.className = 'info-btn condition-info-btn';
    infoBtn.innerHTML = INFO_ICON_SVG;

    const updateInfoBtn = () => {
        const selectedVal = varSelect.value;
        const vObj = variables && variables.find(v => v.value.toUpperCase() === selectedVal.toUpperCase());
        const label = vObj ? vObj.label : selectedVal;
        infoBtn.dataset.key = selectedVal;
        infoBtn.dataset.label = label;
        if (typeof FILTER_DESCRIPTIONS !== 'undefined' && FILTER_DESCRIPTIONS[selectedVal]) {
            infoBtn.title = FILTER_DESCRIPTIONS[selectedVal];
        } else {
            infoBtn.title = `${label} details`;
        }
    };

    infoBtn.onclick = (e) => {
        const key = infoBtn.dataset.key || varSelect.value;
        const label = infoBtn.dataset.label || key;
        const helpFn = (typeof window !== 'undefined' && 'showFilterHelp' in window) ? window.showFilterHelp : showFilterHelp;
        helpFn(e, key, label);
    };

    // Operator Select
    const opSelect = document.createElement('select');
    opSelect.className = 'form-select condition-op-select';

    const getOperatorsForVar = (varName) => {
        const vObj = variables && variables.find(v => v.value.toUpperCase() === (varName || '').toUpperCase());
        return (vObj && vObj.operators && vObj.operators.length > 0) ? vObj.operators : CONDITION_OPERATORS;
    };

    const populateOperators = (selectedOp = null) => {
        const ops = getOperatorsForVar(varSelect.value);
        opSelect.replaceChildren();
        ops.forEach(op => {
            const opt = document.createElement('option');
            opt.value = op;
            opt.textContent = op;
            if (selectedOp && selectedOp === op) {
                opt.selected = true;
            }
            opSelect.appendChild(opt);
        });
        if (selectedOp && ops.includes(selectedOp)) {
            opSelect.value = selectedOp;
        } else if (ops.length > 0) {
            opSelect.value = ops[0];
        }
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(opSelect);
    };

    populateOperators(parsed ? parsed.operator : null);
    opSelect.addEventListener('change', () => {
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(opSelect);
    });

    const initialVarDef = variables && variables.find(v => v.value.toUpperCase() === varSelect.value.toUpperCase());
    const customInp = document.createElement('input');
    customInp.type = 'text';
    customInp.className = 'form-input condition-custom-input';
    customInp.placeholder = initialVarDef && initialVarDef.placeholder ? initialVarDef.placeholder : 'e.g. 100 or SMA50 * 90%';
    customInp.style.display = 'none';

    let currentValElement = createConditionValElement(initialVarDef, parsed ? parsed.value : '', customInp);

    const onVarChange = () => {
        updateInfoBtn();
        if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(varSelect);
        populateOperators();

        const selectedVal = varSelect.value;
        const newVarDef = variables && variables.find(v => v.value.toUpperCase() === selectedVal.toUpperCase());
        const existingValElem = row.querySelector('.condition-val-input');
        const prevVal = existingValElem ? (existingValElem.value === '__CUSTOM__' && customInp.value ? customInp.value : existingValElem.value) : '';

        const wasSelect = existingValElem && existingValElem.tagName === 'SELECT';
        const isSelect = !!(newVarDef && (newVarDef.predefinedValues || newVarDef.options));

        if (wasSelect !== isSelect || (isSelect && existingValElem)) {
            const newElem = createConditionValElement(newVarDef, prevVal, customInp);
            if (existingValElem && existingValElem !== newElem) {
                row.replaceChild(newElem, existingValElem);
                currentValElement = newElem;
            }
        } else if (existingValElem && !isSelect) {
            existingValElem.placeholder = newVarDef && newVarDef.placeholder ? newVarDef.placeholder : 'e.g. 25';
        }

        if (currentValElement && currentValElement.tagName === 'SELECT' && currentValElement.value === '__CUSTOM__') {
            customInp.style.display = '';
            customInp.placeholder = newVarDef && newVarDef.placeholder ? newVarDef.placeholder : 'e.g. 100 or SMA50 * 90%';
        } else {
            customInp.style.display = 'none';
        }
    };
    varSelect.addEventListener('change', onVarChange);
    updateInfoBtn();
    if (typeof autoAdjustSelectWidth === 'function') autoAdjustSelectWidth(varSelect);

    // Remove Button
    const removeBtn = document.createElement('button');
    removeBtn.type = 'button';
    removeBtn.className = 'btn btn-ghost condition-remove-btn';
    removeBtn.innerHTML = '&times;';
    removeBtn.title = 'Remove condition';
    removeBtn.onclick = () => row.remove();

    row.appendChild(varSelect);
    row.appendChild(infoBtn);
    row.appendChild(opSelect);
    row.appendChild(currentValElement);
    row.appendChild(customInp);
    row.appendChild(removeBtn);

    container.appendChild(row);
    return row;
}

function getConditionsFromContainer(containerOrId) {
    const container = typeof containerOrId === 'string'
        ? (typeof document !== 'undefined' ? document.getElementById(containerOrId) : null)
        : containerOrId;
    if (!container) return [];
    const rows = container.querySelectorAll('.condition-row');
    const conditions = [];
    rows.forEach(row => {
        const varSel = row.querySelector('.condition-var-select');
        const opSel = row.querySelector('.condition-op-select');
        const valInp = row.querySelector('.condition-val-input');
        const customInp = row.querySelector('.condition-custom-input');
        if (varSel && opSel && valInp) {
            const v = varSel.value.trim();
            const op = opSel.value.trim();
            let val = valInp.value.trim();
            if (val === '__CUSTOM__' && customInp) {
                val = customInp.value.trim();
            }
            if (v && op && val) {
                conditions.push(`${v} ${op} ${val}`);
            }
        }
    });
    return conditions;
}

function populateTechConditionSection({ val, containerId, variables }) {
    const conds = (val && typeof val === 'object' && val.conditions)
        ? val.conditions
        : (Array.isArray(val) ? val : null);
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
    VOLUME: ['volume-conditions', VOLUME_VARIABLES],
    DOLLAR_VOLUME: ['volume-conditions', VOLUME_VARIABLES],
    HISTORICAL_VOLATILITY: ['hv-conditions', HV_VARIABLES],
    PRICE_DROP: ['priceDrop-conditions', PRICE_DROP_VARIABLES]
};

function fillTechFiltersForm(techFilters) {
    document.querySelectorAll('[data-tech-filter]').forEach(inp => {
        inp.value = '';
    });

    ['ma-conditions', 'volume-conditions', 'hv-conditions', 'priceDrop-conditions'].forEach(id => {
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
                } else if (fieldKey === 'config') {
                    if (typeof fieldVal === 'object') {
                        for (const [cfgKey, cfgVal] of Object.entries(fieldVal)) {
                            const el = document.querySelector(`[data-tech-filter="${filterKey}"][data-tech-field="${cfgKey}"]`);
                            if (el) el.value = cfgVal;
                        }
                    }
                }
            }
        }
    }
}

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

    const extractConditionsFromEl = (el) => {
        return getConditionsFromContainer(el);
    };

    const checkContainerConditions = (containerId, filterKey) => {
        const el = (container && container.querySelector) ? container.querySelector('#' + containerId) : (typeof document !== 'undefined' ? document.getElementById(containerId) : null);
        if (el) {
            const conditions = extractConditionsFromEl(el);
            if (conditions.length > 0) {
                if (!technicalFilters[filterKey]) technicalFilters[filterKey] = {};
                technicalFilters[filterKey].conditions = conditions;
            }
        }
    };

    checkContainerConditions('ma-conditions', 'SIMPLE_MOVING_AVERAGE');
    checkContainerConditions('volume-conditions', 'VOLUME');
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
    { key: 'hvRules', title: 'Historical Volatility Conditions', containerId: 'hv-conditions', varsExpr: 'HV_VARIABLES', compactLabel: 'Period (Days):', compactFilter: 'HISTORICAL_VOLATILITY', compactField: 'period', compactPlaceholder: '20', compactStep: '1' },
    { key: 'priceDropRules', title: 'Price Drop Conditions', containerId: 'priceDrop-conditions', varsExpr: 'PRICE_DROP_VARIABLES', id: 'sc-priceDropRules-group', controlsId: 'sc-lookbackDays-group', compactLabel: 'Lookback Days:', compactFilter: 'PRICE_DROP', compactField: 'lookbackDays', compactId: 'sc-lookbackDays', compactPlaceholder: '0', compactMin: '0' }
];

const CONDITION_VARS_MAP = { MA_VARIABLES, VOLUME_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES };

/**
 * Populates declarative `[data-tech-filters]` cards with the shared Technical Filters UI.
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
        if (typeof hydrateFilterHelpButtons === 'function') hydrateFilterHelpButtons(card);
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

const CONDITION_BUILDER_EXPORTS = {
    CONDITION_OPERATORS, MA_VARIABLES, VOLUME_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES,
    parseConditionString, createConditionValElement, addConditionRow, getConditionsFromContainer,
    populateTechConditionSection, fillTechFiltersForm, getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel
};

registerModuleExports(CONDITION_BUILDER_EXPORTS);

export {
    CONDITION_OPERATORS, MA_VARIABLES, VOLUME_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES,
    parseConditionString, createConditionValElement, addConditionRow, getConditionsFromContainer,
    populateTechConditionSection, fillTechFiltersForm, getTechnicalFiltersFromDOM, renderTechnicalFiltersPanel
};
