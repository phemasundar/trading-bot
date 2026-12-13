/**
 * @fileoverview Pre-Calculated Expected Move Modal Component (`securities.html`).
 * Displays DB-persisted 1-sigma / 2-sigma Expected Move term structure from
 * `GET /api/securities/{symbol}/expected-moves` with zero on-demand Schwab API calls.
 */

import { escapeHtml, escapeAttr } from '../core/formatters.js';
import { registerActions } from '../core/dom-actions.js';
import { API } from '../core/auth-api.js';
import { createModalOverlay } from './modals-help.js';

const STALE_THRESHOLD_MS = 24 * 60 * 60 * 1000;
const TARGET_DEFAULT_DTE = 30;
const APP_TIMEZONE = 'America/Chicago';
const MARKET_TIMEZONE = 'America/New_York';

const snapshotCache = new Map();
let activeModalState = null;

/** Clears the session-scoped Expected Move snapshot cache (used in tests). */
function clearExpectedMoveCache() {
    snapshotCache.clear();
    activeModalState = null;
}

/** Returns today's calendar date (`YYYY-MM-DD`) in NYSE market timezone (`America/New_York`). */
function getTodayMarketDate(now = new Date()) {
    try {
        return new Intl.DateTimeFormat('en-CA', {
            timeZone: MARKET_TIMEZONE,
            year: 'numeric',
            month: '2-digit',
            day: '2-digit'
        }).format(now);
    } catch (e) {
        return now.toISOString().slice(0, 10);
    }
}

/** Computes whole calendar days between two `YYYY-MM-DD` date strings. */
function computeCalendarDte(fromYmd, toYmd) {
    if (!fromYmd || !toYmd) return 0;
    const [fy, fm, fd] = fromYmd.split('-').map(Number);
    const [ty, tm, td] = toYmd.split('-').map(Number);
    const fromUtc = Date.UTC(fy, fm - 1, fd);
    const toUtc = Date.UTC(ty, tm - 1, td);
    return Math.round((toUtc - fromUtc) / 86400000);
}

/** Returns true when a snapshot ISO timestamp is older than 24 hours. */
function isSnapshotStale(updatedAt, nowMs = Date.now()) {
    if (!updatedAt) return false;
    const parsed = Date.parse(updatedAt);
    if (Number.isNaN(parsed)) return false;
    return (nowMs - parsed) > STALE_THRESHOLD_MS;
}

/** Formats an ISO snapshot timestamp in `America/Chicago` (CDT/CST). */
function formatCalculatedTimestamp(updatedAt, now = new Date()) {
    if (!updatedAt) return 'Unknown';
    const date = new Date(updatedAt);
    if (Number.isNaN(date.getTime())) return String(updatedAt);
    try {
        const ymdFmt = new Intl.DateTimeFormat('en-CA', {
            timeZone: APP_TIMEZONE,
            year: 'numeric',
            month: '2-digit',
            day: '2-digit'
        });
        const isToday = ymdFmt.format(date) === ymdFmt.format(now);
        const timePart = new Intl.DateTimeFormat('en-US', {
            timeZone: APP_TIMEZONE,
            hour: 'numeric',
            minute: '2-digit',
            timeZoneName: 'short'
        }).format(date);
        if (isToday) {
            return `Today, ${timePart}`;
        }
        const datePart = new Intl.DateTimeFormat('en-US', {
            timeZone: APP_TIMEZONE,
            month: 'short',
            day: 'numeric'
        }).format(date);
        return `${datePart}, ${timePart}`;
    } catch (e) {
        return date.toISOString();
    }
}

/** Formats `YYYY-MM-DD` earnings date with live relative DTE suffix. */
function formatNextEarnings(nextEarningsDate, todayMarket) {
    if (!nextEarningsDate) return 'None scheduled';
    const dte = computeCalendarDte(todayMarket, nextEarningsDate);
    if (dte < 0) return 'None scheduled';
    const [y, m, d] = nextEarningsDate.split('-').map(Number);
    const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    const label = (m >= 1 && m <= 12) ? `${months[m - 1]} ${d}, ${y}` : nextEarningsDate;
    return `${label} (${dte}d)`;
}

