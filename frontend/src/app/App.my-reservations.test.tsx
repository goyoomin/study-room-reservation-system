import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import { App } from './App'
import { useVerifiedSession } from '../features/auth/session'

vi.mock('../features/auth/session', () => ({ useVerifiedSession: vi.fn() }))
vi.mock('../features/auth/AuthPages', () => ({ AuthNavigation: () => null, AuthForm: () => null, AccountPage: () => null }))
vi.mock('../features/my-reservations/MyReservations', () => ({ MyReservationsPage: () => <p>본인 목록</p>, MyReservationDetailPage: () => <p>본인 상세</p> }))
afterEach(() => { cleanup(); vi.resetAllMocks() })
it('비로그인 상태에서 내 예약을 열면 로그인 안내를 보인다', () => {
  vi.mocked(useVerifiedSession).mockReturnValue({ data: null, isPending: false, isError: false } as ReturnType<typeof useVerifiedSession>)
  render(<MemoryRouter initialEntries={['/my-reservations']}><App /></MemoryRouter>)
  expect(screen.getByRole('link', { name: '로그인' })).toBeVisible()
  expect(screen.queryByText('본인 목록')).not.toBeInTheDocument()
})
it('로그인한 회원의 예약 상세 경로를 연다', () => {
  vi.mocked(useVerifiedSession).mockReturnValue({ data: { id: '1', role: 'USER' }, isPending: false, isError: false } as ReturnType<typeof useVerifiedSession>)
  render(<MemoryRouter initialEntries={['/my-reservations/1']}><App /></MemoryRouter>)
  expect(screen.getByText('본인 상세')).toBeVisible()
})
