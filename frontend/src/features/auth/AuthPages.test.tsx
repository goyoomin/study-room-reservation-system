import { render, screen, fireEvent, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthForm, AccountPage, AuthNavigation } from './AuthPages'
import { authApi, AuthApiError } from './api'
import { memberKey } from './session'

vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), authApi: { login: vi.fn(), signup: vi.fn(), me: vi.fn(), logout: vi.fn() } }))
const member = { id: '1', name: '가상회원', email: 'member@example.test', role: 'USER' as const, createdAt: '2026-12-07T00:00:00Z', updatedAt: '2026-12-07T00:00:00Z' }
function setup(ui: React.ReactNode, data?: typeof member) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  if (data) client.setQueryData(memberKey, data)
  render(<QueryClientProvider client={client}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>)
  return client
}
function fill(label: string, value: string) { fireEvent.change(screen.getByLabelText(label), { target: { value } }) }
beforeEach(() => { vi.resetAllMocks(); vi.mocked(authApi.me).mockResolvedValue(null) })

it.each(['/', '/admin/reservations'])('운영자 메뉴에서 운영 제한으로 이동한다 (%s)', async pathname => {
  const admin = { ...member, role: 'ADMIN' as const }
  vi.mocked(authApi.me).mockResolvedValue(admin)
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(memberKey, admin)
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[pathname]}><AuthNavigation /></MemoryRouter></QueryClientProvider>)
  const menu = within(screen.getByRole('navigation', { name: '계정 메뉴' }))
  expect(await menu.findByRole('link', { name: '운영 제한' })).toHaveAttribute('href', '/admin/closures')
  if (pathname === '/admin/reservations') {
    expect(menu.getByRole('link', { name: '이용자 화면으로' })).toHaveAttribute('href', '/')
  } else {
    expect(menu.getByRole('link', { name: '예약 현황' })).toHaveAttribute('href', '/admin/reservations')
    expect(menu.getByRole('link', { name: '스터디룸 관리' })).toHaveAttribute('href', '/admin/rooms')
  }
})

