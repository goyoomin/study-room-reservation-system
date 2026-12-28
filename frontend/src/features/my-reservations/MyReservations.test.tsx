import '@testing-library/jest-dom/vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MyReservationDetailPage, MyReservationsPage } from './MyReservations'
import { createMyReservationApi, MyReservationApiError, myReservationApi, type MyReservation } from './api'

vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(),
  myReservationApi: { list: vi.fn(), detail: vi.fn(), cancel: vi.fn() } }))
const reservation: MyReservation = { id: '9007199254740993', memberId: '1', roomId: '2', roomName: '가상 룸',
  startAt: '2090-01-01T01:00:00Z', endAt: '2090-01-01T02:00:00Z', attendeeCount: 3, status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z', cancelledAt: null, cancelledBy: null }
const cancelled: MyReservation = { ...reservation, status: 'CANCELLED', cancelledAt: '2026-01-01T01:00:00Z', cancelledBy: '1' }
function setup(path = '/my-reservations') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[path]}><Routes>
    <Route path="/my-reservations" element={<MyReservationsPage memberId="1" />} />
    <Route path="/my-reservations/:reservationId" element={<MyReservationDetailPage memberId="1" />} />
  </Routes></MemoryRouter></QueryClientProvider>)
  return client
}
beforeEach(() => { vi.resetAllMocks(); vi.mocked(myReservationApi.list).mockResolvedValue({ content: [reservation], page: 0, size: 20, totalElements: 1 }); vi.mocked(myReservationApi.detail).mockResolvedValue(reservation) })
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

describe('내 예약 화면', () => {
  it('본인 목록에서 큰 식별자의 상세를 열고 상태를 표시한다', async () => {
    setup()
    const link = await screen.findByRole('link', { name: /가상 룸/ })
    expect(link).toHaveAttribute('href', '/my-reservations/9007199254740993')
    expect(link).toHaveTextContent('예약됨')
    fireEvent.click(link)
    expect(await screen.findByRole('heading', { name: '예약 상세' })).toBeVisible()
    expect(await screen.findByText('가상 룸')).toBeVisible()
  })
  it('빈 목록과 오류 후 재시도를 제공한다', async () => {
    vi.mocked(myReservationApi.list).mockRejectedValueOnce(new MyReservationApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE'))
      .mockResolvedValueOnce({ content: [], page: 0, size: 20, totalElements: 0 })
    setup()
    expect(await screen.findByRole('alert')).toHaveTextContent('처리하지 못했습니다')
    fireEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByText('표시할 예약이 없습니다.')).toBeVisible()
  })
  it('취소 확인 후 서버를 호출하고 관련 캐시를 갱신한다', async () => {
    vi.mocked(myReservationApi.detail).mockResolvedValueOnce(reservation).mockResolvedValue(cancelled)
    vi.mocked(myReservationApi.cancel).mockResolvedValue()
    const client = setup(`/my-reservations/${reservation.id}`)
    client.setQueryData(['availability', '2', '2090-01-01'], { stale: true })
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '예약 취소' }))
    expect(myReservationApi.cancel).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: '취소 확인' }))
    await waitFor(() => expect(myReservationApi.cancel).toHaveBeenCalledWith(reservation.id))
    expect(await screen.findByText('취소됨')).toBeVisible()
    expect(client.getQueryState(['availability', '2', '2090-01-01'])?.isInvalidated).toBe(true)
  })
  it('시작된 예약의 서버 거절을 안전하게 알린다', async () => {
    vi.mocked(myReservationApi.cancel).mockRejectedValue(new MyReservationApiError(409, 'RESERVATION_ALREADY_STARTED'))
    setup(`/my-reservations/${reservation.id}`)
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '예약 취소' }))
    fireEvent.click(screen.getByRole('button', { name: '취소 확인' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 시작된 예약')
  })
  it('세션 확인 이후 다른 계정의 목록 응답이 도착해도 예약 정보를 표시하지 않는다', async () => {
    vi.mocked(myReservationApi.list).mockResolvedValue({ content: [{ ...reservation, memberId: '2' }], page: 0, size: 20, totalElements: 1 })
    setup()
    expect(await screen.findByRole('alert')).toHaveTextContent('로그인이 필요합니다')
    expect(screen.queryByText('가상 룸')).not.toBeInTheDocument()
  })
  it('다른 계정의 상세 응답은 표시하거나 취소하지 않는다', async () => {
    vi.mocked(myReservationApi.detail).mockResolvedValue({ ...reservation, memberId: '2' })
    setup(`/my-reservations/${reservation.id}`)
    expect(await screen.findByRole('alert')).toHaveTextContent('로그인이 필요합니다')
    expect(screen.queryByText('가상 룸')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '예약 취소' })).not.toBeInTheDocument()
  })
  it('잘못된 예약 주소는 요청하지 않는다', () => {
    setup('/my-reservations/0')
    expect(screen.getByRole('alert')).toHaveTextContent('올바르지 않은 예약 주소')
    expect(myReservationApi.detail).not.toHaveBeenCalled()
  })
})

