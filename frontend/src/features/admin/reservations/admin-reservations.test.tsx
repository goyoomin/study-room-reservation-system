import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminReservationsPage } from './AdminReservationsPage'
import { createAdminReservationsApi, parseFilters } from './api'
import { authApi } from '../../auth/api'
import { AuthNavigation } from '../../auth/AuthPages'
import { adminReservationsApi } from './api'
import { memberKey, replaceSession, useVerifiedSession } from '../../auth/session'

vi.mock('../../auth/api', async original => ({ ...await original<typeof import('../../auth/api')>(), authApi: { me: vi.fn() } }))
const admin={id:'1',name:'가상운영자',email:'admin@example.test',role:'ADMIN' as const,createdAt:'2027-01-01T00:00:00Z',updatedAt:'2027-01-01T00:00:00Z'}
const row={id:'9007199254741001',memberId:'5',roomId:'9007199254740993',roomName:'가상룸',memberName:'가상예약자',startAt:'2027-01-05T01:00:00Z',endAt:'2027-01-05T02:00:00Z',attendeeCount:2,status:'ACTIVE',createdAt:'2027-01-01T00:00:00Z',updatedAt:'2027-01-01T00:00:00Z',cancelledAt:null,cancelledBy:null}
const page=(rows:unknown[]=[row],total=rows.length,index=0)=>({content:rows,page:index,size:20,totalElements:total})
const response=(value:unknown,status=200)=>new Response(JSON.stringify(value),{status})
function setup(member:typeof admin|{role:'USER'}&Omit<typeof admin,'role'>|null=admin) {
  vi.mocked(authApi.me).mockResolvedValue(member)
  const client=new QueryClient({defaultOptions:{queries:{retry:false,staleTime:30000}}});client.setQueryData(memberKey,member)
  const view=render(<QueryClientProvider client={client}><MemoryRouter><AdminReservationsPage/></MemoryRouter></QueryClientProvider>)
  return {client,...view}
}
beforeEach(()=>{vi.mocked(authApi.me).mockResolvedValue(admin);vi.stubGlobal('fetch',vi.fn().mockResolvedValue(response(page())))})
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})

describe('운영자 검색 API',()=>{
  it('주피터 경로·세션·no-store와 필터를 보내며 큰ID를 보존한다',async()=>{
    const fetcher=vi.fn().mockResolvedValue(response(page()));vi.stubGlobal('fetch',fetcher)
    const result=await createAdminReservationsApi('/jupyter/user/sample/proxy/absolute/5173/').list(parseFilters({roomId:'9007199254740993',status:'ACTIVE'}),new AbortController().signal)
    expect(result.content[0].id).toBe('9007199254741001')
    const url=new URL(fetcher.mock.calls[0][0],'http://localhost')
    expect(url.pathname).toBe('/jupyter/user/sample/proxy/absolute/5173/api/v1/admin/reservations')
    expect(url.searchParams.get('roomId')).toBe('9007199254740993')
    expect(url.searchParams.get('status')).toBe('ACTIVE')
    expect(fetcher.mock.calls[0][1]).toMatchObject({credentials:'same-origin',cache:'no-store'})
  })
  it.each([{roomId:'9223372036854775808'},{roomId:'01'},{page:2147483648},{size:101},{startDate:'2027-01-01'},{startDate:'2027-02-30',endDate:'2027-03-01'},{startDate:'2027-01-01',endDate:'2027-04-01'},{sort:'id,asc'},{status:'RELEASED'}])('잘못된 검색 조건을 거절한다: %j',bad=>{
    expect(()=>parseFilters(bad)).toThrow()
  })
  it('90일과 빈 날짜 기본값을 허용한다',()=>{
    expect(parseFilters({startDate:'2027-01-01',endDate:'2027-03-31'}).endDate).toBe('2027-03-31')
    expect(parseFilters({startDate:'',endDate:'',roomId:'',status:''})).toEqual({page:0,size:20,sort:'startAt,asc'})
  })
  it('숫자ID·이메일·잘못된 페이지 응답을 성공으로 표시하지 않는다',async()=>{
    for(const bad of [page([{...row,id:9007199254741000}]),page([{...row,email:'private@example.test'}]),{...page(),page:1}]){
      vi.stubGlobal('fetch',vi.fn().mockResolvedValue(response(bad)))
      await expect(createAdminReservationsApi('/').list(parseFilters({}),new AbortController().signal)).rejects.toThrow()
    }
  })
})

