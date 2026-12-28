/**
 * @fileoverview Security Indicator Card Renderers (`securities.html`).
 * Builds 2-column rich analysis cards and pending-evaluation placeholders for discovered tickers.
 */

import { formatVolume, escapeHtml, escapeAttr, timeAgo } from '../core/formatters.js';

const EM_STALE_THRESHOLD_MS = 24 * 60 * 60 * 1000;

/**
 * Builds the 2-column security analysis card HTML matching precalculated indicator metrics.
 *
 * @param {string} symbol - Ticker symbol
 * @param {Object} data - Precalculated security indicators DTO
 * @returns {string} HTML markup for the security card
 */
function createSecurityCardHtml(symbol, data) {
    const price = data.currentPrice || 0;
    const company = data.companyName || symbol;
    const rsi = data.rsi != null ? data.rsi : null;
    const sma20 = data.maValues?.[20] ?? null;
    const sma50 = data.maValues?.[50] ?? null;
    const sma100 = data.maValues?.[100] ?? null;
    const sma200 = data.maValues?.[200] ?? null;
    const ema21 = data.emaValues?.[21] ?? null;
    const ema50 = data.emaValues?.[50] ?? null;
    const bbLower = data.bollingerLower ?? null;
    const bbMiddle = data.bollingerMiddle ?? null;
    const bbUpper = data.bollingerUpper ?? null;
    const volume = data.volume ?? 0;
    const volSma20 = data.volumeMaValues?.[20] ?? null;
    const atr = data.atr ?? null;
    const hvValue = data.historicalVolatility ?? null;
    const hvRank = data.historicalVolatilityRank ?? null;
    const ivPercentile = data.ivPercentile ?? null;
    const ivRank = data.ivRank ?? null;
    const ivDays = data.ivDays ?? null;
    const hasIvData = ivPercentile != null || ivRank != null;
    const isLessThanOneYear = ivDays != null && ivDays > 0 && ivDays < 252;
    const ivLabel = `IV Percentile / IV Rank${isLessThanOneYear ? ` (${ivDays})` : ''}`;
    const emUpdatedAt = data.expectedMoveUpdatedAt || null;
    const emAgeMs = emUpdatedAt ? (Date.now() - Date.parse(emUpdatedAt)) : NaN;
    const emIsStale = !Number.isNaN(emAgeMs) && emAgeMs > EM_STALE_THRESHOLD_MS;
    const emTriggerHtml = emUpdatedAt
        ? `<button type="button" class="btn-em-trigger"
                   data-action="open-expected-move"
                   data-symbol="${escapeAttr(symbol)}"
                   data-company="${escapeAttr(company)}"
                   data-em-updated-at="${escapeAttr(emUpdatedAt)}">
               <span class="em-status-dot${emIsStale ? ' is-stale' : ''}" aria-hidden="true"></span>
               <span>🎯 Expected Move</span>
               <span class="em-age-tag">${escapeHtml(timeAgo(emUpdatedAt))}</span>
           </button>`
        : `<span class="em-unavailable-badge" title="Run an options strategy on this security to calculate Expected Move">🎯 EM: Not Calculated</span>`;

    // 1. Primary Alert Pill
    let pillText = '⚡ MOMENTUM TRACKER';
    let pillClass = 'pill-neutral';

    if (data.rsiOversold) {
        pillText = `⚡ RSI OVERSOLD (${rsi?.toFixed(1)})`;
        pillClass = 'pill-danger';
    } else if (data.rsiBullishCrossover) {
        pillText = '⚡ RSI BULLISH CROSSOVER';
        pillClass = 'pill-success';
    } else if (sma50 != null && price > sma50) {
        pillText = `⚡ PUSH PAST DAILY 50 SMA ($${sma50.toFixed(2)})`;
        pillClass = 'pill-success';
    } else if (data.priceTouchingLowerBand) {
        pillText = '⚡ TOUCHING LOWER BB';
        pillClass = 'pill-warning';
    } else if (sma20 != null && price > sma20) {
        pillText = `⚡ ABOVE DAILY 20 SMA ($${sma20.toFixed(2)})`;
        pillClass = 'pill-success';
    }

    // 2. Narrative summary
    let narrative = data.allTechnicalIndicatorsSummary;
    if (!narrative || narrative.isBlank) {
        const sma50Part = sma50 != null ? `, pushing past its Daily 50 SMA ($${sma50.toFixed(2)})` : '';
        const ema50Part = ema50 != null ? ` and Daily 50 EMA ($${ema50.toFixed(2)})` : '';
        const supportPart = sma100 != null ? ` after holding its Daily 100 SMA ($${sma100.toFixed(2)}) support base.` : '.';
        narrative = `${symbol} expanded to $${price.toFixed(2)}${sma50Part}${ema50Part}${supportPart}`;
    }

    // 3. Price Action Progression
    const floorLabel = sma100 ? '100 SMA Floor' : (sma50 ? '50 SMA Floor' : 'BB Lower');
    const floorVal = sma100 ? `$${sma100.toFixed(2)}` : (sma50 ? `$${sma50.toFixed(2)}` : (bbLower ? `$${bbLower.toFixed(2)}` : '—'));

    const midLabel = sma50 && sma100 ? '50 SMA' : (sma20 ? '20 SMA' : (bbMiddle ? 'BB Mid' : 'Prev Ref'));
    const midVal = sma50 && sma100 ? `$${sma50.toFixed(2)}` : (sma20 ? `$${sma20.toFixed(2)}` : (bbMiddle ? `$${bbMiddle.toFixed(2)}` : '—'));

    // 4. Moving Average Status badges
    const ema50sma50Cleared = (price > (ema50 || 0)) && (price > (sma50 || 0));
    const ema21sma20Cleared = (price > (ema21 || 0)) && (price > (sma20 || 0));

    // 5. Playbook message
    let playbook = '';
    if (sma50 && price > sma50) {
        const targetPrice = (price * 1.10).toFixed(0);
        const dipFloor = (sma100 || sma50 * 0.96).toFixed(0);
        playbook = `Reclaiming $${sma50.toFixed(2)} activates upside momentum toward $${targetPrice}. Catch dips into $${dipFloor}-$${sma50.toFixed(0)}.`;
    } else if (data.rsiOversold) {
        playbook = `RSI reached oversold threshold (${rsi?.toFixed(1)}). Watch for reversal wick near $${(bbLower || price * 0.98).toFixed(2)}.`;
    } else if (data.priceTouchingLowerBand) {
        playbook = `Testing Lower Bollinger Band ($${bbLower?.toFixed(2)}). Mean reversion target towards BB Middle ($${(bbMiddle || price).toFixed(2)}).`;
    } else {
        playbook = `Consolidating above support $${floorVal}. Trend strength confirmed while above $${midVal}.`;
    }

    return `
        <div class="sec-card">
            <div class="sec-left-col">
                <div class="sec-top-meta">
                    <span class="sec-alert-pill ${pillClass}">${pillText}</span>
                    <span class="sec-ticker-label">NASDAQ: ${symbol}</span>
                </div>

                <div class="sec-header-block">
                    <h2 class="sec-company-name">${escapeHtml(company)}</h2>
                    <span class="sec-symbol-tag">${symbol}</span>
                </div>

                <p class="sec-narrative">${escapeHtml(narrative)}</p>

                <div class="sec-progression-box">
                    <div class="sec-progression-title">PRICE ACTION PROGRESSION</div>
                    <div class="sec-progression-steps">
                        <div class="sec-step">
                            <span class="sec-step-label">${floorLabel}</span>
                            <span class="sec-step-value">${floorVal}</span>
                        </div>
                        <span class="sec-step-arrow">›</span>
                        <div class="sec-step">
                            <span class="sec-step-label">${midLabel}</span>
                            <span class="sec-step-value">${midVal}</span>
                        </div>
                        <span class="sec-step-arrow">›</span>
                        <div class="sec-step sec-step-highlight">
                            <span class="sec-step-label">Latest Close</span>
                            <span class="sec-step-value">$${price.toFixed(2)}</span>
                        </div>
                    </div>
                </div>

                <div class="sec-em-row">
                    ${emTriggerHtml}
                </div>
            </div>

            <div class="sec-right-col">
                <div class="sec-tracker-card">
                    <div class="sec-tracker-title">DYNAMIC MOVING AVERAGE TRACKER</div>

                    <div class="sec-metrics-list">
                        ${(ema50 || sma50) ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label ${ema50sma50Cleared ? 'text-success' : ''}">
                                Daily EMA 50 / Daily SMA 50 ${ema50sma50Cleared ? '<small>(Cleared)</small>' : ''}
                            </span>
                            <span class="sec-metric-values">
                                ${ema50 ? ema50.toFixed(2) : '—'} / ${sma50 ? sma50.toFixed(2) : '—'}
                            </span>
                        </div>` : ''}

                        ${(ema21 || sma20) ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label ${ema21sma20Cleared ? 'text-success' : ''}">
                                Daily EMA 21 / Daily SMA 20 ${ema21sma20Cleared ? '<small>(Cleared)</small>' : ''}
                            </span>
                            <span class="sec-metric-values">
                                ${ema21 ? ema21.toFixed(2) : '—'} / ${sma20 ? sma20.toFixed(2) : '—'}
                            </span>
                        </div>` : ''}

                        ${sma100 ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">Daily SMA 100</span>
                            <span class="sec-metric-values">${sma100.toFixed(2)}</span>
                        </div>` : ''}

                        ${sma200 ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">Daily SMA 200 (Long Term)</span>
                            <span class="sec-metric-values">${sma200.toFixed(2)}</span>
                        </div>` : ''}

                        ${rsi != null ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">
                                RSI (14)
                                <span class="badge ${rsi < 30 ? 'badge-danger' : (rsi > 70 ? 'badge-success' : 'badge-subtle')} badge-inline">
                                    ${rsi < 30 ? 'Oversold' : (rsi > 70 ? 'Overbought' : 'Neutral')}
                                </span>
                            </span>
                            <span class="sec-metric-values">${rsi.toFixed(2)}</span>
                        </div>` : ''}

                        ${bbLower != null ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">
                                Bollinger Bands (20, 2σ)
                                <span class="badge ${data.priceTouchingLowerBand ? 'badge-warning' : 'badge-subtle'} badge-inline">
                                    ${data.priceTouchingLowerBand ? 'At Lower' : (data.priceTouchingUpperBand ? 'At Upper' : 'Inside')}
                                </span>
                            </span>
                            <span class="sec-metric-values">$${bbLower.toFixed(2)} / $${bbUpper?.toFixed(2)}</span>
                        </div>` : ''}

                        ${volume > 0 ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">Volume / Vol SMA 20</span>
                            <span class="sec-metric-values">${formatVolume(volume)} / ${volSma20 ? formatVolume(volSma20) : '—'}</span>
                        </div>` : ''}

                        ${(atr != null || hvValue != null || hvRank != null) ? `
                        <div class="sec-metric-row">
                            <span class="sec-metric-label">${hvValue != null ? 'ATR (14) / HV / HV Rank' : 'ATR (14) / HV Rank'}</span>
                            <span class="sec-metric-values">${atr ? '$' + atr.toFixed(2) : '—'} / ${hvValue != null ? hvValue.toFixed(1) + '% / ' : ''}${hvRank != null ? hvRank.toFixed(1) + '%' : '—'}</span>
                        </div>` : ''}

                        <div class="sec-metric-row">
                            <span class="sec-metric-label">
                                ${ivLabel}
                                ${hasIvData && ivPercentile != null ? `
                                <span class="badge badge-subtle badge-inline">
                                    ${ivPercentile < 30 ? 'Low IV' : (ivPercentile > 70 ? 'High IV' : 'Normal')}
                                </span>` : ''}
                            </span>
                            <span class="sec-metric-values">${hasIvData ? `${ivPercentile != null ? ivPercentile.toFixed(1) + '%' : '—'} / ${ivRank != null ? ivRank.toFixed(1) + '%' : '—'}` : 'NA'}</span>
                        </div>
                    </div>

                    <div class="sec-playbook-callout">
                        <div class="sec-playbook-header">Trading Playbook:</div>
                        <div class="sec-playbook-text">${escapeHtml(playbook)}</div>
                    </div>
                </div>
            </div>
        </div>
    `;
}

/**
 * Placeholder card when indicators have not yet been evaluated/saved for a symbol.
 *
 * @param {string} symbol - Ticker symbol
 * @returns {string} HTML markup for the pending placeholder card
 */
function createPendingCardHtml(symbol) {
    return `
        <div class="sec-card sec-card-pending">
            <div class="sec-left-col">
                <div class="sec-top-meta">
                    <span class="sec-alert-pill pill-neutral">⏳ PENDING EVALUATION</span>
                    <span class="sec-ticker-label">TICKER: ${symbol}</span>
                </div>
                <div class="sec-header-block">
                    <h2 class="sec-company-name">${symbol}</h2>
                </div>
                <p class="sec-narrative">
                    Technical indicators have not yet been calculated in the database for this security. Indicators are evaluated automatically during daily scheduled runs or manual screener execution.
                </p>
                <div class="sec-pending-action">
                    <a href="/execute-screener.html" class="btn btn-sm btn-ghost">Run Screener Now →</a>
                </div>
            </div>
            <div class="sec-right-col">
                <div class="sec-tracker-card sec-tracker-card-empty">
                    <div class="empty-tracker-notice">
                        <span>Awaiting screener precalculation</span>
                    </div>
                </div>
            </div>
        </div>
    `;
}

export { createSecurityCardHtml, createPendingCardHtml };
