import { defineConfig } from '@playwright/test'

/** Drives the built Electron app against real services: run `npm run build` first. */
export default defineConfig({
  testDir: './e2e',
  workers: 1,
  retries: 0,
  timeout: 60000,
  expect: { timeout: 15000 },
  reporter: [['list'], ['html', { open: 'never' }]],
  outputDir: 'test-results',
})
