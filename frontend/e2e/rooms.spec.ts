import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { signup, login } from './auth-flows.js'

test('공개 룸 목록·상세와 인증 화면이 같은 라우터에서 연결된다', async ({ page }) => {
  const email = `room-flow-${randomUUID()}@example.test`
  await page.goto('./')
  await expect(page.getByRole('heading', { name: '스터디룸 예약', exact: true })).toBeVisible()
  const room = page.getByRole('link', { name: /통합 검증 스터디룸/ })
  await expect(room).toHaveAttribute('href', /rooms\/9007199254740995$/)
  await expect.poll(() => room.locator('img').evaluate(image => image instanceof HTMLImageElement && image.complete && image.naturalWidth > 0)).toBe(true)
  await page.evaluate(() => document.fonts.ready)
  expect(await page.evaluate(() => [...document.fonts].some(font => font.family === 'Pretendard' && font.status === 'loaded'))).toBe(true)
  await room.click()
  await expect(page.getByRole('heading', { name: '통합 검증 스터디룸', exact: true })).toBeVisible()
  await expect(page.getByText('가상 시설 2층', { exact: true })).toBeVisible()
  await page.getByRole('navigation', { name: '계정 메뉴' }).getByRole('link', { name: '로그인', exact: true }).click()
  await expect(page.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
  await signup(page, email)
  await login(page, email)
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await expect(page.getByRole('heading', { name: '스터디룸 예약', exact: true })).toBeVisible()
  await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
  await expect(page.getByRole('heading', { name: '통합 검증 스터디룸', exact: true })).toBeVisible()
  await page.getByRole('navigation', { name: '계정 메뉴' }).getByRole('link', { name: '내 계정', exact: true }).click()
  await expect(page.getByText(email, { exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
