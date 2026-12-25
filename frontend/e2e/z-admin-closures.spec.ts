import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { signup, login } from './auth-flows.js'

test('운영자가 제한 시간을 등록하고 확인 후 해제한다', async ({ page }, testInfo) => {
  page.setDefaultTimeout(5000)
  const container = process.env.E2E_DB_CONTAINER ?? '', date = process.env.E2E_AVAILABLE_DATE ?? ''
  if (!/^studyroom-auth-e2e-[a-f0-9]{12}$/.test(container) || !/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('격리된 DB와 날짜가 필요합니다.')
  if (testInfo.project.name === 'mobile') await page.setViewportSize({ width: 320, height: 812 })
  const email = `closure-${randomUUID()}@example.test`
  await signup(page, email)
  execFileSync('docker', ['exec', '-i', container, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'studyroom_e2e', '-d', 'studyroom_e2e'], {
    input: `UPDATE members SET role='ADMIN', security_version=security_version+1 WHERE email='${email}';`, stdio: ['pipe','ignore','pipe'],
  })
  await login(page, email)
  await page.getByRole('link', { name: '운영 제한', exact: true }).click()
  await expect(page.getByRole('heading', { name: '운영 제한 시간', exact: true })).toBeVisible()
  await page.getByLabel('스터디룸', { exact: true }).selectOption({ label: '통합 검증 스터디룸' })
  await page.getByLabel('시작 시각 (한국 시간)').fill(`${date}T17:05`)
  await page.getByLabel('종료 시각 (한국 시간)').fill(`${date}T17:06`)
  const reason = `가상 청소 ${randomUUID().slice(0,8)}`
  await page.getByLabel('제한 사유').fill(reason)
  await page.getByRole('button', { name:'제한 등록' }).click()
  const item = page.getByRole('listitem').filter({ hasText:reason })
  await expect(item).toBeVisible()
  await item.getByRole('button', { name:'제한 해제' }).click()
  await item.getByRole('button', { name:'해제 확인' }).click()
  await expect(item.getByText('해제됨', { exact:true })).toBeVisible()
  const value = execFileSync('docker', ['exec', container, 'psql', '-v','ON_ERROR_STOP=1','-U','studyroom_e2e','-d','studyroom_e2e','-tAc',
    `SELECT status || '|' || (released_by=created_by)::text || '|' || EXTRACT(EPOCH FROM end_at-start_at)::integer::text FROM closures WHERE reason='${reason}';`], { encoding:'utf8' })
  expect(value.trim()).toBe('RELEASED|true|60')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})

test('비로그인 및 일반 회원은 운영 제한 API를 호출할 수 없다', async ({ page }) => {
  const base = process.env.E2E_BASE_URL
  if (!base) throw new Error('격리된 실행 경로가 필요합니다.')
  const api = new URL('api/v1/', base).href
  expect((await page.request.get(api + 'admin/closures')).status()).toBe(401)
  const email = `closure-user-${randomUUID()}@example.test`
  await signup(page, email); await login(page, email)
  expect((await page.request.get(api + 'admin/closures')).status()).toBe(403)
  const csrf = await (await page.request.get(api + 'auth/csrf')).json()
  const response = await page.request.post(api + 'admin/closures', { headers: { 'X-CSRF-TOKEN': csrf.token }, data: { roomId:'9007199254740995', startAt:'2090-01-01T10:00:00+09:00', endAt:'2090-01-01T11:00:00+09:00', reason:'가상' } })
  expect(response.status()).toBe(403)
})
