afterEach(() => {
    try {
        const app = require('../../main/resources/static/app');
        if (typeof app.resetPollingAndStreams === 'function') app.resetPollingAndStreams();
        if (typeof app.stopLogPolling === 'function') app.stopLogPolling();
        if (typeof app.stopEarningsRefreshPolling === 'function') app.stopEarningsRefreshPolling();
        if (typeof app.resetAppState === 'function') app.resetAppState();
    } catch (e) { /* ignore */ }
});
