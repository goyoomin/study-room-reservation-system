import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, expect, it, vi } from 'vitest'
import { App, AdminClosuresRoute } from './App'
import { authApi } from '../features/auth/api'
vi.mock('../features/auth/AuthPages', () => ({ AuthNavigation: () => null, AuthForm: () => null, AccountPage: () => null }))
vi.mock('../features/admin/closures/ClosuresPage', () => ({ ClosuresPage: () => <p>제한 화면 내용</p> }))
vi.mock('../features/auth/api', () => ({ authApi: { me: vi.fn() } }))
afterEach(() => { cleanup(); vi.resetAllMocks() })
function show() { render(<MemoryRouter initialEntries={['/admin/closures']}><App /></MemoryRouter>) }
it('서버 세션 확인 전에는 운영 제한 내용을 표시하지 않는다', async () => {
  let finish!: (value: null) => void
  vi.mocked(authApi.me).mockReturnValue(new Promise(resolve => { finish = resolve }))
  show(); expect(screen.getByRole('status')).toHaveTextContent('계정 정보'); expect(screen.queryByText('제한 화면 내용')).not.toBeInTheDocument()
  finish(null); expect(await screen.findByRole('link',{ name:'로그인' })).toBeVisible(); expect(screen.queryByText('제한 화면 내용')).not.toBeInTheDocument()
})
it('일반 회원은 운영 제한 화면을 볼 수 없다', async () => {
  vi.mocked(authApi.me).mockResolvedValue({ id:'1', name:'가상', email:'fake@example.test', role:'USER', createdAt:'2026-01-01T00:00:00Z', updatedAt:'2026-01-01T00:00:00Z' })
  show(); expect(await screen.findByRole('alert')).toHaveTextContent('운영자 권한'); expect(screen.queryByText('제한 화면 내용')).not.toBeInTheDocument()
})

it('다른 탭에서 운영자 권한이 바뀌면 검증 전 제한 내용을 숨기고 이전 캐시를 제거한다', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const previous = { id:'1', name:'이전 관리자', email:'one@example.test', role:'ADMIN' as const, createdAt:'2026-01-01T00:00:00Z', updatedAt:'2026-01-01T00:00:00Z' }
  const current = { ...previous, id:'2', role:'USER' as const }
  client.setQueryData(['auth','me'], previous)
  client.setQueryData(['admin-closures','1',0,''], { content:[{ reason:'이전 계정의 제한' }] })
  let finish!: (value: typeof current) => void
  vi.mocked(authApi.me).mockReturnValue(new Promise(resolve => { finish = resolve }))
  render(<QueryClientProvider client={client}><MemoryRouter><AdminClosuresRoute /></MemoryRouter></QueryClientProvider>)
  expect(screen.getByRole('status')).toHaveTextContent('계정 정보')
  expect(screen.queryByText('제한 화면 내용')).not.toBeInTheDocument()
  finish(current)
  expect(await screen.findByRole('alert')).toHaveTextContent('운영자 권한')
  await waitFor(() => expect(client.getQueryState(['admin-closures','1',0,''])).toBeUndefined())
})
