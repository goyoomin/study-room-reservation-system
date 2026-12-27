import { useEffect, useState, type ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { availabilityApi, AvailabilityApiError, type BookingPolicy } from './api'
import { facilityDate, shiftDate } from './date'
import { StudyIcon } from '../../shared/StudyIcon'
import { availableEnds } from '../booking/api'
import { BookingPanel } from '../booking/BookingPanel'
import type { BookingResult } from '../booking/api'
import './availability.css'

type Props = { roomId: string; bookingPolicy: BookingPolicy; serverNow: string; onReloadPolicy: () => void; overview?: ReactNode; room?: { name: string; capacity: number }; onBooked?: (reservation: BookingResult) => void }
const ignoreReceipt = () => undefined
export function AvailabilityPanel({ roomId, bookingPolicy, serverNow, onReloadPolicy, overview, room, onBooked }: Props) {
  const first = facilityDate(serverNow, bookingPolicy.timezone)
  const last = shiftDate(first, bookingPolicy.bookingWindowDays - 1)
  const [date, setDate] = useState(first)
  const [selectedStart, setSelectedStart] = useState<string | null>(null)
  const [bookingPending, setBookingPending] = useState(false)
  const [selectedEnd, setSelectedEnd] = useState<string | null>(null)
  const [selectionError, setSelectionError] = useState('')
  const [reviewing, setReviewing] = useState(false)
  const valid = /^\d{4}-\d{2}-\d{2}$/.test(date) && date >= first && date <= last
  const times = useQuery({ queryKey: ['availability', roomId, date],
    queryFn: ({ signal }) => availabilityApi.get(roomId, date, signal), enabled: valid,
    retry: false, staleTime: 0, refetchOnMount: 'always', refetchInterval: bookingPending ? false : 30_000, refetchOnWindowFocus: !bookingPending })
  const policyChanged = times.isSuccess && !times.isFetching &&
    (facilityDate(times.data.serverNow, times.data.bookingPolicy.timezone) !== first ||
      JSON.stringify(times.data.bookingPolicy) !== JSON.stringify(bookingPolicy))
  useEffect(() => { if (policyChanged) onReloadPolicy() }, [policyChanged, onReloadPolicy])
  // 외부 조회 결과에서 사라진 선택은 이후 시간이 다시 열려도 복구하지 않는다.
  if (selectedStart && times.isSuccess && !times.isFetching && !times.data.slots.some(slot => slot.startAt === selectedStart)) {
    setSelectedStart(null); setSelectedEnd(null); setSelectionError('예약 가능한 시간이 변경되었습니다. 시간을 다시 선택해 주세요.')
  }
  const selected = times.data?.slots.find(slot => slot.startAt === selectedStart)
  const formatter = new Intl.DateTimeFormat('ko-KR', { timeZone: bookingPolicy.timezone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  const label = (slot: { startAt: string; endAt: string }) => `${formatter.format(new Date(slot.startAt))} ~ ${formatter.format(new Date(slot.endAt))}`
  const ends = selected ? availableEnds(selected.startAt, times.data?.slots ?? [], bookingPolicy) : []
  if (selectedEnd && times.isSuccess && !times.isFetching && !ends.includes(selectedEnd)) {
    setSelectedStart(null); setSelectedEnd(null); setSelectionError('예약 가능한 시간이 변경되었습니다. 시간을 다시 선택해 주세요.')
  }
  const rangeEnd = selectedEnd ?? selected?.endAt
  function resetSelection() { if (bookingPending) return; setSelectedStart(null); setSelectedEnd(null); setSelectionError('') }
  function chooseDate(value: string) { if (bookingPending) return; setDate(value); resetSelection() }
  function chooseSlot(slot: { startAt: string; endAt: string }) {
    if (bookingPending || times.isFetching) return
    setSelectionError('')
    if (!selected || Date.parse(slot.startAt) <= Date.parse(selected.startAt)) { setSelectedStart(slot.startAt); setSelectedEnd(availableEnds(slot.startAt, times.data?.slots ?? [], bookingPolicy)[0] ?? null); return }
    if (Date.parse(slot.endAt) - Date.parse(selected.startAt) > bookingPolicy.maxReservationMinutes * 60000) {
      setSelectionError(`최대 ${bookingPolicy.maxReservationMinutes / 60}시간까지 선택할 수 있습니다.`); return
    }
    if (!ends.includes(slot.endAt)) { setSelectionError('예약 가능한 연속된 시간만 선택해 주세요.'); return }
    setSelectedEnd(slot.endAt)
  }
  const selectedLabel = selected && rangeEnd ? label({ startAt: selected.startAt, endAt: rangeEnd }) : ''
  const dates = Array.from({ length: Math.min(bookingPolicy.bookingWindowDays, 14) }, (_, index) => shiftDate(first, index))
  const dayFormatter = new Intl.DateTimeFormat('ko-KR', { timeZone: 'UTC', weekday: 'short' })
  const monthFormatter = new Intl.DateTimeFormat('ko-KR', { timeZone: 'UTC', year: 'numeric', month: 'long' })
  const firstMonth = monthFormatter.format(new Date(first + 'T12:00:00Z'))
  const lastMonth = monthFormatter.format(new Date(last + 'T12:00:00Z'))
  const monthLabel = firstMonth === lastMonth ? firstMonth : `${firstMonth} ~ ${lastMonth}`
  const open = bookingPolicy.businessOpen.split(':').map(Number)
  const close = bookingPolicy.businessClose.split(':').map(Number)
  const firstMinute = open[0] * 60 + open[1]
  const endMinute = close[0] * 60 + close[1]
  const totalSlots = Math.max(0, Math.min(288, Math.floor((endMinute - firstMinute) / bookingPolicy.slotMinutes)))
  const slotMinutes = Array.from({ length: totalSlots }, (_, index) => firstMinute + index * bookingPolicy.slotMinutes)
  const localTime = (minutes: number) => String(Math.floor(minutes / 60)).padStart(2, '0') + ':' + String(minutes % 60).padStart(2, '0')
  const available = new Map((times.data?.slots ?? []).map(slot => [formatter.format(new Date(slot.startAt)), slot]))
  const latestNow = times.data?.serverNow ?? serverNow
  const today = facilityDate(latestNow, bookingPolicy.timezone)
  const nowTime = formatter.format(new Date(latestNow))
  const groups = [
    { title: '오전', minutes: slotMinutes.filter(value => value < 12 * 60) },
    { title: '오후', minutes: slotMinutes.filter(value => value >= 12 * 60 && value < 18 * 60) },
    { title: '저녁', minutes: slotMinutes.filter(value => value >= 18 * 60) },
  ]
  return <section className={'availability-panel' + (reviewing ? ' is-confirming' : '')} aria-labelledby={reviewing ? 'booking-confirm-heading' : 'availability-heading'} aria-busy={times.isFetching && valid}>
    <div className="availability-main">
    {overview}
    <div className="availability-card date-card">
    <h2>1. 이용 날짜 선택</h2>
    <div className="date-selection">
      <div className="date-selection-heading"><strong>{monthFormatter.format(new Date((valid ? date : first) + 'T12:00:00Z'))}</strong><span>예약 가능 기간: {monthLabel}</span><span>오늘 포함 {bookingPolicy.bookingWindowDays}개 날짜</span></div>
      <div className="date-strip" aria-label="예약 날짜 선택">{dates.map(value => <button key={value} type="button" aria-pressed={date === value}
        aria-label={value + ' 선택'} disabled={bookingPending} onClick={() => chooseDate(value)}><span>{value === first ? '오늘' : dayFormatter.format(new Date(value + 'T12:00:00Z'))}</span><strong>{value.slice(5).replace('-', '.')}</strong></button>)}</div>
    </div>
    <div className="availability-toolbar">
      <label htmlFor="availability-date">이용 날짜</label>
      <input id="availability-date" type="date" value={date} min={first} max={last} disabled={bookingPending} onChange={event => chooseDate(event.target.value)} />
      <button type="button" disabled={bookingPending || !valid || date <= first} onClick={() => chooseDate(shiftDate(date, -1))}>이전 날</button>
      <button type="button" disabled={bookingPending || !valid || date >= last} onClick={() => chooseDate(shiftDate(date, 1))}>다음 날</button>
      <button type="button" disabled={bookingPending || !valid || times.isFetching} onClick={() => void times.refetch()}>새로 조회</button>
    </div>
    </div>
    <div className="availability-card">
    <div className="time-selection-heading"><h2 id="availability-heading">2. 시작 및 종료 시간 선택</h2><button type="button" disabled={bookingPending || !selected} onClick={resetSelection}>선택 초기화</button></div>
    <p>{bookingPolicy.businessOpen} ~ {bookingPolicy.businessClose}, {bookingPolicy.slotMinutes}분 단위로 확인할 수 있습니다.</p>
    <div className="slot-legend" aria-label="시간 선택 범례"><span><i />이용 가능</span><span><i className="legend-selected" />선택</span><span><i className="legend-unavailable" />예약 불가</span><span><i className="legend-past" />지난 시간</span></div>
    {!valid && <p role="alert">예약 가능한 날짜를 선택해 주세요.</p>}
    {valid && times.isPending && <p role="status">가능한 시간을 확인하고 있습니다.</p>}
    {valid && times.isError && <div role="alert" className="availability-notice">
      {times.error instanceof AvailabilityApiError && times.error.status === 404
        ? <><p>이 스터디룸은 현재 이용할 수 없습니다.</p><Link to="/">다른 공간 확인하기</Link></>
        : times.error instanceof AvailabilityApiError && times.error.status === 400
          ? <><p>예약 가능한 날짜를 다시 확인해 주세요.</p><button onClick={onReloadPolicy}>날짜 다시 확인</button></>
          : <><p>시간 정보를 불러오지 못했습니다.</p><button onClick={() => void times.refetch()}>다시 조회</button></>}
    </div>}
    {selectionError && <p role="alert" className="booking-notice">{selectionError}</p>}
    {valid && times.isSuccess && <>
      {times.data.slots.length === 0 ? <p className="availability-notice">선택할 수 있는 시간이 없습니다. 다른 날짜를 확인해 주세요.</p>
        : <div className="time-groups">{groups.filter(group => group.minutes.length).map(group => <div className="time-group" key={group.title}>
          <h3>{group.title} <span>{localTime(group.minutes[0])} ~ {localTime(group.minutes[group.minutes.length - 1] + bookingPolicy.slotMinutes)}</span></h3>
          <ul className="availability-slots" aria-label={group.title + ' 이용 가능한 시간'}>{group.minutes.map(minutes => {
            const time = localTime(minutes)
            const slot = available.get(time)
            const past = date < today || (date === today && time <= nowTime)
            const inRange = Boolean(slot && selected && rangeEnd && Date.parse(slot.startAt) >= Date.parse(selected.startAt) && Date.parse(slot.endAt) <= Date.parse(rangeEnd))
            const boundary = slot && (slot.startAt === selected?.startAt || slot.endAt === rangeEnd)
            return <li key={time}>{slot ? <button type="button" aria-label={label(slot) + ' 이용 가능'} aria-pressed={inRange} data-range={inRange && !boundary ? 'middle' : undefined}
              disabled={bookingPending || times.isFetching} onClick={() => chooseSlot(slot)}>{time}<span>{inRange ? (selected?.startAt === slot.startAt && slot.endAt === rangeEnd ? '선택' : selected?.startAt === slot.startAt ? '시작' : slot.endAt === rangeEnd ? '종료' : '선택') : '이용 가능'}</span></button>
              : <button type="button" className={past ? 'slot-past' : 'slot-unavailable'} disabled aria-label={time + (past ? ' 지난 시간' : ' 예약 불가')}>{time}<span>{past ? '지난 시간' : '예약 불가'}</span></button>}</li>
          })}</ul>
        </div>)}</div>}
      {selected && <p role="status" className="availability-selection">선택한 시간: {selectedLabel}</p>}
    </>}
    <p className="availability-hint">시간 선택만으로 예약이 확정되지는 않습니다. 예약 신청 시 가능 여부를 다시 확인합니다.</p>
    </div></div>
    <aside className="selection-summary" aria-labelledby={reviewing ? 'booking-confirm-heading' : 'selection-summary-heading'}>
      <div className="summary-readonly"><h2 id="selection-summary-heading">선택한 예약 요약</h2>
      <p>선택한 시간 동안 룸 전체를 단독 이용합니다.</p>
      <dl>
        {room && <div><dt>스터디룸</dt><dd>{room.name}</dd></div>}
        <div><dt>이용 날짜</dt><dd>{date.replaceAll('-', '.')}</dd></div>
        <div><dt>선택한 시간</dt><dd className="summary-time">{selected ? selectedLabel : '시간을 선택해 주세요'}</dd></div>
        {room && <div><dt>수용 인원</dt><dd>최대 {room.capacity}명</dd></div>}
      </dl>
      <div className="summary-policy"><StudyIcon name="clock" /><span>{bookingPolicy.slotMinutes}분 단위 · 최대 {bookingPolicy.maxReservationMinutes / 60}시간</span></div>
      </div>
      {room && valid && <BookingPanel key={date} roomId={roomId} roomName={room.name} capacity={room.capacity} bookingPolicy={bookingPolicy}
        slots={times.data?.slots ?? []} selectedStart={selected?.startAt ?? null} refreshing={!times.isSuccess || times.isFetching}
        selectedEnd={rangeEnd} onEndChange={setSelectedEnd} onReviewChange={setReviewing}
        onBusy={setBookingPending} onBooked={onBooked ?? ignoreReceipt} />}
      <p className="summary-note">예약 가능 시간은 실시간으로 변경될 수 있습니다.</p>
    </aside>
  </section>
}
