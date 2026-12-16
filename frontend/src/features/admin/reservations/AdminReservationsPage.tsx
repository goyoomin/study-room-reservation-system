import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { memberKey, replaceSession, useSession } from '../../auth/session'
import { AdminReservationsError, adminReservationsApi, parseFilters, type Filters } from './api'
import './reservations.css'

export function AdminReservationsPage(){
  const session=useSession()
  return <main className="shell admin-reservations"><header className="page-header"><p className="eyebrow">STUDYROOM</p><h1>운영자 예약 현황</h1><p>예약 기간과 상태를 확인하고 필요한 예약을 찾아보세요.</p></header>
    {session.isPending?<p role="status">계정을 확인하고 있습니다.</p>:session.isError?<div role="alert"><p>계정을 확인하지 못했습니다.</p><button onClick={()=>void session.refetch()}>계정 다시 확인</button></div>:!session.data?<><p>로그인이 필요합니다.</p><Link to="/login">로그인하기</Link></>:session.data.role!=='ADMIN'?<p role="alert">운영자만 이용할 수 있습니다.</p>:<ReservationSearch key={session.data.id} memberId={session.data.id}/>}
  </main>
}
const initial={startDate:'',endDate:'',roomId:'',status:'',sort:'startAt,asc',size:'20'}
function ReservationSearch({memberId}:{memberId:string}){
  const client=useQueryClient()
  const [draft,setDraft]=useState(initial)
  const [filters,setFilters]=useState<Filters>(()=>parseFilters({}))
  const [validation,setValidation]=useState('')
  const [blocked,setBlocked]=useState(false)
  const [now,setNow]=useState(Date.now)
  useEffect(()=>{const timer=setInterval(()=>setNow(Date.now()),30000);return()=>clearInterval(timer)},[])
  const query=useQuery({queryKey:['admin','reservations',memberId,filters],queryFn:({signal})=>adminReservationsApi.list(filters,signal),enabled:!blocked,retry:false})
  const errorStatus=query.error instanceof AdminReservationsError?query.error.status:undefined
  useEffect(()=>{
    if(errorStatus===401){void replaceSession(client,null);return}
    if(errorStatus===403){void client.cancelQueries({queryKey:['admin','reservations']}).then(()=>{setBlocked(true);client.removeQueries({queryKey:['admin','reservations']});return client.invalidateQueries({queryKey:memberKey})})}
  },[client,errorStatus])
  function search(event:FormEvent){event.preventDefault();try{const next=parseFilters({...draft,page:0,size:Number(draft.size)});setValidation('');setFilters(next);void client.invalidateQueries({queryKey:['admin','reservations',memberId,next],exact:true})}catch{setValidation('검색 조건을 확인해 주세요. 시작일·종료일을 함께 입력하고 기간은 90일 이내로 선택해 주세요.')}}
  if(blocked||errorStatus===403)return <p role="alert">운영자 권한을 다시 확인해 주세요.</p>
  if(errorStatus===401)return <><p role="alert">다시 로그인해 주세요.</p><Link to="/login">로그인하기</Link></>
  const field=(name:keyof typeof initial)=>({value:draft[name],onChange:(e:ChangeEvent<HTMLInputElement|HTMLSelectElement>)=>setDraft(v=>({...v,[name]:e.target.value}))})
  return <><form className="reservation-search notice" onSubmit={search} noValidate aria-label="예약 검색">
    <p id="reservation-date-help">두 날짜를 비우면 서버 기준 서울 오늘부터 7일을 조회합니다. 최대 90일, 날짜 양끝 포함입니다.</p>
    <div className="reservation-filters"><label>시작일<input type="date" aria-describedby="reservation-date-help" {...field('startDate')}/></label><label>종료일<input type="date" aria-describedby="reservation-date-help" {...field('endDate')}/></label><label>룸 번호<input type="text" inputMode="numeric" {...field('roomId')}/></label>
      <label>예약 상태<select {...field('status')}><option value="">전체</option><option value="ACTIVE">활성</option><option value="CANCELLED">취소</option></select></label>
      <label>정렬<select {...field('sort')}><option value="startAt,asc">시작 시간 빠른 순</option><option value="startAt,desc">시작 시간 늦은 순</option><option value="createdAt,desc">최근 신청 순</option></select></label>
      <label>페이지 크기<select {...field('size')}><option value="20">20건</option><option value="50">50건</option><option value="100">100건</option></select></label></div>
    <button type="submit">검색</button>{validation&&<p role="alert">{validation}</p>}</form>
    {query.isFetching&&<p role="status">예약 현황을 불러오는 중입니다.</p>}
    {query.isError&&<div role="alert" className="notice"><p>예약 현황을 불러오지 못했습니다.</p><button onClick={()=>void query.refetch()}>다시 시도</button></div>}
    {query.isSuccess&&<section aria-label="예약 검색 결과" aria-busy={query.isFetching}><p aria-live="polite">전체 {query.data.totalElements}건 · 서울 시간 기준</p>
      {query.data.content.length===0?<p className="notice">조건에 맞는 예약이 없습니다.</p>:<ul className="reservation-results">{query.data.content.map(row=><li className="notice" key={row.id}>
        <div className="reservation-row-heading"><h2>{row.roomName}</h2><strong>{row.status==='CANCELLED'?'취소':Date.parse(row.endAt)<=now?'종료 · 방문 여부 미확인':'활성'}</strong></div>
        <dl><div><dt>예약 번호</dt><dd>{row.id}</dd></div><div><dt>룸 번호</dt><dd>{row.roomId}</dd></div><div><dt>예약자</dt><dd>{row.memberName}</dd></div><div><dt>예약 시간</dt><dd>{format(row.startAt)} ~ {format(row.endAt)}</dd></div><div><dt>인원</dt><dd>{row.attendeeCount}명</dd></div><div><dt>신청 시각</dt><dd>{format(row.createdAt)}</dd></div>{row.cancelledAt&&<div><dt>취소 시각</dt><dd>{format(row.cancelledAt)}</dd></div>}</dl>
      </li>)}</ul>}
      <nav className="pagination" aria-label="예약 현황 페이지"><button disabled={filters.page===0||query.isFetching} onClick={()=>setFilters(v=>({...v,page:v.page-1}))}>이전</button><span aria-live="polite">{filters.page+1} 페이지</span><button disabled={query.isFetching||filters.page===2147483647||(filters.page+1)*filters.size>=query.data.totalElements} onClick={()=>setFilters(v=>({...v,page:v.page+1}))}>다음</button></nav>
    </section>}</>
}
const formatter=new Intl.DateTimeFormat('ko-KR',{timeZone:'Asia/Seoul',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hourCycle:'h23'})
function format(value:string){return formatter.format(new Date(value))}