describe('운영자 현황 화면',()=>{
  it.each([null,{...admin,role:'USER' as const}])('권한 없는 계정은 개인정보 조회를 시작하지 않는다',async member=>{
    setup(member);await screen.findByRole('heading',{name:'운영자 예약 현황'})
    expect(screen.queryByText('가상예약자')).not.toBeInTheDocument()
    expect(vi.mocked(fetch)).not.toHaveBeenCalled()
    expect(await screen.findByText(member?'운영자만 이용할 수 있습니다.':'로그인이 필요합니다.')).toBeVisible()
  })
  it('서울 시간·예약자·상태를 보여 주고 이메일을 표시하지 않는다',async()=>{
    setup();expect(await screen.findByText('가상예약자')).toBeVisible()
    expect(screen.getByText('9007199254741001')).toBeVisible()
    expect(screen.getByText(/10:00/)).toBeVisible()
    expect(screen.queryByText('admin@example.test')).not.toBeInTheDocument()
  })
  it('다음 페이지 이후 새 검색은 0페이지부터 모든 조건을 함께 보낸다',async()=>{
    vi.stubGlobal('fetch',vi.fn().mockImplementation((path:string)=>{
      const p=new URL(path,'http://localhost').searchParams
      return Promise.resolve(response(page([row],21,Number(p.get('page')??0))))
    }));setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'다음'}));await waitFor(()=>expect(screen.getByText('2 페이지')).toBeVisible())
    fireEvent.change(screen.getByLabelText('시작일'),{target:{value:'2027-01-05'}})
    fireEvent.change(screen.getByLabelText('종료일'),{target:{value:'2027-01-05'}})
    fireEvent.change(screen.getByLabelText('룸 번호'),{target:{value:'9007199254740993'}})
    fireEvent.change(screen.getByLabelText('예약 상태'),{target:{value:'CANCELLED'}})
    fireEvent.change(screen.getByLabelText('정렬'),{target:{value:'createdAt,desc'}})
    fireEvent.click(screen.getByRole('button',{name:'검색'}))
    await waitFor(()=>expect(screen.getByText('1 페이지')).toBeVisible())
    const url=new URL(vi.mocked(fetch).mock.calls.at(-1)![0] as string,'http://localhost')
    expect(Object.fromEntries(url.searchParams)).toEqual({startDate:'2027-01-05',endDate:'2027-01-05',roomId:'9007199254740993',status:'CANCELLED',sort:'createdAt,desc',page:'0',size:'20'})
  })
  it('같은 조건으로 검색해도 서버의 최신 결과를 다시 조회한다',async()=>{
    const fetcher=vi.fn().mockResolvedValueOnce(response(page())).mockResolvedValue(response(page([{...row,memberName:'갱신된 예약자'}])))
    vi.stubGlobal('fetch',fetcher);setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'검색'}))
    expect(await screen.findByText('갱신된 예약자')).toBeVisible()
    expect(screen.queryByText('가상예약자')).not.toBeInTheDocument()
  })
  it('잘못된 날짜 한쪽 입력은 서버 검색을 보내지 않고 안내한다',async()=>{
    setup();await screen.findByText('가상예약자');const calls=vi.mocked(fetch).mock.calls.length
    fireEvent.change(screen.getByLabelText('시작일'),{target:{value:'2027-01-05'}});fireEvent.click(screen.getByRole('button',{name:'검색'}))
    expect(await screen.findByRole('alert')).toHaveTextContent('검색 조건')
    expect(vi.mocked(fetch).mock.calls).toHaveLength(calls)
  })
  it('늦은 이전 응답이 새로운 검색 결과를 덮지 않는다',async()=>{
    let resolveOld!:(v:Response)=>void
    vi.stubGlobal('fetch',vi.fn().mockImplementation((path:string)=>{
      const status=new URL(path,'http://localhost').searchParams.get('status')
      if(status==='ACTIVE')return new Promise<Response>(r=>{resolveOld=r})
      return Promise.resolve(response(page([{...row,memberName:status==='CANCELLED'?'새 검색 결과':'최초 결과',status:status??'ACTIVE'}])))
    }));setup();await screen.findByText('최초 결과')
    fireEvent.change(screen.getByLabelText('예약 상태'),{target:{value:'ACTIVE'}});fireEvent.click(screen.getByRole('button',{name:'검색'}))
    await waitFor(()=>expect(resolveOld).toBeDefined())
    fireEvent.change(screen.getByLabelText('예약 상태'),{target:{value:'CANCELLED'}});fireEvent.click(screen.getByRole('button',{name:'검색'}))
    await screen.findByText('새 검색 결과');await act(async()=>resolveOld(response(page([{...row,memberName:'늦은 예전 결과'}]))))
    expect(screen.getByText('새 검색 결과')).toBeVisible();expect(screen.queryByText('늦은 예전 결과')).not.toBeInTheDocument()
  })
  it.each([401,403])('조회 중 %s 응답이면 이전 개인정보와 캐시를 제거한다',async status=>{
    const {client}=setup();await screen.findByText('가상예약자')
    vi.mocked(authApi.me).mockResolvedValue(status===401?null:{...admin,role:'USER' as const})
    vi.stubGlobal('fetch',vi.fn().mockResolvedValue(response({detail:'unsafe private@example.test'},status)))
    await act(async()=>{await client.invalidateQueries({queryKey:['admin','reservations']})})
    await waitFor(()=>expect(screen.queryByText('가상예약자')).not.toBeInTheDocument())
    await waitFor(()=>expect(client.getQueriesData({queryKey:['admin','reservations']}).every(([,v])=>!v)).toBe(true))
    expect(screen.queryByText(/unsafe/)).not.toBeInTheDocument()
  })
  it('다른 운영자로 바뀌면 이전 운영자의 결과를 재사용하지 않는다',async()=>{
    const {client}=setup();await screen.findByText('가상예약자')
    let resolve!:(v:Response)=>void;vi.stubGlobal('fetch',vi.fn().mockImplementation(()=>new Promise<Response>(r=>{resolve=r})))
    await act(async()=>{client.setQueryData(memberKey,{...admin,id:'2'})})
    await waitFor(()=>expect(screen.queryByText('가상예약자')).not.toBeInTheDocument())
    await act(async()=>resolve(response(page([{...row,memberName:'다른 운영자 결과'}]))))
    expect(await screen.findByText('다른 운영자 결과')).toBeVisible()
  })
  it('로그아웃 상태가 되면 조회 결과를 즉시 숨긴다',async()=>{
    const {client}=setup();await screen.findByText('가상예약자')
    await act(async()=>{client.setQueryData(memberKey,null)})
    await waitFor(()=>expect(screen.queryByText('가상예약자')).not.toBeInTheDocument())
    expect(screen.getByRole('link',{name:'로그인하기'})).toBeVisible()
  })
  it('서버 오류를 빈 결과로 숨기지 않고 재시도로 회복한다',async()=>{
    vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(response({},503)).mockResolvedValue(response(page([]))))
    setup();expect(await screen.findByRole('alert')).toHaveTextContent('불러오지 못했습니다')
    expect(screen.queryByText('조건에 맞는 예약이 없습니다.')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button',{name:'다시 시도'}));expect(await screen.findByText('조건에 맞는 예약이 없습니다.')).toBeVisible()
  })
  it('지난 활성 예약은 방문 완료 대신 기간 종료로, 취소 예약은 취소 시각으로 표시한다',async()=>{
    vi.stubGlobal('fetch',vi.fn().mockResolvedValue(response(page([{...row,startAt:'2020-01-05T01:00:00Z',endAt:'2020-01-05T02:00:00Z'}, {...row,id:'8',status:'CANCELLED',cancelledAt:'2027-01-02T00:00:00Z',cancelledBy:'5'}]))))
    setup();expect(await screen.findByText('종료 · 방문 여부 미확인')).toBeVisible()
    expect(screen.getByText('취소',{selector:'strong'})).toBeVisible();expect(screen.getByText(/취소 시각/)).toBeVisible()
  })
})


