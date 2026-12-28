afterEach(() => {
    try {
        const app = require('./helpers/test-barrel');
        if (typeof app.stopPolling === 'function') app.stopPolling();
        if (typeof app.stopTimer === 'function') app.stopTimer();
        if (typeof app.stopLogPolling === 'function') app.stopLogPolling();
        if (typeof app.stopEarningsRefreshPolling === 'function') app.stopEarningsRefreshPolling();
        if (typeof app.resetAppState === 'function') app.resetAppState();
    } catch (e) { /* ignore */ }
});
