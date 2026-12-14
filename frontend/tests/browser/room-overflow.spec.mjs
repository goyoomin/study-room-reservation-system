import { expect, test } from '@playwright/test'

const room = {
  id: '9007199254740993', name: 'W'.repeat(50), location: 'L'.repeat(100),
  description: 'D'.repeat(1000), capacity: 4, status: 'ACTIVE',
  createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z',
}
const bookingPolicy = {
  timezone: 'Asia/Seoul', businessOpen: '09:00', businessClose: '22:00', slotMinutes: 30,
  minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14,
}

for (const width of [320, 375, 1280]) {
  test.describe(`${width}px`, () => {
    test.beforeEach(async ({ page }) => {
      await page.setViewportSize({ width, height: 800 })
      await page.route('**/api/v1/auth/me', route => route.fulfill({ status: 401, json: { code: 'AUTHENTICATION_REQUIRED' } }))
      await page.route('**/api/v1/rooms**', async (route) => {
        const url = new URL(route.request().url())
        const json = url.pathname.endsWith('/availability')
          ? { roomId: room.id, date: url.searchParams.get('date'), bookingPolicy, serverNow: '2026-12-05T00:00:00Z', slots: [] }
          : url.pathname.endsWith(`/${room.id}`)
          ? { ...room, bookingPolicy, serverNow: '2026-12-05T00:00:00Z' }
          : { content: [room], page: 0, size: 20, totalElements: 1 }
        await route.fulfill({ json })
      })
    })

    test(`긴 룸 정보가 ${width}px 목록 화면을 벗어나지 않는다`, async ({ page }) => {
      await page.goto('/')
      const card = page.getByRole('link', { name: new RegExp(room.name) })
      await expect(card).toBeVisible()
      await expect(card.getByText(room.location)).toBeVisible()
      const dimensions = await page.evaluate(() => ({ document: document.documentElement.scrollWidth, viewport: window.innerWidth }))
      expect(dimensions.document).toBeLessThanOrEqual(dimensions.viewport)
    })

    test(`긴 룸 정보가 ${width}px 상세 화면을 벗어나지 않는다`, async ({ page }) => {
      await page.goto(`/rooms/${room.id}`)
      await expect(page.getByRole('heading', { level: 1, name: room.name })).toBeVisible()
      await expect(page.getByText(room.location)).toBeVisible()
      await expect(page.getByText(room.description)).toBeVisible()
      const dimensions = await page.evaluate(() => ({ document: document.documentElement.scrollWidth, viewport: window.innerWidth }))
      expect(dimensions.document).toBeLessThanOrEqual(dimensions.viewport)
    })
  })
}
