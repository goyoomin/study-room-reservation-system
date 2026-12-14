import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AvailabilityPanel } from './AvailabilityPanel'
import { createAvailabilityApi, AvailabilityApiError } from './api'

const policy = { timezone: 'Asia/Seoul' as const, businessOpen: '09:00', businessClose: '22:00',
  slotMinutes: 30, minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14 }
const slot = { startAt: '2027-01-05T01:00:00Z', endAt: '2027-01-05T01:30:00Z' }
const data = { roomId: '9007199254740993', date: '2027-01-05', bookingPolicy: policy,
  serverNow: '2027-01-04T23:00:00Z', slots: [slot] }
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status })
function setup() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={client}><MemoryRouter><AvailabilityPanel
    roomId={data.roomId} bookingPolicy={policy} serverNow={data.serverNow} onReloadPolicy={() => undefined}
  /></MemoryRouter></QueryClientProvider>)
}
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

describe('가용성 API 경계', () => {
  it('기본 경로·큰 문자열 ID·날짜·취소 신호를 보존한다', async () => {
    const fetcher = vi.fn().mockResolvedValue(json(data)); vi.stubGlobal('fetch', fetcher)
    const controller = new AbortController()
    const result = await createAvailabilityApi('/jupyter/user/sample/proxy/absolute/5173/').get(data.roomId, data.date, controller.signal)
    expect(result).toEqual(data)
    expect(fetcher.mock.calls[0][0]).toBe('/jupyter/user/sample/proxy/absolute/5173/api/v1/rooms/9007199254740993/availability?date=2027-01-05')
    expect(fetcher.mock.calls[0][1].signal).toBe(controller.signal)
  })
  it('다른 날짜·숫자 ID·개인정보가 섞인 응답을 거절한다', async () => {
    for (const changed of [{ ...data, date: '2027-01-06' }, { ...data, roomId: 1 },
      { ...data, slots: [{ ...slot, memberName: '노출 금지' }] }]) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(changed)))
      await expect(createAvailabilityApi('/').get(data.roomId, data.date, new AbortController().signal))
        .rejects.toBeInstanceOf(AvailabilityApiError)
    }
  })
  it('서비스 오류와 잘못된 JSON 응답을 안전하게 구분한다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json({ code: 'ROOM_NOT_FOUND' }, 404)))
    await expect(createAvailabilityApi('/').get(data.roomId, data.date, new AbortController().signal))
      .rejects.toMatchObject({ status: 404, code: 'ROOM_NOT_FOUND' })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>gateway</html>')))
    await expect(createAvailabilityApi('/').get(data.roomId, data.date, new AbortController().signal))
      .rejects.toMatchObject({ status: 502, code: 'INVALID_RESPONSE' })
  })
})

describe('가용 시간 화면', () => {
  it('서울 서버 날짜의 범위를 사용하고 조회·선택 상태를 보여준다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(data)))
    setup()
    expect(screen.getByLabelText('이용 날짜')).toHaveAttribute('min', '2027-01-05')
    expect(screen.getByLabelText('이용 날짜')).toHaveAttribute('max', '2027-01-18')
    expect(screen.getByLabelText('이용 날짜')).toHaveValue('2027-01-05')
    const button = await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' })
    fireEvent.click(button)
    expect(button).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText(/선택한 시간: 10:00 ~ 10:30/)).toBeVisible()
    expect(screen.getByText(/시간 선택만으로 예약이 확정되지는 않습니다/)).toBeVisible()
  })
  it('다른 날짜로 이동하면 이전 슬롯·선택을 지우고 빈 결과를 안내한다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => Promise.resolve(json(
      url.includes('date=2027-01-06') ? { ...data, date: '2027-01-06', slots: [] } : data))))
    setup()
    fireEvent.click(await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' }))
    fireEvent.click(screen.getByRole('button', { name: '다음 날' }))
    expect(await screen.findByText(/선택할 수 있는 시간이 없습니다/)).toBeVisible()
    expect(screen.queryByText(/선택한 시간:/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '10:00 ~ 10:30 이용 가능' })).not.toBeInTheDocument()
  })
  it('조회 범위 밖의 날짜는 서버에 보내지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValue(json(data)); vi.stubGlobal('fetch', fetcher)
    setup(); await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' })
    fireEvent.change(screen.getByLabelText('이용 날짜'), { target: { value: '2027-01-19' } })
    expect(screen.getByText('예약 가능한 날짜를 선택해 주세요.')).toBeVisible()
    expect(screen.queryByRole('button', { name: '10:00 ~ 10:30 이용 가능' })).not.toBeInTheDocument()
    expect(fetcher).toHaveBeenCalledTimes(1)
  })
  it('일시 오류는 다시 조회하고 이용 불가능한 룸은 구분한다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(json({ code: 'SERVICE_TEMPORARILY_UNAVAILABLE' }, 503))
      .mockResolvedValueOnce(json(data)))
    const view = setup()
    await screen.findByText('시간 정보를 불러오지 못했습니다.')
    fireEvent.click(screen.getByRole('button', { name: '다시 조회' }))
    await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' })
    view.unmount()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json({ code: 'ROOM_NOT_FOUND' }, 404)))
    setup()
    expect(await screen.findByText('이 스터디룸은 현재 이용할 수 없습니다.')).toBeVisible()
    expect(screen.queryByRole('button', { name: '10:00 ~ 10:30 이용 가능' })).not.toBeInTheDocument()
  })
  it('새로 조회해 슬롯이 사라지면 기존 선택도 표시하지 않는다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(json(data)).mockResolvedValueOnce(json({ ...data, slots: [] })))
    setup(); fireEvent.click(await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' }))
    fireEvent.click(screen.getByRole('button', { name: '새로 조회' }))
    await screen.findByText(/선택할 수 있는 시간이 없습니다/)
    expect(screen.queryByText(/선택한 시간:/)).not.toBeInTheDocument()
  })
  it('사라졌다가 다시 열린 시간은 자동으로 재선택하지 않는다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(json(data))
      .mockResolvedValueOnce(json({ ...data, slots: [] })).mockResolvedValueOnce(json(data)))
    setup(); fireEvent.click(await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' }))
    fireEvent.click(screen.getByRole('button', { name: '새로 조회' }))
    await screen.findByText(/선택할 수 있는 시간이 없습니다/)
    fireEvent.click(screen.getByRole('button', { name: '새로 조회' }))
    const button = await screen.findByRole('button', { name: '10:00 ~ 10:30 이용 가능' })
    expect(button).toHaveAttribute('aria-pressed', 'false')
    expect(screen.queryByText(/선택한 시간:/)).not.toBeInTheDocument()
  })
  it('이전 날짜의 늦은 응답이 현재 날짜를 덮어쓰지 않는다', async () => {
    let finish!: (response: Response) => void
    vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => url.includes('date=2027-01-05')
      ? new Promise<Response>(resolve => { finish = resolve })
      : Promise.resolve(json({ ...data, date: '2027-01-06', slots: [] }))))
    setup(); expect(screen.getByText('가능한 시간을 확인하고 있습니다.')).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: '다음 날' }))
    await screen.findByText(/선택할 수 있는 시간이 없습니다/)
    finish(json(data))
    await waitFor(() => expect(screen.getByLabelText('이용 날짜')).toHaveValue('2027-01-06'))
    expect(screen.queryByRole('button', { name: '10:00 ~ 10:30 이용 가능' })).not.toBeInTheDocument()
  })
})
