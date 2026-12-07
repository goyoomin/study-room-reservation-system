import { expect, type Page } from '@playwright/test'
import { execFileSync } from 'node:child_process'

export const password = 'E2e-only-pass-2026!'
export async function signup(page: Page, email: string) {
  await page.goto('signup')
  await page.getByLabel('이름', { exact: true }).fill('가상회원')
  await page.getByLabel('이메일', { exact: true }).fill(email)
  await page.getByLabel('비밀번호', { exact: true }).fill(password)
  await page.getByLabel('비밀번호 확인', { exact: true }).fill(password)
  await page.getByRole('button', { name: '회원가입', exact: true }).click()
  await expect(page.getByRole('heading', { name: '가입이 완료되었습니다' })).toBeVisible()
}
export async function login(page: Page, email: string) {
  await page.goto('login')
  await page.getByLabel('이메일').fill(email)
  await page.getByLabel('비밀번호', { exact: true }).fill(password)
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  await expect(page.getByRole('heading', { name: '내 계정' })).toBeVisible()
  await expect(page.getByText(email, { exact: true })).toBeVisible()
}
export function adminCommand(command: string, variables: Record<string, string>) {
  if (!process.env.E2E_JAR) throw new Error('격리된 실행 JAR이 필요합니다.')
  return execFileSync('java', ['-Dloader.main=com.studyroom.auth.AccountAdminCommand', '-cp', process.env.E2E_JAR,
    'org.springframework.boot.loader.launch.PropertiesLauncher', command], {
    env: { ...process.env, ...variables }, timeout: 30_000, stdio: ['ignore', 'pipe', 'pipe'],
  }).toString()
}
