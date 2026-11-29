const { defineConfig } = require('@playwright/test');

module.exports = defineConfig({
    testDir: './src/test/e2e',
    timeout: 30_000,
    retries: 0,
    use: {
        baseURL: process.env.BASE_URL || 'http://127.0.0.1:8080',
        headless: true
    },
    webServer: process.env.BASE_URL ? undefined : {
        command: 'mvn spring-boot:run -Dspring-boot.run.arguments="--supabase.url= --telegram.enabled=false"',
        url: 'http://127.0.0.1:8080/login.html',
        reuseExistingServer: !process.env.CI,
        timeout: 120_000
    }
});