/** Formats symmetric or asymmetric 1-sigma move string. */
function formatMoveDisplay(exp) {
    if (!exp || !exp.valid) return 'Unavailable';
    const up = Number(exp.upsideMove || 0);
    const down = Number(exp.downsideMove || 0);
    const upPct = Number(exp.upsideMovePct || 0);
    const downPct = Number(exp.downsideMovePct || 0);
    if (exp.lognormal || Math.abs(up - down) > 0.01) {
        return `-$${down.toFixed(2)} / +$${up.toFixed(2)} (-${downPct.toFixed(1)}% / +${upPct.toFixed(1)}%)`;
    }
    return `±$${up.toFixed(2)} (±${upPct.toFixed(2)}%)`;
}

/** Formats full descriptive tier pill label for Spotlight header. */
function formatTierFullLabel(exp) {
    if (!exp) return 'Unavailable';
    switch (exp.tierUsed) {
        case 'TIER_1_FIVE_STRIKE_BLEND': return 'Tier 1 · 5-Strike Blend';
        case 'TIER_2_ATM_STRADDLE': return 'Tier 2 · 0.85x Straddle';
        case 'TIER_3_IV_LINEAR': return 'Tier 3 · IV Linear';
        case 'LEAPS_LOGNORMAL': return 'LEAPS · Lognormal';
        default: return exp.tierLabel || 'Unavailable';
    }
}

/** Formats cycle label (`Weekly`, `Monthly`, `LEAPS`). */
function formatCycleLabel(type) {
    if (type === 'LEAPS') return 'LEAPS';
    if (type === 'MONTHLY') return 'Monthly';
    return 'Weekly';
}

/** Computes horizontal CSS percentages for the 1σ band and Spot pin along [-2σ, +2σ]. */
function computeSpectrumLayout(exp) {
    if (!exp || !exp.valid) {
        return { s1LeftPct: 25, s1WidthPct: 50, spotPct: 50 };
    }
    const minVal = Number(exp.lowerBound2Sigma ?? 0);
    const maxVal = Number(exp.upperBound2Sigma ?? 0);
    const span = maxVal - minVal;
    if (span <= 0) {
        return { s1LeftPct: 25, s1WidthPct: 50, spotPct: 50 };
    }
    const clamp = (v) => Math.max(2, Math.min(98, v));
    const s1LeftPct = clamp(((Number(exp.lowerBound) - minVal) / span) * 100);
    const s1RightPct = clamp(((Number(exp.upperBound) - minVal) / span) * 100);
    const spotPct = clamp(((Number(exp.spotPrice) - minVal) / span) * 100);
    return {
        s1LeftPct: Number(s1LeftPct.toFixed(2)),
        s1WidthPct: Number(Math.max(4, s1RightPct - s1LeftPct).toFixed(2)),
        spotPct: Number(spotPct.toFixed(2))
    };
}

/**
 * Filters out past expirations relative to `todayMarket`, recomputes live DTE,
 * and returns `{ activeExpirations, hiddenExpiredCount }`.
 */
function prepareActiveExpirations(rawExpirations, todayMarket) {
    const list = Array.isArray(rawExpirations) ? rawExpirations : [];
    const active = [];
    let hiddenExpiredCount = 0;

    for (const item of list) {
        if (!item || !item.expiryDate) continue;
        const liveDte = computeCalendarDte(todayMarket, item.expiryDate);
        if (liveDte < 0) {
            hiddenExpiredCount++;
            continue;
        }
        active.push({ ...item, liveDte });
    }
    return { activeExpirations: active, hiddenExpiredCount };
}

