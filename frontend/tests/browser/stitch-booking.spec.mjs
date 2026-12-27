import { expect, test } from '@playwright/test'
import { join } from 'node:path'

const date = '2027-01-05'
const roomId = '9007199254740993'
const createdAt = '2027-01-01T00:00:00Z'
const policy = { timezone: 'Asia/Seoul', businessOpen: '09:00', businessClose: '22:00', slotMinutes: 30,
  minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14 }
const member = { id: '7', name: '가상 이용자', email: 'design@example.test', role: 'USER', createdAt, updatedAt: createdAt }
const room = { id: roomId, name: '오크 룸', location: '2층 201호', capacity: 4, description: '원목 테이블과 집중 조명이 배치된 4인 단독 학습 공간입니다.',
  status: 'ACTIVE', createdAt, updatedAt: createdAt, bookingPolicy: policy, serverNow: '2027-01-04T23:00:00Z' }

for (const width of [320, 390, 1440]) {
  test(`${width}px에서 구간 선택·확인·인원 수정·201 확정 결과가 이어진다`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 })
    const posts = []
    await page.route('**/api/v1/**', async route => {
      const url = new URL(route.request().url())
      if (url.pathname.endsWith('/auth/me')) return route.fulfill({ json: member })
      if (url.pathname.endsWith('/auth/csrf')) return route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', token: 'test-only-csrf' } })
      if (url.pathname.endsWith('/reservations')) {
        const input = route.request().postDataJSON()
        posts.push(input)
        return route.fulfill({ status: 201, json: { ...input, id: '9007199254740999', memberId: member.id, roomName: room.name,
          status: 'ACTIVE', createdAt, updatedAt: createdAt, cancelledAt: null, cancelledBy: null } })
      }
      if (url.pathname.endsWith('/availability')) {
        const day = url.searchParams.get('date')
        const all = Array.from({ length: 26 }, (_, index) => ({
          startAt: new Date(Date.parse(`${day}T00:00:00Z`) + index * 1800000).toISOString(),
          endAt: new Date(Date.parse(`${day}T00:00:00Z`) + (index + 1) * 1800000).toISOString(),
        }))
        const slots = posts.length ? all.filter(slot => Date.parse(slot.endAt) <= Date.parse(posts[0].startAt) || Date.parse(slot.startAt) >= Date.parse(posts[0].endAt)) : all
        return route.fulfill({ json: { roomId, date: day, slots, bookingPolicy: policy, serverNow: room.serverNow } })
      }
      return route.fulfill({ json: room })
    })
    async function capture(name) {
      await page.evaluate(() => document.fonts.ready)
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
      if (process.env.STUDYROOM_DESIGN_EVIDENCE) await page.screenshot({ path: join(process.env.STUDYROOM_DESIGN_EVIDENCE, `booking-${name}-${width}.png`), fullPage: true })
    }
    await page.goto(`/rooms/${roomId}`)
    await expect(page.getByRole('heading', { name: room.name, exact: true })).toBeVisible()
    await page.getByRole('button', { name: '14:00 ~ 14:30 이용 가능', exact: true }).click()
    await page.getByRole('button', { name: '15:30 ~ 16:00 이용 가능', exact: true }).click()
    await expect(page.getByLabel('종료 시간', { exact: true })).toHaveValue(`${date}T07:00:00.000Z`)
    await expect(page.locator('.availability-slots button[aria-pressed=true]')).toHaveCount(4)
    await expect(page.getByText('예약하려면 로그인이 필요합니다.')).toHaveCount(0)
    await page.getByLabel('신청 인원').fill('3')
    await page.evaluate(() => scrollTo(0, 0))
    await capture('selection')
    await page.getByRole('button', { name: '예약 확인', exact: true }).click()
    expect(posts).toHaveLength(0)
    await expect(page.getByRole('heading', { name: '예약 내용 확인', exact: true })).toBeFocused()
    await expect(page.locator('.booking-review-summary').getByText('14:00 ~ 16:00', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: '인원 늘리기' }).click()
    await expect(page.getByLabel('신청 인원')).toHaveValue('4')
    await page.getByRole('button', { name: '인원 줄이기' }).click()
    await expect(page.getByLabel('신청 인원')).toHaveValue('3')
    await capture('confirm')
    await page.getByRole('button', { name: '예약 확정하기', exact: true }).click()
    await expect(page.getByRole('heading', { name: '예약이 확정되었습니다', exact: true })).toBeFocused()
    expect(posts).toHaveLength(1)
    expect(posts[0]).toEqual({ roomId, startAt: `${date}T05:00:00.000Z`, endAt: `${date}T07:00:00.000Z`, attendeeCount: 3 })
    await expect(page.getByText('9007199254740999', { exact: true })).toBeVisible()
    await capture('result')
    await page.getByRole('button', { name: '다른 시간 확인', exact: true }).click()
    await expect(page.getByRole('button', { name: '14:00 ~ 14:30 이용 가능', exact: true })).toHaveCount(0)
    await expect(page.getByRole('button', { name: '16:00 ~ 16:30 이용 가능', exact: true })).toBeVisible()
  })
}
