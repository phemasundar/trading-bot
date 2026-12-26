require('../../main/resources/static/theme');
const { toggleTheme, updateThemeIcon, applyEarlyRbac, renderAppSidebar, renderMobileBottomNav } = window.TradingBotTheme;

describe('Theme Manager', () => {
    beforeEach(() => {
        // Reset DOM and localStorage/sessionStorage before each test
        document.documentElement.setAttribute('data-theme', 'dark');
        document.documentElement.removeAttribute('data-user-role');
        const earlyStyle = document.getElementById('rbac-early-style');
        if (earlyStyle) earlyStyle.remove();
        localStorage.clear();
        sessionStorage.clear();
        
        // Mock the icon and text elements
        document.body.innerHTML = `
            <span id="theme-icon">☀️</span>
            <span id="theme-text">Light Mode</span>
        `;
    });

    test('updateThemeIcon should update to light mode', () => {
        updateThemeIcon('light');
        expect(document.getElementById('theme-icon').textContent).toBe('🌙');
        expect(document.getElementById('theme-text').textContent).toBe('Dark Mode');
    });

    test('updateThemeIcon should update to dark mode', () => {
        updateThemeIcon('dark');
        expect(document.getElementById('theme-icon').textContent).toBe('☀️');
        expect(document.getElementById('theme-text').textContent).toBe('Light Mode');
    });

    test('toggleTheme should switch from dark to light', () => {
        document.documentElement.setAttribute('data-theme', 'dark');
        toggleTheme();
        expect(document.documentElement.getAttribute('data-theme')).toBe('light');
        expect(localStorage.getItem('theme')).toBe('light');
    });

    test('toggleTheme should switch from light to dark', () => {
        document.documentElement.setAttribute('data-theme', 'light');
        toggleTheme();
        expect(document.documentElement.getAttribute('data-theme')).toBe('dark');
        expect(localStorage.getItem('theme')).toBe('dark');
    });

    test('should trigger DOMContentLoaded and set initial theme', () => {
        document.documentElement.setAttribute('data-theme', 'light');
        const event = document.createEvent('Event');
        event.initEvent('DOMContentLoaded', true, true);
        document.dispatchEvent(event);
        expect(document.getElementById('theme-icon').textContent).toBe('🌙');
    });

    test('applyEarlyRbac should do nothing when userRole is not READONLY', () => {
        sessionStorage.setItem('userRole', 'ADMIN');
        applyEarlyRbac();
        expect(document.documentElement.getAttribute('data-user-role')).toBeNull();
        expect(document.getElementById('rbac-early-style')).toBeNull();
    });

    test('applyEarlyRbac should set data-user-role and inject style when userRole is READONLY', () => {
        sessionStorage.setItem('userRole', 'READONLY');
        sessionStorage.setItem('allowedPages', JSON.stringify(['/', '/screeners.html', '/config.html']));
        applyEarlyRbac();
        expect(document.documentElement.getAttribute('data-user-role')).toBe('READONLY');
        const style = document.getElementById('rbac-early-style');
        expect(style).not.toBeNull();
        expect(style.textContent).toContain('[data-admin-only]');
        expect(style.textContent).toContain(':not([href="/config.html"])');
    });

    test('renderAppSidebar should populate nav[data-sidebar] and mark active route', () => {
        document.body.innerHTML = '<nav class="sidebar" data-sidebar></nav>';
        const sidebar = document.querySelector('nav.sidebar');
        renderAppSidebar(sidebar, '/execute.html');

        expect(sidebar.querySelector('.sidebar-brand')).not.toBeNull();
        expect(sidebar.querySelectorAll('.sidebar-section').length).toBeGreaterThanOrEqual(5);
        const activeLink = sidebar.querySelector('.nav-link.active');
        expect(activeLink).not.toBeNull();
        expect(activeLink.getAttribute('href')).toBe('/execute.html');
    });

    test('renderAppSidebar should render and activate Expected Move under Learning Center', () => {
        document.body.innerHTML = '<nav class="sidebar" data-sidebar></nav>';
        const sidebar = document.querySelector('nav.sidebar');
        renderAppSidebar(sidebar, '/expected-move.html');

        const emLink = sidebar.querySelector('.nav-link[href="/expected-move.html"]');
        expect(emLink).not.toBeNull();
        expect(emLink.textContent).toContain('Expected Move');
        expect(emLink.classList.contains('active')).toBe(true);
    });

    test('renderMobileBottomNav renders Options/Screeners/Execute/Securities/More and activates matching route', () => {
        document.body.innerHTML = '<div class="app-layout"><nav class="sidebar" data-sidebar></nav></div>';
        const sidebar = document.querySelector('nav.sidebar');
        renderAppSidebar(sidebar, '/index.html');

        const nav = document.querySelector('nav.mobile-bottom-nav');
        expect(nav).not.toBeNull();
        const labels = Array.from(nav.querySelectorAll('.mobile-nav-label')).map(el => el.textContent);
        expect(labels).toEqual(['Options', 'Screeners', 'Execute', 'Securities', 'More']);

        const activeItem = nav.querySelector('.mobile-nav-item.active');
        expect(activeItem.getAttribute('href')).toBe('/');
        expect(activeItem.getAttribute('aria-current')).toBe('page');

        // Re-render for a secondary route -> highlights More button without duplicating nav
        renderMobileBottomNav('/earnings-calendar.html');
        expect(document.querySelectorAll('nav.mobile-bottom-nav').length).toBe(1);
        expect(nav.querySelector('.mobile-nav-more').classList.contains('active')).toBe(true);
    });

    test('renderMobileBottomNav returns null when .app-layout host is absent', () => {
        document.body.innerHTML = '<div>Login Only</div>';
        expect(renderMobileBottomNav('/login.html')).toBeNull();
    });
});
