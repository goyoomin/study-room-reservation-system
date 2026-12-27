import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { signup, login } from './auth-flows.js'

test('운영자 세션으로 룸 등록·수정·비활성화·재활성화', async ({ page }) => {
  const container = process.env.E2E_DB_CONTAINER ?? ''
  if (!/^studyroom-auth-e2e-[a-f0-9]{12}$/.test(container)) throw new Error('격리된 검증 DB가 필요합니다.')
  const email = `admin-${randomUUID()}@example.test`
  const roomName = `관리 룸 ${randomUUID().slice(0, 8)}`
  await signup(page, email)
  // 실행기가 만든 임시 DB의 가상 계정만 승격한다. 실제 운영 계정을 사용하지 않는다.
  execFileSync('docker', ['exec', '-i', container, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'studyroom_e2e', '-d', 'studyroom_e2e'], {
    input: `UPDATE members SET role='ADMIN', security_version=security_version+1 WHERE email='${email}';`, stdio: ['pipe', 'ignore', 'pipe'],
  })
  await login(page, email)
  await page.getByRole('link', { name: '스터디룸 관리' }).click()
  await expect(page.getByRole('heading', { name: '스터디룸 관리' })).toBeVisible()
  await page.getByRole('button', { name: '스터디룸 등록' }).click()
  await page.getByLabel('이름').fill(roomName)
  await page.getByLabel('위치').fill('가상 시설')
  await page.getByLabel('수용 인원').fill('8')
  await page.getByRole('button', { name: '저장' }).click()
  await expect(page.getByText(roomName, { exact: true })).toBeVisible()
  // 같은 QueryClient에서 공개 목록·상세·가용성 캐시를 채운다.
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await page.getByRole('link', { name: new RegExp(roomName) }).click()
  await expect(page.getByRole('heading', { name: '2. 시작 및 종료 시간 선택' })).toBeVisible()
  await expect(page.getByLabel('이용 날짜')).toBeVisible()
  await page.getByRole('link', { name: '스터디룸 관리' }).click()
  await page.getByRole('button', { name: `${roomName} 수정` }).click()
  await page.getByLabel('수용 인원').fill('6')
  await page.getByRole('button', { name: '저장' }).click()
  await expect(page.getByRole('listitem').filter({ hasText: roomName }).getByText(/가상 시설 · 최대 6명/)).toBeVisible()
  await page.getByRole('button', { name: `${roomName} 비활성화` }).click()
  await page.getByRole('button', { name: '변경 확인' }).click()
  await expect(page.getByRole('button', { name: `${roomName} 활성화` })).toBeVisible()
  const hiddenList = page.waitForResponse(response => /\/api\/v1\/rooms(?:\?|$)/.test(response.url()) && response.status() === 200)
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await hiddenList
  await expect(page.getByRole('link', { name: new RegExp(roomName) })).toHaveCount(0)
  await page.getByRole('link', { name: '스터디룸 관리' }).click()
  await page.getByRole('button', { name: `${roomName} 활성화` }).click()
  await page.getByRole('button', { name: '변경 확인' }).click()
  await expect(page.getByRole('button', { name: `${roomName} 비활성화` })).toBeVisible()
  const restoredList = page.waitForResponse(response => /\/api\/v1\/rooms(?:\?|$)/.test(response.url()) && response.status() === 200)
  await page.getByRole('banner').getByRole('link', { name: 'StudyRoom', exact: true }).click()
  await restoredList
  await expect(page.getByRole('link', { name: new RegExp(roomName) })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
