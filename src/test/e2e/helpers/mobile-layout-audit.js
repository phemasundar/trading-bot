/**
 * Mobile viewport DOM layout audit helper.
 * Inspects rendered pages (typically 390x844) for horizontal overflow
 * (including overflow silently masked by html/body/.app-layout overflow-x: hidden),
 * off-screen interactive elements, horizontally scrolling wide containers,
 * open-dialog overflow, and undersized touch targets.
 */

async function collectMobileLayoutAudit(page, label) {
    return page.evaluate((auditLabel) => {
        const vw = window.innerWidth;
        const vh = window.innerHeight;
        const docEl = document.documentElement;
        const appLayout = document.querySelector('.app-layout');
        const mainContent = document.querySelector('.main-content');

        const docScrollWidth = Math.max(
            docEl.scrollWidth,
            document.body ? document.body.scrollWidth : 0,
            appLayout ? appLayout.scrollWidth : 0,
            mainContent ? mainContent.scrollWidth : 0
        );
        const layoutOverflowPx = Math.max(0, Math.round(docScrollWidth - vw));

        function describeEl(el) {
            const tag = el.tagName.toLowerCase();
            const id = el.id ? `#${el.id}` : '';
            const cls = typeof el.className === 'string' && el.className.trim()
                ? '.' + el.className.trim().split(/\s+/).slice(0, 3).join('.')
                : '';
            const text = (el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 36);
            return `${tag}${id}${cls}${text ? ` ("${text}")` : ''}`;
        }

        function isInClosedOffCanvas(el) {
            const sidebar = el.closest('.sidebar');
            if (sidebar && !sidebar.classList.contains('open')) {
                return true;
            }
            const closedDialog = el.closest('dialog:not([open])');
            if (closedDialog) {
                return true;
            }
            return false;
        }

        function isSrOnlyOrMathMl(el, style, rect) {
            if (el.closest('.katex-mathml, .sr-only, .visually-hidden')) return true;
            if (style.clip === 'rect(1px, 1px, 1px, 1px)' || style.clip === 'rect(0px, 0px, 0px, 0px)') return true;
            if (rect.width <= 1.5 && rect.height <= 1.5) return true;
            return false;
        }

        function isVisible(el) {
            if (isInClosedOffCanvas(el)) return false;
            const style = window.getComputedStyle(el);
            if (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) === 0) {
                return false;
            }
            const rect = el.getBoundingClientRect();
            if (rect.width <= 0.5 || rect.height <= 0.5) return false;
            if (isSrOnlyOrMathMl(el, style, rect)) return false;
            return true;
        }

        function hasHorizontalScrollAncestor(el) {
            let parent = el.parentElement;
            while (parent && parent !== document.body && parent !== docEl) {
                const style = window.getComputedStyle(parent);
                if (/(auto|scroll)/.test(style.overflowX) && parent.scrollWidth > parent.clientWidth + 2) {
                    return true;
                }
                parent = parent.parentElement;
            }
            return false;
        }

        function isInsideLocalClipBox(el) {
            let parent = el.parentElement;
            while (parent && parent !== document.body && parent !== docEl && parent !== appLayout && parent !== mainContent) {
                const style = window.getComputedStyle(parent);
                const pRect = parent.getBoundingClientRect();
                if (/(hidden|clip)/.test(style.overflowX) && pRect.right <= vw + 2 && pRect.left >= -2) {
                    return true;
                }
                parent = parent.parentElement;
            }
            return false;
        }

        const overflowingElements = [];
        const offscreenInteractive = [];
        const horizontalScrollContainers = [];
        const clippedContainers = [];
        const smallTouchTargets = [];
        const dialogIssues = [];

        const allElements = Array.from(document.querySelectorAll('body *'));
        const interactiveSelector = 'a, button, input:not([type="hidden"]), select, textarea, [role="button"]';

        for (const el of allElements) {
            if (!isVisible(el)) continue;

            const style = window.getComputedStyle(el);
            const rect = el.getBoundingClientRect();
            const inHScroller = hasHorizontalScrollAncestor(el);

            // 1. Track horizontal scroll containers (wide tables/calendars/formulas forcing side scroll)
            if (/(auto|scroll)/.test(style.overflowX) && el.scrollWidth > el.clientWidth + 4) {
                horizontalScrollContainers.push({
                    selector: describeEl(el),
                    clientWidth: Math.round(el.clientWidth),
                    scrollWidth: Math.round(el.scrollWidth),
                    overflowPx: Math.round(el.scrollWidth - el.clientWidth)
                });
            }

            // 2. Track hidden-overflow containers that silently clip child content horizontally
            if (/(hidden|clip)/.test(style.overflowX)
                && style.textOverflow !== 'ellipsis'
                && el.scrollWidth > el.clientWidth + 6
                && !el.matches('input, select, textarea, svg, .sidebar')) {
                clippedContainers.push({
                    selector: describeEl(el),
                    clientWidth: Math.round(el.clientWidth),
                    scrollWidth: Math.round(el.scrollWidth),
                    clippedPx: Math.round(el.scrollWidth - el.clientWidth)
                });
            }

            // 3. Elements extending past the viewport horizontally (not inside an intentional horizontal scroller)
            if (!inHScroller && !isInsideLocalClipBox(el) && (rect.right > vw + 2 || rect.left < -2)) {
                overflowingElements.push({
                    selector: describeEl(el),
                    left: Math.round(rect.left),
                    right: Math.round(rect.right),
                    width: Math.round(rect.width),
                    overflowRightPx: Math.max(0, Math.round(rect.right - vw))
                });
            }

            // 4. Interactive controls offscreen/clipped + undersized touch targets
            if (el.matches(interactiveSelector)) {
                if (!inHScroller && (rect.right > vw + 2 || rect.left < -2)) {
                    offscreenInteractive.push({
                        selector: describeEl(el),
                        left: Math.round(rect.left),
                        right: Math.round(rect.right),
                        width: Math.round(rect.width)
                    });
                }

                if ((rect.width < 32 || rect.height < 32) && !el.matches('input[type="checkbox"], input[type="radio"]')) {
                    smallTouchTargets.push({
                        selector: describeEl(el),
                        width: Math.round(rect.width),
                        height: Math.round(rect.height)
                    });
                }
            }
        }

        // 5. Inspect any open <dialog> modals
        const openDialogs = Array.from(document.querySelectorAll('dialog[open]'));
        for (const dlg of openDialogs) {
            const rect = dlg.getBoundingClientRect();
            if (rect.width > vw + 2 || rect.right > vw + 2 || dlg.scrollWidth > dlg.clientWidth + 4) {
                dialogIssues.push({
                    selector: describeEl(dlg),
                    rectWidth: Math.round(rect.width),
                    clientWidth: Math.round(dlg.clientWidth),
                    scrollWidth: Math.round(dlg.scrollWidth),
                    overflowPx: Math.max(0, Math.round(Math.max(rect.right - vw, dlg.scrollWidth - dlg.clientWidth)))
                });
            }
        }

        return {
            label: auditLabel,
            url: window.location.pathname + window.location.search,
            viewport: { width: vw, height: vh },
            docScrollWidth: Math.round(docScrollWidth),
            layoutOverflowPx,
            overflowingCount: overflowingElements.length,
            overflowingElements: overflowingElements.slice(0, 12),
            offscreenInteractiveCount: offscreenInteractive.length,
            offscreenInteractive: offscreenInteractive.slice(0, 10),
            horizontalScrollContainerCount: horizontalScrollContainers.length,
            horizontalScrollContainers: horizontalScrollContainers.slice(0, 10),
            clippedContainerCount: clippedContainers.length,
            clippedContainers: clippedContainers.slice(0, 10),
            smallTouchTargetCount: smallTouchTargets.length,
            smallTouchTargets: smallTouchTargets.slice(0, 10),
            dialogIssues
        };
    }, label);
}

module.exports = { collectMobileLayoutAudit };
