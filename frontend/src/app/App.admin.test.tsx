import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import { useSession } from '../features/auth/session'

vi.mock('../features/auth/session', () => ({ useSession: vi.fn() }))
vi.mock('../features/auth/AuthPages', () => ({ AuthNavigation: () => null, AuthForm: () => null, AccountPage: () => null }))
vi.mock('../features/admin/rooms/RoomAdminPage', () => ({ RoomAdminPage: () => <p>관리 화면 내용</p> }))

afterEach(() => { cleanup(); vi.resetAllMocks() })
function show(data: unknown, extra: Record<string, unknown> = {}) {
  vi.mocked(useSession).mockReturnValue({ data, isPending: false, isError: false, ...extra } as ReturnType<typeof useSession>)
  render(<MemoryRouter initialEntries={['/admin/rooms']}><App /></MemoryRouter>)
}
describe('운영자 룸 경로', () => {
  it('운영자에게 관리 화면을 표시한다', () => {
    show({ id: '1', role: 'ADMIN' })
    expect(screen.getByText('관리 화면 내용')).toBeVisible()
  })
  it('일반 회원에게 권한 안내를 표시한다', () => {
    show({ id: '2', role: 'USER' })
    expect(screen.getByRole('alert')).toHaveTextContent('운영자 권한')
    expect(screen.queryByText('관리 화면 내용')).not.toBeInTheDocument()
  })
  it('비로그인 사용자에게 로그인 경로를 제공한다', () => {
    show(null)
    expect(screen.getByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login')
    expect(screen.queryByText('관리 화면 내용')).not.toBeInTheDocument()
  })
  it('세션 확인 중에는 관리 화면을 열지 않는다', () => {
    show(undefined, { isPending: true })
    expect(screen.getByRole('status')).toHaveTextContent('계정 정보')
    expect(screen.queryByText('관리 화면 내용')).not.toBeInTheDocument()
  })
})