/** Picks the default expiry closest to ~30 DTE (preferring valid rows). */
function selectDefaultExpiry(activeExpirations) {
    if (!activeExpirations || activeExpirations.length === 0) return null;
    const validRows = activeExpirations.filter(e => e.valid);
    const pool = validRows.length > 0 ? validRows : activeExpirations;
    let best = pool[0];
    let bestDist = Math.abs(best.liveDte - TARGET_DEFAULT_DTE);
    for (const row of pool) {
        const dist = Math.abs(row.liveDte - TARGET_DEFAULT_DTE);
        if (dist < bestDist) {
            best = row;
            bestDist = dist;
        }
    }
    return best.expiryDate;
}

function renderSpotlightHtml(exp, snapshot) {
    if (!exp) {
        return `<div class="em-empty-state"><p>Select an expiration below to view details.</p></div>`;
    }
    const cycleType = exp.expirationType || 'WEEKLY';
    const cycleCls = cycleType === 'MONTHLY'
        ? 'em-chip-cycle-monthly'
        : (cycleType === 'LEAPS' ? 'em-chip-cycle-leaps' : '');
    const layout = computeSpectrumLayout(exp);
    const range1Sigma = exp.valid
        ? `$${Number(exp.lowerBound).toFixed(2)} – $${Number(exp.upperBound).toFixed(2)}`
        : 'Unavailable';
    const strikeStraddle = exp.atmStrike != null
        ? `$${Number(exp.atmStrike).toFixed(2)} / ${exp.atmStraddleMid != null ? '$' + Number(exp.atmStraddleMid).toFixed(2) : '—'}`
        : '—';
    const expiryIvText = exp.atmIvPct != null
        ? `${Number(exp.atmIvPct).toFixed(1)}%`
        : (exp.lognormal && snapshot?.currentIv != null ? `${Number(snapshot.currentIv).toFixed(1)}% (1Y)` : '—');
    const notesText = exp.reason || 'Standard Expected Move waterfall calculation.';

    return `
        <section class="em-spotlight" aria-label="Selected expiration expected move details">
            <div class="em-spotlight-top">
                <div class="em-spotlight-title-group">
                    <span class="em-spotlight-date">${escapeHtml(exp.expiryDate)}</span>
                    <span class="em-chip">${exp.liveDte} DTE</span>
                    <span class="em-chip ${cycleCls}">${formatCycleLabel(cycleType)}</span>
                    ${exp.crossesEarnings ? `<span class="em-chip em-chip-earnings">⚠ Crosses Earnings</span>` : ''}
                </div>
                <span class="em-chip em-chip-tier">${escapeHtml(formatTierFullLabel(exp))}</span>
            </div>

            ${exp.valid ? `
            <div class="em-spectrum">
                <div class="em-spectrum-labels">
                    <span>-2σ $${Number(exp.lowerBound2Sigma).toFixed(2)}</span>
                    <span>-1σ $${Number(exp.lowerBound).toFixed(2)}</span>
                    <span>Spot $${Number(exp.spotPrice).toFixed(2)}</span>
                    <span>+1σ $${Number(exp.upperBound).toFixed(2)}</span>
                    <span>+2σ $${Number(exp.upperBound2Sigma).toFixed(2)}</span>
                </div>
                <div class="em-spectrum-track" style="--em-s1-left:${layout.s1LeftPct}%; --em-s1-width:${layout.s1WidthPct}%; --em-spot-pct:${layout.spotPct}%;">
                    <div class="em-spectrum-band">
                        <span class="em-spectrum-band-label">~68.2% (1σ)</span>
                    </div>
                    <div class="em-spectrum-spot-pin" title="Spot $${Number(exp.spotPrice).toFixed(2)}"></div>
                </div>
                <div class="em-spectrum-tails">
                    <span>2σ Lower Tail (95.4%)</span>
                    <span>2σ Upper Tail (95.4%)</span>
                </div>
            </div>` : ''}

            <div class="em-kpi-grid">
                <div class="em-kpi-tile">
                    <span class="em-kpi-label">1σ Expected Move</span>
                    <span class="em-kpi-value accent-primary">${escapeHtml(formatMoveDisplay(exp))}</span>
                </div>
                <div class="em-kpi-tile">
                    <span class="em-kpi-label">1σ Range</span>
                    <span class="em-kpi-value">${escapeHtml(range1Sigma)}</span>
                </div>
                <div class="em-kpi-tile">
                    <span class="em-kpi-label">ATM Strike / Straddle</span>
                    <span class="em-kpi-value">${escapeHtml(strikeStraddle)}</span>
                </div>
                <div class="em-kpi-tile">
                    <span class="em-kpi-label">Expiry ATM IV</span>
                    <span class="em-kpi-value accent-iv">${escapeHtml(expiryIvText)}</span>
                </div>
            </div>

            <div class="em-model-notes">
                <strong>Model Notes:</strong> ${escapeHtml(notesText)}
            </div>
        </section>`;
}

