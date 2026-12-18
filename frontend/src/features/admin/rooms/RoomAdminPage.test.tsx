import '@testing-library/jest-dom/vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { RoomAdminPage } from './RoomAdminPage'
import { adminRoomApi, AdminRoomApiError, createAdminRoomApi, type AdminRoom } from './api'

vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(),
  adminRoomApi: { list: vi.fn(), create: vi.fn(), patch: vi.fn(), status: vi.fn() } }))

const room: AdminRoom = { id: '9007199254740993', name: '가상 룸', location: '1층', capacity: 6, description: '설명',
  status: 'ACTIVE', createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z' }
const page = (content: AdminRoom[] = [room], current = 0, total = content.length) => ({ content, page: current, size: 20, totalElements: total })
function setup() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  render(<QueryClientProvider client={client}><RoomAdminPage /></QueryClientProvider>)
  return client
}
function fill(label: RegExp | string, value: string) { fireEvent.change(screen.getByLabelText(label), { target: { value } }) }
beforeEach(() => { vi.resetAllMocks(); vi.mocked(adminRoomApi.list).mockResolvedValue(page()) })
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

describe('운영자 룸 화면', () => {
  it('활성·비활성 룸을 이름과 상태 텍스트로 표시한다', async () => {
    vi.mocked(adminRoomApi.list).mockResolvedValue(page([room, { ...room, id: '2', name: '비활성 룸', status: 'INACTIVE' }]))
    setup()
    expect(await screen.findByText('가상 룸')).toBeVisible()
    expect(screen.getByText('비활성 룸')).toBeVisible()
    expect(screen.getByText('활성')).toBeVisible()
    expect(screen.getByText('비활성')).toBeVisible()
    expect(screen.getByRole('button', { name: '비활성 룸 활성화' })).toBeVisible()
  })
  it('빈 목록과 오류 후 재시도를 제공한다', async () => {
    vi.mocked(adminRoomApi.list).mockRejectedValueOnce(new AdminRoomApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE')).mockResolvedValueOnce(page([]))
    setup()
    expect(await screen.findByRole('alert')).toHaveTextContent('처리하지 못했습니다')
    fireEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByText('등록된 스터디룸이 없습니다.')).toBeVisible()
  })
  it('서버 페이지를 이동한다', async () => {
    vi.mocked(adminRoomApi.list).mockResolvedValueOnce(page([room], 0, 21)).mockResolvedValueOnce(page([{ ...room, id: '2', name: '다음 룸' }], 1, 21))
    setup()
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '다음' }))
    expect(await screen.findByText('다음 룸')).toBeVisible()
    expect(vi.mocked(adminRoomApi.list).mock.calls[1][0]).toBe(1)
    expect(screen.getByText('2 페이지')).toBeVisible()
  })
  it('입력 오류를 표시하고 유효할 때 등록하며 중복 제출을 막는다', async () => {
    let resolve!: (value: AdminRoom) => void
    vi.mocked(adminRoomApi.create).mockReturnValue(new Promise(done => { resolve = done }))
    setup()
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '스터디룸 등록' }))
    const form = screen.getByRole('button', { name: '저장' }).closest('form')!
    fireEvent.submit(form)
    expect(await screen.findByText('이름은 1~50자로 입력해 주세요.')).toBeVisible()
    expect(adminRoomApi.create).not.toHaveBeenCalled()
    fill('이름', '\u3000새 룸\u00a0'); fill('위치', '2층'); fill('수용 인원', '8')
    fireEvent.submit(form)
    fireEvent.submit(form)
    expect(await screen.findByRole('button', { name: '저장 중…' })).toBeDisabled()
    expect(adminRoomApi.create).toHaveBeenCalledTimes(1)
    expect(adminRoomApi.create).toHaveBeenCalledWith({ name: '새 룸', location: '2층', capacity: 8, description: null, status: 'ACTIVE' })
    resolve({ ...room, name: '새 룸', capacity: 8, description: null })
    expect(await screen.findByRole('heading', { name: '전체 스터디룸' })).toBeVisible()
  })
  it('부분 수정에서 설명을 지우면 null만 보내고 캐시를 갱신한다', async () => {
    vi.mocked(adminRoomApi.patch).mockResolvedValue({ ...room, description: null })
    const client = setup()
    client.setQueryData(['room', room.id], { stale: true })
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '가상 룸 수정' }))
    fill(/설명/, '')
    fireEvent.click(screen.getByRole('button', { name: '저장' }))
    await waitFor(() => expect(adminRoomApi.patch).toHaveBeenCalledWith(room.id, { description: null }))
    await waitFor(() => expect(client.getQueryState(['room', room.id])?.isInvalidated).toBe(true))
  })
  it('상태 변경을 확인받고 충돌 오류를 안전하게 표시한다', async () => {
    vi.mocked(adminRoomApi.status).mockRejectedValue(new AdminRoomApiError(409, 'ROOM_CAPACITY_EXCEEDED'))
    setup()
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '가상 룸 비활성화' }))
    expect(screen.getByText('기존 예약과 운영 제한은 유지됩니다.')).toBeVisible()
    expect(adminRoomApi.status).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: '변경 확인' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('기존 예약 인원')
    expect(adminRoomApi.status).toHaveBeenCalledWith(room.id, 'INACTIVE')
  })
  it('상태 변경 후 공개·운영자 조회 캐시를 갱신한다', async () => {
    vi.mocked(adminRoomApi.status).mockResolvedValue({ ...room, status: 'INACTIVE' })
    const client = setup()
    client.setQueryData(['availability', room.id, '2026-12-15'], { stale: true })
    await screen.findByText('가상 룸')
    fireEvent.click(screen.getByRole('button', { name: '가상 룸 비활성화' }))
    fireEvent.click(screen.getByRole('button', { name: '변경 확인' }))
    await waitFor(() => expect(client.getQueryState(['availability', room.id, '2026-12-15'])?.isInvalidated).toBe(true))
    await waitFor(() => expect(screen.queryByRole('heading', { name: '운영 상태 변경' })).not.toBeInTheDocument())
  })
  it('로그인이 필요한 경우 안내한다', async () => {
    vi.mocked(adminRoomApi.list).mockRejectedValue(new AdminRoomApiError(401, 'AUTHENTICATION_REQUIRED'))
    setup()
    expect(await screen.findByRole('alert')).toHaveTextContent('로그인이 필요합니다.')
  })
})