describe('내 예약 API', () => {
  it('연장 원본이 있는 실제 서버 형식의 상세와 목록을 읽는다', async () => {
    const extended = { ...reservation, originalEndAt: reservation.endAt, endAt: '2090-01-01T03:00:00Z' }
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(Response.json(extended))
      .mockResolvedValueOnce(Response.json({ content: [extended], page: 0, size: 20, totalElements: 1 })))
    const api = createMyReservationApi('/')
    expect(await api.detail(reservation.id, new AbortController().signal)).toEqual(extended)
    expect((await api.list(0, '', new AbortController().signal)).content).toEqual([extended])
  })
  it('원본 종료 형식 오류와 추가 개인정보는 상세로 수용하지 않는다', async () => {
    for (const bad of [{ ...reservation, originalEndAt: 'invalid' }, { ...reservation, originalEndAt: null },
      { ...reservation, originalEndAt: reservation.endAt, email: 'private@example.test' }]) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json(bad)))
      await expect(createMyReservationApi('/').detail(reservation.id, new AbortController().signal))
        .rejects.toMatchObject({ status: 502, code: 'INVALID_RESPONSE' })
    }
  })

  it('주피터 하위 경로와 CSRF 토큰을 사용해 취소한다', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'fake-csrf' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
    vi.stubGlobal('fetch', fetcher)
    await createMyReservationApi('/jupyter/user/test/proxy/absolute/5173/').cancel(reservation.id)
    expect(fetcher.mock.calls[1][0]).toContain(`/api/v1/reservations/${reservation.id}`)
    expect(new Headers(fetcher.mock.calls[1][1].headers).get('X-CSRF-TOKEN')).toBe('fake-csrf')
    expect(fetcher.mock.calls[1][1].credentials).toBe('same-origin')
  })
  it('토큰 조회 실패 시 취소 요청을 보내지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValue(Response.json({ code: 'AUTHENTICATION_REQUIRED' }, { status: 401 }))
    vi.stubGlobal('fetch', fetcher)
    await expect(createMyReservationApi('/').cancel(reservation.id)).rejects.toMatchObject({ status: 401 })
    expect(fetcher).toHaveBeenCalledTimes(1)
  })
})


it('취소 후 운영 현황에 돌아가면 30초 캐시 대신 취소 상태를 다시 읽는다',async()=>{
  vi.mocked(myReservationApi.detail).mockResolvedValueOnce(reservation).mockResolvedValue(cancelled)
  vi.mocked(myReservationApi.cancel).mockResolvedValue()
  const client=setup(`/my-reservations/${reservation.id}`)
  const key=['admin','reservations','1',{sort:'startAt,asc',page:0,size:20}]
  client.setQueryData(key,{content:[{...reservation,memberName:'가상회원'}],page:0,size:20,totalElements:1})
  await screen.findByText('가상 룸')
  fireEvent.click(screen.getByRole('button',{name:'예약 취소'}));fireEvent.click(screen.getByRole('button',{name:'취소 확인'}))
  await screen.findByText('취소됨')
  const next=await client.fetchQuery({queryKey:key,staleTime:30000,queryFn:async()=>({content:[{...cancelled,memberName:'가상회원'}],page:0,size:20,totalElements:1})})
  expect(next.content[0].status).toBe('CANCELLED')
})