describe('운영 검색 화면을 닫은 뒤 세션 재확인',()=>{
  it.each([null,{...admin,role:'USER' as const},{...admin,id:'2'}])('auth/me 변경은 이전 개인정보 캐시도 제거한다: %j',async target=>{
    const {client,unmount}=setup();await screen.findByText('가상예약자')
    const oldKey=client.getQueriesData({queryKey:['admin','reservations']})[0][0]
    unmount()
    expect(client.getQueryData(oldKey)).toBeDefined()
    vi.mocked(authApi.me).mockResolvedValue(target)
    render(<QueryClientProvider client={client}><MemoryRouter><AuthNavigation/></MemoryRouter></QueryClientProvider>)
    await act(async()=>{await client.invalidateQueries({queryKey:memberKey})})
    await waitFor(()=>expect(client.getQueryData(memberKey)).toEqual(target))
    expect(client.getQueryState(oldKey)).toBeUndefined()
  })
  it('화면 밖에서 진행 중인 이전 운영자 요청도 취소하고 늦은 응답을 저장하지 않는다',async()=>{
    const {client,unmount}=setup();await screen.findByText('가상예약자');unmount()
    let signal!:AbortSignal,resolve!:(v:Response)=>void
    vi.stubGlobal('fetch',vi.fn().mockImplementation((_path:string,init:RequestInit)=>{
      signal=init.signal as AbortSignal;return new Promise<Response>(r=>{resolve=r})
    }))
    const key=['admin','reservations',admin.id,'background']
    const pending=client.fetchQuery({queryKey:key,queryFn:({signal})=>adminReservationsApi.list(parseFilters({}),signal)}).catch(()=>undefined)
    vi.mocked(authApi.me).mockResolvedValue(null)
    render(<QueryClientProvider client={client}><MemoryRouter><AuthNavigation/></MemoryRouter></QueryClientProvider>)
    await act(async()=>{await client.invalidateQueries({queryKey:memberKey})})
    expect(signal.aborted).toBe(true)
    await act(async()=>{resolve(response(page()));await pending})
    expect(client.getQueryState(key)).toBeUndefined()
  })
  it('취소된 옛 인증 응답은 새 로그인 계정의 결과를 제거하지 않는다',async()=>{
    const {client,unmount}=setup();await screen.findByText('가상예약자');unmount()
    let resolve!:(v:typeof admin|null)=>void
    vi.mocked(authApi.me).mockImplementation(()=>new Promise(r=>{resolve=r}))
    render(<QueryClientProvider client={client}><MemoryRouter><AuthNavigation/></MemoryRouter></QueryClientProvider>)
    const pending=client.invalidateQueries({queryKey:memberKey})
    await waitFor(()=>expect(resolve).toBeDefined())
    await act(async()=>{await replaceSession(client,{...admin,id:'2'})})
    const key=['admin','reservations','2',{}];client.setQueryData(key,page([{...row,memberName:'새 계정 예약자'}]))
    await act(async()=>{resolve(null);await pending})
    expect(client.getQueryData(memberKey)).toMatchObject({id:'2'})
    expect(client.getQueryData(key)).toBeDefined()
  })
})