describe('운영자 룸 API', () => {
  it('주피터 경로와 같은 출처 쿠키를 사용하고 각 변경 전에 CSRF 토큰을 받는다', async () => {
    const calls: { path: string, init?: RequestInit }[] = []
    vi.stubGlobal('fetch', vi.fn(async (path: string, init?: RequestInit) => {
      calls.push({ path, init })
      if (path.endsWith('/auth/csrf')) return Response.json({ headerName: 'X-CSRF-TOKEN', token: `token-${calls.length}` })
      return Response.json(room)
    }))
    const api = createAdminRoomApi('/jupyter/user/test/proxy/absolute/5173/')
    await api.patch(room.id, { description: null })
    await api.status(room.id, 'INACTIVE')
    expect(calls.filter(call => call.path.endsWith('/auth/csrf'))).toHaveLength(2)
    expect(calls.every(call => call.init?.credentials === 'same-origin')).toBe(true)
    expect(calls[1].path).toContain('/jupyter/user/test/proxy/absolute/5173/api/v1/admin/rooms/9007199254740993')
    expect(new Headers(calls[1].init?.headers).get('X-CSRF-TOKEN')).toBe('token-1')
    expect(JSON.parse(String(calls[1].init?.body))).toEqual({ description: null })
  })
  it('서버의 임의 메시지를 노출하지 않고 코드만 전달한다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }))
      .mockResolvedValueOnce(Response.json({ code: 'ROOM_NAME_DUPLICATED', detail: '내부 DB 정보' }, { status: 409 })))
    await expect(createAdminRoomApi('/').status(room.id, 'INACTIVE')).rejects.toMatchObject({ status: 409, code: 'ROOM_NAME_DUPLICATED', message: '요청을 처리하지 못했습니다.' })
  })
  it('CSRF 토큰 발급이 실패하면 변경 요청을 전송하지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValue(Response.json({ code: 'AUTHENTICATION_REQUIRED' }, { status: 401 }))
    vi.stubGlobal('fetch', fetcher)
    await expect(createAdminRoomApi('/').status(room.id, 'INACTIVE')).rejects.toMatchObject({ status: 401 })
    expect(fetcher).toHaveBeenCalledTimes(1)
  })
  it('명세와 다른 식별자를 가진 응답을 거절한다', async () => {
    for (const id of [12, '잘못된 ID', '9223372036854775808']) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json(page([{ ...room, id: id as string }]))))
      await expect(createAdminRoomApi('/').list(0, new AbortController().signal)).rejects.toMatchObject({ status: 502, code: 'INVALID_RESPONSE' })
    }
  })
})
