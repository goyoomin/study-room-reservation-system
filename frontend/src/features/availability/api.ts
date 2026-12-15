import { z } from 'zod'
import { bookingPolicySchema, isValidRoomId } from '../rooms/api'

export type BookingPolicy = z.infer<typeof bookingPolicySchema>
const slotSchema = z.strictObject({ startAt: z.iso.datetime({ offset: true }), endAt: z.iso.datetime({ offset: true }) })
const availabilitySchema = z.strictObject({
  roomId: z.string(), date: z.iso.date(), bookingPolicy: bookingPolicySchema,
  serverNow: z.iso.datetime({ offset: true }), slots: z.array(slotSchema),
})
export class AvailabilityApiError extends Error {
  readonly status: number
  readonly code: string
  constructor(status: number, code: string) {
    super('시간 정보를 불러오지 못했습니다.')
    this.status = status; this.code = code
  }
}
export function createAvailabilityApi(base = import.meta.env.BASE_URL) {
  return { async get(roomId: string, date: string, signal: AbortSignal) {
    if (!isValidRoomId(roomId) || !z.iso.date().safeParse(date).success) throw new AvailabilityApiError(400, 'VALIDATION_ERROR')
    let response: Response
    try {
      response = await fetch(`${base.replace(/\/?$/, '/')}api/v1/rooms/${roomId}/availability?${new URLSearchParams({ date })}`,
        { signal, headers: { Accept: 'application/json' }, credentials: 'same-origin', cache: 'no-store' })
    } catch (error) {
      if (signal.aborted) throw error
      throw new AvailabilityApiError(0, 'NETWORK_ERROR')
    }
    const body: unknown = await response.json().catch(() => null)
    if (!response.ok) {
      const problem = z.object({ code: z.string() }).safeParse(body)
      throw new AvailabilityApiError(response.status, problem.success ? problem.data.code : 'UNKNOWN_ERROR')
    }
    const parsed = availabilitySchema.safeParse(body)
    if (!parsed.success || parsed.data.roomId !== roomId || parsed.data.date !== date) throw new AvailabilityApiError(502, 'INVALID_RESPONSE')
    return parsed.data
  } }
}
export const availabilityApi = createAvailabilityApi()
