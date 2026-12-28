import { z } from 'zod'
import { isValidRoomId } from '../rooms/api'
import type { BookingPolicy } from '../availability/api'

type Slot = { startAt: string; endAt: string }
const id = z.string().refine(isValidRoomId)
const timestamp = z.iso.datetime({ offset: true })
const inputSchema = z.strictObject({ roomId: id, startAt: timestamp, endAt: timestamp, attendeeCount: z.number().int().min(1).max(100) })
const reservationSchema = z.strictObject({
  id, memberId: id, roomId: id, roomName: z.string(), startAt: timestamp, endAt: timestamp,
  originalEndAt: timestamp.optional(),
  attendeeCount: z.number().int().min(1).max(100), status: z.literal('ACTIVE'),
  createdAt: timestamp, updatedAt: timestamp, cancelledAt: z.null(), cancelledBy: z.null(),
})
export type BookingInput = z.infer<typeof inputSchema>
export type BookingResult = z.infer<typeof reservationSchema>
const messages: Record<string, string> = {
  RESERVATION_CONFLICT: '이 시간은 예약할 수 없습니다. 다른 시간을 선택해 주세요.',
  MEMBER_RESERVATION_CONFLICT: '같은 시간에 본인의 다른 예약이 있습니다. 다른 시간을 선택해 주세요.',
  ROOM_INACTIVE: '현재 이용할 수 없는 스터디룸입니다. 다른 공간을 선택해 주세요.',
  ROOM_CAPACITY_EXCEEDED: '스터디룸의 최대 인원을 초과했습니다. 인원을 확인해 주세요.',
  INVALID_RESERVATION_TIME: '예약 가능한 날짜와 시간을 다시 확인해 주세요.',
  VALIDATION_ERROR: '예약 입력값을 확인해 주세요.',
  AUTHENTICATION_REQUIRED: '다시 로그인해 주세요.',
  CSRF_INVALID: '요청 보안 검증에 실패했습니다. 다시 신청하기 전에 로그인 상태를 확인해 주세요.',
  CSRF_UNAVAILABLE: '요청 보안을 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.',
}
export class BookingApiError extends Error {
  readonly status: number
  readonly code: string
  readonly uncertain: boolean
  constructor(status: number, code: string, uncertain = false) {
    super(messages[code] ?? '예약을 처리하지 못했습니다. 잠시 후 다시 확인해 주세요.')
    this.status = status; this.code = code; this.uncertain = uncertain
  }
}
export function createBookingApi(base = import.meta.env.BASE_URL) {
  const endpoint = `${base.replace(/\/?$/, '/')}api/v1/`
  return { async create(raw: BookingInput, memberId: string): Promise<BookingResult> {
    const input = inputSchema.safeParse(raw)
    if (!input.success || !isValidRoomId(memberId)) throw new BookingApiError(400, 'VALIDATION_ERROR')
    let token: string
    try {
      const csrf = await fetch(endpoint + 'auth/csrf', { credentials: 'same-origin', cache: 'no-store' })
      const parsed = z.strictObject({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) }).safeParse(await csrf.json())
      if (!csrf.ok || !parsed.success) throw new Error('csrf unavailable')
      token = parsed.data.token
    } catch { throw new BookingApiError(0, 'CSRF_UNAVAILABLE') }
    let response: Response
    try {
      response = await fetch(endpoint + 'reservations', { method: 'POST', credentials: 'same-origin', cache: 'no-store',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': token }, body: JSON.stringify(input.data) })
    } catch { throw new BookingApiError(0, 'NETWORK_ERROR', true) }
    const body: unknown = await response.json().catch(() => null)
    if (!response.ok) {
      const problem = z.object({ code: z.string() }).safeParse(body)
      throw new BookingApiError(response.status, problem.success ? problem.data.code : 'UNKNOWN_ERROR', response.status >= 500)
    }
    const parsed = reservationSchema.safeParse(body)
    if (response.status !== 201 || !parsed.success || parsed.data.memberId !== memberId || parsed.data.roomId !== input.data.roomId
      || Date.parse(parsed.data.startAt) !== Date.parse(input.data.startAt) || Date.parse(parsed.data.endAt) !== Date.parse(input.data.endAt)
      || parsed.data.attendeeCount !== input.data.attendeeCount) throw new BookingApiError(502, 'INVALID_RESPONSE', true)
    return parsed.data
  } }
}
export const bookingApi = createBookingApi()

export function availableEnds(startAt: string, slots: Slot[], policy: BookingPolicy): string[] {
  const step = policy.slotMinutes * 60_000, start = Date.parse(startAt)
  if (!Number.isFinite(start) || step <= 0) return []
  const byStart = new Map(slots.map(slot => [Date.parse(slot.startAt), slot]))
  const result: string[] = []
  for (let cursor = start; cursor + step - start <= policy.maxReservationMinutes * 60_000; cursor += step) {
    const slot = byStart.get(cursor)
    if (!slot || Date.parse(slot.endAt) !== cursor + step) break
    if (cursor + step - start >= policy.minReservationMinutes * 60_000) result.push(slot.endAt)
  }
  return result
}
