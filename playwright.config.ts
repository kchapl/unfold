import { defineConfig } from '@playwright/test';
import { BASE_URL } from './e2e/env';

/**
 * End-to-end coverage of the journeys a reader actually takes.
 *
 * Start the server separately and point E2E_BASE_URL at it. The suite targets
 * Flask, the new Scala server, or any other host that serves the API and the
 * TEST_MODE harness.
 */
export default defineConfig({
    testDir: './e2e',
    fullyParallel: false,
    // One worker: the test store is a single process-wide object, so specs
    // that share it must not run at the same time.
    workers: 1,
    retries: 0,
    forbidOnly: !!process.env.CI,
    timeout: 15_000,
    globalTimeout: 60_000,
    expect: {
        timeout: 5_000,
        toHaveScreenshot: {
            animations: 'disabled',
            caret: 'hide',
            // Rendering can differ by a few pixels between Linux images; the
            // threshold catches layout and content changes, not antialiasing.
            maxDiffPixelRatio: 0.002,
        },
    },
    reporter: process.env.CI ? [['github'], ['list']] : [['list']],
    globalSetup: './e2e/global-setup.ts',
    use: {
        baseURL: BASE_URL,
        timezoneId: 'UTC',
        locale: 'en-US',
        colorScheme: 'light',
        reducedMotion: 'reduce',
        viewport: { width: 1280, height: 900 },
        trace: 'retain-on-failure',
    },
    projects: [{ name: 'chromium', use: { browserName: 'chromium' } }],
});