function renderTermStructureTableHtml(state) {
    const { activeExpirations, hiddenExpiredCount, activeFilter, selectedExpiryDate, snapshot } = state;

    const counts = {
        ALL: activeExpirations.length,
        WEEKLY: activeExpirations.filter(e => e.expirationType === 'WEEKLY').length,
        MONTHLY: activeExpirations.filter(e => e.expirationType === 'MONTHLY').length,
        LEAPS: activeExpirations.filter(e => e.expirationType === 'LEAPS').length
    };

    const visibleRows = activeFilter === 'ALL'
        ? activeExpirations
        : activeExpirations.filter(e => e.expirationType === activeFilter);

    const pills = [
        { key: 'ALL', label: `All (${counts.ALL})` },
        { key: 'WEEKLY', label: `Weekly (${counts.WEEKLY})` },
        { key: 'MONTHLY', label: `Monthly (${counts.MONTHLY})` },
        { key: 'LEAPS', label: `LEAPS (${counts.LEAPS})` }
    ];

    const pillsHtml = pills.map(p => `
        <button type="button"
                class="em-filter-pill${activeFilter === p.key ? ' active' : ''}"
                aria-pressed="${activeFilter === p.key ? 'true' : 'false'}"
                data-action="em-filter-type"
                data-filter-type="${p.key}">
            ${p.label}
        </button>`).join('');

    const rowsHtml = visibleRows.length === 0
        ? `<tr><td colspan="9" style="text-align:center; padding: 20px; color: var(--text-muted);">No expirations in this category.</td></tr>`
        : visibleRows.map(exp => {
            const isSelected = exp.expiryDate === selectedExpiryDate;
            const range1 = exp.valid ? `$${Number(exp.lowerBound).toFixed(2)} – $${Number(exp.upperBound).toFixed(2)}` : '—';
            const range2 = exp.valid ? `$${Number(exp.lowerBound2Sigma).toFixed(2)} – $${Number(exp.upperBound2Sigma).toFixed(2)}` : '—';
            const ivVal = exp.atmIvPct != null
                ? `${Number(exp.atmIvPct).toFixed(1)}%`
                : (exp.lognormal && snapshot?.currentIv != null ? `${Number(snapshot.currentIv).toFixed(1)}% (1Y)` : '—');
            const isHotIv = exp.atmIvPct != null && snapshot?.currentIv != null && exp.atmIvPct > snapshot.currentIv * 1.1;
            const straddle = exp.atmStraddleMid != null ? `$${Number(exp.atmStraddleMid).toFixed(2)}` : '—';
            return `
                <tr class="${isSelected ? 'is-selected' : ''}"
                    data-action="em-select-expiry"
                    data-expiry-date="${escapeAttr(exp.expiryDate)}"
                    aria-selected="${isSelected ? 'true' : 'false'}">
                    <th scope="row" data-zone="identity" data-label="Expiry">
                        ${escapeHtml(exp.expiryDate)}${exp.crossesEarnings ? '<span class="em-earnings-mark" title="Crosses upcoming earnings">⚠</span>' : ''}
                    </th>
                    <td data-zone="identity" data-label="DTE">${exp.liveDte}d</td>
                    <td data-zone="identity" data-label="Type">${formatCycleLabel(exp.expirationType)}</td>
                    <td data-zone="metric" data-label="1σ Range">${escapeHtml(range1)}</td>
                    <td data-zone="metric" data-label="1σ Move" class="em-row-move">${escapeHtml(formatMoveDisplay(exp))}</td>
                    <td data-zone="metric" data-label="2σ Ref">${escapeHtml(range2)}</td>
                    <td data-zone="metric" data-label="ATM IV" class="${isHotIv ? 'em-row-iv-hot' : ''}">${escapeHtml(ivVal)}</td>
                    <td data-zone="metric" data-label="Straddle">${escapeHtml(straddle)}</td>
                    <td data-zone="metric" data-label="Tier">${escapeHtml(exp.tierLabel || '—')}</td>
                </tr>`;
        }).join('');

    return `
        <div class="em-table-toolbar">
            <div class="em-filter-pills" role="group" aria-label="Filter expirations by cycle">
                ${pillsHtml}
            </div>
            ${hiddenExpiredCount > 0
                ? `<span class="em-hidden-note">${hiddenExpiredCount} expired date${hiddenExpiredCount === 1 ? '' : 's'} hidden</span>`
                : ''}
        </div>
        <div tabindex="0" role="region" aria-label="Expected move term structure" class="em-table-wrapper">
            <table class="em-table">
                <thead>
                    <tr>
                        <th scope="col">EXPIRY DATE</th>
                        <th scope="col">DTE</th>
                        <th scope="col">TYPE</th>
                        <th scope="col">1σ RANGE</th>
                        <th scope="col">1σ MOVE</th>
                        <th scope="col">2σ REF</th>
                        <th scope="col">ATM IV</th>
                        <th scope="col">STRADDLE</th>
                        <th scope="col">TIER</th>
                    </tr>
                </thead>
                <tbody>${rowsHtml}</tbody>
            </table>
        </div>`;
}

