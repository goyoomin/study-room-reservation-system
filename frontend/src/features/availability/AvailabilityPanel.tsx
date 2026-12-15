import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { availabilityApi, AvailabilityApiError, type BookingPolicy } from './api'
import { facilityDate, shiftDate } from './date'
import { BookingPanel } from '../booking/BookingPanel'
import type { BookingResult } from '../booking/api'
import './availability.css'

type Props = { roomId: string; bookingPolicy: BookingPolicy; serverNow: string; onReloadPolicy: () => void;
  room?: { name: string; capacity: number }; onBooked?: (reservation: BookingResult) => void }
const ignoreReceipt = () => undefined
export function AvailabilityPanel({ roomId, bookingPolicy, serverNow, onReloadPolicy, room, onBooked }: Props) {
  const first = facilityDate(serverNow, bookingPolicy.timezone)
  const last = shiftDate(first, bookingPolicy.bookingWindowDays - 1)
  const [date, setDate] = useState(first)
  const [selectedStart, setSelectedStart] = useState<string | null>(null)
  const [bookingPending, setBookingPending] = useState(false)
  const valid = /^\d{4}-\d{2}-\d{2}$/.test(date) && date >= first && date <= last
  const times = useQuery({ queryKey: ['availability', roomId, date],
    queryFn: ({ signal }) => availabilityApi.get(roomId, date, signal), enabled: valid,
    retry: false, staleTime: 0, refetchOnMount: 'always', refetchInterval: bookingPending ? false : 30_000,
    refetchOnWindowFocus: !bookingPending })
  const policyChanged = times.isSuccess && !times.isFetching &&
    (facilityDate(times.data.serverNow, times.data.bookingPolicy.timezone) !== first ||
      JSON.stringify(times.data.bookingPolicy) !== JSON.stringify(bookingPolicy))
  useEffect(() => { if (policyChanged) onReloadPolicy() }, [policyChanged, onReloadPolicy])
  // 외부 조회 결과에서 사라진 선택은 이후 시간이 다시 열려도 복구하지 않는다.
  if (selectedStart && times.isSuccess && !times.isFetching && !times.data.slots.some(slot => slot.startAt === selectedStart)) {
    setSelectedStart(null)
  }
  const selected = times.data?.slots.find(slot => slot.startAt === selectedStart)
  const formatter = new Intl.DateTimeFormat('ko-KR', { timeZone: bookingPolicy.timezone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  const label = (slot: { startAt: string; endAt: string }) => `${formatter.format(new Date(slot.startAt))} ~ ${formatter.format(new Date(slot.endAt))}`
  function chooseDate(value: string) { setDate(value); setSelectedStart(null) }
  return <section className="availability-panel" aria-labelledby="availability-heading" aria-busy={times.isFetching && valid}>
    <h2 id="availability-heading">예약 가능 시간</h2>
    <p>{bookingPolicy.businessOpen} ~ {bookingPolicy.businessClose}, {bookingPolicy.slotMinutes}분 단위로 확인할 수 있습니다.</p>
    <div className="availability-toolbar">
      <label htmlFor="availability-date">이용 날짜</label>
      <input id="availability-date" type="date" value={date} min={first} max={last} disabled={bookingPending} onChange={event => chooseDate(event.target.value)} />
      <button type="button" disabled={bookingPending || !valid || date <= first} onClick={() => chooseDate(shiftDate(date, -1))}>이전 날</button>
      <button type="button" disabled={bookingPending || !valid || date >= last} onClick={() => chooseDate(shiftDate(date, 1))}>다음 날</button>
      <button type="button" disabled={bookingPending || !valid || times.isFetching} onClick={() => void times.refetch()}>새로 조회</button>
    </div>
    {!valid && <p role="alert">예약 가능한 날짜를 선택해 주세요.</p>}
    {valid && times.isPending && <p role="status">가능한 시간을 확인하고 있습니다.</p>}
    {valid && times.isError && <div role="alert" className="availability-notice">
      {times.error instanceof AvailabilityApiError && times.error.status === 404
        ? <><p>이 스터디룸은 현재 이용할 수 없습니다.</p><Link to="/">다른 공간 확인하기</Link></>
        : times.error instanceof AvailabilityApiError && times.error.status === 400
          ? <><p>예약 가능한 날짜를 다시 확인해 주세요.</p><button onClick={onReloadPolicy}>날짜 다시 확인</button></>
          : <><p>시간 정보를 불러오지 못했습니다.</p><button onClick={() => void times.refetch()}>다시 조회</button></>}
    </div>}
    {valid && times.isSuccess && <>
      {times.data.slots.length === 0 ? <p className="availability-notice">선택할 수 있는 시간이 없습니다. 다른 날짜를 확인해 주세요.</p>
        : <ul className="availability-slots" aria-label="이용 가능한 시간">
          {times.data.slots.map(slot => <li key={slot.startAt}><button type="button" aria-label={`${label(slot)} 이용 가능`} aria-pressed={selected?.startAt === slot.startAt}
            disabled={bookingPending || times.isFetching} onClick={() => setSelectedStart(slot.startAt)}>{label(slot)}<span>이용 가능</span></button></li>)}
        </ul>}
      {selected && <p role="status" className="availability-selection">선택한 시간: {label(selected)}</p>}
    </>}
    {room && valid && <BookingPanel key={date} roomId={roomId} roomName={room.name} capacity={room.capacity} bookingPolicy={bookingPolicy}
      slots={times.data?.slots ?? []} selectedStart={selected?.startAt ?? null} refreshing={!times.isSuccess || times.isFetching}
      onBusy={setBookingPending} onBooked={onBooked ?? ignoreReceipt} />}
    <p className="availability-hint">시간 선택만으로 예약이 확정되지는 않습니다. 예약 신청 시 가능 여부를 다시 확인합니다.</p>
  </section>
}
