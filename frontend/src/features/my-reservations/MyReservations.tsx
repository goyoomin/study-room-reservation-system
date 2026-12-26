import { useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { myReservationApi, MyReservationApiError, validReservationId, type MyReservation, type ReservationStatus } from './api'
import './my-reservations.css'

const formatter = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short' })
function date(value: string) { return formatter.format(new Date(value)) }
function statusText(reservation: MyReservation) {
  if (reservation.status === 'CANCELLED') return '취소됨'
  return Date.parse(reservation.endAt) <= Date.now() ? '종료' : '예약됨'
}
function message(error: unknown) {
  if (!(error instanceof MyReservationApiError)) return '예약 정보를 불러오지 못했습니다. 다시 시도해 주세요.'
  if (error.status === 401) return '로그인이 필요합니다.'
  if (error.code === 'RESERVATION_NOT_FOUND') return '예약을 찾을 수 없습니다.'
  if (error.code === 'RESERVATION_ALREADY_STARTED') return '이미 시작된 예약은 취소할 수 없습니다.'
  if (error.code === 'CSRF_INVALID') return '보안 확인에 실패했습니다. 다시 시도해 주세요.'
  return '예약 정보를 처리하지 못했습니다. 다시 시도해 주세요.'
}

export function MyReservationsPage({ memberId }: { memberId: string }) {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState<ReservationStatus | ''>('')
  const query = useQuery({ queryKey: ['my-reservations', memberId, page, status],
    queryFn: async ({ signal }) => {
      const result = await myReservationApi.list(page, status, signal)
      if (result.content.some(item => item.memberId !== memberId)) throw new MyReservationApiError(401, 'AUTHENTICATION_REQUIRED')
      return result
    }, retry: false })
  return <main className="shell my-reservations"><h1>내 예약</h1>
    <label htmlFor="my-reservations-status">예약 상태</label>{' '}
    <select id="my-reservations-status" value={status} onChange={event => { setStatus(event.target.value as ReservationStatus | ''); setPage(0) }}>
      <option value="">전체</option><option value="ACTIVE">활성 예약</option><option value="CANCELLED">취소된 예약</option>
    </select>
    {query.isPending && <p role="status">예약을 불러오는 중입니다.</p>}
    {query.isError && <div role="alert"><p>{message(query.error)}</p><button onClick={() => void query.refetch()}>다시 시도</button></div>}
    {query.isSuccess && <>
      {query.data.content.length === 0 ? <p>표시할 예약이 없습니다.</p> : <ul className="my-reservations-list">
        {query.data.content.map(item => <li key={item.id}><Link to={`/my-reservations/${item.id}`}>
          <strong>{item.roomName}</strong><span>{date(item.startAt)} ~ {date(item.endAt)}</span><span>{statusText(item)}</span>
        </Link></li>)}
      </ul>}
      <nav aria-label="내 예약 페이지" className="pagination"><button disabled={page === 0} onClick={() => setPage(page - 1)}>이전</button>
        <span aria-live="polite">{page + 1} 페이지</span><button disabled={(page + 1) * query.data.size >= query.data.totalElements} onClick={() => setPage(page + 1)}>다음</button></nav>
    </>}
  </main>
}

export function MyReservationDetailPage({ memberId }: { memberId: string }) {
  const { reservationId } = useParams()
  const valid = validReservationId(reservationId)
  const client = useQueryClient()
  const [confirm, setConfirm] = useState(false)
  const submitting = useRef(false)
  const query = useQuery({ queryKey: ['my-reservation', memberId, reservationId], enabled: valid,
    queryFn: async ({ signal }) => {
      const result = await myReservationApi.detail(reservationId!, signal)
      if (result.memberId !== memberId) throw new MyReservationApiError(401, 'AUTHENTICATION_REQUIRED')
      return result
    }, retry: false })
  const cancel = useMutation({ mutationFn: () => myReservationApi.cancel(reservationId!), retry: false,
    onSuccess: async () => {
      await Promise.all([['my-reservations'], ['my-reservation'], ['availability'], ['admin', 'reservations']]
        .map(queryKey => client.invalidateQueries({ queryKey })))
      setConfirm(false)
    },
    onSettled: () => { submitting.current = false },
  })
  return <main className="shell my-reservations"><Link to="/my-reservations">← 내 예약</Link><h1>예약 상세</h1>
    {!valid && <p role="alert">올바르지 않은 예약 주소입니다.</p>}
    {valid && query.isPending && <p role="status">예약을 불러오는 중입니다.</p>}
    {valid && query.isError && <div role="alert"><p>{message(query.error)}</p><button onClick={() => void query.refetch()}>다시 시도</button></div>}
    {valid && query.isSuccess && <>
      <dl className="details"><div><dt>스터디룸</dt><dd>{query.data.roomName}</dd></div>
        <div><dt>시작</dt><dd>{date(query.data.startAt)}</dd></div><div><dt>종료</dt><dd>{date(query.data.endAt)}</dd></div>
        <div><dt>신청 인원</dt><dd>{query.data.attendeeCount}명</dd></div><div><dt>상태</dt><dd>{statusText(query.data)}</dd></div></dl>
      {query.data.status === 'ACTIVE' && !confirm && <button onClick={() => { cancel.reset(); setConfirm(true) }}>예약 취소</button>}
      {confirm && <section className="notice" aria-labelledby="cancel-heading"><h2 id="cancel-heading">예약을 취소하시겠습니까?</h2>
        <p>예약 시작 전까지 취소할 수 있습니다.</p>
        {cancel.isError && <p role="alert">{message(cancel.error)}</p>}
        <div className="my-reservations-actions"><button disabled={cancel.isPending} onClick={() => {
          if (submitting.current) return
          submitting.current = true; cancel.mutate()
        }}>{cancel.isPending ? '처리 중…' : '취소 확인'}</button>
          <button disabled={cancel.isPending} onClick={() => setConfirm(false)}>돌아가기</button></div>
      </section>}
    </>}
  </main>
}
