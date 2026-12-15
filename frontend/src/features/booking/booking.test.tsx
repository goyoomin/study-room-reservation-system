import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BookingPanel } from './BookingPanel'
import { availableEnds, bookingApi, BookingApiError, createBookingApi } from './api'
import { memberKey } from '../auth/session'
import { authApi } from '../auth/api'
import { RoomDetailPage } from '../rooms/RoomDetailPage'
import { AvailabilityPanel } from '../availability/AvailabilityPanel'

vi.mock('../auth/api', async original => ({ ...await original<typeof import('../auth/api')>(), authApi: { me: vi.fn() } }))
const member = { id: '7', name: '가상회원', email: 'booking@example.test', role: 'USER' as const,
  createdAt: '2027-01-05T00:00:00Z', updatedAt: '2027-01-05T00:00:00Z' }
const policy = { timezone: 'Asia/Seoul' as const, businessOpen: '09:00', businessClose: '22:00', slotMinutes: 30,
  minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14 }
const slots = [
  { startAt: '2027-01-05T01:00:00Z', endAt: '2027-01-05T01:30:00Z' },
  { startAt: '2027-01-05T01:30:00Z', endAt: '2027-01-05T02:00:00Z' },
  { startAt: '2027-01-05T02:30:00Z', endAt: '2027-01-05T03:00:00Z' },
]
const input = { roomId: '9007199254740993', startAt: slots[0].startAt, endAt: slots[0].endAt, attendeeCount: 1 }
const result = { id: '9007199254740995', memberId: member.id, roomId: input.roomId, roomName: '예약 검증룸',
  startAt: input.startAt, endAt: input.endAt, attendeeCount: 1, status: 'ACTIVE' as const, createdAt: member.createdAt,
  updatedAt: member.updatedAt, cancelledAt: null, cancelledBy: null }
const response = (value: unknown, status = 200) => new Response(JSON.stringify(value), { status })
function setup(loggedIn = true) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(memberKey, loggedIn ? member : null)
  client.setQueryData(['availability', input.roomId, '2027-01-05'], { slots })
  const booked = vi.fn()
  render(<QueryClientProvider client={client}><MemoryRouter><BookingPanel roomId={input.roomId} roomName="예약 검증룸"
    capacity={4} bookingPolicy={policy} slots={slots} selectedStart={input.startAt} onBusy={() => undefined} onBooked={booked} />
  </MemoryRouter></QueryClientProvider>)
  return { client, booked }
}
beforeEach(() => { vi.mocked(authApi.me).mockResolvedValue(null) })
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.unstubAllGlobals() })

describe('예약 요청 API', () => {
  it('새 CSRF 토큰과 하위 경로를 사용하고 본인 ID는 요청에 넣지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(response({ headerName: 'X-CSRF-TOKEN', token: 'test-csrf' }))
      .mockResolvedValueOnce(response(result, 201))
    vi.stubGlobal('fetch', fetcher)
    expect(await createBookingApi('/jupyter/user/sample/proxy/absolute/5173/').create(input, member.id)).toEqual(result)
    expect(fetcher.mock.calls[0][0]).toBe('/jupyter/user/sample/proxy/absolute/5173/api/v1/auth/csrf')
    expect(fetcher.mock.calls[1][0]).toBe('/jupyter/user/sample/proxy/absolute/5173/api/v1/reservations')
    const request = fetcher.mock.calls[1][1]
    expect(request.method).toBe('POST')
    expect(request.headers['X-CSRF-TOKEN']).toBe('test-csrf')
    expect(JSON.parse(request.body)).toEqual(input)
    expect(request.credentials).toBe('same-origin')
  })
  it('다른 회원·룸 또는 잘못된 성공 본문을 예약 확정으로 받아들이지 않는다', async () => {
    for (const bad of [{ ...result, memberId: '8' }, { ...result, roomId: '1' }, { ...result, id: 10 },
      { ...result, endAt: '2027-01-05T02:00:00Z' }]) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(response({ headerName: 'X-CSRF-TOKEN', token: 'test' }))
        .mockResolvedValueOnce(response(bad, 201)))
      await expect(createBookingApi('/').create(input, member.id)).rejects.toMatchObject({ status: 502, uncertain: true })
    }
  })
  it('POST 응답 유실은 결과 불명으로 구분하고 자동으로 재전송하지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(response({ headerName: 'X-CSRF-TOKEN', token: 'test' }))
      .mockRejectedValueOnce(new TypeError('response lost'))
    vi.stubGlobal('fetch', fetcher)
    await expect(createBookingApi('/').create(input, member.id)).rejects.toMatchObject({ status: 0, uncertain: true })
    expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('가용 시간의 빈 구간을 건너뛰지 않고 변경된 최소 길이를 따른다', () => {
    expect(availableEnds(input.startAt, slots, policy)).toEqual(['2027-01-05T01:30:00Z', '2027-01-05T02:00:00Z'])
    expect(availableEnds(input.startAt, slots, { ...policy, minReservationMinutes: 60 })).toEqual(['2027-01-05T02:00:00Z'])
  })
})

