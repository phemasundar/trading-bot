/**
 * @fileoverview Execution Filter Log Hierarchy Renderer (`logs.html`).
 * Renders strategy/symbol/expiry collapsible groups and coordinates with the stock screening funnel module.
 */

import { escapeAttr } from '../core/formatters.js';
import {
    isStockLevelEntry,
    aggregateStockScreening,
    renderStockScreeningSection,
    sortLogEntries,
    buildLogFilterTable,
    renderLogFilterRow
} from './log-screening-funnel.js';

/** Renders stock screening summary and qualified options symbol logs inside a strategy log accordion. */
function renderStrategyGroupContent(stratEntries, strategyName, openSymbols, openExpiries, openScreening) {
    const stratSlug = (strategyName || 'unknown').replace(/\W+/g, '-');
    const stockEntries = stratEntries.filter(isStockLevelEntry);
    const optionEntries = stratEntries.filter(e => !isStockLevelEntry(e));

    let html = '';

    if (stockEntries.length > 0) {
        const screeningData = aggregateStockScreening(stockEntries);
        html += renderStockScreeningSection(screeningData, stratSlug, openScreening);

        const qualifiedSet = new Set(screeningData.qualifiedSymbols);
        const allScreenedSet = screeningData.allSymbols;

        const qualifiedOptionEntries = optionEntries.filter(e => !e.symbol || qualifiedSet.has(e.symbol) || !allScreenedSet.has(e.symbol));
        const qualSymbolsWithOptionLogs = Array.from(new Set(qualifiedOptionEntries.map(e => e.symbol).filter(Boolean)));

        if (qualSymbolsWithOptionLogs.length > 0) {
            html += '<div class="log-section-divider">' +
                '<span class="log-section-divider-title">⚡ Options Analysis (' + qualSymbolsWithOptionLogs.length + ' Qualified Symbol' + (qualSymbolsWithOptionLogs.length !== 1 ? 's' : '') + ')</span>' +
            '</div>';
            html += renderLogSymbolGroups(qualifiedOptionEntries, strategyName, openSymbols, openExpiries);
        } else if (screeningData.qualifiedSymbols.length === 0) {
            html += '<div class="log-empty-qual-msg">' +
                '<span>ℹ No stocks qualified for options analysis.</span>' +
            '</div>';
        } else {
            html += '<div class="log-empty-qual-msg">' +
                '<span>ℹ No option trades were generated for qualified stocks.</span>' +
            '</div>';
        }
    } else {
        html += renderLogSymbolGroups(stratEntries, strategyName, openSymbols, openExpiries);
    }

    return html;
}

/** Groups log entries by strategy and renders expandable strategy log groups preserving open state. */
function renderLogGroups(entries, container) {
    const groups = {};
    for (const e of entries) {
        const key = e.strategyName || 'Unknown Strategy';
        if (!groups[key]) groups[key] = [];
        groups[key].push(e);
    }
    const openGroups = new Set();
    container.querySelectorAll('.log-group-body.open').forEach(el => openGroups.add(el.id));
    const openSymbols = new Set();
    container.querySelectorAll('.log-symbol-body.open').forEach(el => openSymbols.add(el.id));
    const openExpiries = new Set();
    container.querySelectorAll('.log-expiry-body.open').forEach(el => openExpiries.add(el.id));
    const openScreening = new Set();
    container.querySelectorAll('.log-eliminated-body.open').forEach(el => openScreening.add(el.id));

    container.replaceChildren();
    for (const [strategyName, stratEntries] of Object.entries(groups)) {
        const groupId = 'log-group-' + strategyName.replace(/\W+/g, '-');
        const isOpen = openGroups.has(groupId);
        const block = document.createElement('div');
        block.className = 'log-group';

        const stockEntries = stratEntries.filter(isStockLevelEntry);
        const symbols = Array.from(new Set(stratEntries.map(e => e.symbol))).filter(Boolean);
        const symbolCount = symbols.length;
        const stepCount = stratEntries.length;

        let badgesHtml = '<span class="card-badge">' + symbolCount + ' symbol' + (symbolCount !== 1 ? 's' : '') + '</span>';
        if (stockEntries.length > 0) {
            const screeningData = aggregateStockScreening(stockEntries);
            const qualCount = screeningData.qualifiedSymbols.length;
            badgesHtml += '<span class="card-badge" style="' +
                (qualCount > 0 ? 'background:rgba(16,185,129,0.15);color:var(--success)' : 'background:rgba(239,68,68,0.15);color:#ef4444') + '">' +
                qualCount + ' qualified</span>';
        }
        badgesHtml += '<span class="card-badge" style="background:rgba(99,102,241,0.15);color:var(--primary)">' + stepCount + ' filter steps</span>';

        block.innerHTML =
            `<div class="log-group-header" data-action="toggle-log-group" data-group-id="${escapeAttr(groupId)}">` +
                '<div class="flex items-center gap-sm">' +
                    '<span class="card-arrow' + (isOpen ? ' open' : '') + '" id="arrow-' + groupId + '">&#9658;</span>' +
                    '<span class="log-group-name">' + strategyName + '</span>' +
                    badgesHtml +
                '</div>' +
            '</div>' +
            '<div class="log-group-body' + (isOpen ? ' open' : '') + '" id="' + groupId + '">' +
                renderStrategyGroupContent(stratEntries, strategyName, openSymbols, openExpiries, openScreening) +
            '</div>';
        container.appendChild(block);
    }
}