function renderLoadedModalContent(state) {
    const { symbol, companyName, snapshot, activeExpirations, selectedExpiryDate, todayMarket } = state;
    const stale = isSnapshotStale(snapshot.updatedAt);
    const calcLabel = formatCalculatedTimestamp(snapshot.updatedAt);
    const pillText = stale ? `Stale (>24h) · ${calcLabel}` : `Calculated: ${calcLabel}`;

    const curIv = snapshot.currentIv != null ? `${Number(snapshot.currentIv).toFixed(1)}%` : 'N/A';
    const ivRank = snapshot.ivRank != null ? `${Number(snapshot.ivRank).toFixed(1)}%` : 'N/A';
    const ivPct = snapshot.ivPercentile != null ? `${Number(snapshot.ivPercentile).toFixed(1)}%` : 'N/A';
    const nextEarn = formatNextEarnings(snapshot.nextEarningsDate, todayMarket);

    const selectedExp = activeExpirations.find(e => e.expiryDate === selectedExpiryDate) || activeExpirations[0] || null;

    return `
        <header class="em-header">
            <div class="em-header-left">
                <span class="em-ticker-badge">${escapeHtml(symbol)}</span>
                <h2 class="em-company-title" id="em-modal-title">${escapeHtml(companyName || symbol)}</h2>
                <span class="em-spot-reading">Spot: <strong>$${Number(snapshot.spotPrice || 0).toFixed(2)}</strong></span>
            </div>
            <div class="em-header-right">
                <span class="em-calc-pill${stale ? ' is-stale' : ''}">
                    <span class="em-pill-dot"></span>
                    ${escapeHtml(pillText)}
                </span>
                <button type="button" class="em-close-btn" data-action="close-modal" aria-label="Close Expected Move modal">Close ✕</button>
            </div>
        </header>
        <div class="em-body">
            <div class="em-context-strip">
                <div class="em-context-cell">
                    <span class="em-context-label">Current IV (30d)</span>
                    <span class="em-context-value">${escapeHtml(curIv)}</span>
                </div>
                <div class="em-context-cell">
                    <span class="em-context-label">IV Rank</span>
                    <span class="em-context-value">${escapeHtml(ivRank)}</span>
                </div>
                <div class="em-context-cell">
                    <span class="em-context-label">IV Percentile</span>
                    <span class="em-context-value">${escapeHtml(ivPct)}</span>
                </div>
                <div class="em-context-cell">
                    <span class="em-context-label">Next Earnings</span>
                    <span class="em-context-value${snapshot.nextEarningsDate ? ' is-earnings' : ''}">${escapeHtml(nextEarn)}</span>
                </div>
            </div>
            ${activeExpirations.length === 0 ? `
                <div class="em-empty-state">
                    <div class="em-empty-icon">📅</div>
                    <p>All expirations in the saved snapshot for <strong>${escapeHtml(symbol)}</strong> have expired.</p>
                    <a href="/execute.html" class="btn btn-sm btn-primary">Run Options Strategy to Refresh →</a>
                </div>
            ` : `
                <div id="em-spotlight-container">${renderSpotlightHtml(selectedExp, snapshot)}</div>
                <div id="em-table-container">${renderTermStructureTableHtml(state)}</div>
            `}
        </div>`;
}

