import { QueryClient, QueryClientProvider, focusManager, onlineManager } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { AdminReservationsPage } from './AdminReservationsPage'
import { parseFilters } from './api'
import { AuthNavigation } from '../../auth/AuthPages'
import { authApi, AuthApiError } from '../../auth/api'
import { memberKey, replaceSession } from '../../auth/session'
import { closureApi, type Closure } from '../closures/api'

vi.mock('../../auth/api', async original => ({ ...await original<typeof import('../../auth/api')>(), authApi: { me: vi.fn() } }))
type Member = NonNullable<Awaited<ReturnType<typeof authApi.me>>>
const admin: Member = { id: '1', name: '가상 운영자', email: 'admin@example.test', role: 'ADMIN', createdAt: '2027-01-01T00:00:00Z', updatedAt: '2027-01-01T00:00:00Z' }
const user: Member = { ...admin, role: 'USER' }
const other: Member = { ...admin, id: '2', name: '다른 운영자', email: 'other@example.test' }
const row = { id: '77', memberId: '5', roomId: '7', roomName: '가상룸', memberName: '이전 예약자 개인정보', startAt: '2027-01-05T01:00:00Z', endAt: '2027-01-05T02:00:00Z', attendeeCount: 2, status: 'ACTIVE', createdAt: '2027-01-01T00:00:00Z', updatedAt: '2027-01-01T00:00:00Z', cancelledAt: null, cancelledBy: null }
const closure: Closure = { id: '3', roomId: '7', startAt: '2027-01-05T01:00:00Z', endAt: '2027-01-05T02:00:00Z', reason: '이전 운영 제한 사유', status: 'ACTIVE', createdBy: '1', releasedBy: null, createdAt: '2027-01-01T00:00:00Z', updatedAt: '2027-01-01T00:00:00Z', releasedAt: null }
const reservationPage = (memberName = row.memberName) => ({ content: [{ ...row, memberName }], page: 0, size: 20, totalElements: 1 })
const closurePage = (page = 0) => ({ content: [closure], page, size: 20, totalElements: 1 })
const json = (body: unknown) => new Response(JSON.stringify(body), { status: 200 })
const oldKey = ['admin', 'reservations', admin.id, parseFilters({})]
const clients: QueryClient[] = []
function deferred<T>() {
  let resolve!: (value: T) => void, reject!: (reason: unknown) => void
  const promise = new Promise<T>((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
function clientWithOldSession() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 30_000 } } })
  clients.push(client)
  client.setQueryData(memberKey, admin)
  client.setQueryData(oldKey, reservationPage())
  return client
}
function show(client: QueryClient, content = <AdminReservationsPage />) {
  return render(<QueryClientProvider client={client}><MemoryRouter>{content}</MemoryRouter></QueryClientProvider>)
}
function expectPrivateScreenHidden() {
  expect(screen.queryAllByText(row.memberName)).toHaveLength(0)
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '검색' })).not.toBeInTheDocument()
}
async function expectConfirmedTarget(client: QueryClient, target: Member | null) {
  if (!target) await screen.findByRole('link', { name: '로그인하기' })
  else if (target.role !== 'ADMIN') await screen.findByText('운영자만 이용할 수 있습니다.')
  else await screen.findByText('새 계정 예약자')
  expect(screen.queryAllByText(row.memberName)).toHaveLength(0)
  await waitFor(() => expect(client.getQueryState(oldKey)).toBeUndefined())
}
beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(authApi.me).mockResolvedValue(admin)
  vi.stubGlobal('fetch', vi.fn().mockImplementation(() => Promise.resolve(json(reservationPage('새 계정 예약자')))))
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function(this: HTMLDialogElement) { this.setAttribute('open', '') } })
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function(this: HTMLDialogElement) { this.removeAttribute('open') } })
})
afterEach(() => {
  cleanup(); clients.splice(0).forEach(client => client.clear()); focusManager.setFocused(undefined); onlineManager.setOnline(true)
  vi.restoreAllMocks(); vi.unstubAllGlobals()
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal'); Reflect.deleteProperty(HTMLDialogElement.prototype, 'close')
})

