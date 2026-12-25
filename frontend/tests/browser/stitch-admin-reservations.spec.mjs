import { expect, test } from '@playwright/test'
import { join } from 'node:path'

const createdAt = '2027-01-01T00:00:00Z'
const admin = { id: '1', name: '가상 운영자', email: 'admin@example.test', role: 'ADMIN', createdAt, updatedAt: createdAt }
const original = { id: '9007199254741001', memberId: '5', roomId: '9007199254740993', roomName: '메이플 스튜디오', memberName: '가상예약자', startAt: '2027-01-05T01:00:00Z', endAt: '2027-01-05T03:00:00Z', attendeeCount: 2, status: 'ACTIVE', createdAt, updatedAt: createdAt, cancelledAt: null, cancelledBy: null }
const rows = [original, { ...original, id: '9007199254741002', roomName: '오크 룸', attendeeCount: 3 }, { ...original, id: '9007199254741003', roomName: '아카이브 룸', attendeeCount: 6, status: 'CANCELLED', cancelledAt: '2027-01-02T06:30:00Z', cancelledBy: '5' }, { ...original, id: '9007199254741004', roomName: '펀 세미나 룸', attendeeCount: 5 }]

for (const width of [320, 375, 1440]) {
  test(`${width}px 운영 현황은 키보드 상세·닫기·초기화와 실제 응답 정보를 유지한다`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 })
    const searches = []
    await page.route('**/api/v1/**', async route => {
      const url = new URL(route.request().url())
      if (url.pathname.endsWith('/auth/me')) return route.fulfill({ json: admin })
      if (url.pathname.endsWith('/admin/reservations')) {
        searches.push(Object.fromEntries(url.searchParams))
        return route.fulfill({ json: { content: rows, page: Number(url.searchParams.get('page')), size: Number(url.searchParams.get('size')), totalElements: 21 } })
      }
      throw new Error(`예상하지 않은 테스트 요청: ${url.pathname}`)
    })
    async function capture(name) {
      await page.evaluate(() => document.fonts.ready)
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
      if (process.env.STUDYROOM_DESIGN_EVIDENCE) await page.screenshot({ path: join(process.env.STUDYROOM_DESIGN_EVIDENCE, `admin-${name}-${width}.png`), fullPage: true })
    }
    await page.goto('/admin/reservations')
    await expect(page.locator('.reservation-results > li')).toHaveCount(4)
    await expect(page.getByRole('navigation', { name: '운영 메뉴' }).getByRole('link', { name: '룸 관리' })).toHaveAttribute('href', '/admin/rooms')
    const searchButton = page.getByRole('button', { name: '검색', exact: true })
    await searchButton.hover()
    const contrast = await searchButton.evaluate(el => {
      const style = getComputedStyle(el)
      function luminance(rgb) {
        const channels = rgb.match(/[0-9.]+/g).slice(0,3).map(Number).map(c => c / 255).map(c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4)
        return channels[0] * .2126 + channels[1] * .7152 + channels[2] * .0722
      }
      const a = luminance(style.color), b = luminance(style.backgroundColor)
      return (Math.max(a,b) + .05) / (Math.min(a,b) + .05)
    })
    expect(contrast).toBeGreaterThanOrEqual(4.5)
    await capture('list')
    const trigger = page.getByRole('button', { name: '상세보기', exact: true }).first()
    await trigger.focus(); await trigger.press('Enter')
    const dialog = page.getByRole('dialog', { name: '예약 상세 정보' })
    await expect(page.locator('dialog:modal')).toBeVisible()
    await expect(dialog.getByText(original.id, { exact: true })).toBeVisible()
    await expect(dialog.getByText(original.memberName, { exact: true })).toBeVisible()
    expect(await dialog.innerText()).not.toContain('@')
    expect(await dialog.innerText()).not.toContain('최대 인원')
    for (let index = 0; index < 5; index++) {
      await page.keyboard.press('Tab')
      expect(await page.evaluate(() => !!document.activeElement?.closest('dialog'))).toBe(true)
    }
    await capture('detail')
    await page.keyboard.press('Escape'); await expect(dialog).not.toBeVisible(); await expect(trigger).toBeFocused()
    await trigger.click(); await expect(dialog).toBeVisible()
    await dialog.locator('.reservation-detail-header').click({ position: { x: 10, y: 10 } })
    await expect(dialog).toBeVisible()
    const box = await dialog.boundingBox()
    await page.mouse.click(box.x > 10 ? 5 : 10, box.x > 10 ? 100 : Math.max(1, box.y - 10))
    await expect(dialog).not.toBeVisible()
    await page.getByRole('button', { name: '다음', exact: true }).click()
    await expect(page.getByText('2 페이지', { exact: true })).toBeVisible()
    await page.getByLabel('룸 번호', { exact: true }).fill('999')
    await page.getByRole('button', { name: '초기화', exact: true }).click()
    await expect(page.getByText('1 페이지', { exact: true })).toBeVisible()
    await expect(page.getByLabel('룸 번호', { exact: true })).toHaveValue('')
    await expect.poll(() => searches.at(-1)).toEqual({ sort: 'startAt,asc', page: '0', size: '20' })
  })
}

test('유효 최대 길이와 재조회·401에서도 가로 넘침과 이전 상세 노출이 없다', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 900 })
  let result = 200
  const long = { ...original, roomName: '가'.repeat(50), memberName: '나'.repeat(50) }
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url())
    if (url.pathname.endsWith('/auth/me')) return route.fulfill({ json: result === 401 ? null : admin, status: result === 401 ? 401 : 200 })
    return route.fulfill({ status: result, json: result === 200 ? { content: [long], page: 0, size: 20, totalElements: 1 } : { status: 401 } })
  })
  await page.goto('/admin/reservations')
  await expect(page.getByRole('button', { name: '상세보기' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.getByRole('button', { name: '상세보기' }).click()
  await expect(page.getByRole('dialog')).toBeVisible()
  const geometry = await page.locator('dialog').evaluate(el => ({ width: el.clientWidth, scroll: el.scrollWidth }))
  expect(geometry.scroll).toBeLessThanOrEqual(geometry.width)
  await page.keyboard.press('Escape')
  result = 401
  await page.getByRole('button', { name: '검색', exact: true }).click()
  await expect(page.getByRole('link', { name: '로그인하기' })).toBeVisible()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByText(long.memberName)).toHaveCount(0)
})


test('태블릿 폭에서 기존 ADMIN 공통 메뉴가 화면을 벗어나지 않는다', async ({page}) => {
  await page.route('**/api/v1/auth/me', route => route.fulfill({json:{...admin,name:'가'.repeat(50)}}))
  for (const width of [641,768,960]) {
    await page.setViewportSize({width,height:900})
    await page.goto('/account')
    await expect(page.getByRole('link',{name:'내 예약',exact:true})).toBeVisible()
    await expect(page.getByRole('link',{name:'스터디룸 관리',exact:true})).toBeVisible()
    await expect(page.getByRole('link',{name:'예약 현황',exact:true})).toBeVisible()
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
  }
})