function rerenderActiveModalBody() {
    if (!activeModalState) return;
    const spotlightEl = document.getElementById('em-spotlight-container');
    const tableEl = document.getElementById('em-table-container');
    if (!spotlightEl || !tableEl) return;

    const selectedExp = activeModalState.activeExpirations.find(
        e => e.expiryDate === activeModalState.selectedExpiryDate
    ) || activeModalState.activeExpirations[0] || null;

    spotlightEl.innerHTML = renderSpotlightHtml(selectedExp, activeModalState.snapshot);
    tableEl.innerHTML = renderTermStructureTableHtml(activeModalState);
}

/** Handles clicking a cycle filter pill inside the Expected Move modal. */
function setExpectedMoveFilter(filterType) {
    if (!activeModalState || !filterType) return;
    activeModalState.activeFilter = filterType;
    const visible = filterType === 'ALL'
        ? activeModalState.activeExpirations
        : activeModalState.activeExpirations.filter(e => e.expirationType === filterType);
    if (visible.length > 0 && !visible.some(e => e.expiryDate === activeModalState.selectedExpiryDate)) {
        activeModalState.selectedExpiryDate = visible[0].expiryDate;
    }
    rerenderActiveModalBody();
}

/** Handles selecting a specific expiration row in the Expected Move modal table. */
function selectExpectedMoveExpiry(expiryDate) {
    if (!activeModalState || !expiryDate) return;
    activeModalState.selectedExpiryDate = expiryDate;
    rerenderActiveModalBody();
}

/**
 * Opens the native `<dialog>` Expected Move modal for `symbol`, reading strictly from
 * Supabase via `GET /api/securities/{symbol}/expected-moves`.
 *
 * @param {string} symbol - Ticker symbol
 * @param {string} [companyName] - Display company name
 * @param {string} [expectedUpdatedAt] - Known latest snapshot timestamp for cache invalidation
 */