// 일반30초세션으로 돌아가면 아직확인하지않은이전예약자와검색이즉시노출되어실패해야한다.
it.each([null, user, other])('진입 재확인 동안 이전 예약/검색을 숨기고 확인된 계정만 사용한다: %j', async target => {
  const client = clientWithOldSession(), session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  show(client)
  expectPrivateScreenHidden()
  expect(screen.getByRole('status')).toHaveTextContent('계정')
  expect(fetch).not.toHaveBeenCalled()
  await act(async () => session.resolve(target))
  await expectConfirmedTarget(client, target)
  if (target?.role !== 'ADMIN') expect(fetch).not.toHaveBeenCalled()
})
it('동일 운영자도 서버 확인이 끝난 뒤에만 기존 예약 캐시를 보여 준다', async () => {
  const client = clientWithOldSession(), session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  show(client); expectPrivateScreenHidden()
  await act(async () => session.resolve(admin))
  expect(await screen.findByText(row.memberName)).toBeVisible()
  expect(screen.getByRole('button', { name: '검색' })).toBeVisible()
})
it('진입 재확인 실패에는 예약/검색을 숨기고 성공한 재시도만 화면을 연다', async () => {
  const client = clientWithOldSession(), session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  show(client); expectPrivateScreenHidden()
  await act(async () => session.reject(new AuthApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE')))
  expect(await screen.findByRole('alert')).toHaveTextContent('계정을 확인하지 못했습니다.')
  expectPrivateScreenHidden(); expect(fetch).not.toHaveBeenCalled()
  vi.mocked(authApi.me).mockResolvedValue(admin)
  fireEvent.click(screen.getByRole('button', { name: '계정 다시 확인' }))
  expect(await screen.findByText(row.memberName)).toBeVisible()
})
it.each([null, user, other, 'error' as const])('탭 복귀의 서버 확인 동안 목록·열린 상세·검색을 숨긴다: %j', async target => {
  const client = clientWithOldSession()
  show(client); await screen.findByText(row.memberName)
  fireEvent.click(screen.getByRole('button', { name: '상세보기' }))
  await screen.findByRole('dialog')
  const session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  focusManager.setFocused(false)
  await act(async () => focusManager.setFocused(true))
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('계정'))
  expectPrivateScreenHidden(); expect(fetch).not.toHaveBeenCalled()
  if (target === 'error') {
    await act(async () => session.reject(new AuthApiError(503, 'SERVICE_TEMPORARILY_UNAVAILABLE')))
    await screen.findByRole('alert'); expectPrivateScreenHidden(); expect(fetch).not.toHaveBeenCalled()
  } else {
    await act(async () => session.resolve(target))
    await expectConfirmedTarget(client, target)
  }
})

// admin-closures를분류에서빼면화면밖세션변경후캐시/요청이살아남아실패해야한다.
it.each([null, user, other])('화면 밖 세션 변경은 제한 사유 캐시와 진행 요청을 폐기하고 늦은 응답도 남기지 않는다: %j', async target => {
  const client = clientWithOldSession(), cached = ['admin-closures', admin.id, 0, ''], background = ['admin-closures', admin.id, 1, '']
  client.setQueryData(cached, closurePage()); client.setQueryData(['availability', '7', '2027-01-05'], { public: true })
  const network = deferred<Response>(); let signal!: AbortSignal
  vi.stubGlobal('fetch', vi.fn().mockImplementation((_url: string, init: RequestInit) => { signal = init.signal as AbortSignal; return network.promise }))
  show(client, <AuthNavigation />)
  const pending = client.fetchQuery({ queryKey: background, queryFn: ({ signal }) => closureApi.list(1, '', signal) }).catch(() => undefined)
  await waitFor(() => expect(signal).toBeDefined())
  vi.mocked(authApi.me).mockResolvedValue(target)
  await act(async () => { await client.invalidateQueries({ queryKey: memberKey }) })
  expect(client.getQueryData(memberKey)).toEqual(target)
  expect(signal.aborted).toBe(true)
  expect(client.getQueryState(cached)).toBeUndefined()
  expect(client.getQueryState(background)).toBeUndefined()
  await act(async () => { network.resolve(json(closurePage(1))); await pending })
  expect(client.getQueriesData({ queryKey: ['admin-closures'] })).toEqual([])
  expect(client.getQueryData(['availability', '7', '2027-01-05'])).toEqual({ public: true })
})
it('동일 운영자의 정상 세션 확인은 기존 제한 캐시를 보존한다', async () => {
  const client = clientWithOldSession(), key = ['admin-closures', admin.id, 0, '']
  client.setQueryData(key, closurePage()); show(client, <AuthNavigation />)
  await act(async () => { await client.invalidateQueries({ queryKey: memberKey }) })
  expect(client.getQueryData(key)).toEqual(closurePage())
})
it('취소된 옛 인증 응답은 새 운영자의 제한 캐시를 삭제하지 않는다', async () => {
  const client = clientWithOldSession(), session = deferred<Member | null>()
  show(client, <AuthNavigation />)
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  const pending = client.invalidateQueries({ queryKey: memberKey })
  await act(async () => { await Promise.resolve() })
  await act(async () => { await replaceSession(client, other) })
  const key = ['admin-closures', other.id, 0, '']; client.setQueryData(key, closurePage())
  await act(async () => { session.resolve(null); await pending })
  expect(client.getQueryData(memberKey)).toEqual(other)
  expect(client.getQueryData(key)).toEqual(closurePage())
})


it('같은 운영자의 탭 재확인은 작성 중 조건과 적용한 검색을 보존하고 확인 전에는 오래된 목록도 재요청하지 않는다', async () => {
  const client = clientWithOldSession()
  show(client); await screen.findByText(row.memberName)
  fireEvent.change(screen.getByLabelText('룸 번호'), { target: { value: '7' } })
  fireEvent.click(screen.getByRole('button', { name: '검색' }))
  await screen.findByText('새 계정 예약자')
  fireEvent.change(screen.getByLabelText('룸 번호'), { target: { value: '8' } })
  const applied = ['admin', 'reservations', admin.id, parseFilters({ roomId: '7' })]
  client.setQueryData(applied, reservationPage('새 계정 예약자'), { updatedAt: Date.now() - 60_000 })
  vi.mocked(fetch).mockClear()
  const session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  focusManager.setFocused(false)
  await act(async () => focusManager.setFocused(true))
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('계정'))
  expect(screen.queryByText('새 계정 예약자')).not.toBeInTheDocument()
  expect(fetch).not.toHaveBeenCalled()
  await act(async () => session.resolve(admin))
  await screen.findByText('새 계정 예약자')
  expect(screen.getByLabelText('룸 번호')).toHaveValue('8')
  const url = new URL(vi.mocked(fetch).mock.calls.at(-1)![0] as string, 'http://localhost')
  expect(url.searchParams.get('roomId')).toBe('7')
})


it('오프라인으로 서버 확인이 보류되어도 이전 예약을 표시하지 않는다', async () => {
  onlineManager.setOnline(false)
  const client = clientWithOldSession(), session = deferred<Member | null>()
  vi.mocked(authApi.me).mockReturnValue(session.promise)
  show(client)
  expectPrivateScreenHidden()
  expect(screen.getByRole('status')).toHaveTextContent('계정')
  expect(fetch).not.toHaveBeenCalled()
  await act(async () => onlineManager.setOnline(true))
  await act(async () => session.resolve(null))
  await screen.findByRole('link', { name: '로그인하기' })
  expectPrivateScreenHidden()
})
