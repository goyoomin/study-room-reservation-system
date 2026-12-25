import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { StudyIcon } from '../../shared/StudyIcon'
import { memberKey, useSession } from '../auth/session'
import type { BookingPolicy } from '../availability/api'
import { availableEnds, bookingApi, BookingApiError, type BookingInput, type BookingResult as Receipt } from './api'
import './booking.css'

type Props = { roomId: string; roomName: string; capacity: number; bookingPolicy: BookingPolicy;
  slots: { startAt: string; endAt: string }[]; selectedStart: string | null;
  selectedEnd?: string; onEndChange?: (value: string) => void; onReviewChange?: (reviewing: boolean) => void;
  onBusy: (busy: boolean) => void; onBooked: (reservation: Receipt) => void; refreshing?: boolean }
function time(value: string, zone: string) {
  return new Intl.DateTimeFormat('ko-KR', { timeZone: zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(value))
}
function date(value: string, zone = 'Asia/Seoul') {
  return new Intl.DateTimeFormat('ko-KR', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit', weekday: 'short' }).format(new Date(value))
}
function duration(start: string, end: string) {
  const minutes = (Date.parse(end) - Date.parse(start)) / 60000
  return (minutes >= 60 ? `${Math.floor(minutes / 60)}시간` : '') + (minutes % 60 ? ` ${minutes % 60}분` : '')
}
export function BookingResult({ reservation, onReset }: { reservation: Receipt; onReset: () => void }) {
  const heading = useRef<HTMLHeadingElement>(null)
  useEffect(() => { heading.current?.focus() }, [])
  return <section className="booking-result" aria-labelledby="booking-result-heading">
    <div className="booking-success-icon"><StudyIcon name="check" width="22" height="22" /></div>
    <h1 id="booking-result-heading" ref={heading} tabIndex={-1}>예약이 확정되었습니다</h1>
    <p>선택하신 스터디룸 예약이 정상적으로 접수되었습니다.</p>
    <div className="booking-receipt">
      <div className="booking-receipt-heading"><strong>{reservation.roomName}</strong><span className="booking-status">예약 확정</span></div>
      <p className="booking-receipt-time">{date(reservation.startAt)}<br />{time(reservation.startAt, 'Asia/Seoul')} ~ {time(reservation.endAt, 'Asia/Seoul')} · {duration(reservation.startAt, reservation.endAt)}</p>
      <dl><div><dt>신청 인원</dt><dd>{reservation.attendeeCount}명</dd></div>
        <div><dt>예약 번호</dt><dd>{reservation.id}</dd></div></dl>
    </div>
    <p className="booking-policy-note">예약 시작 시간 이후에는 취소할 수 없습니다.</p>
    <div className="booking-result-actions"><Link to="/">스터디룸 목록으로</Link><button type="button" className="booking-primary" onClick={onReset}>다른 시간 확인</button></div>
  </section>
}
export function BookingPanel(props: Props) {
  const session = useSession()
  if (session.isPending) return <p role="status">로그인 상태를 확인하고 있습니다.</p>
  if (session.isError) return <div role="alert"><p>로그인 상태를 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>로그인 상태 다시 확인</button></div>
  if (!session.data) return props.selectedStart ? <div className="booking-login"><p>예약하려면 로그인이 필요합니다.</p><Link className="booking-primary" to="/login">로그인하고 예약하기 <StudyIcon name="arrow" width="16" height="16" /></Link></div> : null
  return <AuthenticatedBooking key={session.data.id} {...props} memberId={session.data.id} />
}
function AuthenticatedBooking({ memberId, ...props }: Props & { memberId: string }) {
  const client = useQueryClient()
  const { onBusy } = props
  const submitting = useRef(false)
  const invalidate = () => Promise.all([['availability', props.roomId], ['reservations'], ['my-reservations', memberId], ['admin', 'reservations'], ['room', props.roomId]]
    .map(queryKey => client.invalidateQueries({ queryKey })))
  const mutation = useMutation({ mutationFn: (input: BookingInput) => bookingApi.create(input, memberId), retry: false, networkMode: 'always',
    onSuccess: async receipt => { props.onBooked(receipt); await invalidate() },
    onError: async error => {
      if (error instanceof BookingApiError && error.status === 409) await invalidate()
      if (error instanceof BookingApiError && error.status === 401) await client.invalidateQueries({ queryKey: memberKey })
    },
    onSettled: () => { submitting.current = false },
  })
  useEffect(() => { onBusy(mutation.isPending); return () => onBusy(false) }, [onBusy, mutation.isPending])
  if (mutation.isSuccess) return <BookingResult reservation={mutation.data} onReset={() => mutation.reset()} />
  if (mutation.error instanceof BookingApiError && mutation.error.uncertain) return <p className="booking-notice" role="alert">
    예약 결과를 확인할 수 없습니다. 예약이 접수되었을 수 있으므로 중복 신청 전에 운영자에게 예약 여부를 확인해 주세요. 자동으로 다시 신청하지 않습니다.
  </p>
  const ends = props.selectedStart ? availableEnds(props.selectedStart, props.slots, props.bookingPolicy) : []
  if (!props.selectedStart && !mutation.isError) return null
  return <section className="booking-panel" aria-labelledby="booking-heading" aria-busy={mutation.isPending}>
    <h3 id="booking-heading">예약 신청</h3>
    {mutation.isError && <p role="alert" className="booking-notice">{mutation.error instanceof BookingApiError ? mutation.error.message : '예약 요청을 확인하지 못했습니다.'}</p>}
    {props.selectedStart && ends.length > 0 ? <BookingForm key={props.selectedStart} {...props} selectedStart={props.selectedStart} ends={ends}
      pending={mutation.isPending} submit={input => { if (props.refreshing || submitting.current) return; submitting.current = true; mutation.mutate(input) }} />
      : <p>예약할 수 있는 시작 시간을 다시 선택해 주세요.</p>}
  </section>
}
function BookingForm({ ends, pending, submit, ...props }: Props & { selectedStart: string; ends: string[];
  pending: boolean; submit: (input: BookingInput) => void }) {
  const [endAt, setEndAt] = useState(ends[0])
  const [count, setCount] = useState('1')
  const [error, setError] = useState('')
  const proposedEnd = props.selectedEnd ?? endAt
  const end = ends.includes(proposedEnd) ? proposedEnd : ends[0]
  const [review, setReview] = useState<BookingInput | null>(null)
  const reviewMode = review !== null
  const reviewHeading = useRef<HTMLHeadingElement>(null)
  const endInput = useRef<HTMLSelectElement>(null)
  const wasReview = useRef(false)
  const { onReviewChange } = props
  useEffect(() => { onReviewChange?.(reviewMode); return () => onReviewChange?.(false) }, [reviewMode, onReviewChange])
  useEffect(() => {
    if (reviewMode) reviewHeading.current?.focus()
    else if (wasReview.current) endInput.current?.focus()
    wasReview.current = reviewMode
  }, [reviewMode])
  function send(event: FormEvent) {
    event.preventDefault()
    if (pending || props.refreshing) return
    const attendeeCount = Number(count)
    if (!/^[0-9]+$/.test(count) || !Number.isInteger(attendeeCount) || attendeeCount < 1 || attendeeCount > props.capacity || attendeeCount > 100 || !end) {
      setError('신청 인원을 확인해 주세요.'); return
    }
    if (review && (review.startAt !== props.selectedStart || review.roomId !== props.roomId || !ends.includes(review.endAt))) {
      setReview(null); setError('시간 정보가 변경되었습니다. 예약할 시간을 다시 확인해 주세요.'); return
    }
    setError('')
    if (!review) { setReview({ roomId: props.roomId, startAt: props.selectedStart, endAt: end, attendeeCount }); return }
    submit({ ...review, attendeeCount })
  }
  function changeEnd(value: string) { setEndAt(value); props.onEndChange?.(value) }
  return <form onSubmit={send} noValidate className={reviewMode ? 'booking-form is-review' : 'booking-form'}>
    {reviewMode && <nav className="booking-steps" aria-label="예약 진행 단계"><span>✓ 시간 선택</span><span aria-current="step">2 예약 확인</span><span>3 예약 완료</span></nav>}
    {reviewMode && <div className="booking-review-intro"><h1 id="booking-confirm-heading" ref={reviewHeading} tabIndex={-1}>예약 내용 확인</h1><p>이용 정보를 확인하고 인원을 입력한 뒤 예약을 확정해 주세요.</p></div>}
    {review && <dl className="booking-review-summary"><div><dt>스터디룸</dt><dd>{props.roomName}</dd></div>
      <div><dt>이용 일시</dt><dd className="booking-schedule"><span>{date(review.startAt, props.bookingPolicy.timezone)}</span><strong>{time(review.startAt, props.bookingPolicy.timezone)} ~ {time(review.endAt, props.bookingPolicy.timezone)}</strong><span>({duration(review.startAt, review.endAt)})</span></dd></div></dl>}
    <fieldset disabled={pending || props.refreshing}><legend className="auth-sr-only">예약 신청 정보</legend>
      {!review && <><p className="booking-start">시작 {time(props.selectedStart, props.bookingPolicy.timezone)}</p>
        <label htmlFor="booking-end">종료 시간</label>
        <select id="booking-end" ref={endInput} value={end} onChange={event => changeEnd(event.target.value)}>{ends.map(value =>
          <option key={value} value={value}>{time(value, props.bookingPolicy.timezone)}</option>)}</select></>}
      <div className="booking-count-label"><label htmlFor="booking-count">신청 인원 <span aria-hidden="true">*</span></label><span>최대 {props.capacity}명</span></div>
      <div className="booking-count-control"><button type="button" aria-label="인원 줄이기" disabled={Number(count) <= 1} onClick={() => setCount(String(Math.max(1, Number(count) - 1)))}>−</button>
        <input id="booking-count" type="number" min={1} max={props.capacity} step={1} value={count} onChange={event => setCount(event.target.value)}
          aria-label="신청 인원" aria-invalid={Boolean(error)} aria-describedby="booking-count-hint" />
        <button type="button" aria-label="인원 늘리기" disabled={Number(count) >= props.capacity} onClick={() => setCount(String(Math.min(props.capacity, Number(count) + 1)))}>+</button><span>명</span></div>
      <p id="booking-count-hint">1명 이상 {props.capacity}명 이하, 스터디룸 전체를 예약합니다.</p>
      {error && <p role="alert" className="booking-notice">{error}</p>}
      {review && <p className="booking-policy-note">예약 시작 시간 {time(review.startAt, props.bookingPolicy.timezone)} 이후에는 취소할 수 없습니다.</p>}
      <button key={reviewMode ? 'confirm' : 'review'} className="booking-primary" type="submit">{pending ? '확정 중…' : reviewMode ? '예약 확정하기' : '예약 확인'}</button>
      {review && <button type="button" className="booking-back" onClick={() => setReview(null)}>시간 다시 선택</button>}
    </fieldset>
  </form>
}