async function openExpectedMoveModal(symbol, companyName = '', expectedUpdatedAt = '') {
    if (!symbol) return;
    const normSym = String(symbol).trim().toUpperCase();

    const existing = document.getElementById('expected-move-modal-overlay');
    if (existing) {
        if (typeof existing._cleanupModal === 'function') existing._cleanupModal();
        else existing.remove();
    }

    const overlay = createModalOverlay({
        id: 'expected-move-modal-overlay',
        modalId: 'expectedMoveModal',
        ariaLabel: `${normSym} Expected Move`,
        contentHtml: `
            <header class="em-header">
                <div class="em-header-left">
                    <span class="em-ticker-badge">${escapeHtml(normSym)}</span>
                    <h2 class="em-company-title" id="em-modal-title">${escapeHtml(companyName || normSym)}</h2>
                </div>
                <div class="em-header-right">
                    <button type="button" class="em-close-btn" data-action="close-modal" aria-label="Close Expected Move modal">Close ✕</button>
                </div>
            </header>
            <div class="em-body">
                <div class="em-empty-state">
                    <div class="spinner"></div>
                    <p>Loading pre-calculated Expected Move snapshot...</p>
                </div>
            </div>`
    });

    const modalEl = overlay.querySelector('#expectedMoveModal');
    if (modalEl) {
        modalEl.classList.add('em-modal-shell');
    }

    try {
        let snapshot = snapshotCache.get(normSym);
        if (!snapshot || (expectedUpdatedAt && snapshot.updatedAt !== expectedUpdatedAt)) {
            snapshot = await API.get(`/api/securities/${encodeURIComponent(normSym)}/expected-moves`);
            if (snapshot) {
                snapshotCache.set(normSym, snapshot);
            }
        }

        if (!document.getElementById('expectedMoveModal')) return;

        if (!snapshot) {
            modalEl.innerHTML = renderEmptyModalHtml(normSym, companyName, 'No Expected Move snapshot found in database.');
            return;
        }

        const todayMarket = getTodayMarketDate();
        const { activeExpirations, hiddenExpiredCount } = prepareActiveExpirations(snapshot.expirations, todayMarket);
        const selectedExpiryDate = selectDefaultExpiry(activeExpirations);

        activeModalState = {
            symbol: normSym,
            companyName: companyName || normSym,
            snapshot,
            todayMarket,
            activeExpirations,
            hiddenExpiredCount,
            activeFilter: 'ALL',
            selectedExpiryDate
        };

        modalEl.innerHTML = renderLoadedModalContent(activeModalState);
    } catch (err) {
        const currentModal = document.getElementById('expectedMoveModal');
        if (!currentModal) return;
        const msg = err?.message || 'Unable to load Expected Move snapshot.';
        currentModal.innerHTML = renderEmptyModalHtml(normSym, companyName, msg);
    }
}

function renderEmptyModalHtml(symbol, companyName, message) {
    return `
        <header class="em-header">
            <div class="em-header-left">
                <span class="em-ticker-badge">${escapeHtml(symbol)}</span>
                <h2 class="em-company-title" id="em-modal-title">${escapeHtml(companyName || symbol)}</h2>
            </div>
            <div class="em-header-right">
                <button type="button" class="em-close-btn" data-action="close-modal" aria-label="Close Expected Move modal">Close ✕</button>
            </div>
        </header>
        <div class="em-body">
            <div class="em-empty-state">
                <div class="em-empty-icon">🎯</div>
                <p>${escapeHtml(message)}</p>
                <a href="/execute.html" class="btn btn-sm btn-primary">Run Options Strategy →</a>
            </div>
        </div>`;
}

registerActions({
    'open-expected-move': (el) => openExpectedMoveModal(
        el.dataset.symbol,
        el.dataset.company || '',
        el.dataset.emUpdatedAt || ''
    ),
    'em-filter-type': (el) => setExpectedMoveFilter(el.dataset.filterType),
    'em-select-expiry': (el) => selectExpectedMoveExpiry(el.dataset.expiryDate)
});

export {
    openExpectedMoveModal,
    setExpectedMoveFilter,
    selectExpectedMoveExpiry,
    clearExpectedMoveCache,
    getTodayMarketDate,
    computeCalendarDte,
    isSnapshotStale,
    formatCalculatedTimestamp,
    formatNextEarnings,
    formatMoveDisplay,
    formatTierFullLabel,
    computeSpectrumLayout,
    prepareActiveExpirations,
    selectDefaultExpiry
};
