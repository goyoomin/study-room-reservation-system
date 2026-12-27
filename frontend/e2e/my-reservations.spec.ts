import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { signup, login } from './auth-flows.js'

test('로그인 후 내 예약을 확인하고 취소한다', async ({ page }, testInfo) => {
  const container = process.env.E2E_DB_CONTAINER ?? ''
  const date = process.env.E2E_AVAILABLE_DATE ?? ''
  if (!/^studyroom-auth-e2e-[a-f0-9]{12}$/.test(container) || !/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('격리된 가상 DB가 필요합니다.')
  if (testInfo.project.name === 'mobile') await page.setViewportSize({ width: 320, height: 812 })
  const email = `mine-${randomUUID()}@example.test`
  await signup(page, email)
  const hour = testInfo.project.name === 'mobile' ? '13' : '11'
  // 실행기가 생성한 임시 DB에 해당 가상 회원의 예약만 생성한다. 실제 생성 API 검증은 별도다.
  const seed = `INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) SELECT id,9007199254740995,'${date}T${hour}:00:00+09:00','${date}T${hour}:30:00+09:00',2,'ACTIVE' FROM members WHERE email='${email}';`
  const args = ['exec', '-i', container, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'studyroom_e2e', '-d', 'studyroom_e2e']
  expect(execFileSync('docker', args, { input: seed, encoding: 'utf8' })).toContain('INSERT 0 1')
  await login(page, email)
  await page.getByRole('link', { name: '내 예약', exact: true }).click()
  await expect(page.getByRole('heading', { name: '내 예약' })).toBeVisible()
  await page.getByRole('link', { name: /통합 검증 스터디룸/ }).click()
  await expect(page.getByRole('heading', { name: '예약 상세' })).toBeVisible()
  await expect(page.getByText('예약됨', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '예약 취소', exact: true }).click()
  await page.getByRole('button', { name: '취소 확인' }).click()
  await expect(page.getByText('취소됨', { exact: true })).toBeVisible()
  const result = execFileSync('docker', ['exec', container, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'studyroom_e2e', '-d', 'studyroom_e2e', '-tAc',
    `SELECT r.status FROM reservations r JOIN members m ON m.id=r.member_id WHERE m.email='${email}';`], { encoding: 'utf8' })
  expect(result.trim()).toBe('CANCELLED')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
