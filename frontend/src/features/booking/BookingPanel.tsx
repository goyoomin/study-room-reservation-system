import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { memberKey, useSession } from '../auth/session'
import type { BookingPolicy } from '../availability/api'
import { availableEnds, bookingApi, BookingApiError, type BookingInput, type BookingResult as Receipt } from './api'
import './booking.css'

type Props = { roomId: string; roomName: string; capacity: number; bookingPolicy: BookingPolicy;
  slots: { startAt: string; endAt: string }[]; selectedStart: string | null;
  onBusy: (busy: boolean) => void; onBooked: (reservation: Receipt) => void; refreshing?: boolean }
function time(value: string, zone: string) {
  return new Intl.DateTimeFormat('ko-KR', { timeZone: zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(value))
}
export function BookingResult({ reservation, onReset }: { reservation: Receipt; onReset: () => void }) {
  const heading = useRef<HTMLHeadingElement>(null)
  useEffect(() => { heading.current?.focus() }, [])
  return <section className="booking-panel" aria-labelledby="booking-result-heading">
    <h2 id="booking-result-heading" ref={heading} tabIndex={-1}>예약이 완료되었습니다</h2>
    <dl className="details"><div><dt>예약 번호</dt><dd>{reservation.id}</dd></div>
      <div><dt>스터디룸</dt><dd>{reservation.roomName}</dd></div>
      <div><dt>이용 날짜</dt><dd>{new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'long' }).format(new Date(reservation.startAt))}</dd></div>
      <div><dt>이용 시간</dt><dd>{time(reservation.startAt, 'Asia/Seoul')} ~ {time(reservation.endAt, 'Asia/Seoul')}</dd></div>
      <div><dt>신청 인원</dt><dd>{reservation.attendeeCount}명</dd></div></dl>
    <button type="button" onClick={onReset}>다른 시간 확인</button>
  </section>
}
export function BookingPanel(props: Props) {
  const session = useSession()
  if (session.isPending) return <p role="status">로그인 상태를 확인하고 있습니다.</p>
  if (session.isError) return <div role="alert"><p>로그인 상태를 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>로그인 상태 다시 확인</button></div>
  if (!session.data) return props.selectedStart ? <p><Link to="/login">로그인하고 예약하기</Link></p> : null
  return <AuthenticatedBooking key={session.data.id} {...props} memberId={session.data.id} />
}
function AuthenticatedBooking({ memberId, ...props }: Props & { memberId: string }) {
  const client = useQueryClient()
  const { onBusy } = props
  const submitting = useRef(false)
  const invalidate = () => Promise.all([['availability', props.roomId], ['reservations'], ['admin', 'reservations'], ['room', props.roomId]]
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
  const end = ends.includes(endAt) ? endAt : ends[0]
  function send(event: FormEvent) {
    event.preventDefault()
    if (pending || props.refreshing) return
    const attendeeCount = Number(count)
    if (!Number.isInteger(attendeeCount) || attendeeCount < 1 || attendeeCount > props.capacity || attendeeCount > 100 || !end) {
      setError('신청 인원을 확인해 주세요.'); return
    }
    setError(''); submit({ roomId: props.roomId, startAt: props.selectedStart, endAt: end, attendeeCount })
  }
  return <form onSubmit={send} noValidate>
    <fieldset disabled={pending || props.refreshing}><legend className="auth-sr-only">예약 신청 정보</legend>
      <p>시작 {time(props.selectedStart, props.bookingPolicy.timezone)}</p>
      <label htmlFor="booking-end">종료 시간</label>
      <select id="booking-end" value={end} onChange={event => setEndAt(event.target.value)}>{ends.map(value =>
        <option key={value} value={value}>{time(value, props.bookingPolicy.timezone)}</option>)}</select>
      <label htmlFor="booking-count">신청 인원</label>
      <input id="booking-count" type="number" min={1} max={props.capacity} step={1} value={count} onChange={event => setCount(event.target.value)}
        aria-invalid={Boolean(error)} aria-describedby="booking-count-hint" />
      <p id="booking-count-hint">최대 {props.capacity}명, 스터디룸 전체를 예약합니다.</p>
      {error && <p role="alert">{error}</p>}
      <button type="submit">{pending ? '신청 중…' : '예약 신청'}</button>
    </fieldset>
  </form>
}
