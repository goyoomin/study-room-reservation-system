import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { signup, login, adminCommand } from './auth-flows.js'

test('별도 관리 프로세스의 승격·회수는 기존 브라우저 세션을 무효화한다', async ({ page }) => {
  const email = `roles-${randomUUID()}@example.test`
  const operator = process.env.E2E_OPERATOR_EMAIL!
  await signup(page, email); await login(page, email)
  const variables = { STUDYROOM_OPERATOR_EMAIL: operator, STUDYROOM_OPERATOR_PASSWORD: process.env.E2E_OPERATOR_PASSWORD!, STUDYROOM_TARGET_EMAIL: email }
  expect(adminCommand('set-role', { ...variables, STUDYROOM_TARGET_ROLE: 'ADMIN' })).toContain('완료')
  await page.goto('account')
  await expect(page.getByRole('link', { name: '로그인하기' })).toBeVisible()
  await login(page, email)
  await expect(page.getByText('운영자', { exact: true })).toBeVisible()
  expect(adminCommand('set-role', { ...variables, STUDYROOM_TARGET_ROLE: 'USER' })).toContain('완료')
  await page.goto('account')
  await expect(page.getByRole('link', { name: '로그인하기' })).toBeVisible()
})
