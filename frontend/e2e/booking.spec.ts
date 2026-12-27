import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { signup, login } from './auth-flows.js'

test('가입·시간 선택·예약 확정과 중복 거절 후 가용 시간 갱신을 확인한다', async ({ page }, testInfo) => {
  const date = testInfo.project.name === 'mobile' ? process.env.E2E_BOOKING_DATE_MOBILE : process.env.E2E_BOOKING_DATE_DESKTOP
  if (!date) throw new Error('격리된 예약 날짜 fixture가 필요합니다.')
  if (testInfo.project.name === 'mobile') await page.setViewportSize({ width: 375, height: 812 })
  const email = `booking-${randomUUID()}@example.test`
  await signup(page, email); await login(page, email)
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await page.getByRole('link', { name: /예약 검증 전용룸/ }).click()
  await page.getByLabel('이용 날짜').fill(date)
  await page.getByRole('button', { name: '14:00 ~ 14:30 이용 가능' }).click()
  await page.getByLabel('종료 시간', { exact: true }).selectOption(`${date}T06:00:00Z`)
  await page.getByLabel('신청 인원').fill('3')
  await page.getByRole('button', { name: '예약 확인', exact: true }).click()
  await expect(page.getByRole('heading', { name: '예약 내용 확인', exact: true })).toBeFocused()
  const saved = page.waitForResponse(value => value.url().endsWith('/api/v1/reservations') && value.request().method() === 'POST')
  await page.getByRole('button', { name: '예약 확정하기', exact: true }).click()
  const response = await saved
  expect(response.status()).toBe(201)
  const reservation = await response.json()
  expect(reservation.roomId).toBe('9007199254740996')
  expect(reservation.startAt).toBe(`${date}T05:00:00Z`)
  expect(reservation.endAt).toBe(`${date}T06:00:00Z`)
  expect(reservation.attendeeCount).toBe(3)
  expect(reservation.id).toMatch(/^[1-9][0-9]*$/)
  await expect(page.getByRole('heading', { name: '예약이 확정되었습니다' })).toBeFocused()
  await expect(page.getByText(reservation.id, { exact: true })).toBeVisible()
  const api = new URL('api/v1/', process.env.E2E_BASE_URL!).href
  const csrf = await (await page.request.get(api + 'auth/csrf')).json()
  const duplicate = await page.request.post(api + 'reservations', { headers: { 'X-CSRF-TOKEN': csrf.token },
    data: { roomId: reservation.roomId, startAt: reservation.startAt, endAt: reservation.endAt, attendeeCount: 3 } })
  expect(duplicate.status()).toBe(409)
  expect((await duplicate.json()).code).toBe('RESERVATION_CONFLICT')
  await page.getByRole('button', { name: '다른 시간 확인' }).click()
  await page.getByLabel('이용 날짜').fill(date)
  await expect(page.getByRole('button', { name: '15:00 ~ 15:30 이용 가능' })).toBeVisible()
  await expect(page.getByRole('button', { name: '14:00 ~ 14:30 이용 가능' })).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