describe('인증 화면', () => {
  it('비밀번호 보기 전환은 입력을 보존하고 로그인 요청을 보내지 않는다', () => {
    setup(<AuthForm mode="login" />)
    fill('비밀번호', 'Test-only-pass')
    const input = screen.getByLabelText('비밀번호')
    expect(input).toHaveAttribute('type', 'password')
    fireEvent.click(screen.getByRole('button', { name: '비밀번호 표시' }))
    expect(input).toHaveAttribute('type', 'text')
    expect(input).toHaveValue('Test-only-pass')
    fireEvent.click(screen.getByRole('button', { name: '비밀번호 숨기기' }))
    expect(input).toHaveAttribute('type', 'password')
    expect(authApi.login).not.toHaveBeenCalled()
  })
  it('가입 폼의 라벨·확인 암호·UTF8 바이트 검증을 제공한다', async () => {
    setup(<AuthForm mode="signup" />)
    fill('이름', '가상회원'); fill('이메일', 'member@example.test'); fill('비밀번호', '가'.repeat(25)); fill('비밀번호 확인', '가'.repeat(25))
    fireEvent.click(screen.getByRole('button', { name: '회원가입' }))
    expect(await screen.findByText(/8자 이상.*UTF-8 72바이트 이하로 입력/)).toBeVisible()
    expect(authApi.signup).not.toHaveBeenCalled()
    fill('비밀번호', 'Test-only-pass'); fill('비밀번호 확인', 'different-pass')
    fireEvent.click(screen.getByRole('button', { name: '회원가입' }))
    expect(await screen.findByText('비밀번호가 일치하지 않습니다.')).toBeVisible()
  })
  it('12자리 약한 암호는 요청을 차단하고8자리 세종류 암호는 원문으로 전송한다', async () => {
    vi.mocked(authApi.signup).mockResolvedValue(member)
    setup(<AuthForm mode="signup" />)
    fill('이름', '가상회원'); fill('이메일', member.email)
    fill('비밀번호', 'Abcdefghijkl'); fill('비밀번호 확인', 'Abcdefghijkl')
    fireEvent.click(screen.getByRole('button', { name: '회원가입' }))
    expect(await screen.findByText(/3종류 이상.*입력해 주세요/)).toBeVisible()
    expect(authApi.signup).not.toHaveBeenCalled()
    fill('비밀번호', 'Abcdef12'); fill('비밀번호 확인', 'Abcdef12')
    fireEvent.click(screen.getByRole('button', { name: '회원가입' }))
    expect(await screen.findByRole('heading', { name: '가입이 완료되었습니다' })).toBeVisible()
    expect(authApi.signup).toHaveBeenCalledWith(expect.objectContaining({ password: 'Abcdef12', passwordConfirmation: 'Abcdef12' }))
    expect(authApi.signup).toHaveBeenCalledTimes(1)
  })
  it('가입 성공 후 자동 로그인 없이 로그인 링크를 제공하고 암호 입력을 지운다', async () => {
    vi.mocked(authApi.signup).mockResolvedValue(member)
    setup(<AuthForm mode="signup" />)
    fill('이름', '\t가상회원\u3000'); fill('이메일', ' MEMBER@EXAMPLE.TEST '); fill('비밀번호', 'Test-only-pass'); fill('비밀번호 확인', 'Test-only-pass')
    fireEvent.click(screen.getByRole('button', { name: '회원가입' }))
    expect(await screen.findByRole('heading', { name: '가입이 완료되었습니다' })).toBeVisible()
    expect(screen.getByRole('link', { name: '로그인하기' })).toHaveAttribute('href', '/login')
    expect(authApi.signup).toHaveBeenCalledWith({ name: '가상회원', email: 'MEMBER@EXAMPLE.TEST', password: 'Test-only-pass', passwordConfirmation: 'Test-only-pass' })
    expect(authApi.login).not.toHaveBeenCalled()
    expect(screen.queryByLabelText('비밀번호')).not.toBeInTheDocument()
  })
  it('로그인 제출 중 중복 클릭을 막고 429 재시도 시간을 안내한다', async () => {
    let reject!: (error: Error) => void
    vi.mocked(authApi.login).mockReturnValue(new Promise((_resolve, fail) => { reject = fail }))
    setup(<AuthForm mode="login" />)
    fill('이메일', member.email); fill('비밀번호', 'Test-only-pass')
    fireEvent.click(screen.getByRole('button', { name: '로그인' }))
    expect(await screen.findByRole('button', { name: '처리 중…' })).toBeDisabled()
    reject(new AuthApiError(429, 'RATE_LIMIT_EXCEEDED', [], 12))
    expect(await screen.findByRole('alert')).toHaveTextContent('12초 후')
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled()
  })
  it('로그인 성공 시 이전 사용자 캐시를 제거하고 현재 회원만 보관한다', async () => {
    vi.mocked(authApi.login).mockResolvedValue(member)
    const client=setup(<><AuthNavigation /><AuthForm mode="login" /></>)
    const menu = within(screen.getByRole('navigation', { name: '계정 메뉴' }))
    expect(await menu.findByRole('link', { name: '로그인' })).toBeVisible()
    client.setQueryData(['reservations', 'private'], ['이전 회원 예약'])
    fill('이메일', member.email); fill('비밀번호', 'Test-only-pass')
    fireEvent.click(screen.getByRole('button', { name: '로그인' }))
    await waitFor(() => expect(client.getQueryData(memberKey)).toEqual(member))
    expect(await menu.findByRole('link', { name: '내 계정' })).toBeVisible()
    expect(client.getQueryData(['reservations', 'private'])).toBeUndefined()
  })
  it('세션 조회 장애와 비로그인을 구분하고 수동 재시도를 제공한다', async () => {
    vi.mocked(authApi.me).mockRejectedValueOnce(new AuthApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE')).mockResolvedValueOnce(null)
    setup(<AccountPage />)
    expect(await screen.findByRole('alert')).toHaveTextContent('잠시 후')
    fireEvent.click(screen.getByRole('button', { name: '다시 확인' }))
    expect(await screen.findByRole('link', { name: '로그인하기' })).toBeVisible()
  })
  it('로그아웃 성공 시 회원·예약 캐시를 제거한다', async () => {
    vi.mocked(authApi.me).mockResolvedValue(member); vi.mocked(authApi.logout).mockResolvedValue(undefined)
    const client=setup(<><AuthNavigation /><AccountPage /></>, member)
    client.setQueryData(['reservations', 'private'], ['개인 예약'])
    fireEvent.click(await screen.findByRole('button', { name: '로그아웃' }))
    await waitFor(() => expect(authApi.logout).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(client.getQueryData(memberKey)).toBeNull())
    expect(await within(screen.getByRole('navigation', { name: '계정 메뉴' })).findByRole('link', { name: '스터디룸 목록으로' })).toHaveAttribute('href', '/')
    expect(client.getQueryData(['reservations', 'private'])).toBeUndefined()
  })
})
