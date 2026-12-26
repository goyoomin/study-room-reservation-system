import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { signup, login } from './auth-flows.js'

test('생성·내 예약·취소·운영 현황 재진입에서 같은 세션의 목록이 갱신된다', async ({ page }) => {
  const container = process.env.E2E_DB_CONTAINER ?? ''
  const date = process.env.E2E_AVAILABLE_DATE ?? ''
  if (!/^studyroom-auth-e2e-[a-f0-9]{12}$/.test(container) || !/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('격리된 가상 DB가 필요합니다.')
  const email = `navigation-${randomUUID()}@example.test`
  await signup(page, email)
  execFileSync('docker', ['exec', '-i', container, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'studyroom_e2e', '-d', 'studyroom_e2e'], {
    input: `UPDATE members SET role='ADMIN',security_version=security_version+1 WHERE email='${email}';`, stdio: ['pipe', 'ignore', 'pipe'],
  })
  await login(page, email)
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await expect(page.getByText('표시할 예약이 없습니다.')).toBeVisible()
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
  await page.getByLabel('이용 날짜').fill(date)
  await page.getByRole('button', { name: '09:00 ~ 09:30 이용 가능', exact: true }).click()
  await page.getByRole('button', { name: '예약 확인', exact: true }).click()
  const saved = page.waitForResponse(response => response.url().endsWith('/api/v1/reservations') && response.request().method() === 'POST')
  await page.getByRole('button', { name: '예약 확정하기', exact: true }).click()
  const response = await saved
  expect(response.status()).toBe(201)
  const reservation = await response.json()
  await expect(page.getByRole('heading', { name: '예약이 확정되었습니다' })).toBeVisible()
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await expect(page.getByRole('link', { name: /통합 검증 스터디룸/ })).toBeVisible()
  await page.getByRole('link', { name: '예약 현황', exact: true }).click()
  const row = page.locator('.reservation-results > li').filter({ has: page.getByText(reservation.id, { exact: true }) })
  await expect(row.locator('.reservation-status')).toHaveText('활성')
  await page.getByRole('link', { name: '이용자 화면으로', exact: true }).click()
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
  await page.getByRole('button', { name: '예약 취소', exact: true }).click()
  await page.getByRole('button', { name: '취소 확인', exact: true }).click()
  await expect(page.getByText('취소됨', { exact: true })).toBeVisible()
  await page.getByRole('link', { name: '예약 현황', exact: true }).click()
  await expect(row.locator('.reservation-status')).toHaveText('취소')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})

test('같은 세션에서 생성·내 예약·취소 후 가용 시간이 복원된다', async ({ page }) => {
  const date = process.env.E2E_AVAILABLE_DATE ?? ''
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('격리된 가상 예약 날짜가 필요합니다.')
  const email = `navigation-${randomUUID()}@example.test`
  await signup(page, email); await login(page, email)
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await expect(page.getByText('표시할 예약이 없습니다.')).toBeVisible()
  await expect(page.getByRole('link', { name: '스터디룸 관리', exact: true })).toHaveCount(0)
  async function openRoom() {
    await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
    await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
    await page.getByLabel('이용 날짜').fill(date)
  }
  await openRoom()
  await page.getByRole('button', { name: '09:00 ~ 09:30 이용 가능', exact: true }).click()
  await page.getByRole('button', { name: '예약 확인', exact: true }).click()
  const saved = page.waitForResponse(response => response.url().endsWith('/api/v1/reservations') && response.request().method() === 'POST')
  await page.getByRole('button', { name: '예약 확정하기', exact: true }).click()
  const response = await saved
  expect(response.status()).toBe(201)
  const reservation = await response.json()
  await expect(page.getByRole('heading', { name: '예약이 확정되었습니다' })).toBeVisible()
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
  await expect(page.getByText('예약됨', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '예약 취소', exact: true }).click()
  await page.getByRole('button', { name: '취소 확인', exact: true }).click()
  await expect(page.getByText('취소됨', { exact: true })).toBeVisible()
  const cancelled = await page.request.get(`api/v1/reservations/${reservation.id}`)
  expect(cancelled.status()).toBe(200)
  expect((await cancelled.json()).status).toBe('CANCELLED')
  await openRoom()
  await expect(page.getByRole('button', { name: '09:00 ~ 09:30 이용 가능', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