/** Renders symbol-level expandable log blocks under a strategy group. */
function renderLogSymbolGroups(entries, strategyName, openSymbols, openExpiries) {
    const bySymbol = typeof Object.groupBy === 'function'
        ? Object.groupBy(entries, e => e.symbol || '(global)')
        : entries.reduce((acc, item) => {
            const key = item.symbol || '(global)';
            (acc[key] ??= []).push(item);
            return acc;
        }, Object.create(null));
    let html = '<div class="log-symbol-list">';
    for (const [symbol, symEntries] of Object.entries(bySymbol)) {
        const stratSlug = (strategyName || 'unknown').replace(/\W+/g, '-');
        const symSlug = symbol.replace(/\W+/g, '-');
        const symId = 'sym-' + stratSlug + '-' + symSlug;
        const isSymOpen = openSymbols ? openSymbols.has(symId) : false;

        const otherEntries = [];
        const byExpiry = {};
        for (const e of symEntries) {
            if (e.expiry) {
                if (!byExpiry[e.expiry]) byExpiry[e.expiry] = [];
                byExpiry[e.expiry].push(e);
            } else {
                otherEntries.push(e);
            }
        }

        const filterableEntries = symEntries.filter(e => e.filterStage !== 'Generated Candidates');
        const expiryCount = Object.keys(byExpiry).length;
        let finalCount = 0;
        if (expiryCount > 0) {
            for (const expDate of Object.keys(byExpiry)) {
                const expEntries = byExpiry[expDate].filter(e => e.filterStage !== 'Generated Candidates');
                const expFinal = expEntries.length > 0
                    ? (expEntries[expEntries.length - 1].tradesOut || 0)
                    : (byExpiry[expDate].find(e => e.filterStage === 'Generated Candidates')?.tradesOut || 0);
                finalCount += expFinal;
            }
        } else if (filterableEntries.length > 0) {
            finalCount = filterableEntries[filterableEntries.length - 1].tradesOut || 0;
        } else if (symEntries.length > 0) {
            finalCount = symEntries[symEntries.length - 1].tradesOut || 0;
        }

        html +=
            '<div class="log-symbol-block">' +
                `<div class="log-symbol-header" data-action="toggle-log-group" data-group-id="${escapeAttr(symId)}">` +
                    '<div class="flex items-center gap-sm">' +
                        '<span class="card-arrow' + (isSymOpen ? ' open' : '') + '" id="arrow-' + symId + '">&#9658;</span>' +
                        '<span class="log-symbol-name">' + symbol + '</span>' +
                        (expiryCount > 0
                            ? '<span class="card-badge" style="font-size:0.7rem">' + expiryCount + ' expir' + (expiryCount !== 1 ? 'ies' : 'y') + '</span>'
                            : '<span class="card-badge" style="font-size:0.7rem">' + filterableEntries.length + ' filters</span>') +
                        '<span class="log-final-count">' + finalCount + ' trade' + (finalCount !== 1 ? 's' : '') + ' remaining</span>' +
                    '</div>' +
                '</div>' +
                '<div class="log-symbol-body' + (isSymOpen ? ' open' : '') + '" id="' + symId + '">' +
                    renderLogSymbolContent(otherEntries, byExpiry, stratSlug, symSlug, openExpiries) +
                '</div>' +
            '</div>';
    }
    html += '</div>';
    return html;
}

