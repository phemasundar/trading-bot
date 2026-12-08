/**
 * @fileoverview Dynamic Mathematical Condition & Technical Filter Builder.
 * Manages condition rows (`Variable OP Value`), dynamic value pickers, and `[data-tech-filters]` form serialization.
 */

import { autoAdjustSelectWidth } from '../core/dom-actions.js';
import { appState } from '../core/state.js';
import * as modalsHelp from './modals-help.js';
import { CONDITION_OPERATORS } from './filter-schemas.js';

/**
 * Parses a mathematical condition string (`VARIABLE OP VALUE`) into structured components.
 *
 * @param {string} str - Mathematical rule string (e.g. `"DTE >= 25"`)
 * @returns {{ variable: string, operator: string, value: string }|null} parsed condition or null
 */
function parseConditionString(str) {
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
    return null;
}

/**
 * Creates either a predefined dropdown `<select>` or text `<input>` for a condition row value.
 *
 * @param {Object} varDef - Variable schema descriptor
 * @param {string} [prefillVal=''] - Initial prefilled value
 * @param {HTMLInputElement|null} [customInputElement=null] - Companion custom value input
 * @returns {HTMLSelectElement|HTMLInputElement} constructed form control
 */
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

/**
 * Appends an interactive condition row (`variable | info | operator | value | remove`) to a container.
 *
 * @param {string|HTMLElement} containerId - Target container ID or element
 * @param {Array<Object>} variables - Allowed variable schema definitions
 * @param {string|Object|null} [prefill=null] - Optional prefilled condition string or parsed object
 * @returns {HTMLDivElement|null} appended condition row element
 */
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
            if (appState.filterDescriptions && appState.filterDescriptions[v.value]) {
                opt.title = appState.filterDescriptions[v.value];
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
    infoBtn.innerHTML = modalsHelp.INFO_ICON_SVG;

    const updateInfoBtn = () => {
        const selectedVal = varSelect.value;
        const vObj = variables && variables.find(v => v.value.toUpperCase() === selectedVal.toUpperCase());
        const label = vObj ? vObj.label : selectedVal;
        infoBtn.dataset.key = selectedVal;
        infoBtn.dataset.label = label;
        if (appState.filterDescriptions && appState.filterDescriptions[selectedVal]) {
            infoBtn.title = appState.filterDescriptions[selectedVal];
        } else {
            infoBtn.title = `${label} details`;
        }
    };

    infoBtn.onclick = (e) => {
        const key = infoBtn.dataset.key || varSelect.value;
        const label = infoBtn.dataset.label || key;
        modalsHelp.showFilterHelp(e, key, label);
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

/**
 * Serializes all complete condition rows inside `containerOrId` into `VARIABLE OP VALUE` strings.
 *
 * @param {string|HTMLElement} containerOrId - Condition list container element or DOM ID
 * @returns {string[]} array of formatted condition strings
 */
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

export {
    parseConditionString, createConditionValElement, addConditionRow, getConditionsFromContainer
};