describe('예약 신청 화면', () => {
  it('동일 슬롯을 재조회하는 동안 종료 시간·인원을 유지하고 전송만 막는다', async () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    client.setQueryData(memberKey, member)
    let reads = 0
    let finish!: (value: Response) => void
    const data = { roomId: input.roomId, date: '2027-01-05', bookingPolicy: policy, serverNow: '2027-01-04T23:00:00Z', slots }
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => ++reads === 1 ? Promise.resolve(response(data))
      : new Promise<Response>(resolve => { finish = resolve })))
    const create = vi.spyOn(bookingApi, 'create').mockResolvedValue({ ...result, endAt: '2027-01-05T02:00:00Z', attendeeCount: 3 })
    render(<QueryClientProvider client={client}><MemoryRouter><AvailabilityPanel roomId={input.roomId} bookingPolicy={policy}
      serverNow={data.serverNow} onReloadPolicy={() => undefined} room={{ name: result.roomName, capacity: 4 }} />
    </MemoryRouter></QueryClientProvider>)
    fireEvent.click(await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' }))
    fireEvent.change(screen.getByLabelText('종료 시간'), { target: { value: '2027-01-05T02:00:00Z' } })
    fireEvent.change(screen.getByLabelText('신청 인원'), { target: { value: '3' } })
    act(() => { void client.invalidateQueries({ queryKey: ['availability', input.roomId] }) })
    await waitFor(() => expect(client.isFetching({ queryKey: ['availability', input.roomId] })).toBe(1))
    expect(screen.getByLabelText('종료 시간')).toHaveValue('2027-01-05T02:00:00Z')
    expect(screen.getByLabelText('신청 인원')).toHaveValue(3)
    expect(screen.getByRole('button', { name: '예약 신청' })).toBeDisabled()
    await act(async () => { finish(response(data)) })
    await waitFor(() => expect(screen.getByRole('button', { name: '예약 신청' })).toBeEnabled())
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    await waitFor(() => expect(create).toHaveBeenCalledWith({ ...input, endAt: '2027-01-05T02:00:00Z', attendeeCount: 3 }, member.id))
  })
  it.each([503, 404])('201 후 룸 재조회가 %s여도 확정 결과·번호를 유지한다', async status => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    client.setQueryData(memberKey, member)
    let roomReads = 0
    vi.spyOn(bookingApi, 'create').mockResolvedValue(result)
    vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => {
      if (url.includes('/availability')) return Promise.resolve(response({ roomId: input.roomId, date: '2027-01-05',
        bookingPolicy: policy, serverNow: '2027-01-04T23:00:00Z', slots }))
      if (++roomReads > 1) return Promise.resolve(response({ code: status === 404 ? 'ROOM_NOT_FOUND' : 'SERVICE_TEMPORARILY_UNAVAILABLE' }, status))
      return Promise.resolve(response({ id: input.roomId, name: result.roomName, location: '2층', capacity: 4, description: null,
        status: 'ACTIVE', createdAt: member.createdAt, updatedAt: member.updatedAt, bookingPolicy: policy, serverNow: '2027-01-04T23:00:00Z' }))
    }))
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[`/rooms/${input.roomId}`]}><Routes>
      <Route path="/rooms/:roomId" element={<RoomDetailPage />} />
    </Routes></MemoryRouter></QueryClientProvider>)
    fireEvent.click(await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' }))
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    await waitFor(() => expect(client.getQueryState(['room', input.roomId])?.status).toBe('error'))
    expect(screen.getByRole('heading', { name: '예약이 완료되었습니다' })).toBeVisible()
    expect(screen.getByText(result.id)).toBeVisible()
  })
  it('정책 날짜가 바뀌어도 확정 결과를 보존하고 로그아웃 후에는 지운다', async () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    client.setQueryData(memberKey, member)
    let midnight = false
    const receipt = { ...result, startAt: '2027-01-06T00:00:00Z', endAt: '2027-01-06T00:30:00Z' }
    vi.spyOn(bookingApi, 'create').mockImplementation(async () => { midnight = true; return receipt })
    vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => {
      const serverNow = midnight ? '2027-01-05T15:00:01Z' : '2027-01-05T14:59:59Z'
      if (url.includes('/availability')) {
        const date = new URL(url, 'http://localhost').searchParams.get('date')!
        return Promise.resolve(response({ roomId: input.roomId, date, bookingPolicy: policy, serverNow,
          slots: date === '2027-01-06' ? [{ startAt: receipt.startAt, endAt: receipt.endAt }] : [] }))
      }
      return Promise.resolve(response({ id: input.roomId, name: result.roomName, location: '2층', capacity: 4,
        description: null, status: 'ACTIVE', createdAt: member.createdAt, updatedAt: member.updatedAt, bookingPolicy: policy, serverNow }))
    }))
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[`/rooms/${input.roomId}`]}><Routes>
      <Route path="/rooms/:roomId" element={<RoomDetailPage />} />
    </Routes></MemoryRouter></QueryClientProvider>)
    fireEvent.change(await screen.findByLabelText('이용 날짜'), { target: { value: '2027-01-06' } })
    fireEvent.click(await screen.findByRole('button', { name: '09:00 ~ 09:30 이용 가능' }))
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    expect(await screen.findByRole('heading', { name: '예약이 완료되었습니다' })).toBeVisible()
    await waitFor(() => expect(client.getQueryData<{ serverNow: string }>(['room', input.roomId])?.serverNow).toBe('2027-01-05T15:00:01Z'))
    expect(screen.getByText(result.id)).toBeVisible()
    act(() => { client.setQueryData(memberKey, null) })
    await waitFor(() => expect(screen.queryByRole('heading', { name: '예약이 완료되었습니다' })).not.toBeInTheDocument())
    act(() => { client.setQueryData(memberKey, member) })
    expect(screen.queryByText(result.id)).not.toBeInTheDocument()
  })
  it('비로그인 이용자에게 로그인 경로를 안내한다', () => {
    setup(false)
    expect(screen.getByRole('link', { name: '로그인하고 예약하기' })).toHaveAttribute('href', '/login')
    expect(screen.queryByRole('button', { name: '예약 신청' })).not.toBeInTheDocument()
  })
  it('연속된 가용 시간의 종료만 제공하고 정원을 넘는 인원은 전송하지 않는다', async () => {
    const create = vi.spyOn(bookingApi, 'create')
    setup()
    const options = screen.getAllByRole('option')
    expect(options.map(option => option.textContent)).toEqual(['10:30', '11:00'])
    fireEvent.change(screen.getByLabelText('신청 인원'), { target: { value: '5' } })
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('인원을 확인해 주세요')
    expect(create).not.toHaveBeenCalled()
  })
  it('전송 중 중복 제출을 막고 성공 결과와 가용성 갱신을 제공한다', async () => {
    let done!: (value: typeof result) => void
    const create = vi.spyOn(bookingApi, 'create').mockReturnValue(new Promise(resolve => { done = resolve }))
    const { client, booked } = setup()
    const form = screen.getByLabelText('신청 인원').closest('form')!
    fireEvent.submit(form); fireEvent.submit(form)
    expect(await screen.findByRole('button', { name: '신청 중…' })).toBeDisabled()
    expect(create).toHaveBeenCalledTimes(1)
    done(result)
    expect(await screen.findByRole('heading', { name: '예약이 완료되었습니다' })).toBeVisible()
    expect(screen.getByText(result.id)).toBeVisible()
    expect(booked).toHaveBeenCalledWith(result)
    expect(client.getQueryState(['availability', input.roomId, '2027-01-05'])?.isInvalidated).toBe(true)
  })
  it('409는 최신 가용성을 조회하고 성공으로 표시하지 않는다', async () => {
    vi.spyOn(bookingApi, 'create').mockRejectedValue(new BookingApiError(409, 'RESERVATION_CONFLICT'))
    const { client } = setup()
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('다른 시간을 선택해 주세요')
    await waitFor(() => expect(client.getQueryState(['availability', input.roomId, '2027-01-05'])?.isInvalidated).toBe(true))
    expect(screen.queryByRole('heading', { name: '예약이 완료되었습니다' })).not.toBeInTheDocument()
  })
  it('세션이 만료되면 로그인 안내로 돌아간다', async () => {
    vi.spyOn(bookingApi, 'create').mockRejectedValue(new BookingApiError(401, 'AUTHENTICATION_REQUIRED'))
    setup()
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    expect(await screen.findByRole('link', { name: '로그인하고 예약하기' })).toBeVisible()
  })
  it('결과가 불명확한 요청은 재시도 버튼 없이 확인 안내를 제공한다', async () => {
    const create = vi.spyOn(bookingApi, 'create').mockRejectedValue(new BookingApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE', true))
    setup()
    fireEvent.click(screen.getByRole('button', { name: '예약 신청' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('예약 결과를 확인할 수 없습니다')
    expect(screen.queryByRole('button', { name: '예약 신청' })).not.toBeInTheDocument()
    await new Promise(resolve => setTimeout(resolve, 1100))
    expect(create).toHaveBeenCalledTimes(1)
  })
})
