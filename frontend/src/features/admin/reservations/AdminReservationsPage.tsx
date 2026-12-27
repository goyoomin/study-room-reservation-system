import { useEffect, useRef, useState, type ChangeEvent, type FormEvent, type Dispatch, type SetStateAction } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { memberKey, replaceSession, useVerifiedSession } from '../../auth/session'
import { StudyIcon } from '../../../shared/StudyIcon'
import { AdminReservationsError, adminReservationsApi, parseFilters, type Filters } from './api'
import './reservations.css'

type ReservationPage = Awaited<ReturnType<typeof adminReservationsApi.list>>
type Reservation = ReservationPage['content'][number]

export function AdminReservationsPage() {
  const session = useVerifiedSession()
  const checking = session.isPending || session.isFetching || session.isPaused
  const authorized = !checking && !session.isError && session.data?.role === 'ADMIN'
  return <div className={`admin-workspace${authorized ? ' is-authorized' : ''}`}>
    {authorized && <aside className="admin-sidebar"><nav aria-label="운영 메뉴">
      <Link to="/admin/rooms"><StudyIcon name="book" />룸 관리</Link>
      <Link to="/admin/reservations" aria-current="page"><StudyIcon name="clock" />예약 현황</Link>
    </nav></aside>}
    <main className="admin-reservations">
      <header className="admin-page-heading"><h1>운영자 예약 현황</h1><p>비활성화된 룸의 기존 예약 내역도 보존되어 조회할 수 있습니다.</p></header>
      {checking ? <p role="status">계정을 확인하고 있습니다.</p>
        : session.isError ? <div role="alert"><p>계정을 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>계정 다시 확인</button></div>
        : !session.data ? <><p>로그인이 필요합니다.</p><Link to="/login">로그인하기</Link></>
        : !authorized ? <p role="alert">운영자만 이용할 수 있습니다.</p> : null}
      {session.data?.role === 'ADMIN' && <ReservationSearchState key={session.data.id} memberId={session.data.id} verified={authorized} />}
    </main>
  </div>
}
const initial = { startDate: '', endDate: '', roomId: '', status: '', sort: 'startAt,asc', size: '20' }
type StatePair<T> = [T, Dispatch<SetStateAction<T>>]
function ReservationSearchState({ memberId, verified }: { memberId: string; verified: boolean }) {
  // 같은 계정의 검색 조건을 보존하고 개인정보 조회·상세는 확인 중에 닫는다.
  const draftState = useState(initial)
  const filtersState = useState<Filters>(() => parseFilters({}))
  const validationState = useState('')
  return verified ? <ReservationSearch memberId={memberId} draftState={draftState} filtersState={filtersState} validationState={validationState} /> : null
}
function ReservationSearch({ memberId, draftState, filtersState, validationState }: {
  memberId: string; draftState: StatePair<typeof initial>; filtersState: StatePair<Filters>; validationState: StatePair<string>
}) {
  const client = useQueryClient()
  const [draft, setDraft] = draftState
  const [filters, setFilters] = filtersState
  const [validation, setValidation] = validationState
  const [blocked, setBlocked] = useState(false)
  const [now, setNow] = useState(Date.now)
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 30000); return () => clearInterval(timer) }, [])
  const query = useQuery({ queryKey: ['admin', 'reservations', memberId, filters], queryFn: ({ signal }) => adminReservationsApi.list(filters, signal), enabled: !blocked, retry: false, refetchOnWindowFocus: false, refetchOnReconnect: false })
  const errorStatus = query.error instanceof AdminReservationsError ? query.error.status : undefined
  useEffect(() => {
    if (errorStatus === 401) { void replaceSession(client, null); return }
    if (errorStatus === 403) { void client.cancelQueries({ queryKey: ['admin', 'reservations'] }).then(() => { setBlocked(true); client.removeQueries({ queryKey: ['admin', 'reservations'] }); return client.invalidateQueries({ queryKey: memberKey }) }) }
  }, [client, errorStatus])
  function apply(next: Filters) {
    setValidation(''); setFilters(next)
    void client.invalidateQueries({ queryKey: ['admin', 'reservations', memberId, next], exact: true })
  }
  function search(event: FormEvent) {
    event.preventDefault()
    try { apply(parseFilters({ ...draft, page: 0, size: Number(draft.size) })) }
    catch { setValidation('검색 조건을 확인해 주세요. 시작일·종료일을 함께 입력하고 기간은 90일 이내로 선택해 주세요.') }
  }
  if (blocked || errorStatus === 403) return <p role="alert">운영자 권한을 다시 확인해 주세요.</p>
  if (errorStatus === 401) return <><p role="alert">다시 로그인해 주세요.</p><Link to="/login">로그인하기</Link></>
  const field = (name: keyof typeof initial) => ({ value: draft[name], onChange: (e: ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setDraft(v => ({ ...v, [name]: e.target.value })) })
  return <>
    <form className="reservation-search" onSubmit={search} noValidate aria-label="예약 검색">
      <div className="reservation-filters">
        <label>시작일<input type="date" aria-describedby="reservation-date-help" {...field('startDate')} /></label>
        <label>종료일<input type="date" aria-describedby="reservation-date-help" {...field('endDate')} /></label>
        <label>룸 번호<input type="text" inputMode="numeric" placeholder="전체 룸" {...field('roomId')} /></label>
        <label>예약 상태<select {...field('status')}><option value="">전체 상태</option><option value="ACTIVE">활성</option><option value="CANCELLED">취소</option></select></label>
        <label>정렬<select {...field('sort')}><option value="startAt,asc">시작 시간 빠른 순</option><option value="startAt,desc">시작 시간 늦은 순</option><option value="createdAt,desc">최근 신청 순</option></select></label>
        <label>페이지 크기<select {...field('size')}><option value="20">20건</option><option value="50">50건</option><option value="100">100건</option></select></label>
      </div>
      <div className="reservation-filter-footer"><p id="reservation-date-help">두 날짜를 비우면 서버 기준 서울 오늘부터 7일을 조회합니다. 최대 90일, 날짜 양끝 포함입니다.</p>
        <div className="reservation-filter-actions"><button type="button" onClick={() => { setDraft(initial); apply(parseFilters({})) }}>초기화</button><button className="reservation-search-submit" type="submit">검색</button></div>
      </div>{validation && <p role="alert">{validation}</p>}
    </form>
    {query.isFetching && <p role="status">예약 현황을 불러오는 중입니다.</p>}
    {query.isError && <div role="alert" className="notice"><p>예약 현황을 불러오지 못했습니다.</p><button onClick={() => void query.refetch()}>다시 시도</button></div>}
    {query.isSuccess && <section aria-label="예약 검색 결과" aria-busy={query.isFetching}>
      <p className="reservation-result-count" aria-live="polite">전체 <strong>{query.data.totalElements}건</strong> · 서울 시간 기준</p>
      {!query.isFetching && <ReservationResults key={query.dataUpdatedAt} data={query.data} now={now} />}
      <nav className="pagination" aria-label="예약 현황 페이지"><button disabled={filters.page === 0 || query.isFetching} onClick={() => setFilters(v => ({ ...v, page: v.page - 1 }))}>이전</button><span aria-live="polite">{filters.page + 1} 페이지</span><button disabled={query.isFetching || filters.page === 2147483647 || (filters.page + 1) * filters.size >= query.data.totalElements} onClick={() => setFilters(v => ({ ...v, page: v.page + 1 }))}>다음</button></nav>
    </section>}
  </>
}
function ReservationResults({ data, now }: { data: ReservationPage; now: number }) {
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const selected = data.content.find(row => row.id === selectedId)
  return <>
    {data.content.length === 0 ? <p className="notice">조건에 맞는 예약이 없습니다.</p> : <div className="reservation-list">
      <div className="reservation-table-heading" aria-hidden="true"><span>스터디룸</span><span>이용 일시</span><span>예약자</span><span>인원</span><span>예약 상태</span><span>예약 번호</span><span>상세</span></div>
      <ul className="reservation-results">{data.content.map(row => <li key={row.id}>
        <div className="reservation-room-cell"><h2>{row.roomName}</h2><span className="reservation-room-id">룸 번호 {row.roomId}</span></div>
        <div className="reservation-time-cell"><span className="reservation-mobile-label">이용 일시</span><span>{format(row.startAt)} ~ {format(row.endAt)}</span></div>
        <div className="reservation-member-cell"><span className="reservation-mobile-label">예약자</span><span>{row.memberName}</span></div>
        <div className="reservation-attendees"><span className="reservation-mobile-label">인원</span><span>{row.attendeeCount}명</span></div>
        <div className="reservation-status-cell"><strong className={`reservation-status ${row.status === 'CANCELLED' ? 'is-cancelled' : Date.parse(row.endAt) <= now ? 'is-ended' : 'is-active'}`}>{status(row, now)}</strong></div>
        <div className="reservation-id-cell"><span className="reservation-mobile-label">예약 번호</span><span className="reservation-id">{row.id}</span>{row.cancelledAt && <span className="reservation-cancelled-time"><span>취소 시각</span> {format(row.cancelledAt)}</span>}</div>
        <button className="reservation-detail-trigger" onClick={() => setSelectedId(row.id)}>상세보기</button>
      </li>)}</ul>
    </div>}
    {selected && <ReservationDetail row={selected} now={now} onDismiss={() => setSelectedId(null)} />}
  </>
}
function ReservationDetail({ row, now, onDismiss }: { row: Reservation; now: number; onDismiss: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    const opener = document.activeElement
    dialog.showModal()
    return () => { dialog.close(); if (opener instanceof HTMLElement && opener.isConnected) opener.focus() }
  }, [])
  return <dialog ref={ref} className="reservation-detail" aria-labelledby="reservation-detail-title" onKeyDown={event => {
    if (event.key !== 'Tab') return
    const buttons = event.currentTarget.querySelectorAll<HTMLButtonElement>('button')
    const first = buttons[0], last = buttons[buttons.length - 1]
    if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus() }
    else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus() }
  }} onCancel={event => { event.preventDefault(); onDismiss() }} onClick={event => {
    if (event.target !== event.currentTarget) return
    const rect = event.currentTarget.getBoundingClientRect()
    if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) onDismiss()
  }}>
    <header className="reservation-detail-header"><h2 id="reservation-detail-title">예약 상세 정보</h2><button type="button" aria-label="예약 상세 닫기" onClick={onDismiss}>×</button></header>
    <div className="reservation-detail-body">
      <div className="reservation-detail-heading"><h3>{row.roomName}</h3><strong className={`reservation-status ${row.status === 'CANCELLED' ? 'is-cancelled' : Date.parse(row.endAt) <= now ? 'is-ended' : 'is-active'}`}>{status(row, now)}</strong></div>
      <p className="reservation-detail-period">{format(row.startAt)} ~ {format(row.endAt)}</p>
      <dl className="reservation-detail-summary"><div><dt>예약자</dt><dd>{row.memberName}</dd></div><div><dt>신청 인원</dt><dd>{row.attendeeCount}명</dd></div><div><dt>예약 번호</dt><dd className="reservation-id">{row.id}</dd></div><div><dt>룸 번호</dt><dd className="reservation-id">{row.roomId}</dd></div></dl>
      <section className="reservation-history" aria-labelledby="reservation-history-title"><h3 id="reservation-history-title">신청 · 취소 기록</h3><ol>
        <li><time dateTime={row.createdAt}>{format(row.createdAt)}</time><strong>예약 신청 및 확정</strong><p>신청 인원 {row.attendeeCount}명</p></li>
        {row.cancelledAt && <li><time dateTime={row.cancelledAt}>{format(row.cancelledAt)}</time><strong>예약 취소</strong></li>}
      </ol></section>
      <p className="reservation-detail-note">예약자 이름은 운영 확인을 위해 표시하며 이메일과 연락처는 표시하지 않습니다. 종료 표시는 실제 방문 여부를 뜻하지 않습니다.</p>
    </div>
    <footer className="reservation-detail-footer"><button type="button" onClick={onDismiss}>닫기</button></footer>
  </dialog>
}
const formatter = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
function format(value: string) { return formatter.format(new Date(value)) }
function status(row: Reservation, now: number) { return row.status === 'CANCELLED' ? '취소' : Date.parse(row.endAt) <= now ? '종료 · 방문 여부 미확인' : '활성' }
