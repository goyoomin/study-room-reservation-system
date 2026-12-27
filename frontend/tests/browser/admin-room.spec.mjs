import { expect, test } from '@playwright/test'

const room = { id: '9007199254740993', name: 'W'.repeat(50), location: 'L'.repeat(100), capacity: 8,
  description: 'D'.repeat(1000), status: 'ACTIVE', createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z' }

for (const width of [320, 375, 1280]) {
  test(`${width}px 관리 목록과 수정 폼이 화면을 벗어나지 않는다`, async ({ page }) => {
    await page.setViewportSize({ width, height: 800 })
    await page.route('**/api/v1/admin/rooms**', route => route.fulfill({ json: { content: [room], page: 0, size: 20, totalElements: 1 } }))
    await page.goto('/tests/browser/admin-preview.html')
    await expect(page.getByRole('heading', { name: '스터디룸 관리' })).toBeVisible()
    await expect(page.getByText(room.name)).toBeVisible()
    const fitsViewport = async () => {
      const bounds = await page.evaluate(() => ({ document: document.documentElement.scrollWidth, viewport: window.innerWidth }))
      expect(bounds.document).toBeLessThanOrEqual(bounds.viewport)
    }
    await fitsViewport()
    await page.getByRole('button', { name: `${room.name} 수정` }).click()
    await expect(page.getByRole('heading', { name: '스터디룸 수정' })).toBeVisible()
    await expect(page.getByLabel('이름')).toHaveValue(room.name)
    await expect(page.getByLabel('수용 인원')).toHaveValue('8')
    await fitsViewport()
  })
}
