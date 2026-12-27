import { expect, test } from '@playwright/test'
import { join } from 'node:path'

const rooms = [
  { id: '9007199254740993', name: '오크 룸', location: '2층 201호', capacity: 4, description: '원목 테이블과 집중 조명이 배치된 4인 단독 학습 공간입니다.' },
  { id: '9007199254740994', name: '펀 세미나 룸', location: '2층 202호', capacity: 6, description: '서재형 책장과 6인 테이블이 마련된 세미나 및 발표 준비 공간입니다.' },
  { id: '9007199254740995', name: '시더 포커스 부스', location: '3층 301호', capacity: 2, description: '흡음 패널과 스탠드가 갖춰진 조용한 집중 공간입니다.' },
  { id: '9007199254740996', name: '아카이브 룸', location: '3층 302호', capacity: 8, description: '대형 테이블과 화이트보드가 구비된 팀 프로젝트 룸입니다.' },
].map(room => ({ ...room, status: 'ACTIVE', createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z' }))
const bookingPolicy = { timezone: 'Asia/Seoul', businessOpen: '09:00', businessClose: '22:00', slotMinutes: 30,
  minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14 }

for (const width of [320, 390, 1440]) {
  test('Stitch 화면과 로컬 자산·날짜 선택·인증 입력을 ' + width + 'px에서 확인한다', async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 })
    await page.route('**/api/v1/auth/me', route => route.fulfill({ status: 401, json: { code: 'AUTHENTICATION_REQUIRED' } }))
    await page.route('**/api/v1/rooms**', route => {
      const url = new URL(route.request().url())
      if (url.pathname.endsWith('/availability')) {
        const date = url.searchParams.get('date')
        const slots = Array.from({ length: 26 }, (_, index) => ({
          startAt: new Date(Date.parse(date + 'T00:00:00Z') + index * 30 * 60000).toISOString(),
          endAt: new Date(Date.parse(date + 'T00:00:00Z') + (index + 1) * 30 * 60000).toISOString(),
        })).filter((_slot, index) => ![4, 5, 8, 9].includes(index))
        return route.fulfill({ json: { roomId: rooms[0].id, date, bookingPolicy, serverNow: '2026-12-24T23:00:00Z', slots } })
      }
      return route.fulfill({ json: url.pathname.endsWith('/' + rooms[0].id)
        ? { ...rooms[0], bookingPolicy, serverNow: '2026-12-24T23:00:00Z' }
        : { content: rooms, page: 0, size: 20, totalElements: 4 } })
    })
    async function capture(name) {
      await page.evaluate(() => document.fonts.ready)
      await page.evaluate(() => scrollTo(0, 0))
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
      if (process.env.STUDYROOM_DESIGN_EVIDENCE) await page.screenshot({ path: join(process.env.STUDYROOM_DESIGN_EVIDENCE, name + '-' + width + '.png'), fullPage: true })
    }
    await page.goto('/')
    await expect(page.getByRole('heading', { name: '스터디룸 예약', exact: true })).toBeVisible()
    const pictures = page.locator('.room-card-image')
    await expect(pictures).toHaveCount(4)
    await expect.poll(() => pictures.evaluateAll(nodes => nodes.every(node => node.complete && node.naturalWidth > 0))).toBe(true)
    const first = await pictures.nth(0).boundingBox()
    const second = await pictures.nth(1).boundingBox()
    expect(first).not.toBeNull(); expect(second).not.toBeNull()
    expect(first.width / first.height).toBeCloseTo(width > 640 ? 16 / 10 : 2, 1)
    if (width > 640) expect(Math.abs(first.y - second.y)).toBeLessThan(1)
    else expect(second.y).toBeGreaterThan(first.y + first.height)
    await capture('rooms')
    await page.getByRole('link', { name: /오크 룸/ }).click()
    await expect(page.getByRole('heading', { name: '오크 룸', exact: true })).toBeVisible()
    await expect(page.getByText('2026년 12월', { exact: true })).toBeVisible()
    await expect(page.getByText('예약 가능 기간: 2026년 12월 ~ 2027년 1월', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: '2027-01-01 선택' }).click()
    await expect(page.getByLabel('이용 날짜')).toHaveValue('2027-01-01')
    await expect(page.getByText('2027년 1월', { exact: true })).toBeVisible()
    await expect(page.getByText('예약 가능 기간: 2026년 12월 ~ 2027년 1월', { exact: true })).toBeVisible()
    const selected = page.getByRole('button', { name: '10:00 ~ 10:30 이용 가능' })
    await selected.click()
    await selected.hover()
    const contrast = await selected.evaluate(node => {
      const style = getComputedStyle(node)
      const luminance = value => {
        const channels = value.match(/[0-9.]+/g).slice(0, 3).map(Number).map(c => { c /= 255; return c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4 })
        return channels[0] * .2126 + channels[1] * .7152 + channels[2] * .0722
      }
      const a = luminance(style.color), b = luminance(style.backgroundColor)
      return (Math.max(a, b) + .05) / (Math.min(a, b) + .05)
    })
    expect(contrast).toBeGreaterThanOrEqual(4.5)
    const overflowing = await page.locator('.availability-slots button').evaluateAll(nodes => nodes
      .filter(node => node.scrollWidth > node.clientWidth + 1).map(node => node.textContent))
    expect(overflowing, '시간과 상태가 각 슬롯 버튼의 경계 안에 들어가야 합니다.').toEqual([])
    await expect(page.getByText('선택한 시간: 10:00 ~ 10:30')).toBeVisible()
    await capture('room-detail')
    await page.goto('/login')
    await page.getByLabel('이메일', { exact: true }).fill('study@example.test')
    await page.getByLabel('비밀번호', { exact: true }).fill('Test-only-pass')
    await page.getByRole('button', { name: '비밀번호 표시', exact: true }).click()
    await expect(page.getByLabel('비밀번호', { exact: true })).toHaveAttribute('type', 'text')
    await page.getByRole('button', { name: '비밀번호 숨기기', exact: true }).click()
    await capture('login')
    await page.getByRole('navigation', { name: '인증 방식' }).getByRole('link', { name: '회원가입', exact: true }).click()
    await expect(page.getByRole('heading', { name: '회원가입', exact: true })).toBeVisible()
    await expect(page.getByLabel('비밀번호 확인', { exact: true })).toBeVisible()
    await capture('signup')
    const response = await page.request.get('/design/fonts/PretendardVariable.woff2')
    expect(response.status()).toBe(200)
    expect((await response.body()).subarray(0, 4).toString()).toBe('wOF2')
  })
}
