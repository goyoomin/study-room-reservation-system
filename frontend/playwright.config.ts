import { defineConfig, devices } from '@playwright/test'

const baseURL = process.env.E2E_BASE_URL
if (!baseURL || new URL(baseURL).hostname !== '127.0.0.1') {
  throw new Error('격리된 실행기로 E2E_BASE_URL을 준비해 주세요: python3 backend/scripts/verify_auth_e2e.py')
}
export default defineConfig({
  testDir: './e2e', fullyParallel: false, workers: 1, retries: 0, timeout: 30_000,
  outputDir: 'test-results', reporter: [['list']],
  use: { baseURL, trace: 'off', screenshot: 'only-on-failure',
    launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH
      ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH } : {} },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', testMatch: ['auth.spec.ts', 'rooms.spec.ts', 'availability.spec.ts', 'booking.spec.ts', 'admin-reservations.spec.ts', 'reservation-navigation.spec.ts', 'my-reservations.spec.ts', 'z-admin-rooms.spec.ts', 'z-admin-closures.spec.ts'], use: { ...devices['Pixel 7'] } },
  ],
})
