import { defineConfig, devices } from '@playwright/test'

// Inside the E2E container the built web site (nginx) is already running, so no dev server is started.
const baseURL = process.env.E2E_BASE_URL || 'http://localhost:5173'
const useRunningSite = Boolean(process.env.E2E_BASE_URL)

export default defineConfig({
  testDir: '.',
  testMatch: '*.spec.ts',
  globalSetup: './global-setup.ts',
  fullyParallel: false,
  retries: 0,
  timeout: 60000,
  expect: { timeout: 15000 },
  reporter: [['list'], ['html', { open: 'never', outputFolder: '../playwright-report/web' }]],
  outputDir: '../test-results/web',
  use: {
    baseURL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  // Locally the Vite dev server (with its API proxy) is started from the web client.
  webServer: useRunningSite
    ? undefined
    : {
        command: 'npm run dev --workspace foraf-date-web',
        cwd: '../../..',
        url: baseURL,
        reuseExistingServer: !process.env.CI,
        timeout: 120000,
      },
})