/** Renders per-expiry sub-blocks and symbol-level entries for a symbol block. */
function renderLogSymbolContent(otherEntries, byExpiry, stratSlug, symSlug, openExpiries) {
    let html = '<div class="log-symbol-content">';

    const expiryDates = Object.keys(byExpiry).toSorted();
    if (expiryDates.length > 0) {
        html += '<div class="log-expiry-list">';
        for (const expDate of expiryDates) {
            const expEntries = byExpiry[expDate].filter(e => e.filterStage !== 'Generated Candidates');
            const rawEntries = byExpiry[expDate];
            const expId = 'exp-' + stratSlug + '-' + symSlug + '-' + expDate.replace(/-/g, '');
            const isExpOpen = openExpiries ? openExpiries.has(expId) : false;
            const expCandidates = rawEntries.find(e => e.filterStage === 'Generated Candidates');
            const expFirst = expCandidates ? expCandidates.tradesIn : (expEntries.length > 0 ? expEntries[0].tradesIn : 0);
            const expFinal = expEntries.length > 0 ? expEntries[expEntries.length - 1].tradesOut : 0;

            html +=
                '<div class="log-expiry-block">' +
                    `<div class="log-expiry-header" data-action="toggle-log-group" data-group-id="${escapeAttr(expId)}">` +
                        '<div class="flex items-center gap-sm">' +
                            '<span class="card-arrow' + (isExpOpen ? ' open' : '') + '" id="arrow-' + expId + '">&#9658;</span>' +
                            '<span class="log-expiry-date">Expiry: ' + expDate + '</span>' +
                            '<span class="card-badge" style="font-size:0.68rem;background:rgba(99,102,241,0.12);color:var(--primary)">' + expFirst + ' candidates &rarr; ' + expFinal + ' trades</span>' +
                            '<span class="card-badge" style="font-size:0.68rem">' + expEntries.length + ' filter' + (expEntries.length !== 1 ? 's' : '') + '</span>' +
                        '</div>' +
                    '</div>' +
                    '<div class="log-expiry-body' + (isExpOpen ? ' open' : '') + '" id="' + expId + '">' +
                        (expEntries.length > 0 ? buildLogFilterTable(expEntries) : '<p class="text-muted" style="padding:0.5rem 1rem;">No filter stages recorded.</p>') +
                    '</div>' +
                '</div>';
        }
        html += '</div>';
    }

    if (otherEntries.length > 0) {
        const otherId = 'other-' + stratSlug + '-' + symSlug;
        const isOtherOpen = openExpiries ? (openExpiries.has(otherId) || expiryDates.length === 0) : true;
        html +=
            '<div class="log-expiry-block log-expiry-other">' +
                `<div class="log-expiry-header" data-action="toggle-log-group" data-group-id="${escapeAttr(otherId)}">` +
                    '<div class="flex items-center gap-sm">' +
                        '<span class="card-arrow' + (isOtherOpen ? ' open' : '') + '" id="arrow-' + otherId + '">&#9658;</span>' +
                        '<span class="log-expiry-date" style="color:var(--text-muted)">Other (symbol-level)</span>' +
                        '<span class="card-badge" style="font-size:0.68rem">' + otherEntries.length + ' filter' + (otherEntries.length !== 1 ? 's' : '') + '</span>' +
                    '</div>' +
                '</div>' +
                '<div class="log-expiry-body' + (isOtherOpen ? ' open' : '') + '" id="' + otherId + '">' +
                    buildLogFilterTable(otherEntries) +
                '</div>' +
            '</div>';
    }

    html += '</div>';
    return html;
}

/** Toggles open/closed state of a strategy/symbol/expiry log accordion group. */
function toggleLogGroup(id) {
    const body = document.getElementById(id);
    const arrow = document.getElementById('arrow-' + id);
    if (body) body.classList.toggle('open');
    if (arrow) arrow.classList.toggle('open');
}

/** Expands and smoothly scrolls to a qualified symbol's options analysis block. */
function focusSymbol(stratSlug, symSlug) {
    const symId = 'sym-' + stratSlug + '-' + symSlug;
    const body = document.getElementById(symId);
    const arrow = document.getElementById('arrow-' + symId);
    if (body && !body.classList.contains('open')) {
        body.classList.add('open');
        if (arrow) arrow.classList.add('open');
    }
    const block = body ? body.closest('.log-symbol-block') : null;
    if (block) {
        block.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
}

export {
    isStockLevelEntry,
    aggregateStockScreening,
    renderStockScreeningSection,
    renderStrategyGroupContent,
    renderLogGroups,
    renderLogSymbolGroups,
    sortLogEntries,
    buildLogFilterTable,
    renderLogSymbolContent,
    renderLogFilterRow,
    toggleLogGroup,
    focusSymbol
};
