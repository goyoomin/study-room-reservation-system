import '@testing-library/jest-dom/vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from '../../app/App'

const room = {
  id: '9007199254740993', name: '가상 스터디룸', location: '2층', capacity: 6,
  description: '조용한 공간', status: 'ACTIVE', createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z',
}
const policy = { timezone: 'Asia/Seoul', businessOpen: '09:00', businessClose: '22:00', slotMinutes: 30,
  minReservationMinutes: 30, maxReservationMinutes: 180, bookingWindowDays: 14 }
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
const stubRooms = (roomFetch: (input: string, init?: RequestInit) => Promise<Response>) => vi.stubGlobal('fetch', (input: string, init?: RequestInit) =>
  String(input).includes('/auth/me') ? Promise.resolve(json({ code: 'AUTHENTICATION_REQUIRED' }, 401)) : roomFetch(input, init))
const renderAt = (path: string) => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)

afterEach(() => { cleanup(); vi.unstubAllGlobals() })

describe('스터디룸 조회', () => {
  it('목록과 정확한 문자열 ID 링크를 표시한다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(json({ content: [room], page: 0, size: 20, totalElements: 1 }))
    stubRooms(fetchMock)
    renderAt('/')
    expect(await screen.findByRole('link', { name: /가상 스터디룸/ })).toHaveAttribute('href', '/rooms/9007199254740993')
    expect(screen.getByText('2층')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '이전' })).toBeDisabled()
    expect(screen.getByRole('button', { name: '다음' })).toBeDisabled()
    expect(String(fetchMock.mock.calls[0][0])).toContain('/api/v1/rooms?page=0&size=20')
  })

  it('빈 목록을 알린다', async () => {
    stubRooms(vi.fn().mockResolvedValue(json({ content: [], page: 0, size: 20, totalElements: 0 })))
    renderAt('/')
    expect(await screen.findByText('표시할 스터디룸이 없습니다.')).toBeInTheDocument()
  })

  it('목록 실패 후 다시 시도할 수 있다', async () => {
    const fetchMock = vi.fn().mockRejectedValueOnce(new TypeError('offline'))
      .mockResolvedValueOnce(json({ content: [room], page: 0, size: 20, totalElements: 1 }))
    stubRooms(fetchMock)
    renderAt('/')
    expect(await screen.findByRole('alert')).toHaveTextContent('불러오지 못했습니다')
    fireEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByText('가상 스터디룸')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('다음 페이지를 서버에서 다시 조회한다', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(json({ content: [room], page: 0, size: 20, totalElements: 21 }))
      .mockResolvedValueOnce(json({ content: [{ ...room, id: '2', name: '두 번째 공간' }], page: 1, size: 20, totalElements: 21 }))
    stubRooms(fetchMock)
    renderAt('/')
    await screen.findByText('가상 스터디룸')
    fireEvent.click(screen.getByRole('button', { name: '다음' }))
    expect(await screen.findByText('두 번째 공간')).toBeInTheDocument()
    expect(String(fetchMock.mock.calls[1][0])).toContain('page=1')
    expect(screen.getByText('2 페이지')).toBeInTheDocument()
  })

  it('상세와 서버에서 받은 영업시간을 표시한다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(json({ ...room, bookingPolicy: policy, serverNow: '2026-12-05T00:00:00Z' }))
    stubRooms(fetchMock)
    renderAt('/rooms/9007199254740993')
    expect(await screen.findByRole('heading', { name: '가상 스터디룸' })).toBeInTheDocument()
    expect(screen.getByText('09:00 – 22:00')).toBeInTheDocument()
    expect(String(fetchMock.mock.calls[0][0])).toContain('/api/v1/rooms/9007199254740993')
  })

  it('없는 룸과 잘못된 ID를 안전하게 안내한다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(json({ code: 'ROOM_NOT_FOUND' }, 404))
    stubRooms(fetchMock)
    const { unmount } = renderAt('/rooms/123')
    expect(await screen.findByRole('heading', { name: '스터디룸을 찾을 수 없습니다' })).toBeInTheDocument()
    unmount()
    fetchMock.mockClear()
    renderAt('/rooms/9223372036854775808')
    expect(screen.getByRole('heading', { name: '올바르지 않은 스터디룸 주소입니다' })).toBeInTheDocument()
    await waitFor(() => expect(fetchMock).not.toHaveBeenCalled())
  })

  it('명세와 다른 서버 응답은 오류로 처리한다', async () => {
    stubRooms(vi.fn().mockResolvedValue(json({ content: [{ ...room, id: 10 }], page: 0, size: 20, totalElements: 1 })))
    renderAt('/')
    expect(await screen.findByRole('alert')).toHaveTextContent('불러오지 못했습니다')
  })
})
