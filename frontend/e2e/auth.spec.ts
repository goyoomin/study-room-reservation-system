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

test('8자리 세종류 가입·로그인과 긴 약한 암호 차단이 동작한다', async ({ page }) => {
  const email = `password-${randomUUID()}@example.test`
  let submissions = 0
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname.endsWith('/api/v1/auth/signup')) submissions++
  })
  await page.goto('signup')
  await page.getByLabel('이름', { exact: true }).fill('가상회원')
  await page.getByLabel('이메일', { exact: true }).fill(email)
  await page.getByLabel('비밀번호', { exact: true }).fill('Abcdefghijkl')
  await page.getByLabel('비밀번호 확인', { exact: true }).fill('Abcdefghijkl')
  await page.getByRole('button', { name: '회원가입', exact: true }).click()
  await expect(page.getByText(/3종류 이상.*입력해 주세요/)).toBeVisible()
  expect(submissions).toBe(0)
  await page.getByLabel('비밀번호', { exact: true }).fill('Abcdef12')
  await page.getByLabel('비밀번호 확인', { exact: true }).fill('Abcdef12')
  const [created] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/api/v1/auth/signup') && response.request().method() === 'POST'),
    page.getByRole('button', { name: '회원가입', exact: true }).click(),
  ])
  expect(created.status()).toBe(201)
  expect(submissions).toBe(1)
  await expect(page.getByRole('heading', { name: '가입이 완료되었습니다' })).toBeVisible()
  await page.getByRole('link', { name: '로그인하기', exact: true }).click()
  await page.getByLabel('이메일', { exact: true }).fill(email)
  await page.getByLabel('비밀번호', { exact: true }).fill('Abcdef12')
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  await expect(page.getByRole('heading', { name: '내 계정' })).toBeVisible()
  await expect(page.getByText(email, { exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
