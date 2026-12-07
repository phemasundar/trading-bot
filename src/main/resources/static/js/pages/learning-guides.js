/**
 * @fileoverview Learning Center — Static Educational Markdown Guides (`volatility.html`, `expected-move.html`).
 * Renders deep-dive Markdown guides with KaTeX math equations and Mermaid flowcharts.
 */

import { registerModuleExports } from '../core/formatters.js';
import {
    renderGuideLoadingState, renderGuideErrorState, renderMarkdownIntoElement,
    fetchFirstAvailableMarkdown, renderMermaidDiagrams
} from '../components/learning-core.js';

/** Initializes the Volatility Learning Center page. */
async function initVolatilityPage() {
    const contentEl = document.getElementById('volatility-markdown-content');
    if (!contentEl) return;

    try {
        renderGuideLoadingState(contentEl, 'Loading Volatility guide...');

        const markdownText = await fetchFirstAvailableMarkdown(
            ['/descriptions/Volatility.md', '/descriptions/volatility.md'],
            (status) => `Volatility guide not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ')) {
            document.title = `${firstLine.substring(2).trim()} — Learning Center`;
        }

        renderMarkdownIntoElement(contentEl, markdownText);
    } catch (err) {
        console.error('Failed to load volatility guide:', err);
        renderGuideErrorState(
            contentEl,
            'Volatility Guide Not Found',
            'Could not load documentation for Volatility.',
            '/option-strategies.html',
            '← Back to Learning Center'
        );
    }
}

/** Initializes the Expected Move Learning Center page. */
async function initExpectedMovePage() {
    const contentEl = document.getElementById('expected-move-markdown-content');
    if (!contentEl) return;

    try {
        renderGuideLoadingState(contentEl, 'Loading Expected Move guide...');

        const markdownText = await fetchFirstAvailableMarkdown(
            ['/descriptions/expected-move.md', '/descriptions/ExpectedMove.md'],
            (status) => `Expected Move guide not found (HTTP ${status})`
        );

        const firstLine = markdownText.split('\n')[0] || '';
        if (firstLine.startsWith('# ')) {
            document.title = `${firstLine.substring(2).trim()} — Learning Center`;
        }

        renderMarkdownIntoElement(contentEl, markdownText);
        await renderMermaidDiagrams(contentEl);
    } catch (err) {
        console.error('Failed to load expected move guide:', err);
        renderGuideErrorState(
            contentEl,
            'Expected Move Guide Not Found',
            'Could not load documentation for Expected Move.',
            '/option-strategies.html',
            '← Back to Learning Center'
        );
    }
}

registerModuleExports({ initVolatilityPage, initExpectedMovePage });

export { initVolatilityPage, initExpectedMovePage };
