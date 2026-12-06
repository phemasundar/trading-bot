const { defineConfig } = require('@playwright/test');

const e2ePort = process.env.E2E_PORT || '8080';
const defaultBaseUrl = `http://127.0.0.1:${e2ePort}`;

module.exports = defineConfig({
    testDir: './src/test/e2e',
    timeout: 30_000,
    retries: 0,
    use: {
        baseURL: process.env.BASE_URL || defaultBaseUrl,
        headless: true,
        bypassCSP: true
    },
    webServer: process.env.BASE_URL ? undefined : {
        command: `mvn spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=e2e --server.port=${e2ePort} --supabase.url= --telegram.enabled=false"`,
        url: `${defaultBaseUrl}/login.html`,
        reuseExistingServer: !process.env.CI && !process.env.E2E_PORT,
        timeout: 120_000
    }
});
