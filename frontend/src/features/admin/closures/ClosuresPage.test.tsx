import '@testing-library/jest-dom/vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { ClosuresPage } from './ClosuresPage'
import { closureApi, createClosureApi, ClosureApiError } from './api'
import { adminRoomApi } from '../rooms/api'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), closureApi: { list: vi.fn(), create: vi.fn(), release: vi.fn() } }))
vi.mock('../rooms/api', async original => ({ ...await original<typeof import('../rooms/api')>(), adminRoomApi: { list: vi.fn() } }))
const room = { id:'1', name:'가상 룸', location:'2층', capacity:4, description:null, status:'ACTIVE' as const, createdAt:'2026-01-01T00:00:00Z', updatedAt:'2026-01-01T00:00:00Z' }
const closure = { id:'2', roomId:'1', startAt:'2027-01-05T01:00:00Z', endAt:'2027-01-05T02:00:00Z', reason:'청소', status:'ACTIVE' as const,
  createdBy:'1', releasedBy:null, createdAt:'2026-01-01T00:00:00Z', updatedAt:'2026-01-01T00:00:00Z', releasedAt:null }
function setup() { const client = new QueryClient({ defaultOptions:{ queries:{ retry:false }, mutations:{ retry:false } } }); render(<QueryClientProvider client={client}><ClosuresPage memberId="1" /></QueryClientProvider>); return client }
beforeEach(() => { vi.resetAllMocks(); vi.mocked(adminRoomApi.list).mockResolvedValue({ content:[room], page:0,size:20,totalElements:1 }); vi.mocked(closureApi.list).mockResolvedValue({ content:[closure],page:0,size:20,totalElements:1 }) })
afterEach(() => { cleanup(); vi.unstubAllGlobals() })
it('한국 시간으로 제한을 등록하고 가용성 캐시를 무효화한다', async () => {
  vi.mocked(closureApi.create).mockResolvedValue(closure); const client = setup(); client.setQueryData(['availability','1','2027-01-05'],{})
  await screen.findByRole('option', { name:'가상 룸' }); fireEvent.change(screen.getByLabelText('스터디룸'), { target:{ value:'1' } })
  fireEvent.change(screen.getByLabelText('시작 시각 (한국 시간)'), { target:{ value:'2027-01-05T10:05' } })
  fireEvent.change(screen.getByLabelText('종료 시각 (한국 시간)'), { target:{ value:'2027-01-05T10:06' } })
  fireEvent.change(screen.getByLabelText('제한 사유'), { target:{ value:'청소' } }); fireEvent.click(screen.getByRole('button', { name:'제한 등록' }))
  await waitFor(() => expect(closureApi.create).toHaveBeenCalledWith({ roomId:'1', startAt:'2027-01-05T10:05:00+09:00', endAt:'2027-01-05T10:06:00+09:00', reason:'청소' }))
  await waitFor(() => expect(client.getQueryState(['availability','1','2027-01-05'])?.isInvalidated).toBe(true))
})
it('명시적 확인 전에는 해제하지 않고 실패 사유를 표시한다', async () => {
  vi.mocked(closureApi.release).mockRejectedValue(new ClosureApiError(503,'SERVICE_TEMPORARILY_UNAVAILABLE')); setup()
  fireEvent.click(await screen.findByRole('button', { name:'제한 해제' })); expect(closureApi.release).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button',{ name:'해제 확인' })); expect(await screen.findByRole('alert')).toHaveTextContent('요청을 처리하지 못했습니다')
})
it('CSRF 발급 후 해제 요청을 전송한다', async () => {
  const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName:'X-CSRF-TOKEN', token:'fake' })).mockResolvedValueOnce(new Response(null,{status:204}))
  vi.stubGlobal('fetch',fetcher); await createClosureApi('/jupyter/test/').release('2')
  expect(fetcher.mock.calls[1][0]).toBe('/jupyter/test/api/v1/admin/closures/2'); expect(new Headers(fetcher.mock.calls[1][1].headers).get('X-CSRF-TOKEN')).toBe('fake')
})
