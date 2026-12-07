import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { signup, login } from './auth-flows.js'

test('가입·로그인·쿠키 보호·새로고침·로그아웃이 주피터 하위 경로에서 동작한다', async ({ page, context }) => {
  const email = `browser-${randomUUID()}@example.test`
  await signup(page, email)
  await page.goto('account')
  await expect(page.getByRole('link', { name: '로그인하기' })).toBeVisible() // 자동로그인 없음
  await login(page, email)
  const cookies = await context.cookies()
  const session = cookies.find(cookie => cookie.name === 'JSESSIONID')
  expect(session?.httpOnly).toBe(true); expect(session?.sameSite).toBe('Lax')
  expect(await page.evaluate(() => document.cookie)).not.toContain('JSESSIONID')
  await page.reload()
  await expect(page.getByText(email, { exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.getByRole('button', { name: '로그아웃', exact: true }).click()
  await expect(page.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
  await page.goto('account')
  await expect(page.getByRole('link', { name: '로그인하기' })).toBeVisible()
})