describe('운영 예약 시안 상호작용',()=>{
  beforeEach(()=>{
    Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.setAttribute('open','')}})
    Object.defineProperty(HTMLDialogElement.prototype,'close',{configurable:true,value:function(this:HTMLDialogElement){this.removeAttribute('open')}})
  })
  afterEach(()=>{cleanup();Reflect.deleteProperty(HTMLDialogElement.prototype,'showModal');Reflect.deleteProperty(HTMLDialogElement.prototype,'close')})
  it('조회된 실제 예약의 상세만 표시하고 닫을 수 있다',async()=>{
    setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'상세보기'}))
    const detail=await screen.findByRole('dialog',{name:'예약 상세 정보'})
    expect(within(detail).getByText('9007199254741001')).toBeVisible()
    expect(within(detail).getByText('가상예약자')).toBeVisible()
    expect(within(detail).getByText('2명')).toBeVisible()
    expect(detail).not.toHaveTextContent('admin@example.test')
    fireEvent.click(within(detail).getByRole('button',{name:'닫기'}))
    await waitFor(()=>expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })
  it('초기화는 작성 중인 조건과 페이지를 버리고 기본 조건을 새로 조회한다',async()=>{
    const fetcher=vi.fn().mockImplementation((path:string)=>{
      const p=new URL(path,'http://localhost').searchParams
      return Promise.resolve(response(page([row],21,Number(p.get('page')??0))))
    });vi.stubGlobal('fetch',fetcher);setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'다음'}));await screen.findByText('2 페이지')
    fireEvent.change(screen.getByLabelText('룸 번호'),{target:{value:'9007199254740993'}})
    fireEvent.change(screen.getByLabelText('예약 상태'),{target:{value:'CANCELLED'}})
    fireEvent.click(screen.getByRole('button',{name:'초기화'}))
    await screen.findByText('1 페이지');await waitFor(()=>expect(screen.getByLabelText('룸 번호')).toHaveValue(''))
    expect(screen.getByLabelText('예약 상태')).toHaveValue('')
    const url=new URL(fetcher.mock.calls.at(-1)![0] as string,'http://localhost')
    expect(Object.fromEntries(url.searchParams)).toEqual({sort:'startAt,asc',page:'0',size:'20'})
  })
  it('상세를 연 뒤 재조회하면 이전 상세를 즉시 버리고 성공 후에도 자동으로 다시 열지 않는다',async()=>{
    const {client}=setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'상세보기'}));await screen.findByRole('dialog')
    let resolve!:(v:Response)=>void
    vi.stubGlobal('fetch',vi.fn().mockImplementation(()=>new Promise<Response>(r=>{resolve=r})))
    let pending!:Promise<void>
    await act(async()=>{pending=client.invalidateQueries({queryKey:['admin','reservations']})})
    await waitFor(()=>expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    await act(async()=>{resolve(response(page([{...row,memberName:'갱신된 예약자'}])));await pending})
    await screen.findByText('갱신된 예약자')
    await waitFor(()=>expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })
  it('로그아웃은 열려 있는 상세의 개인정보도 제거한다',async()=>{
    const {client}=setup();await screen.findByText('가상예약자')
    fireEvent.click(screen.getByRole('button',{name:'상세보기'}));await screen.findByRole('dialog')
    await act(async()=>{client.setQueryData(memberKey,null)})
    await waitFor(()=>expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(screen.queryByText('가상예약자')).not.toBeInTheDocument()
  })
})

it('새 내 예약 가드의 세션 재확인도 이전 운영자 개인정보 캐시를 제거한다',async()=>{
  function VerifiedProbe(){const session=useVerifiedSession();return <p>{session.data?.role??'익명'}</p>}
  const {client,unmount}=setup();await screen.findByText('가상예약자')
  const oldKey=client.getQueriesData({queryKey:['admin','reservations']})[0][0]
  unmount();vi.mocked(authApi.me).mockResolvedValue({...admin,role:'USER' as const})
  render(<QueryClientProvider client={client}><VerifiedProbe/></QueryClientProvider>)
  await screen.findByText('USER')
  expect(client.getQueryState(oldKey)).toBeUndefined()
})
