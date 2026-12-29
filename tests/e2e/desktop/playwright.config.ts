import { defineConfig } from '@playwright/test'

/** Drives the built Electron app against real services: build `clients/desktop` first. */
export default defineConfig({
  testDir: '.',
  testMatch: '*.spec.ts',
  globalSetup: './global-setup.ts',
  workers: 1,
  retries: 0,
  timeout: 60000,
  expect: { timeout: 15000 },
  reporter: [['list'], ['html', { open: 'never', outputFolder: '../playwright-report/desktop' }]],
  outputDir: '../test-results/desktop',
})
