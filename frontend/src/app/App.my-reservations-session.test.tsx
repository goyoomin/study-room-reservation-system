import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import { MyReservationSessionRoute } from './MyReservationSessionRoute'
import { authApi } from '../features/auth/api'
import { myReservationApi, type MyReservation } from '../features/my-reservations/api'

vi.mock('../features/auth/api', () => ({ authApi: { me: vi.fn() } }))
vi.mock('../features/my-reservations/api', async original => ({ ...await original<typeof import('../features/my-reservations/api')>(),
  myReservationApi: { list: vi.fn(), detail: vi.fn(), cancel: vi.fn() } }))
afterEach(() => { cleanup(); vi.resetAllMocks() })

it('다른 탭에서 계정이 바뀌었을 때 세션 확인 전에 이전 예약을 보여주지 않고 캐시를 제거한다', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const first = { id: '1', name: '회원 하나', email: 'one@example.test', role: 'USER' as const, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z' }
  const next = { id: '2', name: '회원 둘', email: 'two@example.test', role: 'USER' as const, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z' }
  const old: MyReservation = { id: '1', memberId: '1', roomId: '1', roomName: '이전 계정의 예약',
    startAt: '2090-01-01T00:00:00Z', endAt: '2090-01-01T01:00:00Z', attendeeCount: 1, status: 'ACTIVE',
    createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z', cancelledAt: null, cancelledBy: null }
  client.setQueryData(['auth', 'me'], first)
  client.setQueryData(['my-reservations', '1', 0, ''], { content: [old], page: 0, size: 20, totalElements: 1 })
  let finish!: (value: typeof next) => void
  vi.mocked(authApi.me).mockReturnValue(new Promise(resolve => { finish = resolve }))
  vi.mocked(myReservationApi.list).mockResolvedValue({ content: [], page: 0, size: 20, totalElements: 0 })
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/my-reservations']}><Routes>
    <Route path="/my-reservations" element={<MyReservationSessionRoute detail={false} />} />
  </Routes></MemoryRouter></QueryClientProvider>)
  expect(screen.queryByText('이전 계정의 예약')).not.toBeInTheDocument()
  expect(screen.getByRole('status')).toHaveTextContent('계정 정보')
  finish(next)
  expect(await screen.findByText('표시할 예약이 없습니다.')).toBeVisible()
  await waitFor(() => expect(client.getQueryState(['my-reservations', '1', 0, ''])).toBeUndefined())
  expect(myReservationApi.list).toHaveBeenCalledWith(0, '', expect.any(AbortSignal))
})

it('세션이 만료되면 이전 예약 캐시를 제거하고 로그인 안내를 보인다', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(['auth', 'me'], { id: '1', name: '회원 하나', email: 'one@example.test', role: 'USER' })
  client.setQueryData(['my-reservation', '1', '7'], { roomName: '이전 계정의 예약' })
  vi.mocked(authApi.me).mockResolvedValue(null)
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/my-reservations/7']}><Routes>
    <Route path="/my-reservations/:reservationId" element={<MyReservationSessionRoute detail />} />
  </Routes></MemoryRouter></QueryClientProvider>)
  expect(await screen.findByRole('link', { name: '로그인' })).toBeVisible()
  expect(screen.queryByText('이전 계정의 예약')).not.toBeInTheDocument()
  await waitFor(() => expect(client.getQueryState(['my-reservation', '1', '7'])).toBeUndefined())
})
