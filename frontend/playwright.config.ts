import { defineConfig, devices } from '@playwright/test'

const external = process.env.E2E_URL
export default defineConfig({
  testDir: './e2e',
  workers: 1,
  fullyParallel: false,
  timeout: 45_000,
  use: {
    ...devices['Desktop Chrome'],
    baseURL: external ?? 'http://127.0.0.1:5173',
    trace: 'retain-on-failure',
    channel: process.env.E2E_CHROMIUM_CHANNEL || undefined,
  },
  webServer: external ? undefined : {
    command: 'npm run dev -- --strictPort',
    url: 'http://127.0.0.1:5173',
    reuseExistingServer: !process.env.CI,
  },
})
